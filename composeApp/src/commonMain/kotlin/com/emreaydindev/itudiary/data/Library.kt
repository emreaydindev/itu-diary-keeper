package com.emreaydindev.itudiary.data

import com.emreaydindev.itudiary.data.model.AppState
import com.emreaydindev.itudiary.data.model.Note
import com.emreaydindev.itudiary.data.model.NoteFolder
import kotlin.random.Random
import kotlin.time.Clock

/** Files in the notes explorer: the user's own and downloads from Ninova. */
class Library(
    private val repository: AppRepository,
    private val files: FileStore,
    private val documents: DocumentAccess,
) {
    /** Copies a picked file into the app and makes its text searchable. */
    suspend fun import(document: PickedDocument, courseId: String?, folderId: String?): Note {
        val id = newId()
        val path = "notes/$id/${safeName(document.name)}"
        files.write(path, document.bytes)
        val note = Note(id, document.name, courseId, folderId, filePath = path, textPath = index(path, document.bytes), updatedAt = Clock.System.now())
        repository.update { it.copy(notes = it.notes + note) }
        return note
    }

    suspend fun saveNinovaFile(url: String, bytes: ByteArray): String? {
        val file = repository.state.value.ninovaFiles.firstOrNull { it.url == url } ?: return null
        val path = "ninova/${fileKey(url)}/${safeName(file.name)}"
        files.write(path, bytes)
        val textPath = index(path, bytes)
        repository.update { state ->
            state.copy(ninovaFiles = state.ninovaFiles.map { if (it.url == url) it.copy(filePath = path, textPath = textPath) else it })
        }
        return path
    }

    suspend fun deleteNote(id: String) {
        val note = repository.state.value.notes.firstOrNull { it.id == id } ?: return
        repository.update { state -> state.copy(notes = state.notes.filter { it.id != id }) }
        listOfNotNull(note.filePath, note.textPath).forEach { files.delete(it) }
    }

    /** Deletes a folder with everything in it. */
    suspend fun deleteFolder(id: String) {
        val doomed = subfolders(id, repository.state.value)
        repository.state.value.notes.filter { it.folderId in doomed }.forEach { deleteNote(it.id) }
        repository.update { state -> state.copy(folders = state.folders.filter { it.id !in doomed }) }
    }

    private suspend fun index(path: String, bytes: ByteArray): String? {
        val text = when (path.substringAfterLast('.').lowercase()) {
            "pdf" -> runCatching { documents.pdfText(path) }.getOrNull()
            in PLAIN_TEXT -> bytes.decodeToString()
            else -> null
        }
        if (text.isNullOrBlank()) return null
        return "$path.index.txt".also { files.write(it, text.encodeToByteArray()) }
    }

    private companion object {
        val PLAIN_TEXT = setOf("txt", "md", "tex", "csv", "c", "h", "cpp", "java", "py", "kt", "m", "r", "sql")
    }
}

internal fun subfolders(id: String, state: AppState): Set<String> {
    val found = mutableSetOf(id)
    do {
        val more = state.folders.filter { it.parentId in found && it.id !in found }.map(NoteFolder::id)
        found += more
    } while (more.isNotEmpty())
    return found
}

fun newId(): String = Random.nextLong().toULong().toString(36)

/** "?g123" links differ only in their query, so the whole link names the folder. */
private fun fileKey(url: String) = url.filter { it.isLetterOrDigit() }

/** Keeps a name usable as a file name on both systems. */
internal fun safeName(name: String): String =
    name.map { if (it in "/\\:*?\"<>|" || it.isISOControl()) '_' else it }.joinToString("").trim('.', ' ').takeLast(120).ifEmpty { "file" }
