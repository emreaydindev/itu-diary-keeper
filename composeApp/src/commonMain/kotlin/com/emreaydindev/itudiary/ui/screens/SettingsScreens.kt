package com.emreaydindev.itudiary.ui.screens

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.datetime.LocalDate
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
fun SignInScreen(app: AppController, state: AppState) {
    var username by remember { mutableStateOf(state.settings.username.orEmpty()) }
    var password by remember { mutableStateOf("") }
    val ready = username.isNotBlank() && password.isNotEmpty() && !app.syncing
    fun submit() {
        if (ready) app.signIn(username.trim(), password)
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        ScreenBar(stringResource(Res.string.sign_in_title), app::back)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(Res.string.sign_in_body), Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodyLarge, color = Ink.Soft)
            Spacer(Modifier.height(4.dp))
            Field(
                username, { username = it }, stringResource(Res.string.username),
                keyboard = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
            )
            Field(
                password, { password = it }, stringResource(Res.string.password),
                keyboard = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
                actions = KeyboardActions(onGo = { submit() }),
                transformation = PasswordVisualTransformation(),
            )
            MainButton(
                stringResource(if (app.syncing) Res.string.signing_in else Res.string.sign_in), ::submit,
                Modifier.fillMaxWidth().padding(top = 8.dp), enabled = ready || app.syncing, busy = app.syncing,
            )
        }
    }
}

private val DEFAULT_LIMITS = listOf(0.20, 0.25, 0.30, 0.40)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(app: AppController, state: AppState) {
    val settings = state.settings
    var signingOut by remember { mutableStateOf(false) }
    var explaining by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf<String?>(null) }
    fun set(change: (Settings) -> Settings) = app.update { it.copy(settings = change(it.settings)) }

    Column(Modifier.fillMaxSize()) {
        ScreenBar(stringResource(Res.string.settings), app::back)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SectionTitle(stringResource(Res.string.sign_in_title))
            val username = settings.username
            if (username == null || settings.signInNeeded) {
                Glass {
                    Text(
                        stringResource(if (settings.signInNeeded) Res.string.sign_in_again else Res.string.sign_in_body),
                        style = MaterialTheme.typography.bodyMedium, color = if (settings.signInNeeded) Ink.Yellow else Ink.Soft,
                    )
                    Spacer(Modifier.height(16.dp))
                    MainButton(stringResource(Res.string.sign_in), { app.open(Screen.SignIn) }, Modifier.fillMaxWidth())
                }
            } else {
                Glass {
                    Text(stringResource(Res.string.signed_in_as, username), style = MaterialTheme.typography.titleMedium, color = Ink.Text)
                    settings.lastSync?.inIstanbul()?.let {
                        Text(
                            stringResource(Res.string.last_sync, "${dayMonth(it.date)} ${clockText(it.time.minuteOfDay())}"),
                            style = MaterialTheme.typography.bodyMedium, color = Ink.Soft,
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    MainButton(stringResource(if (app.syncing) Res.string.syncing else Res.string.sync_now), app::sync, Modifier.fillMaxWidth(), busy = app.syncing)
                    Spacer(Modifier.height(8.dp))
                    QuietButton(stringResource(Res.string.sign_out), { signingOut = true }, Modifier.fillMaxWidth())
                }
            }

            SectionTitle(stringResource(Res.string.term))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val unset = stringResource(Res.string.not_set)
                ValueCard(stringResource(Res.string.term_start), settings.termStart?.let { dayMonth(it) } ?: unset, { picking = "start" }, Modifier.weight(1f))
                ValueCard(stringResource(Res.string.term_end), settings.termEnd?.let { dayMonth(it) } ?: unset, { picking = "end" }, Modifier.weight(1f))
            }
            Glass {
                Text(stringResource(Res.string.absence_limit), style = MaterialTheme.typography.titleMedium, color = Ink.Text)
                Text(stringResource(Res.string.absence_limit_hint), style = MaterialTheme.typography.bodySmall, color = Ink.Soft)
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DEFAULT_LIMITS.forEach { limit -> Choice(percent(limit), settings.absenceLimit == limit, { set { it.copy(absenceLimit = limit) } }) }
                }
            }

            SectionTitle(stringResource(Res.string.reminders))
            Glass {
                Toggle(stringResource(Res.string.morning_reminder), stringResource(Res.string.morning_reminder_body), settings.morningReminder) { on ->
                    set { it.copy(morningReminder = on) }
                    if (on) app.run { if (!app.graph.platform.reminders.requestPermission()) app.say(Res.string.notifications_off) }
                }
                if (settings.morningReminder) {
                    Spacer(Modifier.height(14.dp))
                    QuietButton("${stringResource(Res.string.reminder_time)}  ${clockText(settings.morningTime)}", { picking = "time" })
                }
            }
            Glass {
                Toggle(stringResource(Res.string.location_check_in), stringResource(Res.string.location_check_in_body), settings.locationCheckIn) { on ->
                    if (on) explaining = true else set { it.copy(locationCheckIn = false) }
                }
                if (settings.locationCheckIn) {
                    if (!app.graph.platform.location.hasBackgroundPermission()) {
                        Text(stringResource(Res.string.location_denied), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodySmall, color = Ink.Yellow)
                        Spacer(Modifier.height(10.dp))
                        QuietButton(stringResource(Res.string.open_settings), app.graph.platform.location::openAppSettings)
                    }
                    Spacer(Modifier.height(14.dp))
                    QuietButton(stringResource(Res.string.buildings), { app.open(Screen.Buildings) }, icon = Icons.Pin)
                }
            }

            SectionTitle(stringResource(Res.string.about))
            Text(stringResource(Res.string.about_body), Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodyMedium, color = Ink.Soft)
        }
    }

    if (signingOut) Ask(
        stringResource(Res.string.sign_out), stringResource(Res.string.sign_out_body), stringResource(Res.string.sign_out),
        { app.run { app.graph.sync.signOut() } }, { signingOut = false },
    )
    if (explaining) LocationExplanation(
        onContinue = {
            explaining = false
            app.run {
                // The question arrives as a notification, so both permissions are needed.
                val notifications = app.graph.platform.reminders.requestPermission()
                val location = app.graph.platform.location.requestBackgroundPermission()
                when {
                    !location -> app.say(Res.string.location_denied)
                    !notifications -> app.say(Res.string.notifications_off)
                    else -> set { it.copy(locationCheckIn = true) }
                }
            }
        },
        onDismiss = { explaining = false },
    )
    val today = currentTime().date
    when (picking) {
        "start" -> PickDate(settings.termStart ?: today, { date: LocalDate -> set { it.copy(termStart = date) } }, { picking = null })
        "end" -> PickDate(settings.termEnd ?: today, { date: LocalDate -> set { it.copy(termEnd = date) } }, { picking = null })
        "time" -> PickTime(settings.morningTime, { minute -> set { it.copy(morningTime = minute) } }, { picking = null })
    }
}

