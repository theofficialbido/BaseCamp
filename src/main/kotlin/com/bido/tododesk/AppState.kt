package com.bido.tododesk

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bido.todo.sync.SyncJson
import com.bido.todo.sync.SyncSnapshot
import com.bido.tododesk.budget.BudgetAnalysis
import com.bido.tododesk.budget.BudgetCalc
import com.bido.tododesk.budget.BudgetClient
import com.bido.tododesk.budget.BudgetFetch
import com.bido.tododesk.budget.BudgetState
import com.bido.tododesk.budget.HelperConfig
import java.util.concurrent.TimeUnit
import java.io.File
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.Executors

/** All of the app's state in one place; screens read it and call its functions. */
class AppState(val dir: DataDir, autoPollBudget: Boolean = true) {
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
    val budgetAnalysis: BudgetAnalysis? by derivedStateOf {
        budgetState?.let { BudgetCalc.analyze(it, LocalDate.ofEpochDay(today)) }
    }

    private val budgetPoller = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "tododesk-budget").apply { isDaemon = true }
    }

    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "tododesk-io").apply { isDaemon = true } }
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
        if (autoPollBudget) startBudgetPolling()
        startServer()
    }

    // ---- server ---------------------------------------------------------------------------------------------

    fun startServer() {
        server?.stop()
        server = null
        serverRunning = false
        serverError = null
        val s = SyncServer(settings.port, { settings.token }) { receive(it) }
        try {
            s.start()
            server = s
            serverRunning = true
        } catch (e: Exception) {
            serverError = "Could not listen on port ${settings.port}: ${e.message ?: "port in use"}"
        }
    }

    fun shutdown() {
        server?.stop()
        budgetPoller.shutdownNow()
    }

    internal fun receive(s: SyncSnapshot) {
        writeAtomic(dir.snapshotFile, SyncJson.encode(s))
        today = LocalDate.now().toEpochDay()
        snapshot = s
        lastSyncMillis = System.currentTimeMillis()
        val a = Analyzer.analyze(s, today)
        if (a.totalTasks > 0) {
            history = HistoryStore.upsert(dir, Analyzer.summary(a, LocalDate.ofEpochDay(today)))
        }
        if (portfolio.isEmpty()) seedPortfolio(s)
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

    // ---- budget polling -------------------------------------------------------------------------------------

    /** Port and token to use: settings override the helper's own config.json; null when no token is known. */
    fun budgetEndpoint(): Pair<Int, String>? {
        val auto = HelperConfig.detect()
        val port = settings.budgetPort ?: auto?.port ?: HelperConfig.DEFAULT_PORT
        val token = settings.budgetToken.ifBlank { auto?.token.orEmpty() }
        return if (token.isBlank()) null else port to token
    }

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
        budgetPoller.scheduleWithFixedDelay({ pollBudget() }, 0, 30, TimeUnit.SECONDS)
    }

    /** Fetches /state once; safe to call from any thread. */
    private fun pollBudget() {
        val ep = budgetEndpoint()
        if (ep == null) {
            budgetFetch = BudgetFetch.NotConfigured
            return
        }
        val result = runCatching { BudgetClient.fetch("127.0.0.1", ep.first, ep.second) }
            .getOrElse { BudgetFetch.Error(it.message ?: it.javaClass.simpleName) }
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

    fun setBudgetOverride(port: Int?, token: String) {
        settings = settings.copy(budgetPort = port, budgetToken = token.trim()).also { it.save(dir) }
        refreshBudget()
    }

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
        val a = Analyzer.analyze(snap, today)
        val h = history
        val r = reviews
        val p = portfolio
        val last = lastSyncMillis
        val target = memoryFolder
        io.execute {
            memoryMessage = try {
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
