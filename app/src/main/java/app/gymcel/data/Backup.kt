package app.gymcel.data

import app.gymcel.domain.AppState
import app.gymcel.domain.BackupFile

/** The backup file: routines, own exercises, settings and history as one JSON document. */
object Backup {
    private const val APP = "gymcel"

    /** Biggest file worth reading; a real backup is far below this. */
    const val MAX_BYTES = 64 * 1024 * 1024

    fun encode(s: AppState, now: Long): String =
        StoreJson.encodeToString(BackupFile.serializer(), BackupFile(APP, 1, now, s.library, s.history))

    /** Null when [text] isn't a backup this app wrote. */
    fun decode(text: String): BackupFile? =
        runCatching { StoreJson.decodeFromString(BackupFile.serializer(), text) }.getOrNull()?.takeIf { it.app == APP }
}
