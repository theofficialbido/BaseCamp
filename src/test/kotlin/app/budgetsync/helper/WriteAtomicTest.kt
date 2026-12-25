package app.budgetsync.helper

import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WriteAtomicTest {
    @Test
    fun aReaderNeverFindsTheFileMissingWhileItIsReplaced() {
        val file = Files.createTempDirectory("write-atomic").resolve("synced-ids.json")
        writeAtomic(file, "0")
        val done = java.util.concurrent.atomic.AtomicBoolean()
        val missing = java.util.concurrent.atomic.AtomicInteger()
        val watcher = Thread { while (!done.get()) { if (Files.notExists(file)) missing.incrementAndGet() } }
        watcher.start()
        try {
            repeat(500) { writeAtomic(file, it.toString()) }
        } finally {
            done.set(true)
            watcher.join()
        }
        assertEquals(0, missing.get())
        assertEquals("499", Files.readString(file))
    }

    @Test
    fun overlappingWritersOfTheSameFileNeverFailOrMix() {
        val dir = Files.createTempDirectory("write-atomic")
        val file = dir.resolve("snapshot.json")
        val texts = (0 until 8).map { i -> "{\"writer\":$i,\"pad\":\"" + "x".repeat(200_000) + "\"}" }
        val pool = Executors.newFixedThreadPool(8)
        val start = CountDownLatch(1)
        val futures = texts.map { t -> pool.submit<Unit> { start.await(); repeat(10) { writeAtomic(file, t) } } }
        start.countDown()
        futures.forEach { it.get(60, TimeUnit.SECONDS) }   // rethrows a writer's NoSuchFileException
        pool.shutdown()
        assertTrue(Files.readString(file) in texts, "the file holds one writer's whole text")
        assertEquals(listOf("snapshot.json"), Files.list(dir).use { s -> s.map { it.fileName.toString() }.toList() })
    }
}
