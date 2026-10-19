package com.bido.basecamp

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bido.todo.sync.SyncJson
import com.bido.todo.sync.SyncSnapshot
import com.bido.basecamp.budget.BudgetAnalysis
import com.bido.basecamp.budget.BudgetCalc
import com.bido.basecamp.budget.BudgetFetch
import com.bido.basecamp.budget.BudgetState
import com.bido.budgetsync.helper.MdnsAdvertiser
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
    var reviews by mutableStateOf<List<WeeklyReview>>(emptyList())
        private set
    var portfolio by mutableStateOf<List<PortfolioItem>>(emptyList())
        private set
    var serverError by mutableStateOf<String?>(null)
        private set
    var serverRunning by mutableStateOf(false)
        private set
    var memoryMessage by mutableStateOf<String?>(null)
        private set

    val analysis: Analysis by derivedStateOf { Analyzer.analyze(snapshot, today) }

    // ---- BudgetSync (read from the helper's /state, cached on disk) ----
    var budgetState by mutableStateOf<BudgetState?>(null)
        private set
    /** The outcome of the latest poll, or null before the first one finishes. */
    var budgetFetch by mutableStateOf<BudgetFetch?>(null)
        private set
    /** When budgetState was last confirmed by the helper (epoch millis); for a cached state this is the file time. */
    var budgetLastOk by mutableStateOf<Long?>(null)
        private set
    /** When the Budget phone app last reached BaseCamp (epoch millis), or null if it never has. Not the same as reading the workbook. */
    var budgetPhoneMillis by mutableStateOf<Long?>(null)
        private set
    val budgetAnalysis: BudgetAnalysis? by derivedStateOf {
        budgetState?.let { BudgetCalc.analyze(it, LocalDate.ofEpochDay(today)) }
    }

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

    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "basecamp-io").apply { isDaemon = true } }
    private var server: SyncServer? = null

    init {
        runCatching {
            if (dir.snapshotFile.exists()) {
                snapshot = SyncJson.decode(dir.snapshotFile.readText())
                lastSyncMillis = dir.snapshotFile.lastModified()
            }
        }
        history = HistoryStore.load(dir)
        reviews = ReviewStore.load(dir)
        portfolio = PortfolioStore.load(dir)
        loadBudgetCache()
        runCatching {
            val f = budgetService.snapshots.snapshotFile
            if (java.nio.file.Files.exists(f)) budgetPhoneMillis = java.nio.file.Files.getLastModifiedTime(f).toMillis()
        }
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
        val s = SyncServer(
            settings.port, { settings.token }, { budgetService }, { budgetPhoneMillis = System.currentTimeMillis(); refreshBudget() },
            phoneSync = phoneUpdates::onPhoneSync, todoUpdateDir = dir.todoUpdateDir.toPath(),
        ) { receive(it) }
        try {
            s.start()
            server = s
            serverRunning = true
            if (background) {
                mdns?.stop()
                mdns = MdnsAdvertiser(settings.port).also { it.start() }
                budgetService.startBackups()
            }
        } catch (e: Exception) {
            serverError = "Could not listen on port ${settings.port}: ${e.message ?: "port in use"}"
        }
    }

    fun shutdown() {
        server?.stop()
        budgetService.stopBackups()
        budgetPoller.shutdownNow()
        updateScanner.shutdownNow()
        // Closing JmDNS can take seconds; the daemon thread is simply dropped when the process exits.
        mdns?.let { m -> Thread({ runCatching { m.stop() } }, "basecamp-mdns-stop").apply { isDaemon = true }.start() }
    }

    private companion object {
        /** Even an unchanged workbook is re-read this often, in case a change leaves its modified time and size alone. */
        const val RECHECK_MS = 5 * 60_000L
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
        val now = LocalDate.now().toEpochDay()
        if (now != today) today = now
    }

    // ---- settings -------------------------------------------------------------------------------------------

    fun regenerateToken() {
        settings = settings.copy(token = AppSettings.newToken()).also { it.save(dir) }
    }

    fun setPort(port: Int) {
        if (port == settings.port) return
        settings = settings.copy(port = port).also { it.save(dir) }
        startServer()
    }

    fun setTheme(theme: ThemeChoice) {
        settings = settings.copy(theme = theme).also { it.save(dir) }
    }

    fun setMemoryDir(path: String) {
        settings = settings.copy(memoryDir = path).also { it.save(dir) }
        refreshMemory()
    }

    fun setDesktopProject(path: String) {
        settings = settings.copy(desktopProject = path).also { it.save(dir) }
        desktopUpdate.refreshAsync()
    }

    /** "Update BaseCamp": builds, then closes the app so the installer can swap in the new version and restart it. */
    fun updateDesktop() = desktopUpdate.update {
        shutdown()
        kotlin.system.exitProcess(0)
    }

    fun setProjectDir(app: PhoneApp, path: String) {
        settings = (if (app == PhoneApp.TODO) settings.copy(todoProject = path) else settings.copy(budgetProject = path)).also { it.save(dir) }
        phoneUpdates.refreshAsync()
    }

    // ---- budget polling -------------------------------------------------------------------------------------


    private fun loadBudgetCache() {
        runCatching {
            val f = dir.budgetCacheFile
            if (f.exists()) {
                budgetState = BudgetState.parse(f.readText())
                budgetLastOk = f.lastModified()
            }
        }
    }

    private fun startBudgetPolling() {
        // A throw out of a scheduled task cancels it for good, so nothing may escape.
        // The cached state is already loaded, so the first parse can wait until the window has appeared.
        budgetPoller.scheduleWithFixedDelay({ runCatching { pollBudget(force = false) } }, 3, 30, TimeUnit.SECONDS)
    }

    /** Modified time and size of the workbook at the last parse, and when that was; a poll skips the parse while they hold. */
    private var lastParsed: Triple<Path, Long, Long>? = null
    private var lastParsedAt = 0L

    /** Reads the workbook once, in this process; safe to call from any thread. An unchanged file is not re-parsed unless [force]. */
    private fun pollBudget(force: Boolean = true) {
        val svc = budgetService
        val result: BudgetFetch = try {
            if (!Files.exists(svc.workbook)) {
                lastParsed = null
                BudgetFetch.Error("Budget workbook not found at " + svc.workbook + ". Choose it in Settings.")
            } else {
                val sig = Triple(svc.workbook, Files.getLastModifiedTime(svc.workbook).toMillis(), Files.size(svc.workbook))
                val now = System.currentTimeMillis()
                val current = budgetFetch
                if (!force && sig == lastParsed && now - lastParsedAt < RECHECK_MS && current is BudgetFetch.Ok) {
                    budgetLastOk = now
                    return
                }
                BudgetFetch.Ok(BudgetState.fromHelper(svc.book.readState())).also { lastParsed = sig; lastParsedAt = now }
            }
        } catch (e: com.bido.budgetsync.helper.BusyException) {
            BudgetFetch.Busy
        } catch (e: Exception) {
            BudgetFetch.Error(e.message ?: e.javaClass.simpleName)
        }
        if (result is BudgetFetch.Ok) {
            runCatching { writeAtomic(dir.budgetCacheFile, result.state.toJson().toString()) }
            budgetState = result.state
            budgetLastOk = System.currentTimeMillis()
        }
        budgetFetch = result
    }

    /** Poll now instead of waiting for the next 30 s tick (the refresh button and F5). */
    fun refreshBudget() {
        budgetPoller.execute { pollBudget() }
    }

    fun setWorkbookPath(path: String) {
        if (path == settings.workbookPath) return
        settings = settings.copy(workbookPath = path).also { it.save(dir) }
        val wasBackingUp = background && serverRunning
        budgetService.stopBackups()
        budgetService = BudgetService(workbookPathOrDefault(path), budgetDataDir)
        if (wasBackingUp) budgetService.startBackups()
        refreshBudget()
    }

    private fun workbookPathOrDefault(path: String): java.nio.file.Path =
        runCatching { java.nio.file.Paths.get(path) }.getOrElse { java.nio.file.Paths.get(BudgetService.defaultWorkbook()) }

    // ---- reviews and portfolio ------------------------------------------------------------------------------

    fun saveReview(r: WeeklyReview) {
        ReviewStore.save(dir, r)
        reviews = ReviewStore.load(dir)
        refreshMemory()
    }

    fun savePortfolio(items: List<PortfolioItem>) {
        PortfolioStore.save(dir, items)
        portfolio = items
        refreshMemory()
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
                        val a = it.groupValues[1].toInt()
                        val b = it.groupValues[2].toInt()
                        if (b >= a && b - a < 20) (a..b).forEach(writeUps::add)
                    } ?: Regex("#(\\d+)").findAll(part).forEach { writeUps.add(it.groupValues[1].toInt()) }
                    return@forEachIndexed
                }
                val kind = when {
                    lower.contains("passed") || lower.contains("security+") -> PortfolioKind.CERT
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

    fun refreshMemory() {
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
                "Memory folder updated"
            } catch (e: Exception) {
                "Could not write the memory folder: ${e.message ?: e.javaClass.simpleName}"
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
