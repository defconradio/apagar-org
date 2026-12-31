package org.apagar.shared.presentation.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.apagar.shared.domain.model.BackendPreference
import org.apagar.shared.domain.model.BrowserBackends
import org.apagar.shared.domain.model.BrowserVariant
import org.apagar.shared.domain.model.InferenceBackend
import org.apagar.shared.presentation.ui.theme.HeroDeepBlue
import org.apagar.shared.presentation.ui.theme.HeroInk
import org.apagar.shared.presentation.ui.theme.InkMuted
import kotlin.math.roundToInt

private const val BYTES_PER_MB = 1_000_000
private const val RATE_TENTHS = 10.0
private const val HALF_TURN_DEGREES = 180f

internal val InferenceBackend.browserLabel: String
    get() = if (this == InferenceBackend.WASM_CPU) "CPU" else "WebGPU"

internal fun BrowserVariant.fileSize(): String = "${bytes / BYTES_PER_MB} MB"

private fun BrowserVariant.description(): String = when {
    blockedReason != null -> blockedReason
    !cached -> "Descarga aparte · ${fileSize()}"
    decodeRate == null -> "Descargado · Sin medición"
    else -> "Descargado · ${(decodeRate * RATE_TENTHS).roundToInt() / RATE_TENTHS} tok/s"
}

@Suppress("FunctionNaming")
@Composable
internal fun BrowserBackendChoices(
    options: BrowserBackends,
    expanded: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
    onSelect: (BackendPreference) -> Unit,
) {
    val auto = options.preference == BackendPreference.AUTO
    Row(
        Modifier.padding(start = 34.dp).heightIn(min = 48.dp)
            .clickable(enabled, role = Role.Button, onClickLabel = "Elegir motor", onClick = onToggle)
            .padding(bottom = 6.dp)
            .background(HeroDeepBlue.copy(alpha = 0.09f), RoundedCornerShape(16.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "Motor: " + (if (auto) "Auto · " else "") + options.active.browserLabel,
            style = MaterialTheme.typography.labelLarge,
            color = if (enabled) HeroDeepBlue else InkMuted,
            maxLines = 1,
        )
        DropdownChevronIcon(Modifier.size(16.dp).rotate(if (expanded) HALF_TURN_DEGREES else 0f))
    }
    if (!expanded) return
    val recommended = options.resolve(BackendPreference.AUTO)?.backend?.browserLabel ?: return
    Column(
        Modifier.fillMaxWidth().selectableGroup()
            .background(HeroDeepBlue.copy(alpha = 0.05f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp),
    ) {
        BackendRow(
            "Automático · $recommended",
            "Usa lo instalado. Si ambos tienen mediciones, elige el más rápido.",
            auto, enabled,
        ) { onSelect(BackendPreference.AUTO) }
        BackendRow(
            "CPU", options.cpu.description(), options.preference == BackendPreference.CPU,
            enabled && options.cpu.blockedReason == null,
        ) { onSelect(BackendPreference.CPU) }
        BackendRow(
            "WebGPU", options.gpu.description(), options.preference == BackendPreference.WEBGPU,
            enabled && options.gpu.blockedReason == null,
        ) { onSelect(BackendPreference.WEBGPU) }
    }
}

@Suppress("FunctionNaming")
@Composable
internal fun BackendRow(title: String, detail: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected, enabled, Role.RadioButton, onClick = onClick)
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected, onClick = null, enabled = enabled,
            colors = RadioButtonDefaults.colors(selectedColor = HeroDeepBlue, unselectedColor = InkMuted),
        )
        Column {
            Text(title, color = if (enabled) HeroInk else InkMuted, fontWeight = FontWeight.Bold)
            Text(detail, color = InkMuted, style = MaterialTheme.typography.bodySmall)
        }
    }
}
