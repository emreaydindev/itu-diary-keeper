package com.emreaydindev.itudiary.data

import com.emreaydindev.itudiary.itu.catalog.CatalogClient
import io.ktor.client.HttpClient
import kotlin.time.Clock

/** Wires the app together. One per process, shared by the UI and background work. */
class AppGraph(val platform: Platform) {
    val repository = AppRepository(platform.files)
    val library = Library(repository, platform.files, platform.documents)
    val sync = SyncService(repository, platform.secrets, library, platform.httpEngine)
    val catalog = CatalogClient(HttpClient(platform.httpEngine), platform.files)

    /** Add further [NoteSource]s here. */
    val search = NoteSearch(
        listOf(
            OwnNoteSource({ repository.state.value }, platform.files),
            NinovaFileSource({ repository.state.value }, platform.files),
        ),
    )

    /** Brings scheduled notifications and location checks in line with the current data. */
    suspend fun refreshSchedules() {
        val state = repository.load()
        platform.reminders.schedule(planReminders(state, Clock.System.now().inIstanbul()))
        platform.location.updateCheckIns(state)
    }
}
