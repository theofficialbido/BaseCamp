package app.basecamp

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.SecureRandom
import app.basecamp.theme.ThemeChoice
import app.basecamp.theme.ThemeMode
import app.basecamp.theme.ThemeSource
import app.basecamp.theme.Themes

/** Writes [text] to [file] via a temp file so a crash never leaves a half-written file behind. */
fun writeAtomic(file: File, text: String) {
    file.parentFile?.mkdirs()
    // A unique temp name, so two writers of the same file (overlapping phone syncs) never trip over each other's temp.
    val tmp = File.createTempFile(file.name + ".", ".tmp", file.absoluteFile.parentFile)
    try {
        tmp.writeText(text, StandardCharsets.UTF_8)
        app.budgetsync.helper.moveReplacing(tmp.toPath(), file.toPath())
    } finally {
        tmp.delete()
    }
}

/** Unreadable files that could not even be copied yet; they must not be written over until they have been. */
private val uncopied = java.util.Collections.synchronizedSet(HashSet<File>())

/** Keeps a copy of [file] as name.bad-time (once per content), because the next save would lose what could not be read. */
private fun keepCopy(file: File) {
    uncopied += file
    val bytes = file.readBytes()
    val prefix = file.name + ".bad-"
    val kept = file.absoluteFile.parentFile.listFiles { f -> f.isFile && f.name.startsWith(prefix) }.orEmpty()
    if (kept.none { it.length() == bytes.size.toLong() && it.readBytes().contentEquals(bytes) }) {
        val stamp = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS"))
        File(file.absoluteFile.parentFile, prefix + stamp).writeBytes(bytes)
    }
    uncopied -= file
}

/** The JSON list in [file], or null when there is none. One that exists but cannot be read is tried again, then copied. */
private fun readList(file: File): JSONArray? {
    fun read() = runCatching { JSONArray(file.readText()) }.getOrNull()
    if (!file.exists()) return null
    read()?.let { return it }
    // Maybe locked for a moment (antivirus, backup).
    runCatching { Thread.sleep(200) }
    return read() ?: null.also { runCatching { keepCopy(file) } }
}

/** [writeAtomic] for a file [readList] reads: refuses to replace one that could be neither read nor copied. */
private fun writeList(file: File, arr: JSONArray) {
    if (file in uncopied && file.exists()) keepCopy(file)
    writeAtomic(file, arr.toString(2))
}

/** Everything the app keeps for itself lives under one folder (default %LOCALAPPDATA%\BaseCamp). */
class DataDir(val root: File) {
    init { root.mkdirs() }

    val snapshotFile = File(root, "snapshot.json")
    val historyFile = File(root, "history.json")
    val portfolioFile = File(root, "portfolio.json")
    val settingsFile = File(root, "settings.json")
    val budgetCacheFile = File(root, "budget_cache.json")
    /** The phones' reported versions and open update offers. */
    val phoneAppsFile = File(root, "phone_apps.json")
    /** Where the ToDo project's publishUpdate task puts app.apk and version.json. */
    val todoUpdateDir = File(root, "update" + File.separator + "todo")
    val reviewsDir = File(root, "reviews")
    /** Review text typed but not saved yet, kept when the app closes. */
    val reviewDraftsFile = File(root, "review_drafts.json")

    companion object {
        fun default(): DataDir {
            val base = System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }
                ?: (System.getProperty("user.home") + File.separator + ".basecamp-data")
            return DataDir(migrated(File(base, "ToDoDesk"), File(base, "BaseCamp")))
        }

        /**
         * The app was called ToDoDesk, and kept its data in a folder of that name. The first start under the new name
         * moves that folder over, so settings, the pairing code, history, reviews and the portfolio carry on.
         */
        internal fun migrated(old: File, new: File): File {
            if (!old.isDirectory || File(new, "settings.json").exists()) return new
            if (!new.exists() && runCatching { Files.move(old.toPath(), new.toPath()) }.isSuccess) return new
            // The new folder already exists (the installer writes its log there): move the old entries in, never overwriting.
            new.mkdirs()
            old.listFiles()?.forEach { f ->
                val dest = File(new, f.name)
                if (!dest.exists() && runCatching { Files.move(f.toPath(), dest.toPath()) }.isFailure) {
                    runCatching { f.copyRecursively(dest, overwrite = false) }
                }
            }
            old.delete()   // only succeeds once everything has moved out
            return new
        }
    }
}

