package app.gymcel.data

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.gymcel.domain.AppState
import app.gymcel.domain.HistoryData
import app.gymcel.domain.LibraryData
import app.gymcel.domain.Logic
import app.gymcel.domain.Registry
import app.gymcel.domain.SessionData
import app.gymcel.domain.seedLibrary
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import java.io.File

val StoreJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    explicitNulls = false
    encodeDefaults = true
    allowSpecialFloatingPointValues = true
}

/**
 * Persists one slice of [AppState] to its own [DurableFile]. Writes are conflated: a burst of edits
 * results in one write of the latest value, never a queue of stale ones.
 */
private class Slice<T : Any>(
    val file: DurableFile,
    private val serializer: KSerializer<T>,
    scope: CoroutineScope,
    io: CoroutineDispatcher,
    initial: T,
) {
    @Volatile private var latest: T = initial
    private var written: Any? = initial
    private val lock = Any()
    private val signal = Channel<Unit>(Channel.CONFLATED)

    init {
        scope.launch(io) { for (u in signal) flush() }
    }

    fun offer(v: T) {
        if (v === latest) return
        latest = v
        signal.trySend(Unit)
    }

    /** Writes the latest value if it hasn't been written yet. Safe to call from any thread. */
    fun flush() {
        synchronized(lock) { flushLocked() }
    }

    private fun flushLocked() {
        val v = latest
        if (v === written) return
        try {
            file.write(StoreJson.encodeToString(serializer, v))
            written = v
        } catch (e: Exception) {
            // Disk full or similar: keep the value pending, the next change or flush retries.
            Log.e("Gymcel", "Saving ${file.name} failed", e)
        }
    }

    fun markDirty() {
        synchronized(lock) { written = null }
    }
}

/**
 * Single source of truth. All mutations run on the main thread through [dispatch]; every change is
 * pushed to disk in the background right away and [flush] forces it synchronously (used when the app
 * goes to the background), so a killed process loses at most the last few milliseconds of input.
 */
class Store(dir: File, scope: CoroutineScope, io: CoroutineDispatcher = Dispatchers.IO) {
    private val libraryFile = DurableFile(dir, "library.json")
    private val historyFile = DurableFile(dir, "history.json")
    private val sessionFile = DurableFile(dir, "session.json")

    var state by mutableStateOf(AppState())
        private set

    private val library: Slice<LibraryData>
    private val history: Slice<HistoryData>
    private val session: Slice<SessionData>

    init {
        val firstRun = !libraryFile.exists() && !historyFile.exists()
        val lib = libraryFile.read { StoreJson.decodeFromString(LibraryData.serializer(), it) }
        val hist = historyFile.read { StoreJson.decodeFromString(HistoryData.serializer(), it) }
        val ses = sessionFile.read { StoreJson.decodeFromString(SessionData.serializer(), it) }
        val loaded = AppState(
            library = lib ?: if (firstRun) seedLibrary() else LibraryData(),
            history = hist ?: HistoryData(),
            session = ses ?: SessionData(),
        )
        state = Logic.sanitize(loaded)
        library = Slice(libraryFile, LibraryData.serializer(), scope, io, state.library)
        history = Slice(historyFile, HistoryData.serializer(), scope, io, state.history)
        session = Slice(sessionFile, SessionData.serializer(), scope, io, state.session)
        // Make sure seeds / repaired data are on disk too.
        if (lib == null || state.library !== loaded.library) library.markDirty()
        if (state.session !== loaded.session) session.markDirty()
        flush()
    }

    fun dispatch(f: (AppState) -> AppState) {
        val next = try {
            f(state)
        } catch (e: Exception) {
            // A bug in one action must not take the whole workout down with it.
            Log.e("Gymcel", "Action failed", e)
            return
        }
        if (next === state) return
        Registry.sync(next.library.custom) // before UI reads names of new exercises
        state = next
        library.offer(next.library)
        history.offer(next.history)
        session.offer(next.session)
    }

    fun flush() {
        library.flush()
        history.flush()
        session.flush()
    }
}
