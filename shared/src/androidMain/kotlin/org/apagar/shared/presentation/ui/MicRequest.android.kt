package org.apagar.shared.presentation.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import org.apagar.shared.data.service.AndroidVoiceFile
import org.apagar.shared.domain.service.VoiceFile

@Composable
internal actual fun rememberVoiceFilePicker(onResult: (VoiceFile) -> Unit): () -> Unit {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onResult(AndroidVoiceFile(uri))
    }
    return { picker.launch(arrayOf("audio/*", "video/*")) }
}

@Composable
internal actual fun rememberMicRequest(onResult: (Boolean) -> Unit): () -> Unit {
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission(), onResult)
    return { permission.launch(Manifest.permission.RECORD_AUDIO) }
}
