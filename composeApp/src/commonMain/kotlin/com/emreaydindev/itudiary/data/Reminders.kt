package com.emreaydindev.itudiary.data

import com.emreaydindev.itudiary.data.model.AppState
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.plus
import kotlin.time.Duration.Companion.minutes

/** Notifications due after [now], soonest first: the morning attendance note on class days, and deadlines. */
fun planReminders(state: AppState, now: LocalDateTime, days: Int = 21): List<Reminder> {
    val mornings = if (!state.settings.morningReminder) emptyList() else (0..days).mapNotNull { ahead ->
        val date = now.date.plus(ahead, DateTimeUnit.DAY)
        val lectures = lecturesOn(date, state)
        if (lectures.isEmpty()) null
        else Reminder.Morning(date.atMinute(state.settings.morningTime), lectures.map { it.course.code }.distinct())
    }
    val deadlines = state.deadlines.filter { !it.done }.flatMap { deadline ->
        deadline.reminders.distinct().map { before ->
            val at = (deadline.due.istanbulInstant() - before.minutes).inIstanbul()
            Reminder.DeadlineSoon(at, deadline, state.course(deadline.courseId)?.code)
        }
    }
    return (mornings + deadlines).filter { it.at > now }.sortedBy { it.at }
}
