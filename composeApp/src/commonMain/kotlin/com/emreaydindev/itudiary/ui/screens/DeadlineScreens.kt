package com.emreaydindev.itudiary.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.plus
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

@Composable
fun DeadlinesTab(app: AppController, state: AppState) {
    val now = currentTime()
    val (open, closed) = state.deadlines.partition { !it.done && (it.due >= now || it.due.date >= now.date.plus(-7, DateTimeUnit.DAY)) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = TabPadding, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            TabBar(stringResource(Res.string.tab_deadlines)) {
                IconAction(Icons.Plus, stringResource(Res.string.new_deadline), { app.open(Screen.DeadlineEditor(null)) }, Ink.Yellow)
            }
        }
        if (open.isEmpty()) item {
            EmptyState(stringResource(Res.string.deadlines_empty), stringResource(Res.string.deadlines_empty_body)) {
                Spacer(Modifier.height(18.dp))
                QuietButton(stringResource(Res.string.new_deadline), { app.open(Screen.DeadlineEditor(null)) }, icon = Icons.Plus)
            }
        }
        items(open.sortedBy { it.due }, key = { it.id }) { DeadlineRow(app, state, it, now) }
        if (closed.isNotEmpty()) {
            item { SectionTitle(stringResource(Res.string.past_deadlines)) }
            items(closed.sortedByDescending { it.due }, key = { it.id }) { DeadlineRow(app, state, it, now) }
        }
    }
}

@Composable
internal fun DeadlineRow(app: AppController, state: AppState, deadline: Deadline, now: LocalDateTime) {
    val course = state.course(deadline.courseId)
    val near = !deadline.done && deadline.due.date <= now.date.plus(3, DateTimeUnit.DAY)
    Glass(onClick = { app.open(Screen.DeadlineEditor(deadline.id)) }, padding = PaddingValues(start = 6.dp, top = 10.dp, bottom = 10.dp, end = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val label = stringResource(if (deadline.done) Res.string.mark_not_done else Res.string.mark_done)
            Box(
                Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Checkbox) {
                    app.update { s -> s.copy(deadlines = s.deadlines.map { if (it.id == deadline.id) it.copy(done = !it.done) else it }) }
                }.semantics { contentDescription = label },
                contentAlignment = Alignment.Center,
            ) { Tick(deadline.done) }
            Column(Modifier.weight(1f)) {
                Text(
                    deadline.title, style = MaterialTheme.typography.titleMedium, color = if (deadline.done) Ink.Faint else Ink.Text,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, textDecoration = if (deadline.done) TextDecoration.LineThrough else null,
                )
                Text(
                    listOfNotNull(typeText(deadline.type), course?.code, deadline.place.ifEmpty { null }).joinToString(", "),
                    style = MaterialTheme.typography.bodySmall, color = Ink.Soft,
                )
            }
            Column(Modifier.padding(start = 10.dp), horizontalAlignment = Alignment.End) {
                Text(
                    if (!deadline.done && deadline.due < now) stringResource(Res.string.overdue) else distance(deadline.due.date, now.date),
                    style = MaterialTheme.typography.labelLarge, color = if (near) Ink.Yellow else Ink.Text,
                )
                Text(clockText(deadline.due.time.minuteOfDay()), style = MaterialTheme.typography.bodySmall, color = Ink.Soft)
            }
        }
    }
}

@Composable
internal fun typeText(type: DeadlineType): String = stringResource(
    when (type) {
        DeadlineType.FINAL -> Res.string.type_final
        DeadlineType.EXAM -> Res.string.type_exam
        DeadlineType.QUIZ -> Res.string.type_quiz
        DeadlineType.HOMEWORK -> Res.string.type_homework
    },
)

