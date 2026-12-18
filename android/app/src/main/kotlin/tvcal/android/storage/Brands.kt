package tvcal.android.storage

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import androidx.annotation.StringRes
import tvcal.android.AppText
import tvcal.android.R
import tvcal.android.TVName
import tvcal.kit.ColourMenu
import tvcal.kit.Report
import tvcal.kit.SignalMode

// Port of Storage/Brands.swift: menu names and setup advice per TV brand. Copy every string verbatim.

/** Menu names and setup advice per TV brand. JSON: the raw value ("lg", "samsung", ...). */
@Serializable
enum class Brand(val rawValue: String) {
    @SerialName("lg") LG("lg"),
    @SerialName("samsung") SAMSUNG("samsung"),
    @SerialName("sony") SONY("sony"),
    @SerialName("tcl") TCL("tcl"),
    @SerialName("hisense") HISENSE("hisense"),
    @SerialName("panasonic") PANASONIC("panasonic"),
    @SerialName("philips") PHILIPS("philips"),
    @SerialName("vizio") VIZIO("vizio"),
    @SerialName("toshiba") TOSHIBA("toshiba"),
    @SerialName("sharp") SHARP("sharp"),
    @SerialName("roku") ROKU("roku"),
    @SerialName("other") OTHER("other");

    val id: String get() = rawValue

    val label: String
        get() = when (this) {
            LG -> "LG"
            SAMSUNG -> "Samsung"
            SONY -> "Sony"
            TCL -> "TCL"
            HISENSE -> "Hisense"
            PANASONIC -> "Panasonic"
            PHILIPS -> "Philips"
            VIZIO -> "Vizio"
            TOSHIBA -> "Toshiba"
            SHARP -> "Sharp"
            ROKU -> "Roku TV"
            OTHER -> AppText.get(R.string.brand_other)
        }

    // What the TV shows (menus, controls, picture modes) is named in the form the TV's MenuLanguage asks for
    // (AppText.menuNames): each text's English form is the one named here.

    /** What the brand calls the bright-end and dark-end white-balance controls. */
    fun gainName(names: MenuLanguage): String = AppText.name(names, R.string.tvcode_gain_else)
    fun offsetName(names: MenuLanguage): String = AppText.name(
        names,
        when (this) {
            SONY -> R.string.tvcode_offset_sony
            PANASONIC -> R.string.tvcode_offset_panasonic
            else -> R.string.tvcode_offset_else
        },
    )

    @get:StringRes
    private val whiteBalancePathText: Int
        get() = when (this) {
            LG -> R.string.tvmenu_lg_wb_2pt
            SAMSUNG -> R.string.tvcode_wb_samsung
            SONY -> R.string.tvcode_wb_sony
            TCL -> R.string.tvmenu_tcl_wb
            HISENSE -> R.string.tvcode_wb_hisense
            PANASONIC -> R.string.tvcode_wb_panasonic
            PHILIPS -> R.string.tvcode_wb_philips
            VIZIO -> R.string.tvcode_wb_vizio
            TOSHIBA -> R.string.tvcode_wb_toshiba
            SHARP -> R.string.tvcode_wb_sharp
            ROKU -> R.string.tvmenu_button_advanced_picture_settings_e
            OTHER -> R.string.tvmenu_white_balance_menu_often_under
        }

    fun whiteBalancePath(names: MenuLanguage): String = AppText.name(names, whiteBalancePathText)

    /** Where the multipoint list is: the white-balance menu without the hint to pick 2 Point (LG, Samsung, Panasonic). */
    fun whiteBalanceMenu(names: MenuLanguage): TVName = AppText.tvName(
        names,
        when (this) {
            LG -> R.string.tvmenu_lg_wb
            SAMSUNG -> R.string.tvcode_wbmenu_samsung
            PANASONIC -> R.string.tvcode_wbmenu_panasonic
            else -> whiteBalancePathText
        },
    )

    @get:StringRes
    private val colourMenuPathText: Int
        get() = when (this) {
            LG -> R.string.tvcode_cms_lg
            SAMSUNG -> R.string.tvcode_cms_samsung
            SONY -> R.string.tvcode_cms_sony
            TCL -> R.string.tvcode_cms_tcl
            HISENSE -> R.string.tvcode_cms_hisense
            PANASONIC -> R.string.tvcode_cms_panasonic
            PHILIPS -> R.string.tvcode_cms_philips
            VIZIO -> R.string.tvcode_cms_vizio
            TOSHIBA -> R.string.tvcode_cms_toshiba
            SHARP -> R.string.tvcode_cms_sharp
            ROKU -> R.string.tvmenu_button_advanced_picture_settings_e_2
            OTHER -> R.string.tvmenu_colour_management_menu_often_calle
        }

