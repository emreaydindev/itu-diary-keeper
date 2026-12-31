package com.emreaydindev.itudiary

import com.emreaydindev.itudiary.data.*
import com.emreaydindev.itudiary.data.model.*
import kotlin.test.*
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime

class RemindersAndCheckInTest {
    private val monday = LocalDateTime(2026, 9, 21, 10, 0)
    private val state = AppState(
        courses = listOf(course("c1", TUESDAY)),
        settings = Settings(termStart = LocalDate(2026, 9, 21), termEnd = LocalDate(2026, 12, 27), locationCheckIn = true),
    )
    private val building = assertNotNull(Buildings.find("BBF", state))
    private val there = Position(building.latitude, building.longitude, 20.0)
    private val duringClass = LocalDateTime(2026, 9, 22, 9, 30)

    @Test fun morningNoteOnlyOnClassDays() {
        val planned = planReminders(state, monday, days = 7)
        assertEquals(listOf(LocalDateTime(2026, 9, 22, 8, 0)), planned.map { it.at })
        assertTrue(planReminders(state.copy(settings = state.settings.copy(morningReminder = false)), monday).isEmpty())
    }

    @Test fun deadlinesRemindAheadUntilDone() {
        val exam = Deadline("d", "Midterm", DeadlineType.EXAM, LocalDateTime(2026, 9, 25, 9, 0), reminders = listOf(1440, 10080))
        val quiet = state.copy(courses = emptyList(), deadlines = listOf(exam))
        // The one a week before is already past.
        assertEquals(listOf(LocalDateTime(2026, 9, 24, 9, 0)), planReminders(quiet, monday).map { it.at })
        assertTrue(planReminders(quiet.copy(deadlines = listOf(exam.copy(done = true))), monday).isEmpty())
    }

    @Test fun checksTheMiddleOfTheClass() =
        assertEquals(LocalDateTime(2026, 9, 22, 9, 29), upcomingChecks(state, monday, days = 3).single().checkAt)

    @Test fun asksOnlyInsideTheWindowNearTheBuilding() {
        assertEquals("BLG 223E", lectureToAsk(state, duringClass, there)?.course?.code)
        assertNull(lectureToAsk(state, LocalDateTime(2026, 9, 22, 11, 0), there))
        assertNull(lectureToAsk(state, duringClass, there.copy(latitude = there.latitude + 0.01)))
        assertNull(lectureToAsk(state, duringClass, there.copy(accuracyMeters = 2000.0)))
    }

    @Test fun offMeansOff() {
        val off = state.copy(settings = state.settings.copy(locationCheckIn = false))
        assertNull(lectureToAsk(off, duringClass, there))
        assertTrue(upcomingChecks(off, monday).isEmpty())
        assertTrue(buildingsToWatch(off).isEmpty())
        assertTrue(questionsAt("BBF", off, duringClass).isEmpty())
    }

    @Test fun yesRecordsAttendanceAndEndsTheQuestions() {
        val lecture = assertNotNull(lectureToAsk(state, duringClass, there))
        val after = state.confirmLecture(lecture.key)
        assertEquals(AttendanceStatus.ATTENDED, after.attendance.single().status)
        assertTrue(after.attendance.single().viaLocation)
        assertNull(lectureToAsk(after, duringClass, there))
        assertEquals(state, state.confirmLecture("nonsense"))
    }

    @Test fun arrivingEarlyAsksAtTheMiddleArrivingLateAsksNow() {
        assertEquals(LocalDateTime(2026, 9, 22, 9, 29), questionsAt("BBF", state, LocalDateTime(2026, 9, 22, 8, 0)).single().second)
        assertEquals(LocalDateTime(2026, 9, 22, 10, 0), questionsAt("BBF", state, LocalDateTime(2026, 9, 22, 10, 0)).single().second)
        assertTrue(questionsAt("EEB", state, duringClass).isEmpty())
    }

    @Test fun correctedBuildingsReplaceEstimates() {
        assertTrue(building.approximate)
        val fixed = Buildings.find("bbf", state.copy(buildingFixes = listOf(BuildingFix("BBF", 41.0, 29.0))))
        assertEquals(41.0, fixed?.latitude)
        assertEquals(false, fixed?.approximate)
    }

    @Test fun distanceIsInMeters() = assertEquals(111_195.0, distanceMeters(41.0, 29.0, 42.0, 29.0), 50.0)
}
