package org.apagar.shared.presentation.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import org.apagar.shared.domain.model.CpuSettings
import org.apagar.shared.presentation.ui.theme.HeroCream
import org.apagar.shared.presentation.ui.theme.HeroInk
import org.apagar.shared.presentation.ui.theme.InkMuted

@Suppress("FunctionNaming")
@Composable
internal fun CpuPerformanceButton(
    settings: CpuSettings,
    busy: Boolean,
    showMetrics: Boolean,
    onMetricsChange: (Boolean) -> Unit,
    onThreadsChange: (Int) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    ChatIconButton(ChatGlyph.PERFORMANCE, "Rendimiento de CPU") { open = true }
    if (!open) return
    var choice by remember(settings) { mutableStateOf(settings.requested) }
    var stats by remember { mutableStateOf(showMetrics) }
    AlertDialog(
        onDismissRequest = { open = false },
        containerColor = HeroCream,
        title = { Text("Rendimiento de CPU") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("CPU (WASM) · ${settings.available} hilos detectados", color = HeroInk)
                Text(
                    when {
                        !settings.sharedMemory -> "Sin memoria compartida. Se usará un solo hilo."
                        busy -> "Espera a que termine la operación para cambiar los hilos."
                        else -> "Cambiar los hilos vuelve a cargar el modelo sin descargarlo."
                    },
                    modifier = Modifier.padding(vertical = 8.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = InkMuted,
                )
                Column(Modifier.selectableGroup()) {
                    for (count in listOf(0, 1, 2, 4)) {
                        val enabled = !busy && settings.supports(count)
                        val label = when (count) {
                            0 -> "Automático (${if (settings.sharedMemory) settings.automatic else 1})"
                            1 -> "1 hilo"
                            else -> "$count hilos"
                        }
                        Row(
                            Modifier.fillMaxWidth()
                                .selectable(choice == count, enabled, Role.RadioButton) { choice = count }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(choice == count, onClick = null, enabled = enabled)
                            Text(label, Modifier.padding(start = 12.dp), color = if (enabled) HeroInk else InkMuted)
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().toggleable(stats, role = Role.Switch) { stats = it },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Estadísticas avanzadas", Modifier.weight(1f))
                    Switch(stats, onCheckedChange = null)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onMetricsChange(stats)
                if (choice != settings.requested) onThreadsChange(choice)
                open = false
            }) { Text("Aplicar") }
        },
        dismissButton = { TextButton(onClick = { open = false }) { Text("Cancelar") } },
    )
}