    fun colourMenuPath(names: MenuLanguage): String = AppText.name(names, colourMenuPathText)

    /** [colourMenuPath] with its two halves, to name a control inside it. */
    fun colourMenuPathName(names: MenuLanguage): TVName = AppText.tvName(names, colourMenuPathText)

    /** The usual colour menu type for the brand (the user confirms it). */
    val colourMenu: ColourMenu get() = if (this == SAMSUNG) ColourMenu.RGB_SLIDERS else ColourMenu.HSL

    /** The usual multipoint white balance for the brand (the user confirms it). */
    val multipoint: Multipoint
        get() = when (this) {
            LG, SAMSUNG, HISENSE -> Multipoint.TWENTY
            SONY, PANASONIC, VIZIO, TCL -> Multipoint.TEN
            PHILIPS, TOSHIBA, SHARP, ROKU, OTHER -> Multipoint.NONE
        }

    /** The calibrated picture mode, per format. Cases in the Swift switch's order (the first match wins). */
    fun pictureMode(mode: SignalMode, names: MenuLanguage): String = when {
        this == SAMSUNG && mode == SignalMode.DV ->
            AppText.get(R.string.tvmenu_samsung_tvs_dont_support_dolby)
        this == LG && mode == SignalMode.DV -> AppText.name(names, R.string.tvmenu_dolby_vision_filmmaker_mode_or)
        this == SONY && (mode == SignalMode.SDR || mode == SignalMode.HDR10 || mode == SignalMode.HDR10P) ->
            AppText.name(names, R.string.tvmenu_professional_or_custom)
        this == VIZIO && mode == SignalMode.DV -> AppText.name(names, R.string.tvcode_mode_vizio_dv)
        this == VIZIO -> AppText.name(names, R.string.tvcode_mode_vizio)
        this == ROKU -> AppText.name(names, if (mode == SignalMode.DV) R.string.tvcode_mode_roku_dv else R.string.tvcode_mode_roku)
        this == PANASONIC && mode == SignalMode.DV -> AppText.name(names, R.string.tvmenu_dolby_vision_dark_or_dolby)
        this == HISENSE && mode == SignalMode.SDR -> AppText.name(names, R.string.tvmenu_filmmaker_mode_or_theater_night)
        this == SHARP && mode == SignalMode.SDR -> AppText.name(names, R.string.tvmenu_movie_or_filmmaker_mode)
        mode == SignalMode.DV -> AppText.name(names, R.string.tvmenu_dolby_vision_dark_or_dolby)
        mode == SignalMode.SDR -> AppText.name(names, R.string.tvmenu_filmmaker_mode_or_movie_cinema)
        else -> AppText.name(names, R.string.tvmenu_filmmaker_mode_or_movie_cinema)   // (_, .hdr10), (_, .hdr10p)
    }

    /** Picture settings to make before measuring (after the picture mode). */
    fun extras(mode: SignalMode, names: MenuLanguage): List<String> {
        val items = mutableListOf<String>()
        fun add(@StringRes id: Int) { items += AppText.name(names, id) }
        when (this) {
            LG -> {
                add(R.string.tvmenu_energy_saving_ai_brightness_off)
                if (mode == SignalMode.SDR) add(R.string.tvcode_items_lg_sdr)
                if (mode.isHDR) add(R.string.tvmenu_dynamic_tone_mapping_off)
            }
            SAMSUNG -> {
                add(R.string.tvmenu_energy_saving_adaptive_brightness)
                if (mode == SignalMode.SDR) add(R.string.tvcode_items_samsung_sdr)
                if (mode.isHDR) add(R.string.tvcode_items_samsung_hdr)
                add(R.string.tvmenu_readings_jumping_around_turn_off)
            }
            SONY -> {
                add(R.string.tvmenu_light_sensor_live_colour_advanced)
                if (mode == SignalMode.SDR) add(R.string.tvcode_items_sony_sdr)
                if (mode.isHDR) add(R.string.tvmenu_hdr_tone_mapping_off)
            }
            TCL, HISENSE, TOSHIBA, SHARP -> {
                add(R.string.tvmenu_dynamic_contrast_eco_energy_saving)
                if (mode == SignalMode.SDR) add(R.string.tvmenu_colour_temperature_warm_or_low)
                if (mode.isHDR) add(R.string.tvmenu_any_dynamic_tone_mapping_off)
                if (this == HISENSE || this == TCL) add(R.string.tvmenu_local_dimming_low_or_medium)
            }
            PANASONIC -> {
                add(R.string.tvmenu_ambient_sensor_dynamic_contrast_of)
                if (mode == SignalMode.SDR) add(R.string.tvcode_items_panasonic_sdr)
                if (mode.isHDR) add(R.string.tvmenu_hdr_brightness_enhancer_dynamic_hd)
            }
            PHILIPS -> {
                add(R.string.tvmenu_ambilight_light_sensor_dynamic_con)
                if (mode == SignalMode.SDR) add(R.string.tvcode_items_philips_sdr)
                if (mode.isHDR) add(R.string.tvmenu_hdr_plus_tone_mapping_off)
            }
            VIZIO -> {
                add(R.string.tvmenu_auto_brightness_control_off_contra)
                if (mode == SignalMode.SDR) add(R.string.tvmenu_color_temperature_normal_vizios_fi)
            }
            ROKU -> {
                add(R.string.tvmenu_dynamic_contrast_action_smoothing)
                if (mode == SignalMode.SDR) add(R.string.tvcode_items_roku_sdr)
            }
            OTHER -> {
                add(R.string.tvmenu_energy_saving_light_sensors_contra)
                if (mode == SignalMode.SDR) add(R.string.tvcode_items_other_sdr)
                if (mode.isHDR) add(R.string.tvmenu_dynamic_tone_mapping_off_2)
            }
        }
        if (mode == SignalMode.HDR10P) add(R.string.tvmenu_hdr10_mode_plain_setting_not)
        return items.toList()
    }

