package com.emreaydindev.itudiary.ui.navigation

import androidx.compose.runtime.Composable

/** Android's back gesture. iOS has no counterpart; screens there use the back button. */
@Composable
expect fun SystemBack(enabled: Boolean, onBack: () -> Unit)
