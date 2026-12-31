package com.emreaydindev.itudiary.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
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
fun CoursesTab(app: AppController, state: AppState) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = TabPadding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            TabBar(stringResource(Res.string.tab_courses)) {
                IconAction(Icons.Plus, stringResource(Res.string.pick_crn), { app.open(Screen.CrnPicker) })
            }
        }
        if (state.activeCourses.isEmpty()) item { StartCard(app) }
        items(state.activeCourses, key = { it.id }) { course ->
            Glass(onClick = { app.open(Screen.CourseDetail(course.id)) }) {
                Text(course.name, style = MaterialTheme.typography.titleMedium, color = Ink.Text)
                val topics = state.topics.filter { it.courseId == course.id }
                val progress = if (topics.isEmpty()) "" else
                    ", " + stringResource(Res.string.topics_progress, topics.count { it.done }.toString(), topics.size.toString())
                Text(course.code + progress, style = MaterialTheme.typography.bodyMedium, color = Ink.Soft)
                if (course.sessions.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    AbsenceBlock(absenceSummary(course, state.attendance, state.settings))
                }
            }
        }
        val past = state.courses.filter { it.archived }
        if (past.isNotEmpty()) {
            item { SectionTitle(stringResource(Res.string.past_courses)) }
            items(past, key = { it.id }) { course ->
                Glass(onClick = { app.open(Screen.CourseDetail(course.id)) }, padding = PaddingValues(16.dp)) {
                    Text("${course.code}  ${course.name}", style = MaterialTheme.typography.bodyMedium, color = Ink.Soft)
                }
            }
        }
    }
}

private val LIMITS = listOf(0.20, 0.25, 0.30, 0.40)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CourseScreen(app: AppController, state: AppState, id: String) {
    val course = state.course(id) ?: return LaunchedEffect(id) { app.back() }
    var removing by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    val topics = state.topics.filter { it.courseId == id }
    val records = state.attendance.filter { it.courseId == id }.sortedByDescending { it.date }
    Column(Modifier.fillMaxSize()) {
        ScreenBar(course.code, app::back) {
            IconAction(Icons.Notes, stringResource(Res.string.tab_notes), { app.openNotes(NotesPlace(courseId = id)) })
            IconAction(Icons.Trash, stringResource(Res.string.remove_course), { removing = true }, Ink.Soft)
        }
        LazyColumn(
            Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        ) {
            item {
                Column(Modifier.padding(horizontal = 4.dp, vertical = 6.dp)) {
                    Text(course.name, style = MaterialTheme.typography.headlineMedium, color = Ink.Text)
                    val facts = listOfNotNull(course.crn?.let { stringResource(Res.string.crn, it) }, course.instructor.ifEmpty { null })
                    if (facts.isNotEmpty()) Text(facts.joinToString(", "), style = MaterialTheme.typography.bodyMedium, color = Ink.Soft)
                    val days = stringArrayResource(Res.array.weekdays)
                    course.sessions.forEach { session ->
                        Text(
                            "${days.getOrElse(session.day - 1) { "" }} ${clockText(session.start)} - ${clockText(session.end)}, ${placeText(session)}",
                            Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = Ink.Soft,
                        )
                    }
                }
            }
            item { SectionTitle(stringResource(Res.string.absence_rate)) }
            item {
                Glass {
                    AbsenceBlock(absenceSummary(course, state.attendance, state.settings))
                    Spacer(Modifier.height(20.dp))
                    Text(stringResource(Res.string.absence_limit), style = MaterialTheme.typography.titleMedium, color = Ink.Text)
                    Text(stringResource(Res.string.absence_limit_hint), style = MaterialTheme.typography.bodySmall, color = Ink.Soft)
                    Spacer(Modifier.height(10.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        fun set(limit: Double?) = app.update { now ->
                            now.copy(courses = now.courses.map { if (it.id == id) it.copy(absenceLimit = limit) else it })
                        }
                        Choice("${stringResource(Res.string.use_default)} ${percent(state.settings.absenceLimit)}", course.absenceLimit == null, { set(null) })
                        LIMITS.forEach { Choice(percent(it), course.absenceLimit == it, { set(it) }) }
                    }
                }
            }
            item {
                SectionTitle(
                    if (topics.isEmpty()) stringResource(Res.string.syllabus) else
                        stringResource(Res.string.syllabus) + ", " + stringResource(Res.string.topics_progress, topics.count { it.done }.toString(), topics.size.toString()),
                )
            }
            if (topics.isEmpty()) item {
                Text(stringResource(Res.string.topics_empty), Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodyMedium, color = Ink.Soft)
            }
            items(topics, key = { it.id }) { topic -> TopicRow(app, topic) }
            item {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field(draft, { draft = it }, stringResource(Res.string.add_topics), Modifier.weight(1f), singleLine = false)
                    IconAction(Icons.Plus, stringResource(Res.string.add), {
                        val lines = draft.lines().map { it.trim() }.filter { it.isNotEmpty() }
                        app.update { it.copy(topics = it.topics + lines.map { line -> Topic(newId(), id, line) }) }
                        draft = ""
                    }, Ink.Yellow)
                }
            }
            item { SectionTitle(stringResource(Res.string.history)) }
            if (records.isEmpty()) item {
                Text(stringResource(Res.string.history_empty), Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodyMedium, color = Ink.Soft)
            }
            items(records, key = { "${it.date}-${it.sessionId}" }) { record ->
                Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${dayMonth(record.date)}, ${weekday(record.date)}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Ink.Text)
                    Text(
                        statusText(record.status), style = MaterialTheme.typography.labelLarge,
                        color = if (record.status == AttendanceStatus.MISSED) Ink.Yellow else Ink.Soft,
                    )
                    IconAction(Icons.Cross, stringResource(Res.string.clear_record), {
                        app.update { it.copy(attendance = it.attendance - record) }
                    }, Ink.Faint)
                }
            }
        }
    }
    if (removing) {
        Ask(stringResource(Res.string.remove_course), stringResource(Res.string.remove_course_body), stringResource(Res.string.delete), {
            app.update { it.withoutCourse(id) }
        }, { removing = false })
    }
}

@Composable
private fun TopicRow(app: AppController, topic: Topic) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable {
                app.update { state -> state.copy(topics = state.topics.map { if (it.id == topic.id) it.copy(done = !it.done) else it }) }
            }.heightIn(min = 48.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Tick(topic.done)
            Column(Modifier.padding(start = 12.dp)) {
                Text(
                    topic.title, style = MaterialTheme.typography.bodyLarge, color = if (topic.done) Ink.Faint else Ink.Text,
                    textDecoration = if (topic.done) TextDecoration.LineThrough else null,
                )
                topic.week?.let { Text(stringResource(Res.string.week_number, it.toString()), style = MaterialTheme.typography.bodySmall, color = Ink.Faint) }
            }
        }
        if (!topic.fromNinova) IconAction(Icons.Cross, stringResource(Res.string.delete), {
            app.update { state -> state.copy(topics = state.topics.filter { it.id != topic.id }) }
        }, Ink.Faint)
    }
}