    /** Everything to set before measuring, as one list (picture mode first). */
    fun setup(mode: SignalMode, names: MenuLanguage): List<String> =
        listOf(AppText.name(names, R.string.picture_mode, pictureMode(mode, names))) + extras(mode, names)

    /** Where the TV's colour gamut setting is, and what it should be. */
    fun gamutSetting(names: MenuLanguage): String = AppText.name(
        names,
        when (this) {
            LG -> R.string.tvmenu_picture_advanced_settings_colour_c_2
            SAMSUNG -> R.string.tvmenu_picture_expert_settings_color_spac_2
            SONY -> R.string.tvmenu_live_colour_off
            else -> R.string.tvmenu_colour_gamut_or_colour_space
        },
    )

    /**
     * What this brand calls the colour menu's three controls (Swift tuple `cmsNames`): LG says Tint and
     * Luminance, Sony Lightness; most others say Hue, Saturation and Luminance.
     */
    private val cmsNameTexts: List<Int>
        get() = when (this) {
            LG -> listOf(R.string.tvcode_cmsname_lg_hue, R.string.tvcode_cmsname_lg_saturation, R.string.tvcode_cmsname_lg_brightness)
            SONY -> listOf(R.string.tvcode_cmsname_sony_hue, R.string.tvcode_cmsname_sony_saturation, R.string.tvcode_cmsname_sony_brightness)
            VIZIO -> listOf(R.string.tvcode_cmsname_vizio_hue, R.string.tvcode_cmsname_vizio_saturation, R.string.tvcode_cmsname_vizio_brightness)
            else -> listOf(R.string.tvcode_cmsname_else_hue, R.string.tvcode_cmsname_else_saturation, R.string.tvcode_cmsname_else_brightness)
        }

    fun cmsNames(names: MenuLanguage): CmsNames =
        cmsNameTexts.map { AppText.name(names, it) }.let { (h, s, b) -> CmsNames(h, s, b) }

    /** The colour's name and one of the menu's three control names (0 hue, 1 saturation, 2 brightness) as one name: "Ciano Tonalidade (Cyan Tint)". */
    fun colourControlName(names: MenuLanguage, colour: TVName, control: Int): String =
        AppText.joinNames(names, " ", colour, cmsNameTexts.map { AppText.tvName(names, it) }[control])

    /** "Tint / Saturation / Luminance". */
    fun cmsMenuLabel(names: MenuLanguage): String =
        AppText.joinNames(names, " / ", *cmsNameTexts.map { AppText.tvName(names, it) }.toTypedArray())

    companion object {
        fun from(raw: String): Brand? = entries.firstOrNull { it.rawValue == raw }
    }
}

/** Swift `(hue: String, saturation: String, brightness: String)`. */
data class CmsNames(val hue: String, val saturation: String, val brightness: String)

/** Multipoint white balance menus. JSON: the Int raw value 20 / 11 / 0. */
@Serializable(with = MultipointSerializer::class)
enum class Multipoint(val rawValue: Int) {
    TWENTY(20), TEN(11), NONE(0);

    val id: Int get() = rawValue
    val label: String
        get() = when (this) {
            TWENTY -> AppText.get(R.string.tvmenu_points)
            TEN -> AppText.get(R.string.tvmenu_points_2)
            NONE -> AppText.get(R.string.tvmenu_none_point_only)
        }

