package tvcal.android.ui.screens

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.launch
import tvcal.android.AppText
import tvcal.android.LocalApp
import tvcal.android.R
import tvcal.android.app.AppInfo
import tvcal.android.app.AppModel
import tvcal.android.app.Chime
import tvcal.android.app.Notifications
import tvcal.android.profiles.ProfileService
import tvcal.android.ui.components.Card
import tvcal.android.ui.components.Eyebrow
import tvcal.android.ui.components.LinkButton
import tvcal.android.ui.components.ScreenColumn
import tvcal.android.ui.components.ScreenScaffold
import tvcal.android.ui.components.openUrl
import tvcal.android.ui.theme.Fonts
import tvcal.android.ui.theme.Symbols
import tvcal.android.ui.theme.Theme
import tvcal.android.ui.theme.dateTimeShort
import tvcal.android.ui.theme.fmt
import tvcal.android.ui.theme.secondary
import tvcal.kit.SignalMode

// Port of Views/SettingsView.swift. Text says "phone" where the Swift says "iPhone".

/**
 * Settings (Figma "14 Settings"), pushed (SettingsRoute), each section a Card:
 * - Camera profile: "This phone" (profiles.model · profileLabel), the standard/approximate-profile warning and
 *   brightness note, TVs matched,
 *   accuracy, aperture ("f/" + fmt(ap, 1)), "Check for a newer profile" (app.scope.launch { refresh() }),
 *   "Last checked <dateTimeShort>", the explainer.
 * - Pattern videos: playlists, downloads, explainer, help (openUrl).
 * - Notifications and sounds (app.notifications): AUTHORIZED → "Re-check reminders" Switch (videos toggle only
 *   when Notifications.pushConfigured, which is false); DENIED → "Notifications are off" + "Open Settings"
 *   (notifications.settingsIntent()); else "Turn on notifications" (permissionToRequest() → launcher →
 *   turnOn(granted)). "Sounds" Switch = prefs.boolState(Chime.enabledKey, true). refreshStatus() on start/resume.
 * - About: "TV Calibrator by Slidebean" + "Version <AppInfo.version> (<AppInfo.build>)", Instagram, "Lab mode"
 *   (lab build only → [onOpenLab], detail "Train with the computer"; five taps on the version open it too),
 *   "Measurements stay on this phone; …".
 */
@Composable
fun SettingsView(profiles: ProfileService, onBack: () -> Unit, onOpenLab: () -> Unit) {
    ScreenScaffold(title = AppText.get(R.string.settings), onLeading = onBack) {
        ScreenColumn(spacing = 12.dp) {
            ProfileSection(profiles)
            VideosSection()
            NotificationsSection()
            AboutSection(onOpenLab)
        }
    }
}

// MARK: Camera profile

@Composable
private fun ProfileSection(profiles: ProfileService) {
    val app = LocalApp.current
    val p = profiles.profile
    Card(spacing = 12.dp) {
        Eyebrow(AppText.get(R.string.camera_profile_2))
        SettingsRow(
            AppText.get(R.string.this_phone),
            detail = if (p == null) profiles.model else "${profiles.model} · ${profiles.profileLabel}",
            symbol = Symbols.camera,
        )
        if (p != null) {
            if (profiles.isStandard || profiles.isApproximate) {
                Text(profiles.summary, style = Fonts.captionBrand, color = Theme.limit)
                profiles.brightnessNote?.let { Text(it, style = Fonts.captionBrand, color = Theme.limit) }
            }
            val tvs = p.stats.tvs.size
            SettingsRow(
                AppText.get(R.string.tvs_matched),
                detail = AppText.plural(R.plurals.matched_on_tvs, tvs, tvs),
                symbol = Symbols.checkmark,
            )
            val unseen = p.stats.unseen
            val deAvg = p.stats.deAvg
            if (unseen != null) {
                SettingsRow(AppText.get(R.string.accuracy, p.accuracyWord), detail = AppText.get(R.string.de_new_tv, fmt(unseen, 2)), symbol = Symbols.info)
            } else if (deAvg != null) {
                SettingsRow(AppText.get(R.string.accuracy, p.accuracyWord), detail = AppText.get(R.string.de_training, fmt(deAvg, 2)), symbol = Symbols.info)
            }
            val ap = p.camera.aperture
            if (ap != null) {
                SettingsRow(AppText.get(R.string.aperture), detail = "f/" + fmt(ap, 1), symbol = Symbols.cameraAperture)
            }
        } else {
            Text(profiles.summary, style = Fonts.captionBrand.secondary())
        }
        Column {
            LinkButton(AppText.get(R.string.check_for_newer_profile), onClick = { app.scope.launch { profiles.refresh() } })
            val checked = profiles.lastChecked
            if (checked != null) {
                Text(AppText.get(R.string.last_checked, dateTimeShort(checked)), style = Fonts.small.secondary())
            }
        }
        Text(
            AppText.get(R.string.settings_profiles_explainer_android),
            style = Fonts.captionBrand.secondary(),
        )
    }
}

