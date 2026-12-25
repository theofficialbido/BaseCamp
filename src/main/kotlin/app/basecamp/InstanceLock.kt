package app.basecamp

import java.io.File
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.channels.OverlappingFileLockException
import java.nio.file.StandardOpenOption

/**
 * Held while BaseCamp runs, so a second copy does not save its older data over the first one's. Windows frees it when
 * the process ends, however it ends, so an update's restart is never blocked for long.
 */
class InstanceLock private constructor(private val channel: FileChannel?) {
    fun release() { runCatching { channel?.close() } }

    companion object {
        /** Null when another copy still holds [file] after [waitMs]. If the file cannot be used at all, the app may start. */
        fun acquire(file: File, waitMs: Long = 3_000): InstanceLock? {
            val channel = try {
                FileChannel.open(file.toPath(), StandardOpenOption.CREATE, StandardOpenOption.WRITE)
            } catch (e: IOException) {
                return InstanceLock(null)
            }
            val until = System.nanoTime() + waitMs * 1_000_000
            while (true) {
                val lock = try {
                    channel.tryLock()
                } catch (e: OverlappingFileLockException) {
                    null
                } catch (e: IOException) {
                    return InstanceLock(channel)
                }
                if (lock != null) return InstanceLock(channel)
                if (System.nanoTime() >= until) {
                    channel.close()
                    return null
                }
                Thread.sleep(100)
            }
        }
    }
}
