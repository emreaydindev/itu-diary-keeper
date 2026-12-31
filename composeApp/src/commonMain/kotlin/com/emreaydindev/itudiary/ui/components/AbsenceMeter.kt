package com.emreaydindev.itudiary.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import com.emreaydindev.itudiary.data.AbsenceLevel
import com.emreaydindev.itudiary.data.AbsenceSummary
import com.emreaydindev.itudiary.resources.Res
import com.emreaydindev.itudiary.resources.decimal_point
import com.emreaydindev.itudiary.resources.hours_left
import com.emreaydindev.itudiary.resources.hours_missed
import com.emreaydindev.itudiary.resources.limit_near
import com.emreaydindev.itudiary.resources.limit_over
import com.emreaydindev.itudiary.resources.percent
import com.emreaydindev.itudiary.ui.theme.Ink
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

/** "12.5%" in English, "%12,5" in Turkish. */
@Composable
fun percent(share: Double): String = stringResource(
    Res.string.percent,
    "${(share * 1000).roundToInt() / 10.0}".removeSuffix(".0").replace(".", stringResource(Res.string.decimal_point)),
)

/** The hours a student may miss, one bar each. Missed hours are lit. */
@Composable
fun AbsenceMeter(summary: AbsenceSummary, modifier: Modifier = Modifier) {
    val bars = maxOf(summary.allowedHours, summary.missedHours, 1)
    Canvas(modifier.fillMaxWidth().height(22.dp)) {
        val gap = 3.dp.toPx()
        val width = (size.width - gap * (bars - 1)) / bars
        repeat(bars) { i ->
            drawRoundRect(
                color = if (i < summary.missedHours) Ink.Yellow else Ink.Line,
                topLeft = Offset(i * (width + gap), 0f),
                size = Size(width.coerceAtLeast(1f), size.height),
                cornerRadius = CornerRadius(3.dp.toPx()),
            )
        }
    }
}

@Composable
fun AbsenceBlock(summary: AbsenceSummary) {
    Column {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(percent(summary.rate), Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium, color = Ink.Text)
            Text(
                stringResource(Res.string.hours_missed, summary.missedHours.toString(), summary.plannedHours.toString()),
                style = MaterialTheme.typography.bodySmall, color = Ink.Soft,
            )
        }
        Spacer(Modifier.height(10.dp))
        AbsenceMeter(summary)
        Spacer(Modifier.height(10.dp))
        val left = summary.hoursLeft.toString()
        Text(
            when (summary.level) {
                AbsenceLevel.OK -> stringResource(Res.string.hours_left, left)
                AbsenceLevel.NEAR -> stringResource(Res.string.limit_near, left)
                AbsenceLevel.OVER -> stringResource(Res.string.limit_over, (summary.missedHours - summary.allowedHours).toString())
            },
            style = MaterialTheme.typography.bodyMedium,
            color = if (summary.level == AbsenceLevel.OK) Ink.Soft else Ink.Yellow,
        )
    }
}
