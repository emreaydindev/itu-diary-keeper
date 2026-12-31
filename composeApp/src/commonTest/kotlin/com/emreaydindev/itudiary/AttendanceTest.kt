package com.emreaydindev.itudiary

import com.emreaydindev.itudiary.data.*
import com.emreaydindev.itudiary.data.model.*
import kotlin.test.*
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime

class AttendanceTest {
    private val term = Settings(termStart = LocalDate(2026, 9, 21), termEnd = LocalDate(2026, 12, 27))
    private val course = course("c1", TUESDAY)
    private val firstTuesday = LocalDate(2026, 9, 22)

    private fun state(vararg statuses: AttendanceStatus): AppState =
        statuses.foldIndexed(AppState(courses = listOf(course), settings = term)) { i, state, status ->
            val date = LocalDate.fromEpochDays(firstTuesday.toEpochDays() + 7 * i)
            state.withAttendance(lecturesOn(date, state).single(), status)
        }

    private fun summary(state: AppState) = absenceSummary(state.courses.single(), state.attendance, state.settings)

    @Test fun ituSlotsCountAsWholeHours() {
        assertEquals(2, ClassSession(1, 510, 629).hours)
        assertEquals(3, ClassSession(1, 510, 689).hours)
        assertEquals(1, ClassSession(1, 510, 560).hours)
    }

    @Test fun termOfFourteenWeeks() = assertEquals(28, scheduledHours(course, term))

    @Test fun withoutTermDatesFourteenWeeksAreAssumed() = assertEquals(28, scheduledHours(course, Settings()))

    @Test fun examWeeksDoNotRaiseTheAllowance() =
        assertEquals(28, scheduledHours(course, term.copy(termEnd = LocalDate(2027, 1, 24))))

    @Test fun shortTermCountsItsOwnWeeks() =
        assertEquals(6, scheduledHours(course, term.copy(termEnd = LocalDate(2026, 10, 6))))

    @Test fun nothingMissedIsFine() = summary(state(AttendanceStatus.ATTENDED)).let {
        assertEquals(0.0, it.rate)
        assertEquals(8, it.allowedHours) // 30% of 28 is 8.4
        assertEquals(AbsenceLevel.OK, it.level)
    }

    @Test fun warnsNearTheLimitAndThenOverIt() {
        val missed = AttendanceStatus.MISSED
        assertEquals(AbsenceLevel.OK, summary(state(missed, missed)).level)
        val near = summary(state(missed, missed, missed))
        assertEquals(AbsenceLevel.NEAR, near.level)
        assertEquals(2, near.hoursLeft)
        assertEquals(AbsenceLevel.NEAR, summary(state(missed, missed, missed, missed)).level)
        assertEquals(AbsenceLevel.OVER, summary(state(missed, missed, missed, missed, missed)).level)
    }

    @Test fun cancelledClassesShrinkTheTerm() {
        val result = summary(state(AttendanceStatus.CANCELLED, AttendanceStatus.CANCELLED, AttendanceStatus.MISSED))
        assertEquals(24, result.plannedHours)
        assertEquals(7, result.allowedHours)
        assertEquals(2.0 / 24, result.rate)
    }

    @Test fun wholeNumberLimitsAreNotRoundedDown() {
        val tenWeeks = Settings(termStart = LocalDate(2026, 9, 21), termEnd = LocalDate(2026, 11, 29))
        // 20 hours at 30% is exactly 6, which floating point would make 5.999...
        assertEquals(6, absenceSummary(course, emptyList(), tenWeeks).allowedHours)
    }

    @Test fun courseLimitOverridesTheDefault() =
        assertEquals(5, absenceSummary(course("c1", TUESDAY, limit = 0.2), emptyList(), term).allowedHours)

    @Test fun markingAgainReplacesAndClearingRemoves() {
        val once = state(AttendanceStatus.MISSED)
        val lecture = lecturesOn(firstTuesday, once).single()
        val changed = once.withAttendance(lecture, AttendanceStatus.ATTENDED)
        assertEquals(AttendanceStatus.ATTENDED, changed.attendance.single().status)
        assertTrue(changed.withAttendance(lecture, null).attendance.isEmpty())
    }

    @Test fun noLecturesOutsideTheTermOrOnOtherDays() {
        assertTrue(lecturesOn(LocalDate(2026, 9, 15), state()).isEmpty())
        assertTrue(lecturesOn(LocalDate(2026, 9, 23), state()).isEmpty())
    }

    @Test fun unloggedLooksBackButNotAtToday() {
        val now = LocalDateTime(2026, 10, 6, 12, 0)
        assertEquals(listOf(LocalDate(2026, 9, 29), firstTuesday), unloggedLectures(state(), now).map { it.date })
        assertEquals(listOf(LocalDate(2026, 9, 29)), unloggedLectures(state(AttendanceStatus.ATTENDED), now).map { it.date })
    }
}
