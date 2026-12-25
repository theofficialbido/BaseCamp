package app.basecamp

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.util.Properties
import java.util.concurrent.Executors
import java.util.zip.ZipInputStream

/** Values stamped in at build time (basecamp-build.properties, written by Gradle from appVersionName and -PupdateRepo). */
object BuildInfo {
    private val props: Properties = Properties().also { p ->
        runCatching { BuildInfo::class.java.getResourceAsStream("/basecamp-build.properties")?.use { p.load(it) } }
    }
    val version: String = props.getProperty("version")?.takeIf { it.isNotBlank() } ?: System.getProperty("basecamp.version").orEmpty().ifBlank { "0" }
    val updateRepo: String = props.getProperty("updateRepo")?.takeIf { it.isNotBlank() } ?: "theofficialbido/BaseCamp"
}

/** Dot-separated numeric version numbers: 1.9 < 1.10, 1.0.0 == 1.0. A leading "v" and any "-suffix" are ignored. */
object Versions {
    fun parse(text: String): List<Int>? {
        val core = text.trim().removePrefix("v").removePrefix("V").substringBefore('-').substringBefore('+')
        if (core.isEmpty()) return null
        val parts = core.split('.').map { it.toIntOrNull()?.takeIf { n -> n >= 0 } ?: return null }
        return parts
    }

    fun compare(a: List<Int>, b: List<Int>): Int {
        for (i in 0 until maxOf(a.size, b.size)) {
            val c = a.getOrElse(i) { 0 }.compareTo(b.getOrElse(i) { 0 })
            if (c != 0) return c
        }
        return 0
    }

    /** True only when both parse and [latest] is strictly newer than [current]. */
    fun isNewer(latest: String, current: String): Boolean {
        val l = parse(latest) ?: return false
        val c = parse(current) ?: return false
        return compare(l, c) > 0
    }
}

/** [sha256] is the hash GitHub lists for the file, or "" when it lists none. */
data class ReleaseAsset(val name: String, val url: String, val size: Long, val sha256: String = "")

data class ReleaseInfo(
    val version: String,
    val name: String,
    val notes: String,
    val pageUrl: String,
    val asset: ReleaseAsset?,
)

object ReleaseJson {
    private const val MAX_NOTES = 6000

    /** The release described by GitHub's releases/latest JSON, or null for a draft or pre-release. Throws on malformed JSON. */
    fun parse(text: String): ReleaseInfo? {
        val o = JSONObject(text)
        if (o.optBoolean("draft", false) || o.optBoolean("prerelease", false)) return null
        val tag = o.optString("tag_name").trim()
        require(tag.isNotEmpty()) { "The release has no tag." }
        val assets = o.optJSONArray("assets")
        var asset: ReleaseAsset? = null
        if (assets != null) {
            val list = (0 until assets.length()).mapNotNull { assets.optJSONObject(it) }
            val a = list.firstOrNull { it.optString("name").endsWith(".zip", ignoreCase = true) }
            if (a != null && a.optString("browser_download_url").isNotBlank()) {
                asset = ReleaseAsset(
                    a.optString("name"), a.optString("browser_download_url"), a.optLong("size", 0),
                    a.optString("digest").takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:").orEmpty(),
                )
            }
        }
        return ReleaseInfo(
            version = tag.removePrefix("v").removePrefix("V"),
            name = o.optString("name").ifBlank { tag },
            notes = o.optString("body").replace("\r\n", "\n").trim().take(MAX_NOTES),
            pageUrl = o.optString("html_url"),
            asset = asset,
        )
    }
}

object GithubRules {
    /** Only HTTPS to GitHub itself or its download CDN (objects/release-assets.githubusercontent.com). */
    fun isAllowedUrl(url: String): Boolean {
        val u = runCatching { URI(url) }.getOrNull() ?: return false
        if (!"https".equals(u.scheme, ignoreCase = true) || u.userInfo != null) return false
        val host = u.host?.lowercase() ?: return false
        return host == "github.com" || host == "api.github.com" || host.endsWith(".githubusercontent.com")
    }

