@file:Suppress("FunctionNaming")

package org.apagar.shared.presentation.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.apagar.shared.domain.model.downloadSize
import org.apagar.shared.domain.service.DownloadPlan
import org.apagar.shared.domain.service.ModelDownloadProgress
import org.apagar.shared.presentation.ChatDownloads
import org.apagar.shared.presentation.LocalInferenceUiState
import org.apagar.shared.presentation.ui.theme.HeroCream
import org.apagar.shared.presentation.ui.theme.HeroDeepBlue
import org.apagar.shared.presentation.ui.theme.InkMuted
import org.apagar.shared.presentation.ui.theme.StampRed

private const val FULL_PERCENT = 100f

@Composable
internal fun ModelDownloadsSetting(downloads: ChatDownloads, state: LocalInferenceUiState) {
    Text("Modelos locales", style = MaterialTheme.typography.titleSmall)
    val progress = state.batchProgress
    if (progress != null) {
        BatchProgress(progress, downloads)
        return
    }
    val plan by produceState<DownloadPlan?>(null, downloads, state.modelMenu) { value = downloads.preview() }
    val pending = plan ?: return
    var confirming by remember(pending) { mutableStateOf(false) }
    Text(downloadSummary(state, pending), style = MaterialTheme.typography.bodySmall, color = InkMuted)
    val enabled = !state.isBusy && !state.isPreparing
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TextButton(
            enabled = enabled && pending.canStart,
            onClick = { confirming = true },
        ) { Text("Descargar todos") }
        RemoveAllModels(state, downloads, enabled)
    }
    if (confirming) {
        ConfirmDownloads(pending, onDismiss = { confirming = false }) {
            confirming = false
            downloads.start(pending)
        }
    }
}

private fun downloadSummary(state: LocalInferenceUiState, pending: DownloadPlan) = when {
    state.isDeleting -> "Eliminando modelos…"
    state.modelMenu.choices.none { it.isAppOwned && it.enabled } -> "No hay modelos compatibles."
    pending.count == 0 -> "Todos los modelos compatibles están descargados."
    pending.availableBytes < 0 -> "No se pudo comprobar el espacio disponible."
    pending.estimatedCount != null && !pending.fits ->
        "Con el espacio actual caben ${pending.estimatedCount} de ${pending.count} archivos pendientes."
    !pending.fits -> "Espacio insuficiente. Faltan ${downloadSize(pending.remainingBytes - pending.availableBytes)}."
    else -> "Por descargar · ${downloadSize(pending.remainingBytes)}"
}

@Composable
private fun RemoveAllModels(state: LocalInferenceUiState, downloads: ChatDownloads, enabled: Boolean) {
    val files = state.modelMenu.installedFiles
    var confirming by remember(files) { mutableStateOf(false) }
    ChatIconButton(
        ChatGlyph.DELETE, "Eliminar todos los modelos descargados", StampRed, enabled && files.isNotEmpty(),
    ) {
        confirming = true
    }
    if (!confirming) return
    AlertDialog(
        onDismissRequest = { confirming = false },
        containerColor = HeroCream,
        title = { Text("¿Eliminar todos los modelos descargados?") },
        text = {
            Text(
                "Se eliminarán ${files.size} archivos de modelos de chat " +
                    "(${downloadSize(files.sumOf { it.bytes })} aprox.). " +
                    "Se conservarán Gemini Nano, TinyASR, el chat y tus ajustes. " +
                    "Para volver a usar los modelos tendrás que descargarlos de nuevo.",
                modifier = Modifier.verticalScroll(rememberScrollState()),
            )
        },
        confirmButton = {
            TextButton(onClick = { confirming = false; downloads.removeAll(files) }, enabled = enabled) {
                Text("Eliminar todos", color = StampRed)
            }
        },
        dismissButton = { TextButton(onClick = { confirming = false }) { Text("Cancelar") } },
    )
}

@Composable
private fun ConfirmDownloads(plan: DownloadPlan, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = HeroCream,
        title = { Text("¿Descargar todos los modelos?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Archivos pendientes: ${plan.count} · ${downloadSize(plan.remainingBytes)}")
                val label = if (plan.estimatedCount != null) "Cuota disponible estimada" else "Espacio disponible"
                Text("$label: ${downloadSize(plan.availableBytes)}")
                if (plan.estimatedCount != null && !plan.fits) {
                    Text(
                        "Se solicitará almacenamiento persistente. Con la cuota actual caben " +
                            "${plan.estimatedCount} de ${plan.count} archivos. Se descargarán tantos como sea " +
                            "posible, empezando por los más pequeños.",
                    )
                }
                Text("Se descargarán solo las versiones compatibles que faltan. Mantén abierto el chat.")
                if (plan.includesCommunity) Text("Incluye versiones experimentales Abliterated.")
                if (plan.includesMedGemma) {
                    Text("Incluye MedGemma 2 E4B.")
                    MedGemmaNotice()
                }
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Descargar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
internal fun BatchProgress(progress: ModelDownloadProgress, downloads: ChatDownloads, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val percent = progress.percent
            val status = when {
                progress.index == 0 -> "Comprobando espacio…"
                percent == null -> "Verificando ${progress.index} de ${progress.total}"
                else -> "Descargando ${progress.index} de ${progress.total} · $percent %"
            }
            Text(status, style = MaterialTheme.typography.labelMedium, color = HeroDeepBlue)
            if (progress.index > 0) Text(progress.name, style = MaterialTheme.typography.bodySmall)
            if (percent == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            else LinearProgressIndicator(progress = { percent / FULL_PERCENT }, modifier = Modifier.fillMaxWidth())
        }
        TextButton(onClick = { downloads.pause() }) { Text("Pausar") }
    }
}
