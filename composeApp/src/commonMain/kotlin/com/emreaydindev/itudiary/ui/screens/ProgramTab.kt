package com.emreaydindev.itudiary.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.emreaydindev.itudiary.data.*
import com.emreaydindev.itudiary.data.model.*
import com.emreaydindev.itudiary.resources.*
import com.emreaydindev.itudiary.ui.components.*
import com.emreaydindev.itudiary.ui.navigation.*
import com.emreaydindev.itudiary.ui.theme.Icons
import com.emreaydindev.itudiary.ui.theme.Ink
import kotlinx.datetime.isoDayNumber
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource

private val HOUR_HEIGHT = 62.dp
private val RAIL = 40.dp

@Composable
fun ProgramTab(app: AppController, state: AppState) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = TabPadding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            TabBar(stringResource(Res.string.tab_program)) {
                IconAction(Icons.Plus, stringResource(Res.string.pick_crn), { app.open(Screen.CrnPicker) })
            }
        }
        val slots = state.activeCourses.flatMap { course -> course.sessions.map { course to it } }
        if (state.activeCourses.isEmpty()) {
            item { StartCard(app) }
        } else {
            if (slots.isNotEmpty()) item { WeekGrid(slots) { app.open(Screen.CourseDetail(it.id)) } }
            val unscheduled = state.activeCourses.filter { it.sessions.isEmpty() }
            if (unscheduled.isNotEmpty()) {
                item { SectionTitle(stringResource(Res.string.no_fixed_time)) }
                unscheduled.forEach { course ->
                    item(course.id) {
                        Glass(onClick = { app.open(Screen.CourseDetail(course.id)) }, padding = PaddingValues(16.dp)) {
                            Text(course.name, style = MaterialTheme.typography.titleMedium, color = Ink.Text)
                            Text(course.code, style = MaterialTheme.typography.bodyMedium, color = Ink.Soft)
                        }
                    }
                }
            }
            item {
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuietButton(
                        stringResource(Res.string.import_kepler),
                        { if (state.settings.username == null || state.settings.signInNeeded) app.open(Screen.SignIn) else app.sync() },
                        Modifier.weight(1f),
                    )
                    QuietButton(stringResource(Res.string.pick_crn), { app.open(Screen.CrnPicker) }, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun WeekGrid(slots: List<Pair<Course, ClassSession>>, onOpen: (Course) -> Unit) {
    val now = currentTime()
    val lastDay = maxOf(5, slots.maxOf { it.second.day })
    val firstHour = slots.minOf { it.second.start } / 60
    val lastHour = (slots.maxOf { it.second.end } + 59) / 60
    val names = stringArrayResource(Res.array.weekdays_short)
    Column {
        Row(Modifier.padding(start = RAIL, bottom = 6.dp)) {
            for (day in 1..lastDay) {
                Text(
                    names.getOrElse(day - 1) { "" }, Modifier.weight(1f), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (day == now.date.dayOfWeek.isoDayNumber) Ink.Yellow else Ink.Soft,
                )
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().height(HOUR_HEIGHT * (lastHour - firstHour) + 12.dp)) {
            val column = (maxWidth - RAIL) / lastDay
            fun top(minute: Int) = HOUR_HEIGHT * ((minute - firstHour * 60) / 60f) + 6.dp
            for (hour in firstHour..lastHour) {
                Text(
                    clockText(hour * 60), Modifier.offset(y = top(hour * 60) - 7.dp),
                    style = MaterialTheme.typography.labelSmall, color = Ink.Faint,
                )
                Box(Modifier.offset(RAIL, top(hour * 60)).fillMaxWidth().padding(end = RAIL).height(1.dp).background(Ink.Line))
            }
            slots.forEach { (course, session) ->
                // Classes at the same time share the column's width.
                val rivals = slots.filter { it.second.day == session.day && it.second.start < session.end && it.second.end > session.start }
                val width = column / rivals.size
                val shape = RoundedCornerShape(10.dp)
                Column(
                    Modifier.offset(RAIL + column * (session.day - 1) + width * rivals.indexOf(course to session), top(session.start))
                        .size(width, HOUR_HEIGHT * ((session.end - session.start) / 60f)).padding(1.5.dp)
                        .clip(shape).background(Ink.Black).background(Ink.GlassFill).border(1.dp, Ink.GlassEdge, shape)
                        .clickable { onOpen(course) }.padding(horizontal = 6.dp, vertical = 6.dp),
                ) {
                    val place = listOf(session.building, session.room).filter { it.isNotEmpty() }.joinToString(" ")
                    if (rivals.size == 1) {
                        Text(course.code, style = MaterialTheme.typography.labelMedium, color = Ink.Text, maxLines = 2)
                        Text(place, style = MaterialTheme.typography.labelSmall, color = Ink.Soft, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    } else {
                        // Too narrow for a course code, so the text runs down the block.
                        Text(
                            "${course.code}  $place", Modifier.sideways(),
                            style = MaterialTheme.typography.labelMedium, color = Ink.Text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            val minute = now.time.minuteOfDay()
            val today = now.date.dayOfWeek.isoDayNumber
            if (today <= lastDay && minute in firstHour * 60..lastHour * 60) {
                Box(Modifier.offset(RAIL + column * (today - 1), top(minute)).width(column).height(2.dp).background(Ink.Yellow))
            }
        }
    }
}

/** Turns the content a quarter clockwise, measured against the height it runs along. */
private fun Modifier.sideways(): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(Constraints(maxWidth = constraints.maxHeight))
    layout(placeable.height, placeable.width) {
        placeable.placeWithLayer((placeable.height - placeable.width) / 2, (placeable.width - placeable.height) / 2) { rotationZ = 90f }
    }
}
