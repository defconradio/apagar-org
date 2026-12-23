package org.apagar.shared.presentation.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.apagar.shared.domain.model.DeviceSupport
import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.presentation.LocalInferenceUiState
import org.apagar.shared.presentation.ModelFileAction
import org.apagar.shared.presentation.ui.theme.HeroCream
import org.apagar.shared.presentation.ui.theme.HeroIceBlue
import org.apagar.shared.presentation.ui.theme.HeroInk
import org.apagar.shared.presentation.ui.theme.InkMuted
import org.apagar.shared.presentation.ui.theme.PaperVariant
import kotlin.math.roundToInt

private const val ACTION_CORNER_DP = 10
private const val PERCENT_SCALE = 100

/**
 * The model chooser, and the actions that apply to the chosen model.
 *
 * The chooser is a single collapsed row showing what will answer; the action row appears only when
 * there is something to do — a model to fetch, one to remove, or a download in progress.
 */
@Suppress("FunctionNaming")
@Composable
internal fun ModelSection(
    uiState: LocalInferenceUiState,
    actions: LocalInferenceActions,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ModelChooser(
            menu = uiState.modelMenu,
            enabled = !uiState.isRunning && !uiState.isDownloading,
            onSelectModel = actions.onSelectModel,
        )
        ModelActionRow(
            uiState = uiState,
            actions = actions,
        )
    }
}

/**
 * The action that applies to the chosen model: fetch it, remove it, or wait for a download.
 *
 * The explanation of *why* a model cannot run lives on its chooser row, so this stays a single
 * actionable line instead of repeating the same paragraph.
 */
@Suppress("FunctionNaming")
@Composable
internal fun ModelActionRow(
    uiState: LocalInferenceUiState,
    actions: LocalInferenceActions,
) {
    val action = modelActionFor(uiState) ?: return
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(ACTION_CORNER_DP.dp),
        color = PaperVariant,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (action == ModelFileAction.DOWNLOAD && uiState.isDownloading) {
                DownloadProgressRow(progress = uiState.downloadProgress)
            } else {
                ModelActionButton(
                    text = labelFor(action),
                    isPrimary = action == ModelFileAction.DOWNLOAD,
                    onClick = {
                        when (action) {
                            ModelFileAction.DOWNLOAD -> actions.onDownloadModel()
                            ModelFileAction.DELETE -> actions.onDeleteModel()
                        }
                    },
                )
            }
        }
    }
}

/**
 * What the user can do with the model that is currently effective, or null when there is nothing
 * to offer.
 *
 * Only an app-owned model has a file to fetch or delete: Gemini Nano lives inside the system
 * service, so offering either button for it would do nothing. When the effective model is a file
 * that is not on disk yet, the action is the download; once it is, the action becomes the delete,
 * because it occupies a lot of storage the user may want back.
 */
private fun modelActionFor(uiState: LocalInferenceUiState): ModelFileAction? {
    val effective = uiState.modelMenu.effective
    val appOwned = effective?.isAppOwned == true
    return if (!appOwned) {
        null
    } else if (uiState.modelMenu.effectiveModelBytes != null) {
        ModelFileAction.DELETE
    } else {
        ModelFileAction.DOWNLOAD.takeIf { uiState.support.canDownload }
    }
}

private fun labelFor(action: ModelFileAction): String = when (action) {
    ModelFileAction.DOWNLOAD -> "Descargar modelo local"
    ModelFileAction.DELETE -> "Eliminar modelo local"
}

@Suppress("FunctionNaming")
@Composable
private fun ModelActionButton(
    text: String,
    isPrimary: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    val label: @Composable () -> Unit = {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
        )
    }
    if (isPrimary) {
        Button(
            onClick = onClick,
            shape = shape,
            colors = ButtonDefaults.buttonColors(
                containerColor = HeroInk,
                contentColor = HeroCream,
            ),
            content = { label() },
        )
    } else {
        OutlinedButton(
            onClick = onClick,
            shape = shape,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = HeroInk),
            content = { label() },
        )
    }
}

@Suppress("FunctionNaming")
@Composable
private fun DownloadProgressRow(progress: Float?) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        LinearProgressIndicator(
            progress = { progress ?: 0f },
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
            color = HeroInk,
            trackColor = HeroIceBlue,
        )
        Text(
            text = progress?.let { "Descargando… ${(it * PERCENT_SCALE).roundToInt()}%" }
                ?: "Descargando modelo local…",
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = InkMuted,
        )
    }
}
