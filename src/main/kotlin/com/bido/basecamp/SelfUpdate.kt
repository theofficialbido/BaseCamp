package com.bido.basecamp

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.util.concurrent.Executors

/** What this running copy of BaseCamp is, from the values its build stamped into the launcher. */
object DesktopBuild {
    /** Minutes since 2026-01-01 at build time, like the phone apps; 0 when run from Gradle. */
    val build: AppBuild? = System.getProperty("basecamp.build")?.toLongOrNull()?.takeIf { it > 0 }
        ?.let { AppBuild(it, System.getProperty("basecamp.version").orEmpty()) }

    /** The BaseCamp.exe this copy was started from (set by the jpackage launcher), or null when run from Gradle. */
    val exe: File? = System.getProperty("jpackage.app-path")?.let(::File)?.takeIf { it.isFile }
}

/** Everything the BaseCamp card in Settings shows. */
data class DesktopUpdateInfo(
    val sourceChangedAt: Long? = null,
    /** The version name in the project's build.gradle.kts, built or not. */
    val devVersion: String? = null,
    val working: String? = null,
    val log: List<String> = emptyList(),
    val message: String? = null,
    val failed: Boolean = false,
) {
    val status: UpdateStatus get() = DesktopRules.status(DesktopBuild.build, sourceChangedAt)
}

object DesktopRules {
    private const val SLACK_MS = 60_000L

    fun status(running: AppBuild?, sourceChangedAt: Long?): UpdateStatus = when {
        running == null -> UpdateStatus.NEVER_REPORTED
        sourceChangedAt != null && sourceChangedAt > running.builtAt + SLACK_MS -> UpdateStatus.OUT_OF_DATE
        else -> UpdateStatus.UP_TO_DATE
    }

    /** The newest change to anything that goes into the app (tests excluded), or null when [project] is not BaseCamp. */
    fun sourceChangedAt(project: File): Long? {
        val main = File(project, "src/main")
        if (!main.isDirectory) return null
        val roots = listOf(main, File(project, "build.gradle.kts"), File(project, "settings.gradle.kts"), File(project, "gradle/libs.versions.toml"))
        return roots.filter { it.exists() }.maxOf { root -> root.walkTopDown().filter { it.isFile }.maxOfOrNull { it.lastModified() } ?: 0L }
    }

    /** A copy running from the project's own build folder cannot update itself: the build has to replace those files. */
    fun runsFromBuildFolder(exe: File, project: File): Boolean =
        exe.canonicalPath.startsWith(File(project, "build").canonicalPath + File.separator, ignoreCase = true)
}

/**
 * Updates BaseCamp itself, the way the phone apps are updated: build the new version from the project folder, then
 * hand over to install.ps1, which waits for this app to close, swaps in the new files and starts it again. A running
 * Windows program cannot replace its own files, so the app restarts once; everything else happens by itself.
 */
class DesktopUpdate(
    private val projectDir: () -> File,
    private val scriptDir: File,
    private val runner: BuildRunner = GradleRunner("createDistributable"),
) {
    var info by mutableStateOf(DesktopUpdateInfo())
        private set

    private val lock = Any()
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "basecamp-self-update").apply { isDaemon = true } }

    fun refresh() {
        val changed = runCatching { DesktopRules.sourceChangedAt(projectDir()) }.getOrNull()
        val dev = UpdateRules.devVersion(File(projectDir(), "build.gradle.kts"))
        edit { it.copy(sourceChangedAt = changed, devVersion = dev) }
    }

    fun refreshAsync() = worker.execute { refresh() }

    /** Builds, starts the installer and calls [quit], which must close the app so the installer can replace it. */
    fun update(quit: () -> Unit) {
        synchronized(lock) {
            if (info.working != null) return
            edit { it.copy(working = "Building BaseCamp (this takes a minute or two)", log = emptyList(), message = null, failed = false) }
        }
        worker.execute {
            try {
                val project = projectDir()
                val exe = DesktopBuild.exe
                    ?: error("This copy was started from Gradle, not installed. Run install.cmd in the project folder once, then start BaseCamp from the Start menu.")
                check(!DesktopRules.runsFromBuildFolder(exe, project)) {
                    "This copy runs from the project's build folder, which the build has to replace. Run install.cmd in the " +
                        "project folder once, then start BaseCamp from the Start menu; updates work from there."
                }
                val code = runner.run(project) { line -> edit { it.copy(log = (it.log + line).takeLast(300)) } }
                check(code == 0) { "The build failed (exit code $code). See the log below." }
                val built = File(project, "build/compose/binaries/main/app/BaseCamp")
                check(File(built, "BaseCamp.exe").isFile) { "The build did not produce " + built.path + "\\BaseCamp.exe." }

                val script = File(scriptDir, "install.ps1")
                script.parentFile.mkdirs()
                val text = javaClass.getResourceAsStream("/install.ps1")?.use { it.readBytes() } ?: error("install.ps1 is missing from the app.")
                script.writeBytes(text)
                ProcessBuilder(
                    "powershell.exe", "-NoProfile", "-ExecutionPolicy", "Bypass", "-WindowStyle", "Hidden", "-File", script.path,
                    "-Source", built.path, "-Target", exe.parentFile.path, "-WaitPid", ProcessHandle.current().pid().toString(), "-Launch",
                ).redirectErrorStream(true).redirectOutput(File(scriptDir, "install-output.log")).start()
                edit { it.copy(working = "Restarting with the new version", message = null) }
                Thread.sleep(800)
                quit()
            } catch (e: Exception) {
                edit { it.copy(working = null, failed = true, message = e.message ?: e.javaClass.simpleName) }
            }
        }
    }

    private fun edit(f: (DesktopUpdateInfo) -> DesktopUpdateInfo) = synchronized(lock) { info = f(info) }
}
