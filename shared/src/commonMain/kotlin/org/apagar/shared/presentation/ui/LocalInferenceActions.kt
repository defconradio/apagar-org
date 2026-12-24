package org.apagar.shared.presentation.ui

import androidx.compose.runtime.Immutable

/** Callbacks for [LocalInferenceScreen]. */
@Immutable
data class LocalInferenceActions(
    val onBack: () -> Unit,
    val onPromptChange: (String) -> Unit,
    val onRun: () -> Unit,
    val onSelectStarter: (String) -> Unit,
    val onStop: () -> Unit,
    val onClear: () -> Unit,
    val onDownloadModel: () -> Unit,
    val onDeleteModel: () -> Unit,
    val onDismissNotice: () -> Unit,
    val onSelectModel: (String) -> Unit,
    val onCpuThreads: (Int) -> Unit,
    val onGlobalPrompt: (String) -> Unit,
)
