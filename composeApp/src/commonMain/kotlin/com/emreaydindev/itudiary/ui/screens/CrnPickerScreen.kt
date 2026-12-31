package com.emreaydindev.itudiary.ui.screens

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import com.emreaydindev.itudiary.itu.ItuException
import com.emreaydindev.itudiary.itu.catalog.CatalogLesson
import com.emreaydindev.itudiary.itu.catalog.CatalogParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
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
fun CrnPickerScreen(app: AppController, state: AppState) {
    var query by remember { mutableStateOf("") }
    var attempt by remember { mutableStateOf(0) }
    var lessons by remember { mutableStateOf<List<CatalogLesson>?>(null) }
    var error by remember { mutableStateOf<ItuException?>(null) }
    LaunchedEffect(attempt) {
        error = null
        try {
            lessons = withContext(Dispatchers.Default) { app.graph.catalog.lessons() }
        } catch (e: ItuException) {
            error = e
        }
    }
    val found by produceState(emptyList<CatalogLesson>(), query, lessons) {
        delay(150)
        value = withContext(Dispatchers.Default) { CatalogParser.search(lessons.orEmpty(), query) }
    }
    val days = stringArrayResource(Res.array.weekdays_short)
    Column(Modifier.fillMaxSize()) {
        ScreenBar(stringResource(Res.string.crn_title), app::back)
        Field(query, { query = it }, stringResource(Res.string.crn_hint), Modifier.padding(horizontal = 16.dp), icon = Icons.Search)
        LazyColumn(
            Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val failure = error
            when {
                failure != null -> item {
                    EmptyState(stringResource(errorText(failure))) {
                        Spacer(Modifier.height(16.dp))
                        QuietButton(stringResource(Res.string.retry), { attempt++ })
                    }
                }
                lessons == null -> item {
                    Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = Ink.Yellow, strokeWidth = 2.dp)
                        Text(stringResource(Res.string.crn_loading), Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyMedium, color = Ink.Soft)
                    }
                }
                found.isEmpty() -> item {
                    Text(
                        stringResource(if (query.trim().length < 2) Res.string.crn_source else Res.string.crn_none),
                        Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodyMedium, color = Ink.Soft,
                    )
                }
            }
            items(found, key = { it.crn }) { lesson ->
                val added = state.activeCourses.firstOrNull { it.crn == lesson.crn }
                Glass(padding = PaddingValues(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(lesson.title, style = MaterialTheme.typography.titleMedium, color = Ink.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOf(lesson.crn, lesson.code, lesson.instructor).filter { it.isNotEmpty() }.joinToString(", "),
                                style = MaterialTheme.typography.bodySmall, color = Ink.Soft,
                            )
                            Text(
                                if (lesson.sessions.isEmpty()) stringResource(Res.string.no_fixed_time) else lesson.sessions.joinToString("\n") {
                                    "${days.getOrElse(it.day - 1) { "" }} ${clockText(it.start)} - ${clockText(it.end)}  ${it.building} ${it.room}".trimEnd()
                                },
                                Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = Ink.Soft,
                            )
                        }
                        if (added != null) {
                            Text(stringResource(Res.string.in_program), Modifier.padding(horizontal = 10.dp), style = MaterialTheme.typography.labelMedium, color = Ink.Yellow)
                        } else {
                            IconAction(Icons.Plus, stringResource(Res.string.add), { app.update { it.withCatalogLesson(lesson) } }, Ink.Yellow)
                        }
                    }
                }
            }
        }
    }
}
