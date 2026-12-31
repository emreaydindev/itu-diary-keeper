package com.emreaydindev.itudiary.ui.navigation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.emreaydindev.itudiary.data.AppGraph
import com.emreaydindev.itudiary.data.Lecture
import com.emreaydindev.itudiary.data.SyncResult
import com.emreaydindev.itudiary.data.model.AppState
import com.emreaydindev.itudiary.data.model.AttendanceStatus
import com.emreaydindev.itudiary.data.withAttendance
import com.emreaydindev.itudiary.itu.ItuException
import com.emreaydindev.itudiary.itu.auth.Identity
import com.emreaydindev.itudiary.resources.Res
import com.emreaydindev.itudiary.resources.cannot_open
import com.emreaydindev.itudiary.resources.error_network
import com.emreaydindev.itudiary.resources.error_not_signed_in
import com.emreaydindev.itudiary.resources.error_password
import com.emreaydindev.itudiary.resources.error_slow
import com.emreaydindev.itudiary.resources.error_unexpected
import com.emreaydindev.itudiary.resources.sync_done
import com.emreaydindev.itudiary.resources.sync_no_finals
import com.emreaydindev.itudiary.resources.sync_part_kepler
import com.emreaydindev.itudiary.resources.sync_part_ninova
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString

enum class Tab { TODAY, PROGRAM, COURSES, DEADLINES, NOTES }

sealed interface Screen {
    data class CourseDetail(val id: String) : Screen
    data object CrnPicker : Screen
    data object SignIn : Screen
    data object Settings : Screen
    data object Buildings : Screen
    data class NoteEditor(val id: String) : Screen

    /** [id] null adds a new one. */
    data class DeadlineEditor(val id: String?, val courseId: String? = null) : Screen
}

/** A place in the notes explorer. [ninovaFolder] is set inside a course's Ninova files. */
data class NotesPlace(val courseId: String? = null, val folderId: String? = null, val ninovaFolder: String? = null) {
    val isRoot: Boolean get() = courseId == null && folderId == null && ninovaFolder == null
}

/** Which screen shows, and the actions screens share. */
class AppController(val graph: AppGraph, private val scope: CoroutineScope) {
    var tab by mutableStateOf(Tab.TODAY)
    var notesPlace by mutableStateOf(NotesPlace())
    var syncing by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
    var identities by mutableStateOf<List<Identity>?>(null)
        private set
    private val stack = mutableStateListOf<Screen>()

    val screen: Screen? get() = stack.lastOrNull()
    val canGoBack: Boolean get() = stack.isNotEmpty() || (tab == Tab.NOTES && !notesPlace.isRoot) || tab != Tab.TODAY

    fun open(screen: Screen) {
        stack += screen
    }

    fun back() {
        when {
            stack.isNotEmpty() -> stack.removeAt(stack.lastIndex)
            tab == Tab.NOTES && !notesPlace.isRoot -> notesPlace = parentOf(notesPlace)
            else -> tab = Tab.TODAY
        }
    }

    fun select(target: Tab) {
        // Tapping Notes again goes to the top, as file managers do.
        if (target == Tab.NOTES && tab == Tab.NOTES) notesPlace = NotesPlace()
        tab = target
    }

    fun openNotes(place: NotesPlace) {
        stack.clear()
        notesPlace = place
        tab = Tab.NOTES
    }

    private fun parentOf(place: NotesPlace): NotesPlace = when {
        place.ninovaFolder != null -> when {
            place.ninovaFolder.isEmpty() -> place.copy(ninovaFolder = null)
            else -> place.copy(ninovaFolder = place.ninovaFolder.substringBeforeLast('/', ""))
        }
        place.folderId != null ->
            place.copy(folderId = graph.repository.state.value.folders.firstOrNull { it.id == place.folderId }?.parentId)
        else -> NotesPlace()
    }

    fun update(change: (AppState) -> AppState) {
        run { graph.repository.update(change) }
    }

    fun mark(lecture: Lecture, status: AttendanceStatus?) = update { it.withAttendance(lecture, status) }

    fun sync() = syncing { graph.sync.sync() }

    fun signIn(username: String, password: String) = syncing {
        graph.sync.signIn(username, password) { stack.remove(Screen.SignIn) }
    }

    fun chooseIdentity(identity: Identity) {
        identities = null
        syncing { graph.sync.chooseIdentity(identity) }
    }

    fun dismissIdentities() {
        identities = null
    }

    private fun syncing(block: suspend () -> SyncResult) {
        if (syncing) return
        syncing = true
        run {
            try {
                report(block())
            } finally {
                syncing = false
            }
        }
    }

    private suspend fun report(result: SyncResult) {
        val open = result.error as? ItuException.IdentityChoiceRequired
        if (open != null) {
            identities = open.identities
            return
        }
        val kepler = result.kepler
        val ninova = result.ninova
        message = when {
            kepler == null && ninova == null -> result.finals?.let { getString(Res.string.sync_no_finals, describe(it)) } ?: getString(Res.string.sync_done)
            kepler == null -> getString(Res.string.sync_part_ninova, describe(ninova!!))
            // Ninova is only tried, and so only succeeded, when Kepler failed for a reason of its own.
            ninova == null && kepler !is ItuException.WrongCredentials && kepler !is ItuException.NotSignedIn ->
                getString(Res.string.sync_part_kepler, describe(kepler))
            else -> describe(kepler)
        }
        if (result.error == null || result.error !is ItuException.WrongCredentials) stack.remove(Screen.SignIn)
    }

    /** The reason is worth showing: it is what a bug report needs. */
    private suspend fun describe(error: ItuException): String {
        val text = getString(errorText(error))
        return if (error is ItuException.Unexpected || error is ItuException.Network || error is ItuException.Slow) "$text\n(${error.message})" else text
    }

    /** Opens a stored file in another app, or says that none can. */
    fun openFile(path: String) {
        if (!graph.platform.documents.open(path)) say(Res.string.cannot_open)
    }

    fun say(text: StringResource) {
        scope.launch { message = getString(text) }
    }

    /** Runs work whose failure should be shown rather than crash the app. */
    fun run(block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: ItuException) {
                message = describe(e)
            } catch (e: Exception) {
                message = e.message ?: getString(Res.string.error_unexpected)
            }
        }
    }
}

fun errorText(error: ItuException): StringResource = when (error) {
    is ItuException.WrongCredentials -> Res.string.error_password
    is ItuException.Network -> Res.string.error_network
    is ItuException.Slow -> Res.string.error_slow
    is ItuException.NotSignedIn -> Res.string.error_not_signed_in
    is ItuException.IdentityChoiceRequired, is ItuException.Unexpected -> Res.string.error_unexpected
}
