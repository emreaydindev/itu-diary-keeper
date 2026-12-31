package com.emreaydindev.itudiary.ui.components

import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import com.emreaydindev.itudiary.data.inIstanbul
import com.emreaydindev.itudiary.resources.Res
import com.emreaydindev.itudiary.resources.cancel
import com.emreaydindev.itudiary.resources.in_days
import com.emreaydindev.itudiary.resources.months
import com.emreaydindev.itudiary.resources.ok
import com.emreaydindev.itudiary.resources.today
import com.emreaydindev.itudiary.resources.tomorrow
import com.emreaydindev.itudiary.resources.weekdays
import com.emreaydindev.itudiary.ui.theme.Ink
import kotlin.time.Clock
import kotlinx.coroutines.delay
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.number
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource

/** The Istanbul time, kept current while on screen. */
@Composable
fun currentTime(): LocalDateTime {
    val now by produceState(Clock.System.now().inIstanbul()) {
        while (true) {
            delay(20_000)
            value = Clock.System.now().inIstanbul()
        }
    }
    return now
}

/** "22 September" / "22 Eylül" */
@Composable
fun dayMonth(date: LocalDate): String =
    "${date.day} ${stringArrayResource(Res.array.months).getOrElse(date.month.number - 1) { "" }}"

@Composable
fun weekday(date: LocalDate): String = stringArrayResource(Res.array.weekdays).getOrElse(date.dayOfWeek.isoDayNumber - 1) { "" }

/** "today", "tomorrow", "in 5 days", or the date once it is far off or past. */
@Composable
fun distance(date: LocalDate, today: LocalDate): String = when (val days = (date.toEpochDays() - today.toEpochDays()).toInt()) {
    0 -> stringResource(Res.string.today)
    1 -> stringResource(Res.string.tomorrow)
    in 2..14 -> stringResource(Res.string.in_days, days.toString())
    else -> dayMonth(date)
}

private const val DAY_MILLIS = 86_400_000L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickDate(initial: LocalDate, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val state = rememberDatePickerState(initialSelectedDateMillis = initial.toEpochDays() * DAY_MILLIS)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            DialogAction(stringResource(Res.string.ok), Ink.Yellow) {
                state.selectedDateMillis?.let { onPick(LocalDate.fromEpochDays((it / DAY_MILLIS).toInt())) }
                onDismiss()
            }
        },
        dismissButton = { DialogAction(stringResource(Res.string.cancel), Ink.Soft, onDismiss) },
    ) { DatePicker(state) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickTime(minute: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    val state = rememberTimePickerState(minute / 60, minute % 60, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { DialogAction(stringResource(Res.string.ok), Ink.Yellow) { onPick(state.hour * 60 + state.minute); onDismiss() } },
        dismissButton = { DialogAction(stringResource(Res.string.cancel), Ink.Soft, onDismiss) },
        text = { TimeInput(state) },
    )
}
