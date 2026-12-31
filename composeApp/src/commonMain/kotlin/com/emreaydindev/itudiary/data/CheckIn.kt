package com.emreaydindev.itudiary.data

import com.emreaydindev.itudiary.data.model.AppState
import com.emreaydindev.itudiary.data.model.AttendanceStatus
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.plus

// Location check-in: around the middle of a class, ask "Are you in <course>?" if the phone is near
// that class's building. Nothing is recorded without the user's Yes.

/** Classes that can be checked: they have a known building and no attendance yet. */
private fun checkable(state: AppState, date: LocalDate): List<Pair<Lecture, BuildingPlace>> =
    lecturesOn(date, state)
        .filter { state.recordFor(it) == null }
        .mapNotNull { lecture -> Buildings.find(lecture.session.building, state)?.let { lecture to it } }

/** The moment to check a class: its middle. */
val Lecture.checkAt: LocalDateTime get() = date.atMinute(session.midpoint)

/** Upcoming checks for a scheduler that can run at a given time (Android). */
fun upcomingChecks(state: AppState, now: LocalDateTime, days: Int = 7): List<Lecture> {
    if (!state.settings.locationCheckIn) return emptyList()
    return (0..days).flatMap { checkable(state, now.date.plus(it, DateTimeUnit.DAY)) }
        .map { it.first }.filter { it.checkAt > now }
}

/** The class to ask about for a phone at [position], if one is running nearby. */
fun lectureToAsk(state: AppState, now: LocalDateTime, position: Position): Lecture? {
    if (!state.settings.locationCheckIn) return null
    return checkable(state, now.date).firstOrNull { (lecture, building) ->
        now >= lecture.startsAt && now <= lecture.endsAt &&
            building.contains(position.latitude, position.longitude, position.accuracyMeters)
    }?.first
}

/** Buildings to watch on a phone that reports arriving and leaving instead (iOS). */
fun buildingsToWatch(state: AppState): List<BuildingPlace> {
    if (!state.settings.locationCheckIn) return emptyList()
    return state.activeCourses.flatMap { it.sessions }.map { it.building }.distinct()
        .mapNotNull { Buildings.find(it, state) }.distinctBy { it.code }
}

/** Today's questions for a phone that is at [buildingCode] now, with the time to ask each. */
fun questionsAt(buildingCode: String, state: AppState, now: LocalDateTime): List<Pair<Lecture, LocalDateTime>> {
    if (!state.settings.locationCheckIn) return emptyList()
    return checkable(state, now.date)
        .filter { (lecture, building) -> building.code == buildingCode && lecture.endsAt > now }
        .map { (lecture, _) -> lecture to maxOf(lecture.checkAt, now) }
}

/** Identifies a lecture inside a notification. */
val Lecture.key: String get() = "$date|${session.id}|${course.id}"

fun findLecture(key: String, state: AppState): Lecture? {
    val (date, sessionId, courseId) = key.split('|', limit = 3).takeIf { it.size == 3 } ?: return null
    val course = state.course(courseId) ?: return null
    val session = course.sessions.firstOrNull { it.id == sessionId } ?: return null
    return Lecture(course, session, runCatching { LocalDate.parse(date) }.getOrNull() ?: return null)
}

/** The Yes button on the question. */
fun AppState.confirmLecture(key: String): AppState =
    findLecture(key, this)?.let { withAttendance(it, AttendanceStatus.ATTENDED, viaLocation = true) } ?: this
