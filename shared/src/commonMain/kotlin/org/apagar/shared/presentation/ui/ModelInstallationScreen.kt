package org.apagar.shared.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.apagar.shared.presentation.ModelSetupProgress
import org.apagar.shared.presentation.SetupStage
import org.apagar.shared.presentation.initializationPulse
import org.apagar.shared.presentation.ui.theme.HeroCream
import org.apagar.shared.presentation.ui.theme.HeroDeepBlue
import org.apagar.shared.presentation.ui.theme.HeroInk

@Suppress("FunctionNaming", "MagicNumber")
@Composable
internal fun ModelInstallationScreen(
    setup: ModelSetupProgress,
    modifier: Modifier = Modifier,
    cancelVoice: () -> Unit,
) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Surface(
            modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = HeroCream,
            contentColor = HeroInk,
            border = BorderStroke(2.dp, HeroInk),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("EN ESTE DISPOSITIVO", style = MaterialTheme.typography.labelMedium, color = HeroDeepBlue)
                Text(setup.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                SetupStatus(setup)
                when (setup.stage) {
                    SetupStage.DOWNLOAD -> DownloadProgress(setup.percent?.let { it / 100f })
                    SetupStage.VOICE -> DownloadProgress(1f)
                    SetupStage.CHECK, SetupStage.INITIALIZE -> Unit
                }
                if (setup.includeVoice) {
                    val percent = setup.percent.takeIf { setup.stage == SetupStage.VOICE }
                    VoiceInstallProgress(percent, cancelVoice)
                }
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun SetupStatus(setup: ModelSetupProgress) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (setup.stage == SetupStage.INITIALIZE) {
            val opacity by initializationPulse.collectAsState(initial = 1f)
            Box(Modifier.size(8.dp).drawBehind {
                drawCircle(HeroDeepBlue, alpha = opacity)
            })
        }
        Text(setup.label)
    }
}
