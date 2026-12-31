package com.emreaydindev.itudiary.data

import com.emreaydindev.itudiary.data.model.AppState
import com.emreaydindev.itudiary.data.model.AttendanceRecord
import com.emreaydindev.itudiary.data.model.AttendanceStatus
import com.emreaydindev.itudiary.data.model.ClassSession
import com.emreaydindev.itudiary.data.model.Course
import com.emreaydindev.itudiary.data.model.Settings
import kotlin.math.floor
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.plus

/**
 * An ITU term's teaching weeks. Used when no term dates are known, and as an upper bound when they are:
 * Kepler's end date may include the exam weeks, and counting those would overstate the allowance.
 */
const val TERM_WEEKS = 14

/** One class on one date. */
data class Lecture(val course: Course, val session: ClassSession, val date: LocalDate) {
    val startsAt: LocalDateTime get() = date.atMinute(session.start)
    val endsAt: LocalDateTime get() = date.atMinute(session.end)
}

enum class AbsenceLevel { OK, NEAR, OVER }

/** Attendance of one course, counted in lecture hours. */
data class AbsenceSummary(
    val attendedHours: Int,
    val missedHours: Int,
    val cancelledHours: Int,
    val plannedHours: Int,
    val allowedHours: Int,
    val level: AbsenceLevel,
) {
    /** Missed share of the whole term, the number the limit applies to. */
    val rate: Double get() = if (plannedHours == 0) 0.0 else missedHours.toDouble() / plannedHours
    val hoursLeft: Int get() = (allowedHours - missedHours).coerceAtLeast(0)
}

fun inTerm(date: LocalDate, settings: Settings): Boolean =
    (settings.termStart?.let { date >= it } ?: true) && (settings.termEnd?.let { date <= it } ?: true)

fun lecturesOn(date: LocalDate, state: AppState): List<Lecture> {
    if (!inTerm(date, state.settings)) return emptyList()
    return state.activeCourses
        .flatMap { course -> course.sessions.filter { it.day == date.dayOfWeek.isoDayNumber }.map { Lecture(course, it, date) } }
        .sortedWith(compareBy({ it.session.start }, { it.course.code }))
}

fun AppState.recordFor(lecture: Lecture): AttendanceRecord? = attendance.firstOrNull {
    it.date == lecture.date && it.courseId == lecture.course.id && it.sessionId == lecture.session.id
}

/** Hours the timetable plans for the term, before cancellations. */
fun scheduledHours(course: Course, settings: Settings): Int {
    val start = settings.termStart
    val end = settings.termEnd
    if (start == null || end == null || end < start) return course.sessions.sumOf { it.hours } * TERM_WEEKS
    return course.sessions.sumOf { session ->
        val offset = (session.day - start.dayOfWeek.isoDayNumber + 7) % 7
        val first = start.plus(offset, DateTimeUnit.DAY)
        val weeks = if (first > end) 0 else ((end.toEpochDays() - first.toEpochDays()) / 7).toInt() + 1
        minOf(weeks, TERM_WEEKS) * session.hours
    }
}

fun absenceSummary(course: Course, records: List<AttendanceRecord>, settings: Settings): AbsenceSummary {
    val own = records.filter { it.courseId == course.id }
    fun hours(status: AttendanceStatus) = own.filter { it.status == status }.sumOf { it.hours }
    val missed = hours(AttendanceStatus.MISSED)
    val cancelled = hours(AttendanceStatus.CANCELLED)
    val planned = (scheduledHours(course, settings) - cancelled).coerceAtLeast(0)
    val limit = course.absenceLimit ?: settings.absenceLimit
    // The epsilon keeps 0.30 * 50 at 15 rather than 14.999...
    val allowed = floor(planned * limit + 1e-9).toInt()
    val longestClass = course.sessions.maxOfOrNull { it.hours } ?: 1
    val level = when {
        missed > allowed -> AbsenceLevel.OVER
        // Near: missing one more class would break the limit, or 70% of the allowance is used.
        missed > 0 && (allowed - missed < longestClass || missed >= allowed * 0.7) -> AbsenceLevel.NEAR
        else -> AbsenceLevel.OK
    }
    return AbsenceSummary(hours(AttendanceStatus.ATTENDED), missed, cancelled, planned, allowed, level)
}

/** Past lectures without a record, newest first, going back [days] days. */
fun unloggedLectures(state: AppState, now: LocalDateTime, days: Int = 14): List<Lecture> =
    (1..days).flatMap { back -> lecturesOn(now.date.plus(-back, DateTimeUnit.DAY), state) }
        .filter { state.recordFor(it) == null }

fun AppState.withAttendance(lecture: Lecture, status: AttendanceStatus?, viaLocation: Boolean = false): AppState {
    val others = attendance.filterNot {
        it.date == lecture.date && it.courseId == lecture.course.id && it.sessionId == lecture.session.id
    }
    val record = status?.let {
        AttendanceRecord(lecture.course.id, lecture.session.id, lecture.date, it, lecture.session.hours, viaLocation)
    }
    return copy(attendance = others + listOfNotNull(record))
}
