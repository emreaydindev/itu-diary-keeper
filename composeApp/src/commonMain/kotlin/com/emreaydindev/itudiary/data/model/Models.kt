package com.emreaydindev.itudiary.data.model

import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.Serializable

/** Everything the app stores, written to one JSON file on the device. */
@Serializable
data class AppState(
    val courses: List<Course> = emptyList(),
    val attendance: List<AttendanceRecord> = emptyList(),
    val topics: List<Topic> = emptyList(),
    val deadlines: List<Deadline> = emptyList(),
    val folders: List<NoteFolder> = emptyList(),
    val notes: List<Note> = emptyList(),
    val ninovaFiles: List<NinovaFile> = emptyList(),
    val buildingFixes: List<BuildingFix> = emptyList(),
    val settings: Settings = Settings(),
) {
    val activeCourses: List<Course> get() = courses.filter { !it.archived }
    fun course(id: String?): Course? = courses.firstOrNull { it.id == id }
}

@Serializable
enum class CourseSource { KEPLER, CATALOG }

@Serializable
data class Course(
    val id: String,
    val code: String,
    val name: String,
    val crn: String? = null,
    val instructor: String = "",
    val sessions: List<ClassSession> = emptyList(),
    val source: CourseSource,
    /** Share of the term's hours that may be missed, e.g. 0.30. Null uses the default from Settings. */
    val absenceLimit: Double? = null,
    val ninovaPath: String? = null,
    /** Dropped from a later Kepler import: hidden from the program, history kept. */
    val archived: Boolean = false,
)

/** One weekly class slot. Times are minutes since midnight, Istanbul time. */
@Serializable
data class ClassSession(
    val day: Int,
    val start: Int,
    val end: Int,
    val building: String = "",
    val room: String = "",
) {
    /** Stable across re-imports, so attendance survives them. */
    val id: String get() = "$day-$start"

    /** ITU slots run 08:30-10:29, i.e. two lecture hours. */
    val hours: Int get() = ((end - start + 30) / 60).coerceAtLeast(1)
    val midpoint: Int get() = (start + end) / 2
}

@Serializable
enum class AttendanceStatus { ATTENDED, MISSED, CANCELLED }

@Serializable
data class AttendanceRecord(
    val courseId: String,
    val sessionId: String,
    val date: LocalDate,
    val status: AttendanceStatus,
    val hours: Int,
    val viaLocation: Boolean = false,
)

@Serializable
data class Topic(
    val id: String,
    val courseId: String,
    val title: String,
    val week: Int? = null,
    val done: Boolean = false,
    val fromNinova: Boolean = false,
)

@Serializable
enum class DeadlineType { FINAL, EXAM, QUIZ, HOMEWORK }

@Serializable
enum class DeadlineSource { KEPLER, NINOVA, USER }

@Serializable
data class Deadline(
    val id: String,
    val title: String,
    val type: DeadlineType,
    val due: LocalDateTime,
    val courseId: String? = null,
    val place: String = "",
    val source: DeadlineSource = DeadlineSource.USER,
    val done: Boolean = false,
    /** Minutes before [due] at which to notify. */
    val reminders: List<Int> = DEFAULT_REMINDERS,
)

val DEFAULT_REMINDERS = listOf(3 * 24 * 60, 24 * 60)

@Serializable
data class NoteFolder(
    val id: String,
    val name: String,
    val courseId: String? = null,
    val parentId: String? = null,
)

@Serializable
data class Note(
    val id: String,
    val title: String,
    val courseId: String? = null,
    val folderId: String? = null,
    val body: String = "",
    /** Set for imported files (PDF, image, ...): where the copy lives in the app's file store. */
    val filePath: String? = null,
    /** Searchable text pulled out of the imported file, stored next to it. */
    val textPath: String? = null,
    val updatedAt: Instant,
)

@Serializable
data class NinovaFile(
    /** The Ninova link, unique per file. */
    val url: String,
    val courseId: String,
    val name: String,
    val folder: String = "",
    val size: String = "",
    val date: String = "",
    val filePath: String? = null,
    val textPath: String? = null,
)

/** A building position the user corrected on site. */
@Serializable
data class BuildingFix(val code: String, val latitude: Double, val longitude: Double)

@Serializable
data class Settings(
    val username: String? = null,
    val studentNo: String? = null,
    /** ITU refused the saved password; background work stops until the user signs in again. */
    val signInNeeded: Boolean = false,
    val termStart: LocalDate? = null,
    val termEnd: LocalDate? = null,
    val absenceLimit: Double = 0.30,
    val morningReminder: Boolean = true,
    val morningTime: Int = 8 * 60,
    val locationCheckIn: Boolean = false,
    val lastSync: Instant? = null,
)