// MARK: Pattern videos

@Composable
private fun VideosSection() {
    val app = LocalApp.current
    val context = LocalContext.current
    val links = app.links.links
    Card(spacing = 12.dp) {
        Eyebrow(AppText.get(R.string.pattern_videos))
        for (m in listOf(SignalMode.SDR, SignalMode.HDR10)) {
            val url = links.playlist(m)
            if (url != null) {
                SettingsRow(
                    AppText.get(R.string.mode_playlist, m.label),
                    Modifier.clickable { openUrl(context, url) },
                    detail = AppText.get(R.string.youtube),
                    symbol = Symbols.openExternal,
                )
            }
        }
        for (m in listOf(SignalMode.HDR10P, SignalMode.DV)) {
            val url = links.download(m)
            if (url != null) {
                SettingsRow(
                    AppText.get(R.string.mode_patterns, m.label),
                    Modifier.clickable { openUrl(context, url) },
                    detail = AppText.get(R.string.usb_download),
                    symbol = Symbols.arrowDownCircle,
                )
            }
        }
        val explainer = links.explainerURL
        if (explainer != null) {
            SettingsRow(
                AppText.get(R.string.how_calibration_works),
                Modifier.clickable { openUrl(context, explainer) },
                detail = AppText.get(R.string.the_slidebean_video),
                symbol = Symbols.playRectangle,
            )
        }
        val help = links.helpURL
        if (help != null) {
            SettingsRow(AppText.get(R.string.help_videos), Modifier.clickable { openUrl(context, help) }, symbol = Symbols.questionCircle)
        }
        Text(
            AppText.get(R.string.sdr_and_hdr10_patterns_play_from),
            style = Fonts.captionBrand.secondary(),
        )
    }
}

// MARK: Notifications and sounds