data class AppSettings(
    val token: String,
    val port: Int,
    val memoryDir: String,
    /** Light, dark or the Windows setting (stored as "theme", the same names as before). */
    val theme: ThemeMode,
    /** The Budget.xlsx the budget half of the helper reads and writes. */
    val workbookPath: String = BudgetService.defaultWorkbook(),
    /** The Android projects "Update phone" builds from. */
    val todoProject: String = defaultProject(PhoneApp.TODO),
    val budgetProject: String = defaultProject(PhoneApp.BUDGET),
    /** This app's own project, which "Update BaseCamp" builds from. */
    val desktopProject: String = defaultDesktopProject(),
    /** BaseCamp's own colour theme (a preset id from Themes, or "custom" with [themeAccent]). */
    val themePreset: String = Themes.DEFAULT,
    val themeAccent: Int = Themes.DEFAULT_CUSTOM_ACCENT,
    /** Use the Budget phone's theme from its snapshot when it sends one; BaseCamp's own choice otherwise. On by default. */
    val followPhoneTheme: Boolean = true,
    /** Look for a newer GitHub release by itself, at most once a day. On by default. */
    val autoUpdateCheck: Boolean = true,
    /** When the last successful update check happened (epoch millis), 0 for never. */
    val lastUpdateCheck: Long = 0,
) {
    companion object {
        const val DEFAULT_PORT = 8765
        /** The port BaseCamp used before the budget helper moved in; saved settings are moved to the new port. */
        private const val LEGACY_PORT = 8766
        private const val ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"

        /** Requests are signed with the code, so it must be too long to guess offline from one captured request (~79 bits). */
        const val TOKEN_LENGTH = 16

        fun newToken(): String {
            val r = SecureRandom()
            return (1..TOKEN_LENGTH).map { ALPHABET[r.nextInt(ALPHABET.length)] }.joinToString("")
        }

        /** "ABCDEFGHJKMNPQRS" as "ABCD-EFGH-JKMN-PQRS", easier to read and type; the dashes are ignored. */
        fun display(token: String): String = RequestSigner.normalize(token).chunked(4).joinToString("-")

        fun defaultProject(app: PhoneApp): String = defaultProject(app.folder)

        fun defaultProject(folder: String): String =
            File(System.getProperty("user.home"), "Projects" + File.separator + folder).path

        /** This app's own project: Projects\BaseCamp, or Projects\ToDoDesk while the folder still has its old name. */
        fun defaultDesktopProject(): String =
            listOf("BaseCamp", "ToDoDesk").map(::defaultProject).firstOrNull { File(it, "gradlew.bat").isFile } ?: defaultProject("BaseCamp")

        fun defaultMemoryDir(): String =
            File(System.getProperty("user.home"), "Documents" + File.separator + "BaseCamp Notes").path

        fun load(dir: DataDir): AppSettings {
            // Editors on Windows like to add a byte-order mark; tolerate it.
            fun read() = runCatching { JSONObject(dir.settingsFile.readText().trimStart('﻿')) }.getOrNull()
            var o = read()
            if (o == null && dir.settingsFile.exists()) {
                // Maybe locked for a moment (antivirus, backup): try again before giving up on it.
                runCatching { Thread.sleep(200) }
                o = read()
                // Still unreadable: the defaults below are saved over it (a new code means pairing again), so keep a copy.
                if (o == null) runCatching {
                    val stamp = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
                    Files.copy(dir.settingsFile.toPath(), File(dir.root, "settings.json.bad-$stamp").toPath(), StandardCopyOption.REPLACE_EXISTING)
                }
            }
            val settings = AppSettings(
                // Codes from before signed requests (8 letters) are too short to sign with: make a new one, pair again.
                token = o?.optString("token").orEmpty().takeIf { RequestSigner.normalize(it).length >= TOKEN_LENGTH } ?: newToken(),
                port = (o?.optInt("port", DEFAULT_PORT)?.takeIf { it == 0 || it in 1024..65535 } ?: DEFAULT_PORT)
                    .let { if (it == LEGACY_PORT) DEFAULT_PORT else it },
                memoryDir = o?.optString("memoryDir").orEmpty().ifBlank { defaultMemoryDir() },
                theme = runCatching { ThemeMode.valueOf(o?.optString("theme").orEmpty()) }.getOrDefault(ThemeMode.SYSTEM),
                workbookPath = o?.optString("workbookPath").orEmpty().ifBlank { BudgetService.defaultWorkbook() },
                todoProject = o?.optString("todoProject").orEmpty().ifBlank { defaultProject(PhoneApp.TODO) },
                budgetProject = o?.optString("budgetProject").orEmpty().ifBlank { defaultProject(PhoneApp.BUDGET) },
                desktopProject = o?.optString("desktopProject").orEmpty().takeIf { File(it, "gradlew.bat").isFile } ?: defaultDesktopProject(),
                themePreset = o?.optString("themePreset").orEmpty().takeIf { it == Themes.CUSTOM || Themes.preset(it) != null } ?: Themes.DEFAULT,
                themeAccent = ThemeSource.parseHex(o?.optString("themeAccent")) ?: Themes.DEFAULT_CUSTOM_ACCENT,
                followPhoneTheme = o?.optBoolean("followPhoneTheme", true) ?: true,
                autoUpdateCheck = o?.optBoolean("autoUpdateCheck", true) ?: true,
                lastUpdateCheck = o?.optLong("lastUpdateCheck", 0) ?: 0,
            )
            if (o == null || o.optString("token") != settings.token) settings.save(dir)
            return settings
        }
    }

    /** BaseCamp's own theme choice, before "Follow my phone's theme" is applied. */
    val ownTheme: ThemeChoice get() = ThemeChoice(mode = theme, preset = themePreset, accent = themeAccent)

    fun project(app: PhoneApp): String = if (app == PhoneApp.TODO) todoProject else budgetProject

    fun save(dir: DataDir) {
        val o = JSONObject().put("token", token).put("port", port).put("memoryDir", memoryDir).put("theme", theme.name)
            .put("workbookPath", workbookPath).put("todoProject", todoProject).put("budgetProject", budgetProject).put("desktopProject", desktopProject)
            .put("themePreset", themePreset).put("themeAccent", Themes.hex(themeAccent)).put("followPhoneTheme", followPhoneTheme)
            .put("autoUpdateCheck", autoUpdateCheck).put("lastUpdateCheck", lastUpdateCheck)
        writeAtomic(dir.settingsFile, o.toString(2))
    }
}

