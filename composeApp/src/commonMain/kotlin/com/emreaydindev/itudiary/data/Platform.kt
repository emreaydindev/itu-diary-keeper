package com.emreaydindev.itudiary.data

import com.emreaydindev.itudiary.data.model.AppState
import com.emreaydindev.itudiary.data.model.Deadline
import io.ktor.client.engine.HttpClientEngine
import kotlinx.datetime.LocalDateTime

/** What the shared code needs from the phone. Implemented in androidMain and iosMain. */
interface Platform {
    val files: FileStore
    val secrets: SecretStore
    val reminders: ReminderScheduler
    val location: LocationAccess
    val documents: DocumentAccess
    val httpEngine: HttpClientEngine
}

/** The app's private folder. Paths are relative, with '/' separators. */
interface FileStore {
    suspend fun read(path: String): ByteArray?

    /** Replaces the file in one step, so a crash never leaves half a file. */
    suspend fun write(path: String, bytes: ByteArray)
    suspend fun delete(path: String)
}

/** Android Keystore-backed preferences or the iOS Keychain. The only place a password is stored. */
interface SecretStore {
    fun get(key: String): String?
    fun set(key: String, value: String?)
}

interface ReminderScheduler {
    /** Asks for the notification permission if it hasn't been decided. Returns whether it's granted. */
    suspend fun requestPermission(): Boolean

    /** Replaces everything scheduled before. */
    suspend fun schedule(reminders: List<Reminder>)
}

data class Position(val latitude: Double, val longitude: Double, val accuracyMeters: Double)

interface LocationAccess {
    /** Asks for location "always", which class-time checks need. Returns whether it was granted. */
    suspend fun requestBackgroundPermission(): Boolean
    fun hasBackgroundPermission(): Boolean

    /** Where the phone is now, or null if it can't tell. */
    suspend fun current(): Position?

    /** Starts, updates or stops the class-time checks to match the program and settings. */
    suspend fun updateCheckIns(state: AppState)
    fun openAppSettings()
}

data class PickedDocument(val name: String, val bytes: ByteArray)

interface DocumentAccess {
    /** Lets the user choose a file from the phone. Null if cancelled. */
    suspend fun pick(): PickedDocument?

    /** Opens a stored file in another app. Returns false if nothing on the phone can open it. */
    fun open(path: String): Boolean

    /** Text of a stored PDF, for search. Null if it has none. */
    suspend fun pdfText(path: String): String?
}

/** A notification to show later. */
sealed interface Reminder {
    val id: String
    val at: LocalDateTime

    data class Morning(override val at: LocalDateTime, val courseCodes: List<String>) : Reminder {
        override val id get() = "morning-${at.date}"
    }

    data class DeadlineSoon(override val at: LocalDateTime, val deadline: Deadline, val courseCode: String?) : Reminder {
        override val id get() = "deadline-${deadline.id}-$at"
    }
}
