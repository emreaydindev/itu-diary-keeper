package com.emreaydindev.itudiary.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import kotlinx.datetime.LocalDateTime
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.emreaydindev.itudiary.data.*
import com.emreaydindev.itudiary.data.model.*
import com.emreaydindev.itudiary.resources.*
import com.emreaydindev.itudiary.ui.components.*
import com.emreaydindev.itudiary.ui.navigation.*
import com.emreaydindev.itudiary.ui.theme.Icons
import com.emreaydindev.itudiary.ui.theme.Ink
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource

/** Room left under a tab's content for the floating bar. */
internal val TabPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp)

@Composable
fun TodayTab(app: AppController, state: AppState) {
    val now = currentTime()
    val lectures = lecturesOn(now.date, state)
    val unlogged = unloggedLectures(state, now)
    val soon = state.deadlines.filter { !it.done && it.due >= now }.sortedBy { it.due }.take(3)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = TabPadding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            TabBar(weekday(now.date), dayMonth(now.date)) {
                if (state.settings.username != null) {
                    if (app.syncing) CircularProgressIndicator(Modifier.padding(14.dp).size(20.dp), color = Ink.Yellow, strokeWidth = 2.dp)
                    else IconAction(Icons.Sync, stringResource(Res.string.sync_now), app::sync)
                }
                IconAction(Icons.Settings, stringResource(Res.string.settings), { app.open(Screen.Settings) })
            }
        }
        if (state.settings.signInNeeded) item {
            Glass(onClick = { app.open(Screen.SignIn) }) {
                Text(stringResource(Res.string.sign_in_again), style = MaterialTheme.typography.bodyMedium, color = Ink.Yellow)
            }
        }
        if (state.activeCourses.isEmpty()) {
            item { StartCard(app) }
        } else if (lectures.isEmpty()) {
            item { EmptyState(stringResource(Res.string.no_class_today), stringResource(Res.string.no_class_body)) }
        } else {
            items(lectures, key = { it.key }) { LectureCard(app, state, it, now) }
        }
        if (unlogged.isNotEmpty()) {
            item { SectionTitle(stringResource(Res.string.not_logged_title)) }
            items(unlogged.take(8), key = { it.key }) { LectureCard(app, state, it, now, showDate = true) }
        }
        if (soon.isNotEmpty()) {
            item { SectionTitle(stringResource(Res.string.coming_up)) }
            items(soon, key = { it.id }) { DeadlineRow(app, state, it, now) }
        }
    }
}

@Composable
internal fun StartCard(app: AppController) {
    EmptyState(stringResource(Res.string.start_title), stringResource(Res.string.start_body)) {
        Spacer(Modifier.height(20.dp))
        MainButton(stringResource(Res.string.import_kepler), { app.open(Screen.SignIn) }, Modifier.fillMaxWidth())
        Spacer(Modifier.height(10.dp))
        QuietButton(stringResource(Res.string.pick_crn), { app.open(Screen.CrnPicker) }, Modifier.fillMaxWidth())
    }
}

@Composable
private fun LectureCard(app: AppController, state: AppState, lecture: Lecture, now: LocalDateTime, showDate: Boolean = false) {
    val record = state.recordFor(lecture)
    val summary = absenceSummary(lecture.course, state.attendance, state.settings)
    val running = now >= lecture.startsAt && now <= lecture.endsAt
    Glass(onClick = { app.open(Screen.CourseDetail(lecture.course.id)) }) {
        Row {
            Column(Modifier.width(62.dp)) {
                Text(clockText(lecture.session.start), style = MaterialTheme.typography.titleMedium, color = if (running) Ink.Yellow else Ink.Text)
                Text(clockText(lecture.session.end), style = MaterialTheme.typography.bodyMedium, color = Ink.Faint)
            }
            Column(Modifier.weight(1f)) {
                Text(lecture.course.name, style = MaterialTheme.typography.titleMedium, color = Ink.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val where = placeText(lecture.session)
                Text(
                    if (showDate) "${weekday(lecture.date)}, ${dayMonth(lecture.date)}" else "${lecture.course.code}, $where",
                    style = MaterialTheme.typography.bodyMedium, color = Ink.Soft,
                )
                if (!showDate && summary.level != AbsenceLevel.OK) {
                    Text(
                        if (summary.level == AbsenceLevel.NEAR) stringResource(Res.string.limit_near, summary.hoursLeft.toString())
                        else stringResource(Res.string.limit_over, (summary.missedHours - summary.allowedHours).toString()),
                        Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = Ink.Yellow,
                    )
                }
            }
            if (running) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(Ink.Yellow))
                    Text(stringResource(Res.string.now_label), Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelMedium, color = Ink.Yellow)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        StatusRow(record?.status) { app.mark(lecture, it) }
    }
}

/** The three marks. Tapping the chosen one clears it. */
@Composable
internal fun StatusRow(status: AttendanceStatus?, onMark: (AttendanceStatus?) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AttendanceStatus.entries.forEach { option ->
            val icon = when (option) {
                AttendanceStatus.ATTENDED -> Icons.Check
                AttendanceStatus.MISSED -> Icons.Cross
                AttendanceStatus.CANCELLED -> Icons.Slash
            }
            Choice(statusText(option), status == option, { onMark(if (status == option) null else option) }, Modifier.weight(1f), icon)
        }
    }
}

@Composable
internal fun statusText(status: AttendanceStatus): String = stringResource(
    when (status) {
        AttendanceStatus.ATTENDED -> Res.string.status_attended
        AttendanceStatus.MISSED -> Res.string.status_missed
        AttendanceStatus.CANCELLED -> Res.string.status_cancelled
    },
)

@Composable
internal fun placeText(session: ClassSession): String =
    listOf(session.building, session.room).filter { it.isNotEmpty() }.joinToString(" ")
        .ifEmpty { stringResource(Res.string.online_or_no_room) }