@Composable
private fun Toggle(title: String, detail: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 14.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Ink.Text)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = Ink.Soft)
        }
        Switch(
            on, onChange, Modifier.semantics { contentDescription = title },
            colors = SwitchDefaults.colors(
                checkedThumbColor = Ink.Black, checkedTrackColor = Ink.Yellow,
                uncheckedThumbColor = Ink.Soft, uncheckedTrackColor = Ink.Black, uncheckedBorderColor = Ink.Faint,
            ),
        )
    }
}

/** Says why "always" is needed before the system asks for it. */
@Composable
private fun LocationExplanation(onContinue: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.location_why_title), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf(Res.string.location_why_1, Res.string.location_why_2, Res.string.location_why_3).forEach {
                    Text(stringResource(it), style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = { DialogAction(stringResource(Res.string.continue_action), Ink.Yellow, onContinue) },
        dismissButton = { DialogAction(stringResource(Res.string.cancel), Ink.Soft, onDismiss) },
    )
}

@Composable
fun BuildingsScreen(app: AppController, state: AppState) {
    var locating by remember { mutableStateOf<String?>(null) }
    // The user's own buildings first; those are the ones check-in uses.
    val own = state.activeCourses.flatMap { it.sessions }.map { codeKey(it.building) }.filter { it.isNotEmpty() }.distinct()
    val codes = own + Buildings.ayazaga.map { it.code }.filter { it !in own }
    fun setFix(code: String, fix: BuildingFix?) = app.update { s ->
        s.copy(buildingFixes = s.buildingFixes.filter { it.code != code } + listOfNotNull(fix))
    }
    Column(Modifier.fillMaxSize()) {
        ScreenBar(stringResource(Res.string.buildings), app::back)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text(stringResource(Res.string.buildings_body), Modifier.padding(start = 4.dp, bottom = 8.dp), style = MaterialTheme.typography.bodyMedium, color = Ink.Soft)
            }
            items(codes, key = { it }) { code ->
                val building = Buildings.find(code, state)
                Glass {
                    Row {
                        Column(Modifier.weight(1f)) {
                            Text(code, style = MaterialTheme.typography.titleMedium, color = Ink.Text)
                            if (building != null && building.name != code) Text(building.name, style = MaterialTheme.typography.bodySmall, color = Ink.Soft)
                        }
                        Text(
                            stringResource(
                                when {
                                    building == null -> Res.string.building_unknown
                                    building.approximate -> Res.string.building_approximate
                                    else -> Res.string.building_set
                                },
                            ),
                            style = MaterialTheme.typography.labelMedium, color = if (building?.approximate == false) Ink.Yellow else Ink.Faint,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    if (locating == code) {
                        CircularProgressIndicator(Modifier.padding(12.dp).size(20.dp), color = Ink.Yellow, strokeWidth = 2.dp)
                    } else {
                        QuietButton(stringResource(Res.string.use_position), {
                            if (locating == null) {
                                locating = code
                                app.run {
                                    try {
                                        val here = app.graph.platform.location.current()
                                        if (here == null || here.accuracyMeters > 60) {
                                            app.say(Res.string.position_failed)
                                        } else {
                                            setFix(code, BuildingFix(code, here.latitude, here.longitude))
                                            app.say(Res.string.position_saved)
                                        }
                                    } finally {
                                        locating = null
                                    }
                                }
                            }
                        }, icon = Icons.Pin)
                    }
                    if (building?.approximate == false && Buildings.ayazaga.any { it.code == code }) {
                        Spacer(Modifier.height(8.dp))
                        QuietButton(stringResource(Res.string.reset_position), { setFix(code, null) })
                    }
                }
            }
        }
    }
}