// ---- progress history (one summary per day, charts use it) ------------------------------------------------

data class DaySummary(
    val date: String,
    val tasksDone: Int,
    val tasksTotal: Int,
    val minutesDone: Int,
    val minutesPlanned: Int,
    val overdueMinutes: Int,
)

object HistoryStore {
    fun load(dir: DataDir): List<DaySummary> {
        val arr = readList(dir.historyFile) ?: return emptyList()
        val rows = (0 until arr.length()).mapNotNull {
            runCatching {
                val o = arr.getJSONObject(it)
                DaySummary(
                    o.getString("date"), o.getInt("tasksDone"), o.getInt("tasksTotal"),
                    o.getInt("minutesDone"), o.getInt("minutesPlanned"), o.getInt("overdueMinutes"),
                )
            }.getOrNull()
        }
        if (rows.size < arr.length()) runCatching { keepCopy(dir.historyFile) }
        return rows.sortedBy { it.date }
    }

    fun upsert(dir: DataDir, entry: DaySummary): List<DaySummary> {
        val list = load(dir).filter { it.date != entry.date } + entry
        val sorted = list.sortedBy { it.date }
        val arr = JSONArray()
        sorted.forEach {
            arr.put(
                JSONObject().put("date", it.date).put("tasksDone", it.tasksDone).put("tasksTotal", it.tasksTotal)
                    .put("minutesDone", it.minutesDone).put("minutesPlanned", it.minutesPlanned)
                    .put("overdueMinutes", it.overdueMinutes)
            )
        }
        writeList(dir.historyFile, arr)
        return sorted
    }
}

// ---- weekly reviews ---------------------------------------------------------------------------------------

data class WeeklyReview(
    /** ISO date of the Saturday that starts the reviewed week. */
    val weekStart: String,
    val planWeekNo: Int?,
    val hoursDone: Double,
    val energy: Int,
    val wentWell: String,
    val blockers: String,
    val learned: String,
    val links: String,
    val nextFocus: String,
    val savedAt: String,
)

object ReviewStore {
    fun load(dir: DataDir): List<WeeklyReview> {
        val files = dir.reviewsDir.listFiles { f -> f.extension == "json" } ?: return emptyList()
        return files.mapNotNull { f ->
            runCatching {
                val o = JSONObject(f.readText())
                WeeklyReview(
                    weekStart = o.getString("weekStart").also { java.time.LocalDate.parse(it) },
                    planWeekNo = if (o.isNull("planWeekNo")) null else o.getInt("planWeekNo"),
                    hoursDone = o.getDouble("hoursDone"),
                    energy = o.getInt("energy"),
                    wentWell = o.optString("wentWell"), blockers = o.optString("blockers"),
                    learned = o.optString("learned"), links = o.optString("links"),
                    nextFocus = o.optString("nextFocus"), savedAt = o.optString("savedAt"),
                )
            }.getOrNull()
        }.sortedByDescending { it.weekStart }
    }

