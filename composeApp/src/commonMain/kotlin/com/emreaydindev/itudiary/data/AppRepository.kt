package com.emreaydindev.itudiary.data

import com.emreaydindev.itudiary.data.model.AppState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** The one copy of the app's data: in memory as a flow, on disk as JSON. */
class AppRepository(private val files: FileStore) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val lock = Mutex()
    private val current = MutableStateFlow(AppState())
    private var loaded = false

    val state: StateFlow<AppState> = current.asStateFlow()

    /** The stored data, read from disk the first time. */
    suspend fun load(): AppState = lock.withLock { loadLocked() }

    suspend fun update(change: (AppState) -> AppState): AppState = withContext(Dispatchers.Default) {
        lock.withLock {
            val before = loadLocked()
            val after = change(before)
            if (after != before) {
                files.write(FILE, json.encodeToString(AppState.serializer(), after).encodeToByteArray())
                current.value = after
            }
            after
        }
    }

    private suspend fun loadLocked(): AppState {
        if (loaded) return current.value
        val bytes = files.read(FILE)
        if (bytes != null) {
            try {
                current.value = json.decodeFromString(AppState.serializer(), bytes.decodeToString())
            } catch (_: SerializationException) {
                // Start fresh, but keep the unreadable file: it may hold a term of attendance.
                files.write("state.unreadable.json", bytes)
            }
        }
        loaded = true
        return current.value
    }

    private companion object {
        const val FILE = "state.json"
    }
}
