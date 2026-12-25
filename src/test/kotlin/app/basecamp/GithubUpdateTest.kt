package app.basecamp

import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GithubUpdateTest {
    private val json = """
        {"tag_name":"v1.10","name":"BaseCamp 1.10","draft":false,"prerelease":false,"html_url":"https://github.com/o/r/releases/tag/v1.10",
         "body":"- faster\r\n- fixes","assets":[{"name":"notes.txt","browser_download_url":"https://github.com/x/notes.txt","size":3},
         {"name":"BaseCamp-windows-x64.zip","browser_download_url":"https://github.com/o/r/releases/download/v1.10/BaseCamp-windows-x64.zip","size":12345}]}
    """

    @Test fun versionsCompareNumericallyPerPart() {
        assertTrue(Versions.isNewer("1.10", "1.9"))
        assertTrue(Versions.isNewer("v1.2", "1.1"))
        assertFalse(Versions.isNewer("1.0.0", "1.0"))
        assertFalse(Versions.isNewer("1.1", "1.2"))
        assertTrue(Versions.isNewer("1.0.1", "1.0"))
        assertFalse(Versions.isNewer("1.2", "1.2-debug"))
        assertTrue(Versions.isNewer("2", "1.99"))
        assertFalse(Versions.isNewer("garbage", "1.0"))
        assertFalse(Versions.isNewer("1.1", ""))
        assertEquals(0, Versions.compare(listOf(1, 0, 0), listOf(1)))
    }

    @Test fun parsesTheLatestReleaseJson() {
        val r = assertNotNull(ReleaseJson.parse(json))
        assertEquals("1.10", r.version)
        assertEquals("BaseCamp 1.10", r.name)
        assertEquals("- faster\n- fixes", r.notes)
        assertEquals("BaseCamp-windows-x64.zip", r.asset?.name)
        assertEquals(12345L, r.asset?.size)
        assertTrue(GithubRules.isAllowedUrl(r.asset!!.url))
    }

    @Test fun aDownloadThatDiffersFromGithubsHashIsRejected() {
        val file = Files.createTempFile("asset", ".zip").toFile().apply { writeText("abc") }
        val abc = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        val listed = """{"tag_name":"v2","assets":[{"name":"a.zip","browser_download_url":"https://github.com/a.zip","digest":"sha256:$abc"}]}"""
        assertEquals(abc, ReleaseJson.parse(listed)?.asset?.sha256)
        assertTrue(GithubRules.matchesSha256(file, abc.uppercase()))
        assertTrue(GithubRules.matchesSha256(file, ""), "no hash listed")
        file.appendText("d")
        assertFalse(GithubRules.matchesSha256(file, abc))
    }

    @Test fun draftsPreReleasesAndMissingAssetsAreHandled() {
        assertNull(ReleaseJson.parse("""{"tag_name":"v2","draft":true}"""))
        assertNull(ReleaseJson.parse("""{"tag_name":"v2","prerelease":true}"""))
        assertNull(assertNotNull(ReleaseJson.parse("""{"tag_name":"v2","assets":[]}""")).asset)
        assertFailsWith<IllegalArgumentException> { ReleaseJson.parse("""{"name":"x"}""") }
        assertFailsWith<org.json.JSONException> { ReleaseJson.parse("<html>") }
    }

    @Test fun onlyHttpsGithubHostsAreAllowed() {
        assertTrue(GithubRules.isAllowedUrl("https://github.com/o/r/releases/download/v1/a.zip"))
        assertTrue(GithubRules.isAllowedUrl("https://objects.githubusercontent.com/x"))
        assertTrue(GithubRules.isAllowedUrl("https://release-assets.githubusercontent.com/x"))
        assertFalse(GithubRules.isAllowedUrl("http://github.com/x"))
        assertFalse(GithubRules.isAllowedUrl("https://evilgithubusercontent.com/x"))
        assertFalse(GithubRules.isAllowedUrl("https://github.com.evil.com/x"))
        assertFalse(GithubRules.isAllowedUrl("https://user@github.com/x"))
        assertFalse(GithubRules.isAllowedUrl("file:///c:/x"))
        assertTrue(GithubRules.isValidRepo("theofficialbido/BaseCamp"))
        assertFalse(GithubRules.isValidRepo("a/b/../c"))
    }

    @Test fun autoChecksRunAtMostDaily() {
        val day = 24L * 3600_000
        assertTrue(GithubRules.checkDue(0, 5 * day))
        assertFalse(GithubRules.checkDue(5 * day, 5 * day + day / 2))
        assertTrue(GithubRules.checkDue(5 * day, 6 * day))
        assertTrue(GithubRules.checkDue(5 * day, 4 * day), "clock set back")
    }

    @Test fun unzipRefusesPathsOutsideTheStagingFolder() {
        val tmp = Files.createTempDirectory("gh-unzip").toFile()
        val zip = File(tmp, "bad.zip")
        ZipOutputStream(zip.outputStream()).use { it.putNextEntry(ZipEntry("../evil.txt")); it.write(1); it.closeEntry() }
        assertFailsWith<java.io.IOException> { GithubRules.unzip(zip, File(tmp, "out").apply { mkdirs() }) }
        assertFalse(File(tmp, "evil.txt").exists())
    }

    @Test fun packageRootNeedsTheExeAndAppFolder() {
        val tmp = Files.createTempDirectory("gh-root").toFile()
        val zip = File(tmp, "ok.zip")
        ZipOutputStream(zip.outputStream()).use {
            it.putNextEntry(ZipEntry("BaseCamp/BaseCamp.exe")); it.write(1); it.closeEntry()
            it.putNextEntry(ZipEntry("BaseCamp/app/BaseCamp.cfg")); it.write(1); it.closeEntry()
        }
        val staging = File(tmp, "staging").apply { mkdirs() }
        assertNull(GithubRules.findPackageRoot(staging))
        GithubRules.unzip(zip, staging)
        assertEquals(File(staging, "BaseCamp"), GithubRules.findPackageRoot(staging))
        File(staging, "BaseCamp/app").deleteRecursively()
        assertNull(GithubRules.findPackageRoot(staging))
    }

    @Test fun unzipAcceptsBackslashEntriesFromCompressArchive() {
        val tmp = Files.createTempDirectory("gh-backslash").toFile()
        val zip = File(tmp, "ps.zip")
        ZipOutputStream(zip.outputStream()).use {
            it.putNextEntry(ZipEntry("BaseCamp\\BaseCamp.exe")); it.write(1); it.closeEntry()
            it.putNextEntry(ZipEntry("BaseCamp\\app\\")); it.closeEntry()
            it.putNextEntry(ZipEntry("BaseCamp\\app\\BaseCamp.cfg")); it.write(1); it.closeEntry()
        }
        val staging = File(tmp, "staging").apply { mkdirs() }
        GithubRules.unzip(zip, staging)
        assertTrue(File(staging, "BaseCamp/app").isDirectory)
        assertTrue(File(staging, "BaseCamp/app/BaseCamp.cfg").isFile)
        assertEquals(File(staging, "BaseCamp"), GithubRules.findPackageRoot(staging))

        val bad = File(tmp, "bad.zip")
        ZipOutputStream(bad.outputStream()).use { it.putNextEntry(ZipEntry("..\\evil.txt")); it.write(1); it.closeEntry() }
        assertFailsWith<java.io.IOException> { GithubRules.unzip(bad, File(tmp, "out").apply { mkdirs() }) }
        assertFalse(File(tmp, "evil.txt").exists())
    }

    @Test fun installDirNeedsAPackagedBaseCampFolder() {
        val tmp = Files.createTempDirectory("gh-install").toFile()
        val home = File(tmp, "BaseCamp").apply { mkdirs() }
        File(home, "BaseCamp.exe").writeText("x")
        File(home, "runtime/bin").mkdirs()
        val java = File(home, "runtime/bin/java.exe").apply { writeText("x") }
        assertEquals(home, GithubRules.installDir(File(home, "BaseCamp.exe").path, null))
        assertEquals(home, GithubRules.installDir(null, java.path))
        assertNull(GithubRules.installDir(null, "C:/Program Files/Java/bin/java.exe"))
        assertNull(GithubRules.installDir(null, null))
    }

    /** The real helper on throwaway folders, started from inside the install folder as the app starts it. */
    @Test fun theHelperReplacesAFolderItWasStartedIn() {
        val tmp = Files.createTempDirectory("gh-apply").toFile()
        val harmless = File(System.getenv("SystemRoot") ?: return, "System32/hostname.exe")
        if (!harmless.isFile) return   // not Windows
        val target = File(tmp, "apps/BaseCamp").apply { mkdirs() }
        val source = File(tmp, "staging/BaseCamp").apply { mkdirs() }
        harmless.copyTo(File(target, "BaseCamp.exe"))
        harmless.copyTo(File(source, "BaseCamp.exe"))
        File(target, "version.txt").writeText("old")
        File(source, "version.txt").writeText("new")
        val script = File(tmp, "apply-update.ps1")
        script.writeBytes(javaClass.getResourceAsStream("/apply-update.ps1")!!.use { it.readBytes() })
        val p = ProcessBuilder(
            "powershell.exe", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", script.path, "-Source", source.path, "-Target", target.path,
        ).directory(target).redirectErrorStream(true).redirectOutput(File(tmp, "out.log"))
        p.environment()["LOCALAPPDATA"] = File(tmp, "local").path
        assertTrue(p.start().waitFor(90, java.util.concurrent.TimeUnit.SECONDS))
        assertEquals("new", File(target, "version.txt").readText(), File(tmp, "local/BaseCamp/install.log").readText())
        assertEquals("old", File(tmp, "apps/BaseCamp.old/version.txt").readText())
    }

    @Test fun anUpdateThatNeverFinishedIsReportedOnceAtTheNextStart() {
        val dir = Files.createTempDirectory("gh-pending").toFile()
        val pending = File(dir, "pending-update.txt").apply { writeText("1.3") }
        val old = GithubUpdater("o/r", "1.2", dir, null, fetch = { json })
        assertTrue(old.installError!!.contains("1.3"))
        assertTrue(old.failed)
        assertFalse(pending.exists())
        assertNull(GithubUpdater("o/r", "1.2", dir, null, fetch = { json }).installError)
        pending.writeText("1.3")
        assertNull(GithubUpdater("o/r", "1.3", dir, null, fetch = { json }).installError, "it did install")
    }

    @Test fun checkReportsNewerSameAndFailures() {
        val dir = Files.createTempDirectory("gh-check").toFile()
        val newer = GithubUpdater("o/r", "1.2", dir, null, fetch = { json })
        newer.check(manual = true)
        assertTrue(newer.available)
        assertEquals("Version 1.10 is available.", newer.status)
        assertNotNull(newer.canInstall, "no install folder: install is disabled")
        val same = GithubUpdater("o/r", "1.10", dir, null, fetch = { json })
        same.check(manual = true)
        assertEquals("You're up to date.", same.status)
        val bad = GithubUpdater("o/r", "1.0", dir, null, fetch = { throw java.io.IOException("offline") })
        bad.check(manual = false)
        assertEquals("Not checked yet.", bad.status, "background failures stay silent")
        bad.check(manual = true)
        assertTrue(bad.failed && "offline" in bad.status)
    }
}
