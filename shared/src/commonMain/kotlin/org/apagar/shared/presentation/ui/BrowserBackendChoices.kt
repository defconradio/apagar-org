package org.apagar.shared.presentation.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import org.apagar.shared.domain.model.ModelFamily
import org.apagar.shared.domain.model.downloadLabel
import org.apagar.shared.domain.model.downloadSize
import org.apagar.shared.presentation.LocalInferenceUiState
import org.apagar.shared.presentation.ui.theme.HeroDeepBlue
import org.apagar.shared.presentation.ui.theme.HeroInk
import org.apagar.shared.presentation.ui.theme.InkMuted
import kotlin.math.roundToInt

private const val RATE_TENTHS = 10.0
private const val HALF_TURN_DEGREES = 180f

internal val InferenceBackend.runtimeLabel: String
    get() = when (this) {
        InferenceBackend.LLAMA_CPU -> "CPU · llama.cpp"
        InferenceBackend.GEMMA_LITERT -> "LiteRT-LM"
        InferenceBackend.WASM_CPU -> "CPU"
        InferenceBackend.WEBGPU -> "WebGPU"
        else -> name
    }

internal fun BrowserVariant.fileSize(): String = downloadSize(bytes)

private fun BrowserVariant.description(): String = blockedReason ?: buildString {
    append(downloadLabel(bytes, cached))
    if (cached && decodeRate != null) {
        val rate = ((decodeRate * RATE_TENTHS).roundToInt() / RATE_TENTHS).toString().replace('.', ',')
        append(" · $rate tok/s")
    }
}

@Suppress("FunctionNaming")
@Composable
internal fun ModelFamily.VariantChoices(
    state: LocalInferenceUiState,
    actions: LocalInferenceActions,
    expanded: Boolean,
    onDismiss: () -> Unit,
    onToggle: () -> Unit,
) {
    val current = current(state.selectedModelId)
    val enabled = !state.isBusy && !state.isPreparing
    VariantToggle(label(current.edition?.runtime), expanded, enabled, onToggle)
    if (!expanded) return
    Column(
        Modifier.fillMaxWidth().selectableGroup()
            .background(HeroDeepBlue.copy(alpha = 0.05f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp),
    ) {
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Estándar", Modifier.weight(1f), fontWeight = FontWeight.Bold, color = HeroInk)
            ModelRemoval(standard, state, actions, onDismiss)
        }
        if (standard.backends != null && standard.enabled) {
            StandardBackends(standard.backends, current == standard, enabled) { mode ->
                actions.onSelectBackend(standard.id, mode)
                onDismiss()
            }
        } else {
            BackendRow(
                standard.displayName, standard.blockedReason ?: standard.subtitle,
                current == standard, enabled && standard.enabled,
            ) {
                actions.onSelectModel(standard.id)
                onDismiss()
            }
        }
        CommunityChoices(this@VariantChoices, state, actions, onDismiss)
    }
}

private fun ModelFamily.label(edition: String?): String {
    val options = standard.backends
    return when {
        edition != null -> "Abliterated · $edition"
        options == null -> "Versión: Estándar"
        options.preference == BackendPreference.AUTO -> "Motor: Automático · ${options.active.runtimeLabel}"
        else -> "Motor: ${options.active.runtimeLabel}"
    }
}

@Suppress("FunctionNaming")
@Composable
private fun VariantToggle(label: String, expanded: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.padding(start = 34.dp).heightIn(min = 48.dp)
            .clickable(enabled, role = Role.Button, onClickLabel = "Elegir motor o versión", onClick = onToggle)
            .padding(bottom = 6.dp)
            .background(HeroDeepBlue.copy(alpha = 0.09f), RoundedCornerShape(16.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            modifier = Modifier.weight(1f, fill = false),
            style = MaterialTheme.typography.labelLarge,
            color = if (enabled) HeroDeepBlue else InkMuted,
        )
        DropdownChevronIcon(Modifier.size(16.dp).rotate(if (expanded) HALF_TURN_DEGREES else 0f))
    }
}

@Suppress("FunctionNaming")
@Composable
private fun StandardBackends(
    options: BrowserBackends,
    standard: Boolean,
    enabled: Boolean,
    onSelect: (BackendPreference) -> Unit,
) {
    val recommended = options.resolve(BackendPreference.AUTO)?.backend?.runtimeLabel ?: return
    val selected = options.preference.takeIf { standard }
    val android = options.gpu.backend == InferenceBackend.GEMMA_LITERT
    val alternative = if (android) BackendPreference.LITERT else BackendPreference.WEBGPU
    BackendRow(
        "Automático · $recommended",
        if (android) "Prioriza el modelo descargado. Si tienes ambos, usa LiteRT-LM."
        else "Prioriza el modelo descargado. Si se midieron ambos, usa el más rápido.",
        selected == BackendPreference.AUTO, enabled,
    ) { onSelect(BackendPreference.AUTO) }
    BackendRow(
        options.cpu.backend.runtimeLabel, options.cpu.description(), selected == BackendPreference.CPU,
        enabled && options.cpu.blockedReason == null,
    ) { onSelect(BackendPreference.CPU) }
    BackendRow(
        options.gpu.backend.runtimeLabel, options.gpu.description(), selected == alternative,
        enabled && options.gpu.blockedReason == null,
    ) { onSelect(alternative) }
}

@Suppress("FunctionNaming")
@Composable
private fun CommunityChoices(
    family: ModelFamily,
    state: LocalInferenceUiState,
    actions: LocalInferenceActions,
    onDismiss: () -> Unit,
) {
    if (family.editions.isEmpty()) return
    Text("Abliterated · Experimental", fontWeight = FontWeight.Bold, color = HeroInk)
    Text(
        "Versiones de la comunidad con menos restricciones. Pueden dar respuestas inseguras. " +
            "Cambiar de versión inicia otro chat.",
        style = MaterialTheme.typography.bodySmall,
        color = InkMuted,
    )
    family.editions.forEach { choice ->
        val edition = checkNotNull(choice.edition)
        val detail = choice.blockedReason ?: choice.subtitle
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                BackendRow(
                    "${edition.runtime} · ${edition.publisher}", detail, state.selectedModelId == choice.id,
                    choice.enabled && !state.isBusy && !state.isPreparing,
                ) {
                    actions.onSelectModel(choice.id)
                    onDismiss()
                }
            }
            ModelRemoval(choice, state, actions, onDismiss)
        }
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
