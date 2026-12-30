package org.apagar.shared.presentation.ui

import androidx.compose.runtime.Composable

// getUserMedia requests permission when the recording starts.
@Composable
internal actual fun rememberMicRequest(onResult: (Boolean) -> Unit): () -> Unit = { onResult(true) }
