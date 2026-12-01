package com.bido.budgetsync.helper

import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Keeps dated copies of Budget.xlsx outside OneDrive, so a deleted or damaged workbook can always be restored.
 * A copy is made when the workbook has changed since the last one and the last one is at least [minAge] old.
 * The newest [keep] copies are kept.
 */
class BackupManager(
    private val workbook: Path,
    private val dir: Path,
    private val keep: Int = 30,
    private val minAge: Duration = Duration.ofHours(20),
) {
    private val prefix = "Budget-"
    private val stamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")

    /** Returns the new backup, or null if none was needed or the workbook could not be read right now. */
    @Synchronized
    fun runIfNeeded(now: LocalDateTime = LocalDateTime.now()): Path? {
        if (!Files.isRegularFile(workbook)) return null
        val latest = backups().lastOrNull()
        if (latest != null) {
            val age = Duration.between(Files.getLastModifiedTime(latest).toInstant(), now.atZone(java.time.ZoneId.systemDefault()).toInstant())
            val unchanged = Files.getLastModifiedTime(workbook) <= Files.getLastModifiedTime(latest) ||
                Files.size(workbook) == Files.size(latest) && Files.mismatch(workbook, latest) == -1L
            if (age < minAge || unchanged) return null
        }
        val target = dir.resolve(prefix + now.format(stamp) + ".xlsx")
        // Copied under a temp name and moved into place, so a copy cut short never counts as the latest backup.
        val tmp = dir.resolve(target.fileName.toString() + ".tmp")
        return try {
            Files.createDirectories(dir)
            Files.copy(workbook, tmp, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            // Windows keeps the original's modified time on a copy; stamp the real backup time so "how old is the last
            // backup" and "has the workbook changed since" are answered correctly.
            Files.setLastModifiedTime(tmp, java.nio.file.attribute.FileTime.from(java.time.Instant.now()))
            Files.move(tmp, target)
            prune()
            target
        } catch (_: java.io.IOException) {
            runCatching { Files.deleteIfExists(tmp) }
            null   // locked right now (Excel, OneDrive): the next check tries again
        }
    }

    /** Oldest first. */
    fun backups(): List<Path> =
        if (!Files.isDirectory(dir)) emptyList()
        else Files.list(dir).use { s -> s.filter { it.fileName.toString().startsWith(prefix) && it.toString().endsWith(".xlsx") }.sorted().toList() }

    private fun prune() {
        val all = backups()
        all.take((all.size - keep).coerceAtLeast(0)).forEach { runCatching { Files.deleteIfExists(it) } }
    }

    @Volatile private var thread: Thread? = null

    /** Checks now and then in the background until [stop] is called or the helper exits. */
    fun startSchedule() {
        thread = Thread({
            try {
                Thread.sleep(15_000)   // let the helper finish starting first
                while (!Thread.currentThread().isInterrupted) {
                    runCatching { runIfNeeded()?.let { println("Backup saved: $it") } }
                    Thread.sleep(Duration.ofHours(3).toMillis())
                }
            } catch (_: InterruptedException) {
            }
        }, "backup").apply { isDaemon = true; start() }
    }

    fun stop() {
        thread?.interrupt()
        thread = null
    }
}