@Composable
private fun NotificationsSection() {
    val app = LocalApp.current
    val context = LocalContext.current
    val notifications = app.notifications
    val soundsState = remember { app.prefs.boolState(Chime.enabledKey, true) }
    var sounds by soundsState
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notifications.turnOn(granted)
    }
    // Swift `.task { refreshStatus() }`; also on coming back from the system settings.
    LifecycleResumeEffect(Unit) {
        notifications.refreshStatus()
        onPauseOrDispose { }
    }

    Card(spacing = 12.dp) {
        Eyebrow(AppText.get(R.string.notifications_and_sounds))
        when (notifications.status) {
            Notifications.Status.AUTHORIZED -> {
                ToggleRow(
                    AppText.get(R.string.re_check_reminders),
                    AppText.get(R.string.six_months_after_calibrating_a_screen),
                    checked = notifications.recheck,
                    onChange = { notifications.recheck = it },
                )
                if (Notifications.pushConfigured) {
                    ToggleRow(
                        AppText.get(R.string.new_slidebean_videos),
                        AppText.get(R.string.when_a_new_video_goes_up),
                        checked = notifications.videos,
                        onChange = { notifications.videos = it },
                    )
                }
            }
            Notifications.Status.DENIED -> {
                SettingsRow(
                    AppText.get(R.string.notifications_are_off),
                    detail = AppText.get(R.string.turn_them_on_for_tv_calibrator),
                    symbol = Symbols.bellSlash,
                )
                LinkButton(AppText.get(R.string.open_settings), onClick = {
                    try {
                        context.startActivity(notifications.settingsIntent())
                    } catch (_: ActivityNotFoundException) {
                    }
                })
            }
            Notifications.Status.NOT_DETERMINED -> {
                // Verbatim from Swift, which shows this line whether or not video pushes are configured.
                SettingsRow(
                    AppText.get(R.string.notifications),
                    detail = AppText.get(R.string.re_check_reminders_and_new_slidebean),
                    symbol = Symbols.bell,
                )
                LinkButton(AppText.get(R.string.turn_on_notifications), onClick = {
                    val needed = notifications.permissionToRequest()
                    if (needed != null) permission.launch(needed) else notifications.turnOn(true)
                })
            }
        }
        ToggleRow(
            AppText.get(R.string.sounds),
            AppText.get(R.string.chime_when_setting_reaches_target),
            checked = sounds,
            onChange = { sounds = it },
        )
    }
}

/** Swift `Toggle(isOn:) { SettingsRow(title, detail) }`. */
@Composable
private fun ToggleRow(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsRow(title, Modifier.weight(1f), detail = detail)
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = Theme.tealBright,
                checkedBorderColor = Theme.tealBright,
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = Theme.hairline,
                uncheckedBorderColor = Theme.hairline,
            ),
        )
    }
}

// MARK: About

@Composable
private fun AboutSection(onOpenLab: () -> Unit) {
    val app = LocalApp.current
    val context = LocalContext.current
    val links = app.links.links
    // Lab build: five taps on the version open Lab mode too (as on the iPhone's Lab build).
    var versionTaps by remember { mutableIntStateOf(0) }
    Card(spacing = 12.dp) {
        SettingsRow(
            "TV Calibrator by Slidebean",
            if (AppModel.isLabBuild) {
                Modifier.clickable(indication = null, interactionSource = null) {
                    versionTaps += 1
                    if (versionTaps >= 5) {
                        versionTaps = 0
                        onOpenLab()
                    }
                }
            } else {
                Modifier
            },
            detail = AppText.get(R.string.settings_version_with_build, AppInfo.version, AppInfo.build),
            symbol = Symbols.info,
        )
        val ig = links.instagramURL
        if (ig != null) {
            SettingsRow(
                AppText.get(R.string.questions_or_feedback),
                Modifier.clickable { openUrl(context, ig) },
                detail = AppText.get(R.string.send_us_a_message_on_instagram),
                symbol = Symbols.bubble,
            )
        }
        if (AppModel.isLabBuild) {
            SettingsRow(AppText.get(R.string.lab_mode), Modifier.clickable(onClick = onOpenLab), detail = AppText.get(R.string.train_with_computer), symbol = Symbols.flask)
        }
        Text(
            AppText.get(R.string.measurements_stay_on_this_phone_the),
            style = Fonts.captionBrand.secondary(),
        )
    }
}

/** A settings row: a label over a secondary line, with a teal icon on the right (min 48 dp). */
@Composable
private fun SettingsRow(title: String, modifier: Modifier = Modifier, detail: String? = null, symbol: ImageVector? = null) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = Fonts.bodyBrand, color = Color.White)
            if (detail != null) Text(detail, style = Fonts.captionBrand.secondary())
        }
        if (symbol != null) {
            Box(Modifier.width(22.dp), contentAlignment = Alignment.Center) {
                Icon(symbol, contentDescription = null, tint = Theme.tealBright, modifier = Modifier.size(21.dp))
            }
        }
    }
}