private val REMINDERS = listOf(
    60 to Res.string.remind_1h,
    180 to Res.string.remind_3h,
    1440 to Res.string.remind_1d,
    3 * 1440 to Res.string.remind_3d,
    7 * 1440 to Res.string.remind_7d,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeadlineScreen(app: AppController, state: AppState, target: Screen.DeadlineEditor) {
    val stored = state.deadlines.firstOrNull { it.id == target.id }
    val now = currentTime()
    var draft by remember {
        mutableStateOf(
            stored ?: Deadline(newId(), "", DeadlineType.EXAM, now.date.plus(7, DateTimeUnit.DAY).atMinute(9 * 60), target.courseId),
        )
    }
    var pickingDate by remember { mutableStateOf(false) }
    var pickingTime by remember { mutableStateOf(false) }
    // ITU owns the title, date and course of what it sent; a sync would undo edits to them.
    val own = draft.source == DeadlineSource.USER
    Column(Modifier.fillMaxSize().imePadding()) {
        ScreenBar(stringResource(if (stored == null) Res.string.new_deadline else Res.string.edit_deadline), app::back) {
            if (stored != null && own) IconAction(Icons.Trash, stringResource(Res.string.delete), {
                app.update { s -> s.copy(deadlines = s.deadlines.filter { it.id != stored.id }) }
                app.back()
            }, Ink.Soft)
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (own) {
                Field(draft.title, { draft = draft.copy(title = it) }, stringResource(Res.string.deadline_title))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(DeadlineType.EXAM, DeadlineType.QUIZ, DeadlineType.HOMEWORK).forEach { type ->
                        Choice(typeText(type), draft.type == type, { draft = draft.copy(type = type) })
                    }
                }
                SectionTitle(stringResource(Res.string.course))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Choice(stringResource(Res.string.no_course), draft.courseId == null, { draft = draft.copy(courseId = null) })
                    state.activeCourses.forEach { course ->
                        Choice(course.code, draft.courseId == course.id, { draft = draft.copy(courseId = course.id) })
                    }
                }
                Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ValueCard(stringResource(Res.string.date), dayMonth(draft.due.date), { pickingDate = true }, Modifier.weight(1f))
                    ValueCard(stringResource(Res.string.time), clockText(draft.due.time.minuteOfDay()), { pickingTime = true }, Modifier.weight(1f))
                }
            } else {
                Glass {
                    Text(draft.title, style = MaterialTheme.typography.titleLarge, color = Ink.Text)
                    Text(
                        "${dayMonth(draft.due.date)}, ${clockText(draft.due.time.minuteOfDay())}",
                        Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyLarge, color = Ink.Yellow,
                    )
                    val source = stringResource(if (draft.source == DeadlineSource.KEPLER) Res.string.from_kepler else Res.string.from_ninova)
                    Text(
                        listOfNotNull(state.course(draft.courseId)?.code, draft.place.ifEmpty { null }, source).joinToString(", "),
                        style = MaterialTheme.typography.bodyMedium, color = Ink.Soft,
                    )
                }
            }
            SectionTitle(stringResource(Res.string.remind_me))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                REMINDERS.forEach { (minutes, label) ->
                    val on = minutes in draft.reminders
                    Choice(stringResource(label), on, {
                        draft = draft.copy(reminders = if (on) draft.reminders - minutes else draft.reminders + minutes)
                    })
                }
            }
        }
        MainButton(
            stringResource(Res.string.save), {
                val saved = draft.copy(title = draft.title.trim())
                app.update { s -> s.copy(deadlines = s.deadlines.filter { it.id != saved.id } + saved) }
                app.back()
            },
            Modifier.fillMaxWidth().padding(16.dp), enabled = draft.title.isNotBlank(),
        )
    }
    if (pickingDate) PickDate(draft.due.date, { draft = draft.copy(due = LocalDateTime(it, draft.due.time)) }, { pickingDate = false })
    if (pickingTime) PickTime(draft.due.time.minuteOfDay(), { draft = draft.copy(due = draft.due.date.atMinute(it)) }, { pickingTime = false })
}

@Composable
internal fun ValueCard(label: String, value: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Glass(modifier, onClick, PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = Ink.Soft)
        Text(value, style = MaterialTheme.typography.titleMedium, color = Ink.Text)
    }
}
