package com.emreaydindev.itudiary.data

import com.emreaydindev.itudiary.data.model.AppState
import kotlin.coroutines.cancellation.CancellationException

data class SearchQuery(val text: String, val courseId: String? = null)

/** One result. [target] says what opening it does. */
data class SearchHit(
    val sourceId: String,
    val title: String,
    /** Course code and folder, for display. */
    val place: String,
    val snippet: String,
    val score: Int,
    val target: Target,
) {
    sealed interface Target {
        data class OwnNote(val id: String) : Target
        data class CourseFile(val url: String) : Target

        /** For sources outside the app. */
        data class Web(val url: String) : Target
    }
}

/**
 * Somewhere notes can be found. A source answers a query however it likes: from the phone, as the two
 * below do, or from a server. To add one, implement this and pass it to [NoteSearch] in AppGraph.
 */
interface NoteSource {
    val id: String
    suspend fun search(query: SearchQuery): List<SearchHit>
}

class NoteSearch(private val sources: List<NoteSource>) {
    /** Best matches first. A source that fails is skipped, the rest still answer. */
    suspend fun search(query: SearchQuery): List<SearchHit> {
        if (query.text.isBlank()) return emptyList()
        return sources.flatMap { source ->
            try {
                source.search(query)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
        }.sortedWith(compareByDescending<SearchHit> { it.score }.thenBy { it.title })
    }
}

/** Notes the user wrote or imported. */
class OwnNoteSource(private val state: () -> AppState, private val files: FileStore) : NoteSource {
    override val id = "own"

    override suspend fun search(query: SearchQuery): List<SearchHit> {
        val now = state()
        return now.notes.filter { query.courseId == null || it.courseId == query.courseId }.mapNotNull { note ->
            val text = note.textPath?.let { files.read(it)?.decodeToString() } ?: note.body
            val place = listOfNotNull(now.course(note.courseId)?.code, folderPath(note.folderId, now).ifEmpty { null })
            match(query.text, note.title, text)?.let { (score, snippet) ->
                SearchHit(id, note.title, place.joinToString(" / "), snippet, score, SearchHit.Target.OwnNote(note.id))
            }
        }
    }
}

/** Ninova course files: by name always, by content once downloaded. */
class NinovaFileSource(private val state: () -> AppState, private val files: FileStore) : NoteSource {
    override val id = "ninova"

    override suspend fun search(query: SearchQuery): List<SearchHit> {
        val now = state()
        return now.ninovaFiles.filter { query.courseId == null || it.courseId == query.courseId }.mapNotNull { file ->
            val text = file.textPath?.let { files.read(it)?.decodeToString() }.orEmpty()
            val place = listOfNotNull(now.course(file.courseId)?.code, "Ninova", file.folder.ifEmpty { null })
            match(query.text, file.name, text)?.let { (score, snippet) ->
                SearchHit(id, file.name, place.joinToString(" / "), snippet, score, SearchHit.Target.CourseFile(file.url))
            }
        }
    }
}

fun folderPath(folderId: String?, state: AppState): String {
    val names = mutableListOf<String>()
    var next = folderId
    while (next != null && names.size < 20) {
        val folder = state.folders.firstOrNull { it.id == next } ?: break
        names.add(0, folder.name)
        next = folder.parentId
    }
    return names.joinToString(" / ")
}

/** Every word must appear in the title or text. Returns a score and a snippet, or null for no match. */
internal fun match(query: String, title: String, text: String): Pair<Int, String>? {
    val words = fold(query).split(' ').filter { it.isNotEmpty() }
    if (words.isEmpty()) return null
    val foldedTitle = fold(title)
    val foldedText = fold(text)
    if (!words.all { it in foldedTitle || it in foldedText }) return null
    val phrase = words.joinToString(" ")
    val inTitle = words.count { it in foldedTitle }
    var score = inTitle * 10
    if (phrase in foldedTitle) score += 20
    if (phrase in foldedText) score += 5
    val at = foldedText.indexOf(phrase).takeIf { it >= 0 }
        ?: words.map { foldedText.indexOf(it) }.filter { it >= 0 }.minOrNull()
        ?: return score to ""
    val from = (at - 40).coerceAtLeast(0)
    val to = (at + 100).coerceAtMost(text.length)
    val snippet = text.substring(from, to).replace(Regex("\\s+"), " ").trim()
    return score to (if (from > 0) "… " else "") + snippet + (if (to < text.length) " …" else "")
}
