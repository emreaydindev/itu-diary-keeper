package com.emreaydindev.itudiary.ui

import com.emreaydindev.itudiary.data.Lecture
import com.emreaydindev.itudiary.data.Reminder
import com.emreaydindev.itudiary.data.clockText
import com.emreaydindev.itudiary.data.minuteOfDay
import com.emreaydindev.itudiary.resources.Res
import com.emreaydindev.itudiary.resources.months
import com.emreaydindev.itudiary.resources.notify_check_in
import com.emreaydindev.itudiary.resources.notify_deadline_body
import com.emreaydindev.itudiary.resources.notify_morning_body
import com.emreaydindev.itudiary.resources.notify_morning_title
import kotlinx.datetime.number
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.getStringArray

data class NotificationText(val title: String, val body: String)

suspend fun Reminder.text(): NotificationText = when (this) {
    is Reminder.Morning -> NotificationText(
        getString(Res.string.notify_morning_title),
        getString(Res.string.notify_morning_body, courseCodes.joinToString(", ")),
    )
    is Reminder.DeadlineSoon -> {
        val due = deadline.due
        val date = "${due.day} ${getStringArray(Res.array.months).getOrElse(due.month.number - 1) { "" }}"
        NotificationText(
            listOfNotNull(courseCode, deadline.title).joinToString(": "),
            getString(Res.string.notify_deadline_body, date, clockText(due.time.minuteOfDay())),
        )
    }
}

suspend fun Lecture.question(): NotificationText =
    NotificationText(getString(Res.string.notify_check_in, course.name), "${course.code}, ${clockText(session.start)} - ${clockText(session.end)}")
