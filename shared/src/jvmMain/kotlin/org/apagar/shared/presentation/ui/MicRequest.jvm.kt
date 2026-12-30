package org.apagar.shared.presentation.ui

import androidx.compose.runtime.Composable

@Composable
internal actual fun rememberMicRequest(onResult: (Boolean) -> Unit): () -> Unit = { onResult(false) }
