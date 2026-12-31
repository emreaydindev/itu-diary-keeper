package com.emreaydindev.itudiary.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.emreaydindev.itudiary.data.AppGraph
import com.emreaydindev.itudiary.resources.Res
import com.emreaydindev.itudiary.resources.choose_identity
import com.emreaydindev.itudiary.resources.tab_courses
import com.emreaydindev.itudiary.resources.tab_deadlines
import com.emreaydindev.itudiary.resources.tab_notes
import com.emreaydindev.itudiary.resources.tab_program
import com.emreaydindev.itudiary.resources.tab_today
import com.emreaydindev.itudiary.ui.components.IdentityDialog
import com.emreaydindev.itudiary.ui.navigation.AppController
import com.emreaydindev.itudiary.ui.navigation.Screen
import com.emreaydindev.itudiary.ui.navigation.SystemBack
import com.emreaydindev.itudiary.ui.navigation.Tab
import com.emreaydindev.itudiary.ui.screens.BuildingsScreen
import com.emreaydindev.itudiary.ui.screens.CourseScreen
import com.emreaydindev.itudiary.ui.screens.CoursesTab
import com.emreaydindev.itudiary.ui.screens.CrnPickerScreen
import com.emreaydindev.itudiary.ui.screens.DeadlineScreen
import com.emreaydindev.itudiary.ui.screens.DeadlinesTab
import com.emreaydindev.itudiary.ui.screens.NoteScreen
import com.emreaydindev.itudiary.ui.screens.NotesTab
import com.emreaydindev.itudiary.ui.screens.ProgramTab
import com.emreaydindev.itudiary.ui.screens.SettingsScreen
import com.emreaydindev.itudiary.ui.screens.SignInScreen
import com.emreaydindev.itudiary.ui.screens.TodayTab
import com.emreaydindev.itudiary.ui.theme.DiaryTheme
import com.emreaydindev.itudiary.ui.theme.Icons
import com.emreaydindev.itudiary.ui.theme.Ink
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

@Composable
fun App(graph: AppGraph) {
    val scope = rememberCoroutineScope()
    val app = remember { AppController(graph, scope) }
    val state by graph.repository.state.collectAsState()
    var ready by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        graph.repository.load()
        ready = true
    }
    // Any change can move a reminder or a check-in; wait for a pause so typing doesn't reschedule per letter.
    LaunchedEffect(ready, state.courses, state.attendance, state.deadlines, state.settings, state.buildingFixes) {
        if (!ready) return@LaunchedEffect
        delay(1_500)
        app.run { graph.refreshSchedules() }
    }
    LaunchedEffect(ready, state.activeCourses.isNotEmpty()) {
        if (ready && state.activeCourses.isNotEmpty() && state.settings.morningReminder) graph.platform.reminders.requestPermission()
    }

    DiaryTheme {
        SystemBack(app.canGoBack, app::back)
        Box(Modifier.fillMaxSize().background(Ink.Black), contentAlignment = Alignment.TopCenter) {
            if (!ready) return@Box
            // This makes room for the keyboard too; a screen adding its own imePadding would get it twice on iOS.
            Box(Modifier.widthIn(max = 720.dp).fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                val screen = app.screen
                Crossfade(screen ?: app.tab) { target ->
                    when (target) {
                        is Screen.CourseDetail -> CourseScreen(app, state, target.id)
                        Screen.CrnPicker -> CrnPickerScreen(app, state)
                        Screen.SignIn -> SignInScreen(app, state)
                        Screen.Settings -> SettingsScreen(app, state)
                        Screen.Buildings -> BuildingsScreen(app, state)
                        is Screen.NoteEditor -> NoteScreen(app, state, target.id)
                        is Screen.DeadlineEditor -> DeadlineScreen(app, state, target)
                        Tab.TODAY -> TodayTab(app, state)
                        Tab.PROGRAM -> ProgramTab(app, state)
                        Tab.COURSES -> CoursesTab(app, state)
                        Tab.DEADLINES -> DeadlinesTab(app, state)
                        Tab.NOTES -> NotesTab(app, state)
                    }
                }
            }
            if (app.screen == null) {
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(132.dp)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Ink.Black))),
                )
                PillBar(app.tab, app::select, Modifier.align(Alignment.BottomCenter))
            }
            Message(app, Modifier.align(Alignment.BottomCenter))
        }
        app.identities?.let { options ->
            IdentityDialog(stringResource(Res.string.choose_identity), options, app::chooseIdentity, app::dismissIdentities)
        }
    }
}

@Composable
private fun PillBar(selected: Tab, onSelect: (Tab) -> Unit, modifier: Modifier) {
    Row(
        modifier.navigationBarsPadding().padding(bottom = 14.dp).clip(CircleShape).background(Ink.BarFill)
            .border(1.dp, Ink.GlassEdge, CircleShape).padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Tab.entries.forEach { tab ->
            val (icon, label) = tabLook(tab)
            PillItem(icon, label, tab == selected) { onSelect(tab) }
        }
    }
}

@Composable
private fun tabLook(tab: Tab): Pair<ImageVector, String> = when (tab) {
    Tab.TODAY -> Icons.Today to stringResource(Res.string.tab_today)
    Tab.PROGRAM -> Icons.Program to stringResource(Res.string.tab_program)
    Tab.COURSES -> Icons.Courses to stringResource(Res.string.tab_courses)
    Tab.DEADLINES -> Icons.Deadlines to stringResource(Res.string.tab_deadlines)
    Tab.NOTES -> Icons.Notes to stringResource(Res.string.tab_notes)
}

@Composable
private fun PillItem(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    val fill by animateColorAsState(if (selected) Ink.Yellow else Color.Transparent)
    val ink by animateColorAsState(if (selected) Ink.Black else Ink.Soft)
    Row(
        Modifier.clip(CircleShape).background(fill)
            .selectable(selected, role = Role.Tab, onClick = onClick)
            .semantics { contentDescription = label }
            .height(50.dp).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = ink)
        AnimatedVisibility(selected, enter = fadeIn() + expandHorizontally(), exit = fadeOut() + shrinkHorizontally()) {
            Text(label, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelLarge, color = ink, maxLines = 1)
        }
    }
}

/** A short notice above the bar. Tap to dismiss. */
@Composable
private fun Message(app: AppController, modifier: Modifier) {
    val text = app.message ?: return
    LaunchedEffect(text) {
        delay(5_000)
        app.message = null
    }
    val shape = RoundedCornerShape(18.dp)
    Text(
        text,
        modifier.navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = if (app.screen == null) 92.dp else 20.dp)
            .widthIn(max = 520.dp).clip(shape).background(Color(0xFF24211D)).border(1.dp, Ink.GlassEdge, shape)
            .clickable(remember { MutableInteractionSource() }, null) { app.message = null }
            .semantics { liveRegion = LiveRegionMode.Polite }
            .padding(horizontal = 18.dp, vertical = 14.dp),
        style = MaterialTheme.typography.bodyMedium, color = Ink.Text,
    )
}
