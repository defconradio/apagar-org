package org.apagar.shared.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.apagar.shared.presentation.LocalInferenceUiState
import org.apagar.shared.presentation.VoiceAction
import org.apagar.shared.presentation.VoicePhase
import org.apagar.shared.presentation.setupProgress
import org.apagar.shared.presentation.ui.theme.HeroCream
import org.apagar.shared.presentation.ui.theme.HeroInk

@Suppress("FunctionNaming")
@Composable
fun LocalInferenceScreen(
    uiState: LocalInferenceUiState,
    actions: LocalInferenceActions,
    modifier: Modifier = Modifier,
) {
    var showMetrics by rememberSaveable { mutableStateOf(false) }
    val setup = uiState.setupProgress
    if (setup != null) {
        ModelInstallationScreen(setup, modifier) { actions.onVoice(VoiceAction.CANCEL) }
        return
    }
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
                uiState.batchProgress?.let { progress ->
                    actions.downloads?.let { BatchProgress(progress, it, Modifier.padding(horizontal = 16.dp)) }
                }
                if (uiState.canChat || uiState.messages.isNotEmpty()) {
                    ChatMessageFeed(
                        state = uiState,
                        showMetrics = showMetrics,
                        onSelectStarter = actions.onSelectStarter,
                        modifier = Modifier.weight(1f),
                    )
                }
                uiState.notice?.let { NoticeBanner(it, actions.onDismissNotice) }
                if (!uiState.canChat && uiState.batchProgress == null) {
                    ModelSetup(
                        uiState, actions,
                        modifier = if (uiState.messages.isEmpty()) Modifier.weight(1f) else Modifier,
                    )
                }
                StandaloneVoiceProgress(uiState, actions.onVoice)
                // Dictation is independent of the chat model; only sending needs the LLM.
                val canDictate = uiState.voice != null && uiState.canEdit
                if (uiState.canChat || canDictate) {
                    ChatComposer(uiState, showMetrics, actions)
                }
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun StandaloneVoiceProgress(state: LocalInferenceUiState, act: (VoiceAction) -> Unit) {
    val voice = state.voice ?: return
    if (voice.phase == VoicePhase.DELETING || (voice.fromMic && state.canChat)) {
        VoiceDialog(voice, act)
    } else if (voice.phase == VoicePhase.DOWNLOADING) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            VoiceInstallProgress(voice.progress) { act(VoiceAction.CANCEL) }
        }
    }
}
