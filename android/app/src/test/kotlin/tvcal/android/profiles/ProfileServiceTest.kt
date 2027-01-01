package tvcal.android.profiles

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import tvcal.android.AppText
import tvcal.android.camera.ApproximateResult
import tvcal.android.camera.ApproximateSource
import tvcal.android.storage.PanelType
import tvcal.kit.BuiltInProfiles
import tvcal.kit.CameraProfile
import tvcal.kit.PanelMatrix
import tvcal.kit.ProfileCatalog
import tvcal.kit.ProfileJson
import tvcal.kit.ProfileStats
import java.io.File
import java.io.IOException
import java.net.UnknownHostException
import java.time.Instant

class ProfileServiceTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val me = "google/husky"
    private val server = "https://example.test/server/"
    private val identity = listOf(listOf(1.0, 0.0, 0.0), listOf(0.0, 1.0, 0.0), listOf(0.0, 0.0, 1.0))
    private val fixedNow = Instant.parse("2026-11-25T10:00:00Z")

    private fun prof(
        model: String = me,
        version: Int = 1,
        name: String = "Pixel Test",
        matrix: List<List<Double>> = identity,
        panels: Map<String, PanelMatrix>? = null,
        unseen: Double? = null,
    ) = CameraProfile(model = model, name = name, version = version, matrix = matrix, panels = panels,
        stats = ProfileStats(unseen = unseen))

    private fun json(p: CameraProfile) = ProfileJson.encodeToString(CameraProfile.serializer(), p).toByteArray()

    private fun dir(): File = File(tmp.root, "Profiles")

    private fun write(name: String, p: CameraProfile) {
        dir().mkdirs()
        File(dir(), name).writeBytes(json(p))
    }

    /** Answers from a URL map; anything else is a 404. Records every URL asked for. */
    private class FakeHttp(val answers: Map<String, () -> HttpResponse>) : HttpGet {
        val asked = mutableListOf<String>()
        override suspend fun get(url: String): HttpResponse {
            asked += url
            return answers[url]?.invoke() ?: HttpResponse(404, ByteArray(0))
        }
    }

    private fun ok(bytes: ByteArray) = { HttpResponse(200, bytes) }

    private fun catalog(vararg entries: ProfileCatalog.Entry, minAppFormat: Int? = null): ByteArray =
        ProfileJson.encodeToString(
            ProfileCatalog.serializer(),
            ProfileCatalog(format = 1, updated = "2026-11-01", minAppFormat = minAppFormat, profiles = entries.toList()),
        ).toByteArray()

    private fun entry(model: String = me, version: Int, sha: String, file: String = "profiles/google-husky-v$version.json") =
        ProfileCatalog.Entry(model = model, name = "Pixel Test", version = version, file = file, sha256 = sha)

    private fun service(
        builtIn: BuiltInProfiles = BuiltInProfiles(),
        http: HttpGet = FakeHttp(emptyMap()),
        server: String? = this.server,
    ) = ProfileService(dir(), builtIn, me, server, http) { fixedNow }

    // ---- choose() ----

    @Test fun noProfilesMeansNoneAndChecking() {
        val s = service()
        assertNull(s.profile)
        assertNull(s.source)
        assertEquals(ProfileService.Status.Checking, s.status)
        assertEquals("None", s.profileLabel)
        assertTrue(dir().isDirectory)
    }

    @Test fun importedBeatsEverything() {
        write("imported.json", prof(version = 0, name = "Imported"))
        write("current.json", prof(version = 5))
        val s = service(BuiltInProfiles(standard = "other/x", profiles = listOf(prof(version = 9), prof(model = "other/x"))))
        assertEquals(ProfileService.Source.IMPORTED, s.source)
        assertEquals("Imported", s.profile?.name)
        assertTrue(s.isImported)
        assertEquals(ProfileService.Status.Ready, s.status)
    }

    @Test fun invalidImportedIsIgnored() {
        write("imported.json", prof(matrix = listOf(listOf(1.0, 0.0), listOf(0.0, 1.0))))
        val s = service(BuiltInProfiles(profiles = listOf(prof(version = 2))))
        assertEquals(ProfileService.Source.BUILT_IN, s.source)
    }

    @Test fun newerDownloadBeatsBuiltIn() {
        write("current.json", prof(version = 3))
        val s = service(BuiltInProfiles(profiles = listOf(prof(version = 2))))
        assertEquals(ProfileService.Source.DOWNLOADED, s.source)
        assertEquals(3, s.profile?.version)
    }

    @Test fun newerBuiltInBeatsDownload() {
        write("current.json", prof(version = 2))
        val s = service(BuiltInProfiles(profiles = listOf(prof(version = 4))))
        assertEquals(ProfileService.Source.BUILT_IN, s.source)
        assertEquals(4, s.profile?.version)
    }

    @Test fun tieGoesToBuiltIn() {
        write("current.json", prof(version = 2, name = "Downloaded"))
        val s = service(BuiltInProfiles(profiles = listOf(prof(version = 2, name = "Shipped"))))
        assertEquals(ProfileService.Source.BUILT_IN, s.source)
        assertEquals("Shipped", s.profile?.name)
    }

    @Test fun downloadForAnotherModelIsIgnored() {
        write("current.json", prof(model = "samsung/e2q", version = 7))
        val s = service(BuiltInProfiles(standard = "apple/std", profiles = listOf(prof(model = "apple/std", name = "Std"))))
        assertEquals(ProfileService.Source.STANDARD, s.source)
        assertTrue(s.isStandard)
    }

    @Test fun downloadOnlyIsUsed() {
        write("current.json", prof(version = 1))
        val s = service()
        assertEquals(ProfileService.Source.DOWNLOADED, s.source)
    }

    @Test fun standardWhenNoOwnProfile() {
        val s = service(BuiltInProfiles(standard = "apple/std", profiles = listOf(prof(model = "apple/std", name = "Std"))))
        assertEquals(ProfileService.Source.STANDARD, s.source)
        assertEquals(ProfileService.Status.Ready, s.status)
    }

    @Test fun missingStandardMeansNone() {
        val s = service(BuiltInProfiles(standard = "apple/gone", profiles = listOf(prof(model = "apple/std"))))
        assertNull(s.profile)
    }

    @Test fun builtInDecodesAssetOrDefaults() {
        val b = ProfileService.builtIn("""{"format":1,"standard":null,"profiles":[]}""".toByteArray())
        assertEquals(BuiltInProfiles(), b)
        assertEquals(BuiltInProfiles(), ProfileService.builtIn(null))
        assertEquals(BuiltInProfiles(), ProfileService.builtIn("not json".toByteArray()))
    }

    // ---- refresh() ----

    @Test fun noServerIsNotConfiguredOrReady() = runTest {
        val a = service(server = null)
        a.refresh()
        assertEquals(ProfileService.Status.NotConfigured, a.status)
        assertEquals("This build has no camera profiles and no profile server (PROFILE_SERVER).", a.summary)

        val b = service(BuiltInProfiles(profiles = listOf(prof())), server = null)
        b.refresh()
        assertEquals(ProfileService.Status.Ready, b.status)
    }

    @Test fun newerAppFormatNeeded() = runTest {
        val http = FakeHttp(mapOf("${server}index.json" to ok(catalog(entry(version = 1, sha = "x"), minAppFormat = 2))))
        val s = service(http = http)
        s.refresh()
        assertEquals(
            "The profile server needs a newer version of the app. Update TV Calibrator.",
            AppText.text((s.status as ProfileService.Status.Offline).why),
        )
        assertNull(s.catalog)
        assertNull(s.lastChecked)
        assertFalse(File(dir(), "catalog.json").exists())
    }

    @Test fun newerAppFormatNeededKeepsReadyWithAProfile() = runTest {
        val http = FakeHttp(mapOf("${server}index.json" to ok(catalog(minAppFormat = 2))))
        val s = service(BuiltInProfiles(profiles = listOf(prof())), http = http)
        s.refresh()
        assertEquals(ProfileService.Status.Ready, s.status)
    }

    @Test fun unsupportedModel() = runTest {
        val http = FakeHttp(mapOf("${server}index.json" to ok(catalog(entry(model = "samsung/e2q", version = 1, sha = "x")))))
        val s = service(http = http)
        s.refresh()
        assertEquals(ProfileService.Status.Unsupported, s.status)
        assertEquals(
            "This phone (google/husky) isn't supported yet: its camera hasn't been matched to the calibrator. You can still try the demo.",
            s.summary,
        )
        assertNotNull(s.catalog)
        assertEquals(fixedNow, s.lastChecked)
        assertTrue(File(dir(), "catalog.json").exists())
        // A fresh service reads the saved catalog.
        assertEquals("2026-11-01", service().catalog?.updated)
    }

    @Test fun unsupportedModelWithStandardIsReady() = runTest {
        val http = FakeHttp(mapOf("${server}index.json" to ok(catalog())))
        val s = service(BuiltInProfiles(standard = "apple/std", profiles = listOf(prof(model = "apple/std"))), http = http)
        s.refresh()
        assertEquals(ProfileService.Status.Ready, s.status)
        assertEquals(ProfileService.Source.STANDARD, s.source)
    }

    @Test fun downloadsANewerVersionWhenTheShaMatches() = runTest {
        val body = json(prof(version = 3, name = "Pixel 8 Pro"))
        val http = FakeHttp(mapOf(
            "${server}index.json" to ok(catalog(entry(version = 3, sha = sha256Hex(body).uppercase()))),
            "${server}profiles/google-husky-v3.json" to ok(body),
        ))
        val s = service(BuiltInProfiles(profiles = listOf(prof(version = 2))), http = http)
        assertEquals(ProfileService.Source.BUILT_IN, s.source)
        s.refresh()
        assertEquals(ProfileService.Source.DOWNLOADED, s.source)
        assertEquals(3, s.profile?.version)
        assertEquals(ProfileService.Status.Ready, s.status)
        assertEquals("Pixel 8 Pro v3 (downloaded)", s.profileLabel)
        assertTrue(File(dir(), "current.json").exists())
        assertEquals(listOf("${server}index.json", "${server}profiles/google-husky-v3.json"), http.asked)
    }

    @Test fun absoluteEntryFileResolves() = runTest {
        val body = json(prof(version = 1))
        val http = FakeHttp(mapOf(
            "${server}index.json" to ok(catalog(entry(version = 1, sha = sha256Hex(body), file = "https://cdn.test/p.json"))),
            "https://cdn.test/p.json" to ok(body),
        ))
        val s = service(http = http)
        s.refresh()
        assertEquals(ProfileService.Source.DOWNLOADED, s.source)
    }

    @Test fun shaMismatchKeepsWhatThePhoneHas() = runTest {
        val body = json(prof(version = 3))
        val http = FakeHttp(mapOf(
            "${server}index.json" to ok(catalog(entry(version = 3, sha = "00".repeat(32)))),
            "${server}profiles/google-husky-v3.json" to ok(body),
        ))
        val none = service(http = http)
        none.refresh()
        assertNull(none.profile)
        val st = none.status
        assertTrue(st is ProfileService.Status.Offline)
        assertTrue(AppText.text((st as ProfileService.Status.Offline).why).startsWith("Couldn't reach the profile server: "))
        assertEquals(AppText.text(st.why), none.summary)
        assertFalse(File(dir(), "current.json").exists())

        val withStd = service(BuiltInProfiles(standard = "apple/std", profiles = listOf(prof(model = "apple/std"))), http = http)
        withStd.refresh()
        assertEquals(ProfileService.Status.Ready, withStd.status)
        assertEquals(ProfileService.Source.STANDARD, withStd.source)
    }

    @Test fun downloadedProfileForAnotherModelIsRejected() = runTest {
        val body = json(prof(model = "samsung/e2q", version = 3))
        val http = FakeHttp(mapOf(
            "${server}index.json" to ok(catalog(entry(version = 3, sha = sha256Hex(body)))),
            "${server}profiles/google-husky-v3.json" to ok(body),
        ))
        val s = service(http = http)
        s.refresh()
        assertTrue(s.status is ProfileService.Status.Offline)
        assertNull(s.profile)
    }

    @Test fun ownVersionUpToDateSkipsTheDownload() = runTest {
        val http = FakeHttp(mapOf("${server}index.json" to ok(catalog(entry(version = 2, sha = "x")))))
        val s = service(BuiltInProfiles(profiles = listOf(prof(version = 2))), http = http)
        s.refresh()
        assertEquals(ProfileService.Status.Ready, s.status)
        assertEquals(listOf("${server}index.json"), http.asked)
    }

    @Test fun offlineErrors() = runTest {
        val down = ServiceHttp { throw UnknownHostException("example.test") }
        val s = service(http = down)
        s.refresh()
        assertEquals(
            "Couldn't reach the profile server: The Internet connection appears to be offline.",
            AppText.text((s.status as ProfileService.Status.Offline).why),
        )

        val notFound = service(http = FakeHttp(emptyMap()))
        notFound.refresh()
        assertEquals(
            "Couldn't reach the profile server: The server returned a bad response.",
            AppText.text((notFound.status as ProfileService.Status.Offline).why),
        )

        val garbage = service(http = FakeHttp(mapOf("${server}index.json" to ok("<html>".toByteArray()))))
        garbage.refresh()
        assertEquals(
            "Couldn't reach the profile server: The data couldn't be read because it isn't in the correct format.",
            AppText.text((garbage.status as ProfileService.Status.Offline).why),
        )

        val other = service(BuiltInProfiles(profiles = listOf(prof())), http = ServiceHttp { throw IOException("boom") })
        other.refresh()
        assertEquals(ProfileService.Status.Ready, other.status)
    }

    @Test fun importedSkipsRefresh() = runTest {
        write("imported.json", prof(version = 0))
        val http = FakeHttp(emptyMap())
        val s = service(http = http)
        s.refresh()
        assertTrue(http.asked.isEmpty())
        assertEquals(ProfileService.Status.Ready, s.status)
    }

    @Test fun clearImportedFallsBackAndRefreshes() = runTest {
        write("imported.json", prof(version = 0))
        val http = FakeHttp(mapOf("${server}index.json" to ok(catalog())))
        val s = service(BuiltInProfiles(profiles = listOf(prof(version = 2))), http = http)
        assertTrue(s.isImported)
        s.clearImported()
        assertEquals(ProfileService.Source.BUILT_IN, s.source)
        assertFalse(File(dir(), "imported.json").exists())
        assertEquals(listOf("${server}index.json"), http.asked)
    }

    // ---- import ----

    @Test fun importsAServerProfileForThisModel() {
        val s = service()
        s.importProfile(json(prof(version = 4, name = "Lab")))
        assertEquals(ProfileService.Source.IMPORTED, s.source)
        assertEquals("Lab v4 (imported)", s.profileLabel)
        assertTrue(File(dir(), "imported.json").exists())
    }

    @Test fun importRejectsAnotherModel() {
        val s = service()
        try {
            s.importProfile(json(prof(model = "samsung/e2q", name = "")))
            fail("expected a Problem")
        } catch (e: ProfileImport.Problem) {
            assertEquals("That profile is for samsung/e2q, not this phone (google/husky).", e.text)
        }
        try {
            s.importProfile(json(prof(model = "samsung/e2q", name = "Galaxy S24")))
            fail("expected a Problem")
        } catch (e: ProfileImport.Problem) {
            assertEquals("That profile is for Galaxy S24, not this phone (google/husky).", e.text)
        }
    }

    @Test fun parsesTheLabExport() {
        val export = """
            {"tvcal_camera_profile": 1, "model": "google/husky", "name": "Pixel 8 Pro",
             "M": [[1, 0, 0], [0, 1.5, 0], [0, 0, 2]],
             "camera": {"iso": 55, "format": "4080x3060 RGGB", "lens": "Back camera 0"},
             "stats": {"de_avg": 1.2, "unseen": 2.5, "tvs": {"Sony A95": {}, "LG C3": {}}},
             "sessions": []}
        """.trimIndent().toByteArray()
        val p = ProfileImport.parse(export)
        assertEquals("google/husky", p.model)
        assertEquals("Pixel 8 Pro", p.name)
        assertEquals(0, p.version)
        assertEquals(1.5, p.matrix[1][1], 0.0)
        assertEquals(55.0, p.camera.iso)
        assertEquals("4080x3060 RGGB", p.camera.format)
        assertEquals("Back camera 0", p.camera.lens)
        assertNull(p.camera.aperture)
        assertEquals(1.2, p.stats.deAvg)
        assertEquals(2.5, p.stats.unseen)
        assertEquals(listOf("LG C3", "Sony A95"), p.stats.tvs)
    }

    @Test fun importProblems() {
        fun problem(text: String): String = try {
            ProfileImport.parse(text.toByteArray())
            "no problem"
        } catch (e: ProfileImport.Problem) {
            e.text
        }
        assertEquals("That isn't a TV Calibrator camera profile.", problem("""{"model": "google/husky"}"""))
        assertEquals("That isn't a TV Calibrator camera profile.", problem("""{"tvcal_camera_profile": 1}"""))
        assertEquals("That isn't a TV Calibrator camera profile.", problem("[1, 2]"))
        assertEquals(
            "That profile has no trained matrix yet. Train it on at least one TV first.",
            problem("""{"tvcal_camera_profile": 1, "model": "m"}"""),
        )
        assertEquals(
            "That profile has no trained matrix yet. Train it on at least one TV first.",
            problem("""{"tvcal_camera_profile": 1, "model": "m", "M": [[1, 0], [0, 1]]}"""),
        )
        assertEquals(
            "The data couldn't be read because it isn't in the correct format.",
            problem("not json"),
        )
    }

    // ---- texts ----

    @Test fun labelsAndSummaries() {
        val std = service(BuiltInProfiles(standard = "apple/std", profiles = listOf(prof(model = "apple/std", name = "iPhone 17 Pro", version = 4))))
        assertEquals("iPhone 17 Pro v4 (standard profile)", std.profileLabel)
        assertEquals(
            "This phone (google/husky) doesn't have its own camera profile yet, so it uses the standard one (iPhone 17 Pro). " +
                "Readings are approximate. When a profile for this model is ready, it downloads automatically.",
            std.summary,
        )

        val own = service(BuiltInProfiles(profiles = listOf(prof(name = "", version = 2, unseen = 1.5))))
        assertEquals("google/husky v2 (built in)", own.profileLabel)
        assertEquals("google/husky, profile v2 - accuracy: Very good", own.summary)

        val none = service()
        assertEquals("Checking for this phone's camera profile…", none.summary)

        val imp = service()
        imp.importProfile(json(prof(name = "Lab", version = 1)))
        assertEquals("Lab, profile v1 (imported) - accuracy: Not rated", imp.summary)
    }

    @Test fun marginDE() {
        assertNull(service().marginDE(PanelType.WOLED))

        val std = service(BuiltInProfiles(standard = "apple/std", profiles = listOf(prof(model = "apple/std"))))
        assertEquals(3.0, std.marginDE(PanelType.WOLED)!!, 0.0)

        val panels = mapOf(
            "woled" to PanelMatrix(matrix = identity, deAvg = 0.6),     // 2.4 → 2 → 1, at least 1
            "qdlcd" to PanelMatrix(matrix = identity, deAvg = 0.625),   // 2.5 → 3 (half away from zero) → 1.5
            "rgbled" to PanelMatrix(matrix = identity, deAvg = 1.3),    // 5.2 → 5 → 2.5
            "lcd" to PanelMatrix(matrix = identity, deAvg = 1.0),       // 4 → 2
            "plasma" to PanelMatrix(matrix = identity),                 // no deAvg → 3
        )
        val s = service(BuiltInProfiles(profiles = listOf(prof(panels = panels))))
        assertEquals(3.0, s.marginDE(PanelType.UNKNOWN)!!, 0.0)
        assertEquals(3.0, s.marginDE(PanelType.QDOLED)!!, 0.0)
        assertEquals(3.0, s.marginDE(PanelType.PLASMA)!!, 0.0)
        assertEquals(1.0, s.marginDE(PanelType.WOLED)!!, 0.0)
        assertEquals(1.5, s.marginDE(PanelType.QDLCD)!!, 0.0)
        assertEquals(2.5, s.marginDE(PanelType.RGBLED)!!, 0.0)
        assertEquals(2.0, s.marginDE(PanelType.LCD)!!, 0.0)
    }

    @Test fun marginNotes() {
        assertNull(service().marginNote(PanelType.WOLED))

        val std = service(BuiltInProfiles(standard = "apple/std", profiles = listOf(prof(model = "apple/std"))))
        assertEquals(
            "This phone has no camera profile of its own yet and uses the standard one, so its readings are " +
                "approximate: differences under about 3 dE may not be real. " +
                "Brightness (cd/m², nits) is only an estimate, within about ±50%.",
            std.marginNote(PanelType.WOLED),
        )

        val panels = mapOf(
            "qdlcd" to PanelMatrix(matrix = identity, deAvg = 0.625),
            "lcd" to PanelMatrix(matrix = identity, deAvg = 1.0),
        )
        val s = service(BuiltInProfiles(profiles = listOf(prof(panels = panels))))
        assertEquals(
            "The app doesn't know what kind of screen this is, so the readings are approximate. " +
                "Choose its screen type in Screen settings for accurate readings.",
            s.marginNote(PanelType.UNKNOWN),
        )
        assertEquals(
            "This phone's camera profile hasn't been matched on a OLED screen yet, so the readings " +
                "are approximate: differences under about 3 dE may not be real.",
            s.marginNote(PanelType.WOLED),
        )
        assertEquals(
            "A phone isn't a professional meter. On Quantum dot LED or mini-LED screens this one's readings typically land " +
                "within about 1.5 dE of one, so smaller differences may not be real.",
            s.marginNote(PanelType.QDLCD),
        )
        assertEquals(
            "A phone isn't a professional meter. On LED (LCD) screens this one's readings typically land " +
                "within about 2 dE of one, so smaller differences may not be real.",
            s.marginNote(PanelType.LCD),
        )
    }

    // ---- the approximate profile (Android, design §13.7) ----

    private val approxName = "Pixel 8 Pro (approximate: phone's own colour data)"
    private fun approx() = prof(version = 0, name = approxName, matrix = listOf(
        listOf(0.004, 0.001, 0.0), listOf(0.002, 0.003, 0.0), listOf(0.0, 0.0, 0.007),
    ))

    /** A fake ApproximateSource whose answer can change (e.g. once the permission is "granted"). */
    private class FakeApprox(var result: ApproximateResult) : ApproximateSource {
        var loads = 0
        override fun load(): ApproximateResult {
            loads++
            return result
        }
    }

    @Test fun approximateWhenNothingElseExists() {
        val s = service()
        s.attachApproximate(FakeApprox(ApproximateResult.Ready(approx())))
        assertEquals(ProfileService.Source.APPROXIMATE, s.source)
        assertEquals(approx(), s.profile)
        assertTrue(s.isApproximate)
        assertFalse(s.isStandard)
        assertFalse(s.checksSettings)
        assertFalse(s.approximateNeedsPermission)
        assertEquals(ProfileService.Status.Ready, s.status)
    }

    private val withStandard = BuiltInProfiles(standard = "apple/std", profiles = listOf(prof(model = "apple/std", name = "Std")))

    @Test fun approximateBeatsTheStandardProfile() {
        val ready = FakeApprox(ApproximateResult.Ready(approx()))
        val s = service(withStandard)
        assertEquals(ProfileService.Source.STANDARD, s.source)     // before the source is attached
        s.attachApproximate(ready)
        assertEquals(ProfileService.Source.APPROXIMATE, s.source)
        assertEquals(approx(), s.profile)
        assertFalse(s.checksSettings)
        assertFalse(s.approximateNeedsPermission)
        assertEquals(ProfileService.Status.Ready, s.status)
        // A later reload keeps it.
        s.reloadApproximate()
        assertEquals(ProfileService.Source.APPROXIMATE, s.source)
    }

    @Test fun standardWhenTheApproximateOneIsUnavailable() {
        // e.g. the Pixel 7: its colour data is a generic sRGB placeholder.
        val src = FakeApprox(ApproximateResult.Unavailable("the camera reports generic (sRGB) colour data, not its own"))
        val s = service(withStandard)
        s.attachApproximate(src)
        assertEquals(ProfileService.Source.STANDARD, s.source)
        assertFalse(s.checksSettings)
        assertFalse(s.approximateNeedsPermission)
        assertEquals(ProfileService.Status.Ready, s.status)
        s.reloadApproximate()
        assertEquals(ProfileService.Source.STANDARD, s.source)

        val throwing = service(withStandard)
        throwing.attachApproximate(ApproximateSource { throw IllegalStateException("boom") })
        assertEquals(ProfileService.Source.STANDARD, throwing.source)
    }

    @Test fun standardStandsInUntilThePermissionIsGranted() {
        val src = FakeApprox(ApproximateResult.NeedsPermission)
        val s = service(withStandard)
        s.attachApproximate(src)
        // The camera can start (there is a profile), and the approximate one is still wanted.
        assertEquals(ProfileService.Source.STANDARD, s.source)
        assertTrue(s.approximateNeedsPermission)
        assertEquals(ProfileService.Status.Ready, s.status)
        assertTrue(s.summary.contains("uses the standard one (Std)"))

        // Still no permission: nothing changes.
        s.reloadApproximate()
        assertEquals(ProfileService.Source.STANDARD, s.source)
        assertTrue(s.approximateNeedsPermission)

        // The user allowed the camera (AppModel.startCamera reloads): the approximate one replaces the standard one.
        src.result = ApproximateResult.Ready(approx())
        s.reloadApproximate()
        assertEquals(ProfileService.Source.APPROXIMATE, s.source)
        assertFalse(s.approximateNeedsPermission)
        assertEquals(ProfileService.Status.Ready, s.status)
    }

    @Test fun standardStaysWhenThePermissionRevealsGenericData() {
        val src = FakeApprox(ApproximateResult.NeedsPermission)
        val s = service(withStandard)
        s.attachApproximate(src)
        src.result = ApproximateResult.Unavailable("the camera reports generic (sRGB) colour data, not its own")
        s.reloadApproximate()
        assertEquals(ProfileService.Source.STANDARD, s.source)
        assertFalse(s.approximateNeedsPermission)
        assertEquals(ProfileService.Status.Ready, s.status)
    }

    @Test fun ownProfileDownloadReplacesAStandInStandard() = runTest {
        val body = json(prof(version = 1, name = "Pixel 8 Pro"))
        val http = FakeHttp(mapOf(
            "${server}index.json" to ok(catalog(entry(version = 1, sha = sha256Hex(body)))),
            "${server}profiles/google-husky-v1.json" to ok(body),
        ))
        val s = service(withStandard, http = http)
        s.attachApproximate(FakeApprox(ApproximateResult.NeedsPermission))
        assertTrue(s.approximateNeedsPermission)
        s.refresh()
        assertEquals(ProfileService.Source.DOWNLOADED, s.source)
        assertFalse(s.approximateNeedsPermission)
        assertTrue(s.checksSettings)
    }

    @Test fun trainedProfilesBeatTheApproximateOne() {
        val ready = FakeApprox(ApproximateResult.Ready(approx()))

        val builtIn = service(BuiltInProfiles(standard = "apple/std", profiles = listOf(prof(version = 1), prof(model = "apple/std"))))
        builtIn.attachApproximate(ready)
        assertEquals(ProfileService.Source.BUILT_IN, builtIn.source)
        assertTrue(builtIn.checksSettings)

        write("current.json", prof(version = 2))
        val downloaded = service()
        downloaded.attachApproximate(ready)
        assertEquals(ProfileService.Source.DOWNLOADED, downloaded.source)

        write("imported.json", prof(version = 0, name = "Imported"))
        val imported = service(withStandard)
        imported.attachApproximate(ready)
        assertEquals(ProfileService.Source.IMPORTED, imported.source)

        // None of them ever asked the approximate source, and reloadApproximate never replaces them.
        assertEquals(0, ready.loads)
        for (s in listOf(builtIn, downloaded, imported)) {
            val before = s.source
            s.reloadApproximate()
            assertEquals(before, s.source)
        }
        assertEquals(0, ready.loads)
    }

    @Test fun importingReplacesTheApproximateProfile() {
        val s = service()
        s.attachApproximate(FakeApprox(ApproximateResult.Ready(approx())))
        s.importProfile(json(prof(version = 1, name = "Lab")))
        assertEquals(ProfileService.Source.IMPORTED, s.source)
        assertTrue(s.checksSettings)
    }

    @Test fun needsPermissionThenGranted() {
        val src = FakeApprox(ApproximateResult.NeedsPermission)
        val s = service()
        s.attachApproximate(src)
        assertNull(s.profile)
        assertTrue(s.approximateNeedsPermission)
        assertEquals(ProfileService.Status.Checking, s.status)
        val waiting = "This phone (google/husky) doesn't have its own camera profile yet. Start the camera to use an " +
            "approximate one made from its camera's own colour data."
        assertEquals(waiting, s.summary)

        // Still no permission: nothing changes.
        s.reloadApproximate()
        assertNull(s.profile)
        assertTrue(s.approximateNeedsPermission)

        // The user allowed the camera.
        src.result = ApproximateResult.Ready(approx())
        s.reloadApproximate()
        assertEquals(ProfileService.Source.APPROXIMATE, s.source)
        assertEquals(ProfileService.Status.Ready, s.status)
        assertFalse(s.approximateNeedsPermission)
        assertTrue(s.summary.contains("uses an approximate one"))
    }

    @Test fun needsPermissionSummaryOverridesUnsupportedAndNotConfigured() = runTest {
        val unsupported = service(http = FakeHttp(mapOf("${server}index.json" to ok(catalog()))))
        unsupported.attachApproximate(FakeApprox(ApproximateResult.NeedsPermission))
        unsupported.refresh()
        assertEquals(ProfileService.Status.Unsupported, unsupported.status)
        assertTrue(unsupported.summary.startsWith("This phone (google/husky) doesn't have its own camera profile yet. Start the camera"))

        val offlineBuild = service(server = null)
        offlineBuild.attachApproximate(FakeApprox(ApproximateResult.NeedsPermission))
        offlineBuild.refresh()
        assertEquals(ProfileService.Status.NotConfigured, offlineBuild.status)
        assertTrue(offlineBuild.summary.contains("Start the camera"))

        // Offline keeps its own text (the server couldn't be reached).
        val offline = service(http = ServiceHttp { throw UnknownHostException("example.test") })
        offline.attachApproximate(FakeApprox(ApproximateResult.NeedsPermission))
        offline.refresh()
        val st = offline.status
        assertTrue(st is ProfileService.Status.Offline)
        assertEquals(AppText.text((st as ProfileService.Status.Offline).why), offline.summary)
    }

    @Test fun reloadNeverMovesASettledStatusBackToChecking() = runTest {
        val src = FakeApprox(ApproximateResult.Unavailable("no colour data"))
        val s = service(http = FakeHttp(mapOf("${server}index.json" to ok(catalog()))))
        s.attachApproximate(src)
        s.refresh()
        assertEquals(ProfileService.Status.Unsupported, s.status)
        s.reloadApproximate()
        assertEquals(ProfileService.Status.Unsupported, s.status)
        assertNull(s.profile)
        assertFalse(s.approximateNeedsPermission)

        // Once it can be made, it is used, and the status becomes Ready.
        src.result = ApproximateResult.Ready(approx())
        s.reloadApproximate()
        assertEquals(ProfileService.Status.Ready, s.status)
        assertEquals(ProfileService.Source.APPROXIMATE, s.source)
    }

    @Test fun unavailableOrThrowingSourceMeansNoProfile() {
        val s = service()
        s.attachApproximate(FakeApprox(ApproximateResult.Unavailable("This phone can't take RAW photos, which the camera meter needs.")))
        assertNull(s.profile)
        assertFalse(s.approximateNeedsPermission)

        val t = service()
        t.attachApproximate(ApproximateSource { throw IllegalStateException("boom") })
        assertNull(t.profile)
        assertEquals(ProfileService.Status.Checking, t.status)

        // An invalid profile from the source is ignored.
        val u = service()
        u.attachApproximate(FakeApprox(ApproximateResult.Ready(prof(matrix = listOf(listOf(1.0, 0.0), listOf(0.0, 1.0))))))
        assertNull(u.profile)
    }

    @Test fun approximateTexts() {
        val s = service()
        s.attachApproximate(FakeApprox(ApproximateResult.Ready(approx())))
        assertEquals(approxName, s.profileLabel)
        assertEquals(
            "This phone (google/husky) doesn't have its own camera profile yet, so it uses an approximate one made " +
                "from its camera's own colour data. Readings are approximate. When a profile for this model is " +
                "ready, it downloads automatically.",
            s.summary,
        )
        for (panel in listOf(PanelType.WOLED, PanelType.UNKNOWN, PanelType.LCD)) {
            assertEquals(4.0, s.marginDE(panel)!!, 0.0)
            assertEquals(
                "This phone has no camera profile of its own yet and uses an approximate one made from its " +
                    "camera's own colour data, so its readings are approximate: differences under about 4 dE may " +
                    "not be real. Brightness (cd/m², nits) is only an estimate, within about ±50%.",
                s.marginNote(panel),
            )
        }
    }

    @Test fun brightnessIsAnEstimateOnlyWithoutATrainedProfile() {
        val note = "Brightness (cd/m², nits) is only an estimate, within about ±50%."
        assertEquals(note, ProfileService.BRIGHTNESS_NOTE)

        val none = service()
        assertFalse(none.brightnessApproximate)
        assertNull(none.brightnessNote)

        val approximate = service()
        approximate.attachApproximate(FakeApprox(ApproximateResult.Ready(approx())))
        assertTrue(approximate.brightnessApproximate)
        assertEquals(note, approximate.brightnessNote)
        assertTrue(approximate.marginNote(PanelType.LCD)!!.endsWith(note))

        val std = service(withStandard)
        assertTrue(std.brightnessApproximate)
        assertEquals(note, std.brightnessNote)
        assertTrue(std.marginNote(PanelType.WOLED)!!.endsWith(note))

        val panels = mapOf("lcd" to PanelMatrix(matrix = identity, deAvg = 1.0))
        val own = service(BuiltInProfiles(profiles = listOf(prof(panels = panels))))
        assertFalse(own.brightnessApproximate)
        assertNull(own.brightnessNote)
        for (panel in listOf(PanelType.LCD, PanelType.WOLED, PanelType.UNKNOWN)) {
            assertFalse(own.marginNote(panel)!!.contains("Brightness"))
        }

        val imported = service()
        imported.importProfile(json(prof(name = "Lab", version = 1)))
        assertFalse(imported.brightnessApproximate)
    }

    @Test fun refreshDownloadsTheModelsProfileOverTheApproximateOne() = runTest {
        val body = json(prof(version = 1, name = "Pixel 8 Pro"))
        val http = FakeHttp(mapOf(
            "${server}index.json" to ok(catalog(entry(version = 1, sha = sha256Hex(body)))),
            "${server}profiles/google-husky-v1.json" to ok(body),
        ))
        val s = service(http = http)
        s.attachApproximate(FakeApprox(ApproximateResult.Ready(approx())))
        assertTrue(s.isApproximate)
        s.refresh()
        assertEquals(ProfileService.Source.DOWNLOADED, s.source)
        assertEquals("Pixel 8 Pro v1 (downloaded)", s.profileLabel)
        assertTrue(s.checksSettings)
        assertEquals(ProfileService.Status.Ready, s.status)
    }

    @Test fun refreshWithoutThisModelKeepsTheApproximateProfileReady() = runTest {
        val s = service(http = FakeHttp(mapOf("${server}index.json" to ok(catalog()))))
        s.attachApproximate(FakeApprox(ApproximateResult.Ready(approx())))
        s.refresh()
        assertEquals(ProfileService.Status.Ready, s.status)
        assertEquals(ProfileService.Source.APPROXIMATE, s.source)

        val offline = service(http = ServiceHttp { throw UnknownHostException("example.test") })
        offline.attachApproximate(FakeApprox(ApproximateResult.Ready(approx())))
        offline.refresh()
        assertEquals(ProfileService.Status.Ready, offline.status)
        assertEquals(ProfileService.Source.APPROXIMATE, offline.source)
    }
}

/** A fake HttpGet from a plain function (no suspend SAM conversion needed). */
private class ServiceHttp(val answer: (String) -> HttpResponse) : HttpGet {
    override suspend fun get(url: String): HttpResponse = answer(url)
}
