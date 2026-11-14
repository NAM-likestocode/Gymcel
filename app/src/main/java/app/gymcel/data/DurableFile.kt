package app.gymcel.data

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * A file that is never observed half-written.
 *
 * write(): data goes to `name.tmp` and is fsync'd, the current file is renamed to `name.prev`,
 * then `name.tmp` is renamed into place. Renames are atomic on the same filesystem, so after a crash
 * or power loss at any point at least one of `name`, `name.tmp` (complete, synced) or `name.prev`
 * holds a full copy.
 *
 * read(): tries `name`, then `name.tmp`, then `name.prev`, returning the first one [decode] accepts.
 * A main file that exists but can't be decoded is kept aside as `name.corrupt-<time>` for inspection.
 */
class DurableFile(dir: File, val name: String) {
    private val main = File(dir, name)
    private val tmp = File(dir, "$name.tmp")
    private val prev = File(dir, "$name.prev")
    private val lock = Any()

    init {
        dir.mkdirs()
    }

    fun write(text: String) = synchronized(lock) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        FileOutputStream(tmp).use { out ->
            out.write(bytes)
            out.flush()
            out.fd.sync()
        }
        if (main.exists()) move(main, prev)
        move(tmp, main)
    }

    fun <T> read(decode: (String) -> T): T? = synchronized(lock) {
        for (f in listOf(main, tmp, prev)) {
            if (!f.exists()) continue
            val result = runCatching { decode(f.readText(Charsets.UTF_8)) }
            if (result.isSuccess) {
                if (f !== main) runCatching { Files.copy(f.toPath(), main.toPath(), StandardCopyOption.REPLACE_EXISTING) }
                return result.getOrNull()
            }
            if (f === main) runCatching { Files.copy(main.toPath(), File(main.parentFile, "$name.corrupt-${System.currentTimeMillis()}").toPath()) }
        }
        null
    }

    fun exists() = synchronized(lock) { main.exists() || tmp.exists() || prev.exists() }

    private fun move(from: File, to: File) {
        try {
            Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (e: Exception) {
            if (!from.renameTo(to)) throw IOException("rename $from -> $to failed", e)
        }
    }
}
