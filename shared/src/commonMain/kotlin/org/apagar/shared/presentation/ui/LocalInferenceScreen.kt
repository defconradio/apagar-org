package org.apagar.shared.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.presentation.LocalInferenceUiState
import org.apagar.shared.presentation.ui.theme.HeroCream
import org.apagar.shared.presentation.ui.theme.HeroInk
import org.apagar.shared.presentation.ui.theme.InkMuted
import org.apagar.shared.presentation.ui.theme.PaperVariant
import org.apagar.shared.presentation.ui.theme.StampRed

@Suppress("FunctionNaming")
@Composable
fun LocalInferenceScreen(
    uiState: LocalInferenceUiState,
    onPromptChange: (String) -> Unit,
    onRun: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = "Gemini Nano en el dispositivo",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = HeroInk,
        )
        StatusCard(availability = uiState.availability)

        OutlinedTextField(
            value = uiState.prompt,
            onValueChange = onPromptChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Escribe tu problema") },
            minLines = 3,
            maxLines = 8,
        )

        Button(
            onClick = onRun,
            enabled = uiState.prompt.isNotBlank() && !uiState.isRunning,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(containerColor = HeroInk, contentColor = HeroCream),
        ) {
            Text(
                text = if (uiState.isRunning) "Procesando…" else "Ejecutar en el dispositivo",
                fontWeight = FontWeight.Bold,
            )
        }

        uiState.notice?.let { notice ->
            NoticeCard(message = notice)
        }

        uiState.output?.let { output ->
            OutputCard(output = output)
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun StatusCard(availability: EngineAvailability) {
    val (label, background) = when (availability) {
        EngineAvailability.AVAILABLE ->
            "Modelo local disponible" to PaperVariant
        EngineAvailability.DOWNLOADABLE ->
            "Modelo descargable: ábrelo en Chrome y permite la descarga" to PaperVariant
        EngineAvailability.DOWNLOADING ->
            "El modelo se está descargando" to PaperVariant
        EngineAvailability.UNAVAILABLE ->
            "Sin modelo Gemini Nano en este dispositivo" to HeroCream
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = background,
        border = BorderStroke(1.5.dp, HeroInk),
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(14.dp),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = HeroInk,
        )
    }
}

@Suppress("FunctionNaming")
@Composable
private fun NoticeCard(message: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = StampRed.copy(alpha = 0.12f),
        border = BorderStroke(1.5.dp, StampRed),
    ) {
        Text(
            text = message,
            modifier = Modifier.padding(14.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = StampRed,
        )
    }
}

@Suppress("FunctionNaming")
@Composable
private fun OutputCard(output: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = HeroCream),
        border = BorderStroke(1.5.dp, HeroInk),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Respuesta del modelo local",
                style = MaterialTheme.typography.labelSmall,
                color = InkMuted,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = output,
                style = MaterialTheme.typography.bodyMedium,
                color = HeroInk,
            )
        }
    }
}
