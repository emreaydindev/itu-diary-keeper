package com.emreaydindev.itudiary.ui.screens

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import kotlin.time.Clock
import kotlinx.coroutines.delay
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
fun NotesTab(app: AppController, state: AppState) {
    val place = app.notesPlace
    var query by remember { mutableStateOf("") }
    var downloading by remember { mutableStateOf<String?>(null) }
    val links = LocalUriHandler.current

    fun openNote(note: Note) = note.filePath?.let(app::openFile) ?: app.open(Screen.NoteEditor(note.id))
    fun openCourseFile(url: String) {
        val stored = state.ninovaFiles.firstOrNull { it.url == url }?.filePath
        if (stored != null) return app.openFile(stored)
        if (downloading != null) return
        downloading = url
        app.run {
            try {
                app.graph.sync.downloadNinovaFile(url)?.let(app::openFile)
            } finally {
                downloading = null
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        if (place.isRoot) {
            Box(Modifier.padding(horizontal = 16.dp)) { TabBar(stringResource(Res.string.tab_notes)) }
        } else {
            ScreenBar(placeTitle(place, state), app::back)
        }
        Field(query, { query = it }, stringResource(Res.string.notes_search), Modifier.padding(horizontal = 16.dp), icon = Icons.Search)
        LazyColumn(
            Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 120.dp),
        ) {
            when {
                query.isNotBlank() -> item { SearchResults(app, state, query, downloading) { hit ->
                    when (val target = hit.target) {
                        is SearchHit.Target.OwnNote -> state.notes.firstOrNull { it.id == target.id }?.let(::openNote)
                        is SearchHit.Target.CourseFile -> openCourseFile(target.url)
                        is SearchHit.Target.Web -> links.openUri(target.url)
                    }
                } }
                place.ninovaFolder != null -> {
                    val (files, folders) = ninovaListing(state, place.courseId, place.ninovaFolder)
                    items(folders, key = { "folder-$it" }) { name ->
                        FileRow(Icons.Notes, name, null, {
                            app.notesPlace = place.copy(ninovaFolder = if (place.ninovaFolder.isEmpty()) name else "${place.ninovaFolder}/$name")
                        })
                    }
                    items(files, key = { it.url }) { file ->
                        FileRow(if (file.filePath == null) Icons.Download else Icons.File, file.name, courseFileNote(file, downloading), { openCourseFile(file.url) })
                    }
                }
                else -> {
                    if (place.isRoot) items(state.courses.filter { !it.archived || state.notes.any { n -> n.courseId == it.id } }, key = { it.id }) { course ->
                        val count = state.notes.count { it.courseId == course.id } + state.ninovaFiles.count { it.courseId == course.id }
                        FileRow(Icons.Courses, course.name, "${course.code}, ${stringResource(Res.string.items_count, count.toString())}", {
                            app.notesPlace = NotesPlace(courseId = course.id)
                        })
                    }
                    if (place.courseId != null && place.folderId == null && state.ninovaFiles.any { it.courseId == place.courseId }) item("ninova") {
                        val count = state.ninovaFiles.count { it.courseId == place.courseId }
                        FileRow(Icons.Download, stringResource(Res.string.ninova_files), stringResource(Res.string.items_count, count.toString()), {
                            app.notesPlace = place.copy(ninovaFolder = "")
                        })
                    }
                    item { FolderActions(app, place) }
                    val folders = state.folders.filter { it.courseId == place.courseId && it.parentId == place.folderId }.sortedBy { fold(it.name) }
                    val notes = state.notes.filter { it.courseId == place.courseId && it.folderId == place.folderId }.sortedByDescending { it.updatedAt }
                    if (folders.isEmpty() && notes.isEmpty() && !place.isRoot) item {
                        Text(stringResource(Res.string.notes_empty), Modifier.padding(4.dp), style = MaterialTheme.typography.bodyMedium, color = Ink.Soft)
                    }
                    items(folders, key = { "folder-${it.id}" }) { folder ->
                        FileRow(Icons.Notes, folder.name, null, { app.notesPlace = place.copy(folderId = folder.id) }, stringResource(Res.string.delete_folder_body)) {
                            app.run { app.graph.library.deleteFolder(folder.id) }
                        }
                    }
                    items(notes, key = { it.id }) { note ->
                        FileRow(
                            Icons.File, note.title.ifEmpty { stringResource(Res.string.untitled) }, dayMonth(note.updatedAt.inIstanbul().date),
                            { openNote(note) }, stringResource(Res.string.delete_note_body),
                        ) { app.run { app.graph.library.deleteNote(note.id) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun placeTitle(place: NotesPlace, state: AppState): String = when {
    !place.ninovaFolder.isNullOrEmpty() -> place.ninovaFolder.substringAfterLast('/')
    place.ninovaFolder != null -> stringResource(Res.string.ninova_files)
    place.folderId != null -> state.folders.firstOrNull { it.id == place.folderId }?.name.orEmpty()
    else -> state.course(place.courseId)?.name ?: stringResource(Res.string.notes_general)
}

/** Files directly in a Ninova folder, and the names of the folders in it. */
private fun ninovaListing(state: AppState, courseId: String?, folder: String): Pair<List<NinovaFile>, List<String>> {
    val all = state.ninovaFiles.filter { it.courseId == courseId }
    val prefix = if (folder.isEmpty()) "" else "$folder/"
    val folders = all.filter { it.folder != folder && it.folder.startsWith(prefix) }
        .map { it.folder.removePrefix(prefix).substringBefore('/') }.distinct().sorted()
    return all.filter { it.folder == folder } to folders
}

@Composable
private fun courseFileNote(file: NinovaFile, downloading: String?): String {
    val status = stringResource(
        when {
            file.url == downloading -> Res.string.downloading
            file.filePath != null -> Res.string.downloaded
            else -> Res.string.not_downloaded
        },
    )
    return listOf(file.size, status).filter { it.isNotEmpty() }.joinToString(", ")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FolderActions(app: AppController, place: NotesPlace) {
    var naming by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    FlowRow(
        Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        QuietButton(stringResource(Res.string.new_note), {
            val note = Note(newId(), "", place.courseId, place.folderId, updatedAt = Clock.System.now())
            app.run {
                app.graph.repository.update { it.copy(notes = it.notes + note) }
                app.open(Screen.NoteEditor(note.id))
            }
        }, icon = Icons.Plus)
        QuietButton(stringResource(Res.string.import_file), {
            app.run { app.graph.platform.documents.pick()?.let { app.graph.library.import(it, place.courseId, place.folderId) } }
        }, icon = Icons.File)
        QuietButton(stringResource(Res.string.new_folder), { naming = true }, icon = Icons.FolderAdd)
    }
    if (naming) AlertDialog(
        onDismissRequest = { naming = false },
        title = { Text(stringResource(Res.string.new_folder), style = MaterialTheme.typography.titleLarge) },
        text = { Field(name, { name = it }, stringResource(Res.string.folder_name)) },
        confirmButton = {
            DialogAction(stringResource(Res.string.add), Ink.Yellow) {
                val folder = NoteFolder(newId(), name.trim(), place.courseId, place.folderId)
                if (folder.name.isNotEmpty()) app.update { it.copy(folders = it.folders + folder) }
                name = ""
                naming = false
            }
        },
        dismissButton = { DialogAction(stringResource(Res.string.cancel), Ink.Soft) { naming = false } },
    )
}

@Composable
private fun FileRow(
    icon: ImageVector,
    title: String,
    detail: String?,
    onClick: () -> Unit,
    deleteWarning: String = "",
    onDelete: (() -> Unit)? = null,
) {
    var deleting by remember { mutableStateOf(false) }
    Glass(onClick = onClick, padding = PaddingValues(start = 16.dp, top = 6.dp, bottom = 6.dp, end = 4.dp)) {
        Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(20.dp), tint = Ink.Soft)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = Ink.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (!detail.isNullOrEmpty()) Text(detail, style = MaterialTheme.typography.bodySmall, color = Ink.Soft)
            }
            if (onDelete != null) IconAction(Icons.Trash, stringResource(Res.string.delete), { deleting = true }, Ink.Faint)
        }
    }
    if (deleting && onDelete != null) Ask(title, deleteWarning, stringResource(Res.string.delete), onDelete) { deleting = false }
}

@Composable
private fun SearchResults(app: AppController, state: AppState, query: String, downloading: String?, onOpen: (SearchHit) -> Unit) {
    // Null while the first search runs, so "nothing found" doesn't flash.
    val hits by produceState<List<SearchHit>?>(null, query, state.notes, state.ninovaFiles) {
        delay(200)
        value = app.graph.search.search(SearchQuery(query, app.notesPlace.courseId))
    }
    val found = hits ?: return
    if (found.isEmpty()) {
        Text(stringResource(Res.string.notes_none_found), Modifier.padding(4.dp), style = MaterialTheme.typography.bodyMedium, color = Ink.Soft)
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        found.take(100).forEach { hit ->
            Glass(onClick = { onOpen(hit) }, padding = PaddingValues(16.dp)) {
                Text(hit.title.ifEmpty { stringResource(Res.string.untitled) }, style = MaterialTheme.typography.titleMedium, color = Ink.Text)
                val loading = (hit.target as? SearchHit.Target.CourseFile)?.url.let { it != null && it == downloading }
                val place = if (loading) stringResource(Res.string.downloading) else hit.place
                if (place.isNotEmpty()) Text(place, style = MaterialTheme.typography.bodySmall, color = Ink.Yellow)
                if (hit.snippet.isNotEmpty()) Text(hit.snippet, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = Ink.Soft)
            }
        }
    }
}

@Composable
fun NoteScreen(app: AppController, state: AppState, id: String) {
    val stored = state.notes.firstOrNull { it.id == id } ?: return LaunchedEffect(id) { app.back() }
    var title by remember { mutableStateOf(stored.title) }
    var body by remember { mutableStateOf(stored.body) }
    fun save() {
        if (title == stored.title && body == stored.body) return
        app.update { s -> s.copy(notes = s.notes.map { if (it.id == id) it.copy(title = title, body = body, updatedAt = Clock.System.now()) else it }) }
    }
    LaunchedEffect(title, body) {
        delay(700)
        save()
    }
    // A note left empty was only ever a tap on "New note".
    val leave by rememberUpdatedState { if (title.isBlank() && body.isBlank()) app.run { app.graph.library.deleteNote(id) } else save() }
    DisposableEffect(Unit) { onDispose { leave() } }
    Column(Modifier.fillMaxSize().imePadding()) {
        ScreenBar(state.course(stored.courseId)?.code ?: stringResource(Res.string.notes_general), app::back)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 8.dp)) {
            PlainField(title, { title = it }, stringResource(Res.string.note_title), MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(14.dp))
            PlainField(body, { body = it }, stringResource(Res.string.note_body), MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(240.dp))
        }
    }
}

@Composable
private fun PlainField(value: String, onChange: (String) -> Unit, hint: String, style: androidx.compose.ui.text.TextStyle) {
    BasicTextField(
        value, onChange, Modifier.fillMaxWidth(), textStyle = style.copy(color = Ink.Text), cursorBrush = SolidColor(Ink.Yellow),
        decorationBox = { inner ->
            Box {
                if (value.isEmpty()) Text(hint, style = style, color = Ink.Faint)
                inner()
            }
        },
    )
}
