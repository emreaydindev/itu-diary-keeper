package com.emreaydindev.itudiary.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.emreaydindev.itudiary.itu.auth.Identity
import com.emreaydindev.itudiary.resources.Res
import com.emreaydindev.itudiary.resources.cancel
import com.emreaydindev.itudiary.ui.theme.Ink
import org.jetbrains.compose.resources.stringResource

@Composable
fun IdentityDialog(title: String, options: List<Identity>, onPick: (Identity) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEach { option ->
                    Glass(onClick = { onPick(option) }, padding = PaddingValues(14.dp)) {
                        Text(option.programme.ifEmpty { option.studentNo }, style = MaterialTheme.typography.titleMedium, color = Ink.Text)
                        Text(
                            listOf(option.studentNo, option.level, option.status).filter { it.isNotEmpty() }.joinToString(", "),
                            style = MaterialTheme.typography.bodySmall, color = Ink.Soft,
                        )
                    }
                }
            }
        },
        confirmButton = { DialogAction(stringResource(Res.string.cancel), Ink.Soft, onDismiss) },
    )
}
