package org.apagar.shared.presentation.ui

import androidx.compose.runtime.Immutable
import org.apagar.shared.domain.model.BackendPreference
import org.apagar.shared.domain.model.InferenceBackend
import org.apagar.shared.domain.service.VoiceLanguage
import org.apagar.shared.presentation.ChatDownloads
import org.apagar.shared.presentation.VoiceAction

/** Callbacks for [LocalInferenceScreen]. */
@Immutable
data class LocalInferenceActions(
    val onBack: () -> Unit,
    val onPromptChange: (String) -> Unit,
    val onRun: () -> Unit,
    val onSelectStarter: (String) -> Unit,
    val onStop: () -> Unit,
    val onClear: () -> Unit,
    val onDownloadModel: (includeVoice: Boolean) -> Unit,
    val onRetryModel: () -> Unit,
    val onDeleteModel: (String, InferenceBackend?) -> Unit,
    val onDismissNotice: () -> Unit,
    val onSelectModel: (String) -> Unit,
    val onSelectBackend: (String, BackendPreference) -> Unit,
    val onThinkingChange: (Boolean) -> Unit,
    val onSaveSettings: (String, Int?, VoiceLanguage?, Int?) -> Unit,
    val onVoice: (VoiceAction) -> Unit,
    val onVoiceLanguage: (VoiceLanguage) -> Unit,
    val downloads: ChatDownloads? = null,
)
