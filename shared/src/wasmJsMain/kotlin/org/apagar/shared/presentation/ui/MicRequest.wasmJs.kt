@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package org.apagar.shared.presentation.ui

import androidx.compose.runtime.Composable
import org.apagar.shared.data.service.BrowserVoiceFile
import org.apagar.shared.domain.service.VoiceFile
import kotlin.js.JsAny
import kotlin.js.js

@Suppress("UnusedParameter")
private fun pickMedia(onFile: (JsAny) -> Unit): Unit = js(
    """(() => {
        const picker = document.createElement('input');
        picker.type = 'file';
        picker.accept = 'audio/*,video/*';
        picker.onchange = () => { if (picker.files.length) onFile(picker.files[0]); };
        picker.click();
    })()""",
)

@Composable
internal actual fun rememberVoiceFilePicker(onResult: (VoiceFile) -> Unit): () -> Unit =
    { pickMedia { onResult(BrowserVoiceFile(it)) } }

// getUserMedia requests permission when the recording starts.
@Composable
internal actual fun rememberMicRequest(onResult: (Boolean) -> Unit): () -> Unit = { onResult(true) }
