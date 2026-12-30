package org.apagar.shared.presentation.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable

@Composable
internal actual fun rememberMicRequest(onResult: (Boolean) -> Unit): () -> Unit {
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission(), onResult)
    return { permission.launch(Manifest.permission.RECORD_AUDIO) }
}
