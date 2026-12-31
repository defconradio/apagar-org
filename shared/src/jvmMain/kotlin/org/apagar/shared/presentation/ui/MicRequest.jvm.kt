package org.apagar.shared.presentation.ui

import androidx.compose.runtime.Composable
import org.apagar.shared.domain.service.VoiceFile

@Composable
internal actual fun rememberVoiceFilePicker(onResult: (VoiceFile) -> Unit): () -> Unit = {}

@Composable
internal actual fun rememberMicRequest(onResult: (Boolean) -> Unit): () -> Unit = { onResult(false) }