    /** True if [file] has the SHA-256 [expected] (hex), or there is none to compare with. */
    fun matchesSha256(file: File, expected: String): Boolean {
        if (expected.isEmpty()) return true
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }.equals(expected, ignoreCase = true)
    }

    /** "owner/repo" with only the characters GitHub allows. */
    fun isValidRepo(repo: String) = Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+").matches(repo)

    /** Auto-checks run at most once a day; a clock set back never blocks them. */
    fun checkDue(lastChecked: Long, now: Long): Boolean = lastChecked <= 0 || now < lastChecked || now - lastChecked >= 24L * 3600_000

    /**
     * The BaseCamp folder this process runs from: the jpackage launcher path, or the JVM's own path
     * (BaseCamp\runtime\bin\java.exe), or null when not run from a packaged BaseCamp.exe (for example Gradle run).
     */
    fun installDir(appPath: String?, javaCommand: String?): File? {
        val fromLauncher = appPath?.let(::File)?.takeIf { it.isFile }?.parentFile
        val dir = fromLauncher ?: javaCommand?.let(::File)?.takeIf { it.parentFile?.name.equals("bin", true) && it.parentFile?.parentFile?.name.equals("runtime", true) }
            ?.parentFile?.parentFile?.parentFile
        return dir?.takeIf { File(it, "BaseCamp.exe").isFile && it.name.equals("BaseCamp", ignoreCase = true) }
    }

    /** The folder inside an extracted zip that holds BaseCamp.exe and app\: the zip's top-level BaseCamp\ folder, or its root. */
    fun findPackageRoot(staging: File): File? =
        listOf(File(staging, "BaseCamp"), staging).firstOrNull { File(it, "BaseCamp.exe").isFile && File(it, "app").isDirectory }

    /** Unpacks [zip] into [into], refusing entries that would land outside it. Returns the number of bytes written. */
    fun unzip(zip: File, into: File, maxBytes: Long = 2L shl 30): Long {
        val root = into.canonicalFile
        var total = 0L
        ZipInputStream(zip.inputStream().buffered()).use { zin ->
            while (true) {
                val e = zin.nextEntry ?: break
                // Zips made by Windows PowerShell 5.1 (Compress-Archive) use backslashes, even for folders.
                val name = e.name.replace('\\', '/')
                val target = File(root, name).canonicalFile
                if (target != root && !target.path.startsWith(root.path + File.separator)) throw IOException("The update contains an unsafe path: " + e.name)
                if (name.endsWith('/')) { target.mkdirs(); continue }
                target.parentFile.mkdirs()
                target.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = zin.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > maxBytes) throw IOException("The update is larger than expected.")
                        out.write(buf, 0, n)
                    }
                }
            }
        }
        return total
    }
}

/** HTTPS GET that follows redirects by hand and refuses any hop outside GitHub. */
internal object GithubHttp {
    private const val MAX_REDIRECTS = 6

    fun open(url: String, accept: String): HttpURLConnection {
        var current = url
        repeat(MAX_REDIRECTS + 1) {
            if (!GithubRules.isAllowedUrl(current)) throw IOException("Refusing to connect to $current (only HTTPS to GitHub is allowed).")
            val c = URI(current).toURL().openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            c.setRequestProperty("User-Agent", "BaseCamp-Updater/" + BuildInfo.version)
            c.setRequestProperty("Accept", accept)
            val code = c.responseCode
            if (code in 300..399) {
                val loc = c.getHeaderField("Location") ?: throw IOException("GitHub sent a redirect without a location.")
                c.disconnect()
                current = URI(current).resolve(loc).toString()
                return@repeat
            }
            if (code != 200) {
                c.disconnect()
                throw IOException(if (code == 403 || code == 429) "GitHub is limiting requests right now. Try again later." else if (code == 404) "No release was found for this repository." else "GitHub answered HTTP $code.")
            }
            return c
        }
        throw IOException("Too many redirects.")
    }

    fun getText(url: String): String {
        val c = open(url, "application/vnd.github+json")
        try { return c.inputStream.use { String(it.readBytes(), Charsets.UTF_8) } } finally { c.disconnect() }
    }
}

/**
 * Updates BaseCamp from the newest GitHub release: checks api.github.com, downloads the zip, unpacks it to a staging
 * folder, then hands over to a PowerShell helper that waits for this app to exit, swaps the install folder (keeping
 * a backup, rolling back on failure) and starts the new version.
 */
