package org.apagar.shared.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.apagar.shared.presentation.LocalInferenceUiState
import org.apagar.shared.presentation.ui.theme.HeroCream
import org.apagar.shared.presentation.ui.theme.HeroInk

/** Callbacks for [LocalInferenceScreen]. */
@Immutable
data class LocalInferenceActions(
    val onPromptChange: (String) -> Unit,
    val onRun: () -> Unit,
    val onSelectStarter: (String) -> Unit,
    val onStop: () -> Unit,
    val onClear: () -> Unit,
    val onDownloadModel: () -> Unit,
    val onDeleteModel: () -> Unit,
    val onDismissNotice: () -> Unit,
    val onSelectModel: (String) -> Unit,
)

@Suppress("FunctionNaming")
@Composable
fun LocalInferenceScreen(
    uiState: LocalInferenceUiState,
    actions: LocalInferenceActions,
    modifier: Modifier = Modifier,
) {
    var showMetrics by rememberSaveable { mutableStateOf(false) }
    Box(modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
        Surface(
            modifier = Modifier.widthIn(max = 720.dp).fillMaxSize().padding(vertical = 8.dp),
            shape = RoundedCornerShape(20.dp),
            color = HeroCream,
            contentColor = HeroInk,
            border = BorderStroke(2.dp, HeroInk),
        ) {
            Column {
                ModelHeader(uiState, actions, showMetrics, onMetricsChange = { showMetrics = it })
                if (uiState.canChat || uiState.messages.isNotEmpty()) {
                    ChatMessageFeed(
                        messages = uiState.messages,
                        showMetrics = showMetrics,
                        onSelectStarter = actions.onSelectStarter,
                        modifier = Modifier.weight(1f),
                    )
                }
                uiState.notice?.let { NoticeBanner(it, actions.onDismissNotice) }
                if (uiState.canChat) {
                    ChatComposer(
                        uiState = uiState,
                        showMetrics = showMetrics,
                        onPromptChange = actions.onPromptChange,
                        onSend = actions.onRun,
                        onStop = actions.onStop,
                    )
                } else {
                    ModelSetup(
                        uiState, actions.onDownloadModel,
                        modifier = if (uiState.messages.isEmpty()) Modifier.weight(1f) else Modifier,
                    )
                }
            }
        }
    }
}
