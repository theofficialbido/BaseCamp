package app.basecamp

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.todo.sync.SyncJson
import app.todo.sync.SyncSnapshot
import app.basecamp.budget.BudgetFetch
import app.basecamp.budget.BudgetView
import app.basecamp.budget.PhoneBudget
import app.basecamp.theme.ThemeChoice
import app.basecamp.theme.ThemeMode
import app.basecamp.theme.ThemeSource
import app.basecamp.budget.PhoneSnapshot
import app.budgetsync.helper.MdnsAdvertiser
import java.util.concurrent.TimeUnit
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.Executors

/** All of the app's state in one place; screens read it and call its functions. */
class AppState(
    val dir: DataDir,
    autoPollBudget: Boolean = true,
    private val budgetDataDir: java.nio.file.Path = BudgetService.defaultDataDir(),
) {
    private val background = autoPollBudget
    private var mdns: MdnsAdvertiser? = null
    var settings by mutableStateOf(AppSettings.load(dir))
        private set
    var snapshot by mutableStateOf<SyncSnapshot?>(null)
        private set
    /** When the last snapshot arrived (epoch millis), or null if none ever has. */
    var lastSyncMillis by mutableStateOf<Long?>(null)
        private set
    var today by mutableStateOf(LocalDate.now().toEpochDay())
        private set
    var history by mutableStateOf<List<DaySummary>>(emptyList())
        private set
    /** The wall clock, moved by [tick] once a minute, so "5 min ago" and the stale warnings keep up while a page stays open. */
    var nowMillis by mutableStateOf(System.currentTimeMillis())
        private set
    var reviews by mutableStateOf<List<WeeklyReview>>(emptyList())
        private set
    /** Unsaved weekly-review text per week, so leaving the Review tab or closing the app does not lose it; cleared on save. */
    val reviewDrafts = mutableStateMapOf<Long, ReviewDraft>()
    /** The week picked on the Review tab, or null for the current one. */
    var reviewWeek by mutableStateOf<Long?>(null)
    var portfolio by mutableStateOf<List<PortfolioItem>>(emptyList())
        private set
    var serverError by mutableStateOf<String?>(null)
        private set
    var serverRunning by mutableStateOf(false)
        private set
    var memoryMessage by mutableStateOf<String?>(null)
        private set
    /** Why the last save did not reach the disk, or null; shown above every page until dismissed or a later save works. */
    var saveError by mutableStateOf<String?>(null)
        private set

    val analysis: Analysis by derivedStateOf { Analyzer.analyze(snapshot, today) }

    // ---- Budget (the phone's version 2 snapshot, read from the files BaseCamp stored when the phone synced) ----
    var budget by mutableStateOf<PhoneBudget?>(null)
        private set
    /** The outcome of the latest poll, or null before the first one finishes. */
    var budgetFetch by mutableStateOf<BudgetFetch?>(null)
        private set
    /** When the Budget phone app last actually synced (epoch millis, from sync-status.json), or null if it never has. */
    val budgetPhoneMillis: Long? get() = (budgetFetch as? BudgetFetch.Ok)?.receivedAt
    /** The clock the Budget freshness is judged against; moves on every poll so LIVE turns STALE by itself. */
    var budgetNow by mutableStateOf(System.currentTimeMillis())
        private set
    fun budgetFresh(): Freshness = budgetFreshness(budgetFetch, budgetNow)
    fun budgetStatusText(): String = budgetFetchMessage(budgetFetch, budgetNow)
    /** The Budget pages' view of the phone's data (its own figures, plus history worked out from its entries). */
    val budgetView: BudgetView? by derivedStateOf {
        budget?.let { BudgetView(it, LocalDate.ofEpochDay(today)) }
    }

    /** The theme to draw everywhere: the phone's when "Follow my phone's theme" is on and it sent one, else BaseCamp's own. */
    val themeChoice: ThemeChoice by derivedStateOf {
        ThemeSource.effective(settings.ownTheme, settings.followPhoneTheme, budget?.theme)
    }
    /** True while the colours come from the phone. */
    val themeFromPhone: Boolean by derivedStateOf { ThemeSource.followsPhone(settings.followPhoneTheme, budget?.theme) }

    private var budgetService = BudgetService(workbookPathOrDefault(settings.workbookPath), budgetDataDir)

    private val budgetPoller = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "basecamp-budget").apply { isDaemon = true }
    }

    private val updateScanner = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "basecamp-update-scan").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }
    }

    // ---- phone app updates ----
    val phoneUpdates = PhoneUpdates(
        dir.phoneAppsFile,
        publishDir = { if (it == PhoneApp.TODO) dir.todoUpdateDir else budgetDataDir.resolve("update").toFile() },
        projectDir = { File(settings.project(it)) },
    )
    val desktopUpdate = DesktopUpdate({ File(settings.desktopProject) }, File(dir.root, "update" + File.separator + "desktop"))
    val githubUpdate = GithubUpdater(
        BuildInfo.updateRepo, BuildInfo.version, File(dir.root, "update" + File.separator + "github"),
        GithubRules.installDir(System.getProperty("jpackage.app-path"), ProcessHandle.current().info().command().orElse(null)),
        onChecked = { t -> saveSettings(settings.copy(lastUpdateCheck = t)) },
    )

    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "basecamp-io").apply { isDaemon = true } }
    private var server: SyncServer? = null
    private var lastAutoUpdateTry = 0L

    init {
        runCatching {
            if (dir.snapshotFile.exists()) {
                snapshot = SyncJson.decode(dir.snapshotFile.readText()).checked()
                lastSyncMillis = dir.snapshotFile.lastModified()
            }
        }
        history = HistoryStore.load(dir)
        reviews = ReviewStore.load(dir)
        reviewDrafts.putAll(ReviewStore.loadDrafts(dir))
        portfolio = PortfolioStore.load(dir)
        // The first read (about half a second on a cold start, mostly loading Jackson) runs on the poller thread so the
        // window is not held up; until it lands budgetFetch is null and the Budget pages show that they are waiting.
        if (autoPollBudget) refreshBudget()
        if (autoPollBudget) startBudgetPolling()
        // The source-tree scans get their own thread so they never hold up a budget refresh, and wait until the window is up.
        if (autoPollBudget) updateScanner.scheduleWithFixedDelay({ runCatching { phoneUpdates.refreshAll(); desktopUpdate.refresh() } }, 20, 300, TimeUnit.SECONDS)
        startServer()
    }

    // ---- server ---------------------------------------------------------------------------------------------

    fun startServer() {
        server?.stop()
        server = null
        serverRunning = false
        serverError = null
        // The old announcement goes even if the new port cannot be bound (it would point phones at a dead port), and
        // off this thread: setPort calls here from the UI, and closing JmDNS can take seconds.
        mdns?.let { m -> Thread({ runCatching { m.stop() } }, "basecamp-mdns-stop").apply { isDaemon = true }.start() }
        mdns = null
        val s = SyncServer(
            settings.port, { settings.token }, { budgetService }, { refreshBudget() },
            phoneSync = phoneUpdates::onPhoneSync, todoUpdateDir = dir.todoUpdateDir.toPath(),
        ) { receive(it) }
        try {
            s.start()
            server = s
            serverRunning = true
            if (background) {
                mdns =MdnsAdvertiser(settings.port).also { it.start() }
                budgetService.startBackups()
            }
        } catch (e: Exception) {
            serverError = "Could not listen on port ${settings.port}: ${e.message ?: "port in use"}"
        }
    }

    fun shutdown() {
        runCatching { ReviewStore.saveDrafts(dir, reviewDrafts) }
        server?.stop()
        budgetService.stopBackups()
        budgetPoller.shutdownNow()
        updateScanner.shutdownNow()
        // Closing JmDNS can take seconds; the daemon thread is simply dropped when the process exits.
        mdns?.let { m -> Thread({ runCatching { m.stop() } }, "basecamp-mdns-stop").apply { isDaemon = true }.start() }
    }

    /** Phone syncs arrive on several server threads; one at a time keeps the snapshot and history consistent. */
    @Synchronized
    internal fun receive(s: SyncSnapshot) {
        writeAtomic(dir.snapshotFile, SyncJson.encode(s))
        today = LocalDate.now().toEpochDay()
        snapshot = s
        lastSyncMillis = System.currentTimeMillis()
        val a = Analyzer.analyze(s, today)
        if (a.totalTasks > 0) {
            history = HistoryStore.upsert(dir, Analyzer.summary(a, LocalDate.ofEpochDay(today)))
        }
        // Seed once: a portfolio file that exists but is empty means the user removed everything on purpose.
        if (portfolio.isEmpty() && !dir.portfolioFile.exists()) seedPortfolio(s)
        refreshMemory()
    }

    /** Called periodically by the UI so "today" rolls over at midnight. */
    fun tick() {
        val clock = System.currentTimeMillis()
        // A failed background check is retried after an hour, not every minute.
        if (background && settings.autoUpdateCheck && GithubRules.checkDue(settings.lastUpdateCheck, clock) && clock - lastAutoUpdateTry > 3_600_000) {
            lastAutoUpdateTry = clock
            githubUpdate.checkAsync(manual = false)
        }
        val now = LocalDate.now().toEpochDay()
        if (now != today) today = now
        val t = System.currentTimeMillis()
        if (t / 60_000 != nowMillis / 60_000) nowMillis = t
    }

    // ---- settings -------------------------------------------------------------------------------------------

    /** Runs a save a click asked for. An error here would otherwise end up uncaught on the window's thread. */
    private fun saving(what: String, save: () -> Unit): Boolean = try {
        save()
        saveError = null
        true
    } catch (e: java.io.IOException) {
        saveError = "Your $what could not be saved: ${e.message ?: e.javaClass.simpleName}. Check that the disk is not full or the file open in another program, then try again."
        false
    }

    fun dismissSaveError() { saveError = null }

    /** Saves [next] and only then uses it; false (with [saveError] set) when it could not be saved. */
    private fun saveSettings(next: AppSettings): Boolean =
        saving("settings") { next.save(dir) }.also { if (it) settings = next }

    fun regenerateToken(): Boolean = saveSettings(settings.copy(token = AppSettings.newToken()))

    fun setPort(port: Int) {
        if (port == settings.port) return
        if (saveSettings(settings.copy(port = port))) startServer()
    }

    fun setTheme(theme: ThemeMode) {
        saveSettings(settings.copy(theme = theme))
    }

    fun setThemePreset(preset: String) {
        saveSettings(settings.copy(themePreset = preset))
    }

    /** Picks Custom with [accent]. */
    fun setThemeAccent(accent: Int) {
        saveSettings(settings.copy(themePreset = app.basecamp.theme.Themes.CUSTOM, themeAccent = accent))
    }

    fun setFollowPhoneTheme(on: Boolean) {
        saveSettings(settings.copy(followPhoneTheme = on))
    }

    fun setAutoUpdateCheck(on: Boolean) {
        saveSettings(settings.copy(autoUpdateCheck = on))
    }

    /** "Update and restart": downloads the GitHub release, then closes the app so the helper can swap the files and restart it. */
    fun installGithubUpdate() = githubUpdate.install {
        shutdown()
        kotlin.system.exitProcess(0)
    }

    fun setMemoryDir(path: String) {
        val folder = MemoryWriter.folderFor(File(path))
        if (!saveSettings(settings.copy(memoryDir = folder.path))) return
        refreshMemory(if (folder.path == File(path).path) null else "That folder already has files with the same names, so the notes go in a new folder inside it.")
    }

    fun setDesktopProject(path: String) {
        if (saveSettings(settings.copy(desktopProject = path))) desktopUpdate.refreshAsync()
    }

    /** "Update BaseCamp": builds, then closes the app so the installer can swap in the new version and restart it. */
    fun updateDesktop() = desktopUpdate.update {
        shutdown()
        kotlin.system.exitProcess(0)
    }

    fun setProjectDir(app: PhoneApp, path: String) {
        if (saveSettings(if (app == PhoneApp.TODO) settings.copy(todoProject = path) else settings.copy(budgetProject = path))) phoneUpdates.refreshAsync()
    }

    // ---- budget polling -------------------------------------------------------------------------------------

    private fun startBudgetPolling() {
        // A throw out of a scheduled task cancels it for good, so nothing may escape.
        budgetPoller.scheduleWithFixedDelay({ runCatching { pollBudget(force = false) } }, 3, 30, TimeUnit.SECONDS)
    }

    /** Modified time and size of the phone's two files at the last read; a poll skips the read while they hold. */
    private var lastSignature: List<Long>? = null

    /** Reads the files the phone's last sync left behind; safe to call from any thread. Unchanged files are not re-read unless [force]. */
    private fun pollBudget(force: Boolean = true) {
        budgetNow = System.currentTimeMillis()
        val sig = runCatching { PhoneSnapshot.signature(budgetDataDir) }.getOrNull()
        val current = budgetFetch
        // An unreadable state is always retried, since the cause (a half-written file, a locked file) tends to pass.
        if (!force && sig != null && sig == lastSignature && current != null && current !is BudgetFetch.Error) return
        val result = PhoneSnapshot.read(budgetDataDir)
        lastSignature = sig
        when (result) {
            is BudgetFetch.Ok -> budget = result.budget
            // Nothing from the phone yet (or only the retired version 1 format): no data, never an old workbook's numbers.
            BudgetFetch.Waiting -> budget = null
            // Unreadable: keep showing what was last read, flagged Offline.
            is BudgetFetch.Error -> Unit
        }
        budgetFetch = result
    }

    /** Re-read now instead of waiting for the next 30 s tick (the refresh button, F5 and every phone sync). */
    fun refreshBudget() {
        budgetPoller.execute { runCatching { pollBudget() } }
    }

    fun setWorkbookPath(path: String) {
        if (path == settings.workbookPath) return
        if (!saveSettings(settings.copy(workbookPath = path))) return
        val wasBackingUp = background && serverRunning
        budgetService.stopBackups()
        budgetService = BudgetService(workbookPathOrDefault(path), budgetDataDir)
        if (wasBackingUp) budgetService.startBackups()
        refreshBudget()
    }

    private fun workbookPathOrDefault(path: String): java.nio.file.Path =
        runCatching { java.nio.file.Paths.get(path) }.getOrElse { java.nio.file.Paths.get(BudgetService.defaultWorkbook()) }

    // ---- reviews and portfolio ------------------------------------------------------------------------------

    /** False (with [saveError] set) when it could not be saved; nothing changes then. */
    fun saveReview(r: WeeklyReview): Boolean {
        if (!saving("review") { ReviewStore.save(dir, r) }) return false
        reviews = ReviewStore.load(dir)
        reviewDrafts.remove(LocalDate.parse(r.weekStart).toEpochDay())
        runCatching { ReviewStore.saveDrafts(dir, reviewDrafts) }
        refreshMemory()
        return true
    }

    /** False (with [saveError] set) when it could not be saved; nothing changes then. */
    fun savePortfolio(items: List<PortfolioItem>): Boolean {
        if (!saving("portfolio") { PortfolioStore.save(dir, items) }) return false
        portfolio = items
        refreshMemory()
        return true
    }

    fun newPortfolioId(): String = UUID.randomUUID().toString()

    private fun seedPortfolio(s: SyncSnapshot) {
        val plan = s.plan ?: return
        val items = ArrayList<PortfolioItem>()
        val writeUps = LinkedHashSet<Int>()
        for (p in plan.phases) {
            p.proofOfWork.split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEachIndexed { i, part ->
                val lower = part.lowercase()
                if (lower.contains("write-up")) {
                    Regex("#(\\d+)-#?(\\d+)").find(part)?.let {
                        // Numbers too big for an Int are skipped; a throw here would fail every sync from then on.
                        val a = it.groupValues[1].toIntOrNull()
                        val b = it.groupValues[2].toIntOrNull()
                        if (a != null && b != null && b >= a && b - a < 20) (a..b).forEach(writeUps::add)
                    } ?: Regex("#(\\d+)").findAll(part).forEach { m -> m.groupValues[1].toIntOrNull()?.let(writeUps::add) }
                    return@forEachIndexed
                }
                val kind = when {
                    lower.contains("passed") || lower.contains("certif") -> PortfolioKind.CERT
                    lower.contains("github") || lower.contains("v1.0") || lower.contains("report") ||
                        lower.contains("scripts") || lower.contains("parser") || lower.contains("scanner") -> PortfolioKind.PROJECT
                    else -> PortfolioKind.LAB
                }
                items += PortfolioItem(
                    id = "seed-${p.id}-$i", title = part, kind = kind, status = PortfolioStatus.IDEA,
                    url = "", date = "", notes = "From ${p.id} ${p.name}",
                )
            }
        }
        writeUps.sorted().forEach {
            items += PortfolioItem(
                id = "seed-writeup-$it", title = "Write-up #$it", kind = PortfolioKind.WRITE_UP,
                status = PortfolioStatus.IDEA, url = "", date = "", notes = "",
            )
        }
        if (items.isNotEmpty()) savePortfolio(items)
    }

    // ---- memory folder --------------------------------------------------------------------------------------

    val memoryFolder: File get() = File(settings.memoryDir)

    /** Rewrites the notes folder; [note] is shown afterwards instead of the usual message. */
    fun refreshMemory(note: String? = null) {
        val snap = snapshot
        val day = today
        val h = history
        val r = reviews
        val p = portfolio
        val last = lastSyncMillis
        val target = memoryFolder
        io.execute {
            memoryMessage = try {
                val a = Analyzer.analyze(snap, day)
                MemoryWriter.write(target, snap, a, h, r, p, last)
                note ?: "Notes folder updated"
            } catch (e: Exception) {
                "Could not write the notes folder: ${e.message ?: e.javaClass.simpleName}"
            }
        }
    }

    /** Keeps lambdas honest in tests: waits until queued background writes have finished. */
    fun flush() {
        val latch = java.util.concurrent.CountDownLatch(1)
        io.execute { latch.countDown() }
        latch.await(10, java.util.concurrent.TimeUnit.SECONDS)
    }
}