    fun loadDrafts(dir: DataDir): Map<Long, ReviewDraft> = runCatching {
        val o = JSONObject(dir.reviewDraftsFile.readText())
        o.keys().asSequence().associate { week ->
            val d = o.getJSONObject(week)
            week.toLong() to ReviewDraft(
                hours = d.optString("hours"), energy = d.optInt("energy", 3).coerceIn(1, 5), wentWell = d.optString("wentWell"),
                blockers = d.optString("blockers"), learned = d.optString("learned"), links = d.optString("links"), nextFocus = d.optString("nextFocus"),
            )
        }
    }.getOrElse {
        // Closing with nothing typed deletes the file, so keep a copy of one that could not be read.
        if (dir.reviewDraftsFile.exists()) runCatching { keepCopy(dir.reviewDraftsFile) }
        emptyMap()
    }

    fun saveDrafts(dir: DataDir, drafts: Map<Long, ReviewDraft>) {
        // Still not copied: this throws again while it cannot be read, which leaves the file as it is.
        if (dir.reviewDraftsFile in uncopied && dir.reviewDraftsFile.exists()) keepCopy(dir.reviewDraftsFile)
        if (drafts.isEmpty()) {
            dir.reviewDraftsFile.delete()
            return
        }
        val o = JSONObject()
        drafts.forEach { (week, d) ->
            o.put(
                week.toString(),
                JSONObject().put("hours", d.hours).put("energy", d.energy).put("wentWell", d.wentWell).put("blockers", d.blockers)
                    .put("learned", d.learned).put("links", d.links).put("nextFocus", d.nextFocus),
            )
        }
        writeAtomic(dir.reviewDraftsFile, o.toString(2))
    }

    fun save(dir: DataDir, r: WeeklyReview) {
        val o = JSONObject().put("weekStart", r.weekStart).put("planWeekNo", r.planWeekNo ?: JSONObject.NULL)
            .put("hoursDone", r.hoursDone).put("energy", r.energy).put("wentWell", r.wentWell)
            .put("blockers", r.blockers).put("learned", r.learned).put("links", r.links)
            .put("nextFocus", r.nextFocus).put("savedAt", r.savedAt)
        writeAtomic(File(dir.reviewsDir, "${r.weekStart}.json"), o.toString(2))
    }
}

// ---- portfolio --------------------------------------------------------------------------------------------

enum class PortfolioKind(val label: String) { WRITE_UP("Write-up"), PROJECT("Project"), LAB("Lab"), CERT("Certificate"), OTHER("Other") }
enum class PortfolioStatus(val label: String) { IDEA("Idea"), IN_PROGRESS("In progress"), PUBLISHED("Published") }

data class PortfolioItem(
    val id: String,
    val title: String,
    val kind: PortfolioKind,
    val status: PortfolioStatus,
    val url: String,
    /** ISO date it was published or completed, empty if not yet. */
    val date: String,
    val notes: String,
)

object PortfolioStore {
    fun load(dir: DataDir): List<PortfolioItem> {
        val arr = readList(dir.portfolioFile) ?: return emptyList()
        val items = (0 until arr.length()).mapNotNull {
            runCatching {
                val o = arr.getJSONObject(it)
                PortfolioItem(
                    id = o.getString("id"), title = o.getString("title"),
                    kind = PortfolioKind.valueOf(o.getString("kind")),
                    status = PortfolioStatus.valueOf(o.getString("status")),
                    url = o.optString("url"), date = o.optString("date"), notes = o.optString("notes"),
                )
            }.getOrNull()
        }
        if (items.size < arr.length()) runCatching { keepCopy(dir.portfolioFile) }
        return items
    }

    fun save(dir: DataDir, items: List<PortfolioItem>) {
        val arr = JSONArray()
        items.forEach {
            arr.put(
                JSONObject().put("id", it.id).put("title", it.title).put("kind", it.kind.name)
                    .put("status", it.status.name).put("url", it.url).put("date", it.date).put("notes", it.notes)
            )
        }
        writeList(dir.portfolioFile, arr)
    }
}