    companion object {
        fun from(raw: Int): Multipoint? = entries.firstOrNull { it.rawValue == raw }
    }
}

object MultipointSerializer : KSerializer<Multipoint> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("tvcal.Multipoint", PrimitiveKind.INT)
    override fun serialize(encoder: Encoder, value: Multipoint) = encoder.encodeInt(value.rawValue)
    override fun deserialize(decoder: Decoder): Multipoint {
        val raw = decoder.decodeInt()
        return Multipoint.from(raw) ?: throw IllegalArgumentException("Unknown multipoint $raw")
    }
}

/** Swift `extension ColourMenu { var label }`. */
fun ColourMenu.label(names: MenuLanguage): String = when (this) {
    ColourMenu.RGB_SLIDERS -> AppText.name(names, R.string.tvmenu_red_green_blue_sliders)
    ColourMenu.HSL -> AppText.name(names, R.string.tvmenu_hue_saturation_luminance)
    ColourMenu.OFF -> AppText.get(R.string.option_none)
}

/** Swatch colours (sRGB 0-1) for the six colour patches, keyed by colour id. */
val colourSwatch: Map<String, Triple<Double, Double, Double>> = mapOf(
    "RED" to Triple(0.90, 0.27, 0.24), "GREEN" to Triple(0.24, 0.78, 0.44), "BLUE" to Triple(0.25, 0.47, 0.91),
    "CYAN" to Triple(0.25, 0.82, 0.85), "MAGENTA" to Triple(0.84, 0.36, 0.82), "YELLOW" to Triple(0.91, 0.85, 0.29),
)

/**
 * The kind of screen: each makes white and colours from a different mix of light, and the camera needs a
 * matching conversion. JSON: the raw value.
 */
@Serializable
enum class PanelType(val rawValue: String) {
    @SerialName("woled") WOLED("woled"),
    @SerialName("qdoled") QDOLED("qdoled"),
    @SerialName("qdlcd") QDLCD("qdlcd"),
    @SerialName("lcd") LCD("lcd"),
    @SerialName("rgbled") RGBLED("rgbled"),
    @SerialName("plasma") PLASMA("plasma"),
    @SerialName("unknown") UNKNOWN("unknown");

    val id: String get() = rawValue
    val label: String
        get() = when (this) {
            WOLED -> "OLED"
            QDOLED -> "QD-OLED"
            QDLCD -> AppText.get(R.string.quantum_dot_led_or_mini)
            LCD -> AppText.get(R.string.led_lcd)
            RGBLED -> AppText.get(R.string.micro_rgb_or_rgb_mini)
            PLASMA -> AppText.get(R.string.panel_plasma)
            UNKNOWN -> AppText.get(R.string.not_sure)
        }

    /** Examples, to help pick. */
    val detail: String?
        get() = when (this) {
            WOLED -> AppText.get(R.string.lg_oled_panasonic_philips_most)
            QDOLED -> AppText.get(R.string.samsung_s90_s95_sony_a95)
            QDLCD -> AppText.get(R.string.qled_neo_qled_qned_bravia)
            LCD -> AppText.get(R.string.other_led_tvs_most_monitors)
            RGBLED -> AppText.get(R.string.hisense_samsung_sony_rgb_backlight)
            PLASMA -> AppText.get(R.string.panasonic_pioneer_samsung_lg_plasm)
            UNKNOWN -> AppText.get(R.string.readings_will_be_approximate)
        }

    /** The key in a camera profile's `panels`, null when not known. */
    val profileKey: String? get() = if (this == UNKNOWN) null else rawValue

    companion object {
        fun from(raw: String): PanelType? = entries.firstOrNull { it.rawValue == raw }
    }
}

/**
 * Colours far outside their targets, all the same way, mean a setting (the TV's colour gamut, or the
 * player's output) rather than something the colour sliders can fix.
 */
object GamutCheck {
    /** A note for the Before results and the Colours step, or null when the colours are in range. */
    fun note(report: Report, mode: SignalMode, brand: Brand, names: MenuLanguage): String? {
        val primaries = report.colours.filter { it.name.uppercase() in PRIMARIES }
        // Stronger: well outside the target, or far brighter than it next to the TV's own white.
        val over = primaries.count { it.sat > 10 || it.lum > 40 }
        val under = primaries.count { it.sat < -12 }
        if (!(over >= 2 || under >= 2)) return null
        return AppText.name(
            names,
            if (over >= 2) R.string.your_tv_is_showing_stronger_colours else R.string.your_tv_is_showing_weaker_colours,
            mode.label, brand.gamutSetting(names),
        )
    }

    private val PRIMARIES = setOf("RED", "GREEN", "BLUE")
}