class GithubUpdater(
    private val repo: String,
    val currentVersion: String,
    private val updateDir: File,
    /** The folder to replace, or null when this copy is not a packaged install. */
    val installDir: File?,
    private val fetch: (String) -> String = GithubHttp::getText,
    private val onChecked: (Long) -> Unit = {},
) {
    var release by mutableStateOf<ReleaseInfo?>(null); private set
    var status by mutableStateOf("Not checked yet."); private set
    var checking by mutableStateOf(false); private set
    var working by mutableStateOf<String?>(null); private set
    var progress by mutableStateOf<Float?>(null); private set
    var failed by mutableStateOf(false); private set
    /** Why the last install did not work, in this run or the one before it; the banner shows it until a retry or Dismiss. */
    var installError by mutableStateOf<String?>(null); private set

    /** Names the version being installed while the helper works. Still here on the old version at the next start: it failed. */
    private val pendingFile = File(updateDir, "pending-update.txt")

    init {
        runCatching {
            if (pendingFile.isFile) {
                val wanted = pendingFile.readText().trim()
                pendingFile.delete()
                if (Versions.isNewer(wanted, currentVersion)) {
                    installError = "The update to $wanted did not finish, so you still have $currentVersion. Details are in install.log in BaseCamp's data folder."
                    status = installError!!
                    failed = true
                }
            }
        }
    }

    fun dismissInstallError() { installError = null }

    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "basecamp-github-update").apply { isDaemon = true } }

    val available: Boolean get() = release?.let { Versions.isNewer(it.version, currentVersion) } == true
    val canInstall: String? get() = when {
        installDir == null -> "This copy was not started from an installed BaseCamp.exe (for example it runs from Gradle), so it cannot replace itself. Download the new version from the release page."
        release?.asset == null -> "The release has no downloadable zip."
        else -> null
    }

    fun checkAsync(manual: Boolean) = worker.execute { check(manual) }

    /** Asks GitHub for the latest release. A background check ([manual] false) stays quiet when it fails. */
    fun check(manual: Boolean) {
        if (checking || working != null) return
        checking = true
        try {
            require(GithubRules.isValidRepo(repo)) { "The update repository \"$repo\" is not valid." }
            val r = ReleaseJson.parse(fetch("https://api.github.com/repos/$repo/releases/latest"))
            onChecked(System.currentTimeMillis())
            failed = false
            release = r
            status = when {
                r == null -> "No published release yet."
                Versions.isNewer(r.version, currentVersion) -> "Version ${r.version} is available."
                else -> "You're up to date."
            }
        } catch (e: Exception) {
            if (manual) { failed = true; status = "Could not check: " + (e.message ?: e.javaClass.simpleName) }
        } finally {
            checking = false
        }
    }

    /** Downloads, unpacks and hands over to the helper, then calls [quit], which must close the app. */
    fun install(quit: () -> Unit) {
        val r = release ?: return
        val asset = r.asset
        val dir = installDir
        if (asset == null || dir == null || working != null) return
        working = "Downloading BaseCamp ${r.version}"
        progress = 0f
        failed = false
        installError = null
        worker.execute {
            try {
                val zip = download(asset)
                working = "Unpacking the update"
                progress = null
                val staging = File(updateDir, "staging")
                staging.deleteRecursively()
                staging.mkdirs()
                GithubRules.unzip(zip, staging)
                zip.delete()
                val pkg = GithubRules.findPackageRoot(staging) ?: error("The download does not contain BaseCamp.exe and its app folder, so it was not installed.")
                working = "Restarting with the new version"
                pendingFile.writeText(r.version)
                launchHelper(pkg, dir)
                status = "Restarting."
                Thread.sleep(800)
                quit()
            } catch (e: Exception) {
                runCatching { File(updateDir, "staging").deleteRecursively() }
                pendingFile.delete()
                working = null
                progress = null
                failed = true
                status = "Update failed: " + (e.message ?: e.javaClass.simpleName)
                installError = status
            }
        }
    }

    private fun download(asset: ReleaseAsset): File {
        updateDir.mkdirs()
        val part = File(updateDir, "BaseCamp-windows-x64.zip.part")
        val c = GithubHttp.open(asset.url, "application/octet-stream")
        try {
            val expected = if (asset.size > 0) asset.size else c.contentLengthLong
            var read = 0L
            c.inputStream.use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        read += n
                        if (expected > 0) progress = (read.toFloat() / expected).coerceIn(0f, 1f)
                    }
                }
            }
            if (expected > 0 && read != expected) {
                part.delete()
                throw IOException("The download is incomplete or the wrong size ($read of $expected bytes).")
            }
        } finally {
            c.disconnect()
        }
        if (!GithubRules.matchesSha256(part, asset.sha256)) {
            part.delete()
            throw IOException("The download does not match the file GitHub published, so it was not installed.")
        }
        val zip = File(updateDir, "BaseCamp-windows-x64.zip")
        zip.delete()
        check(part.renameTo(zip)) { "Could not save the download." }
        return zip
    }

    private fun launchHelper(source: File, target: File) {
        val script = File(updateDir, "apply-update.ps1")
        val text = javaClass.getResourceAsStream("/apply-update.ps1")?.use { it.readBytes() } ?: error("apply-update.ps1 is missing from the app.")
        script.writeBytes(text)
        ProcessBuilder(
            "powershell.exe", "-NoProfile", "-ExecutionPolicy", "Bypass", "-WindowStyle", "Hidden", "-File", script.path,
            "-Source", source.path, "-Target", target.path, "-WaitPid", ProcessHandle.current().pid().toString(),
        ).directory(updateDir)   // never the install folder, which the helper has to move
            .redirectErrorStream(true).redirectOutput(File(updateDir, "apply-update-output.log")).start()
    }
}
