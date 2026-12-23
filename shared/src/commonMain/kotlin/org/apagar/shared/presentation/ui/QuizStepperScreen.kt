package org.apagar.shared.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.apagar.shared.domain.model.ChildrenBracket
import org.apagar.shared.domain.model.CountryDebtProfile
import org.apagar.shared.domain.model.StealthOption
import org.apagar.shared.domain.model.WorkSector
import org.apagar.shared.presentation.DebtQuizUiState
import org.apagar.shared.presentation.DebtQuizViewModel
import org.apagar.shared.presentation.ui.theme.BabyBlue
import org.apagar.shared.presentation.ui.theme.HeroCream
import org.apagar.shared.presentation.ui.theme.HeroInk
import org.apagar.shared.presentation.ui.theme.InkMuted
import org.apagar.shared.resources.Res
import org.apagar.shared.resources.ar
import org.apagar.shared.resources.es
import org.apagar.shared.resources.us
import org.apagar.shared.resources.ve
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.painterResource

private const val CHEVRON_TURN = 90f
private const val MIN_BIRTH_YEAR = 1930
private const val MAX_BIRTH_YEAR = 2025

@Composable
fun QuizStepperScreen(
    uiState: DebtQuizUiState,
    stepIndex: Int,
    onSelectCountry: (CountryDebtProfile) -> Unit,
    onUpdateBirthYear: (Int) -> Unit,
    onSelectChildren: (ChildrenBracket) -> Unit,
    onSelectSector: (WorkSector) -> Unit,
    onSelectStealthOption: (StealthOption) -> Unit,
    onNext: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val totalSteps = DebtQuizViewModel.TOTAL_STEPS
    val progress = (stepIndex + 1).toFloat() / totalSteps.toFloat()
    val isLastStep = stepIndex == totalSteps - 1
    val canProceed = !isLastStep || uiState.selectedStealthOption != null

    BoxWithConstraints(modifier = modifier) {
        val isMobileQuiz = maxWidth < 600.dp

        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(4.dp),
                color = HeroCream,
                trackColor = BabyBlue.copy(alpha = 0.55f)
            )

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .verticalScroll(key(stepIndex) { rememberScrollState() })
                    .padding(horizontal = if (isMobileQuiz) 16.dp else 32.dp)
                    .padding(top = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Column(modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth()) {
                    Text(
                        text = "PASO ${stepIndex + 1} DE $totalSteps",
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = HeroCream
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    when (stepIndex) {
                        0 -> CountryStep(countries = uiState.availableCountries, selected = uiState.selectedCountry, onSelect = onSelectCountry)
                        1 -> BirthYearStep(birthYear = uiState.birthYear, onUpdateBirthYear = onUpdateBirthYear)
                        2 -> ChildrenStep(selected = uiState.selectedChildren, onSelect = onSelectChildren)
                        3 -> WorkSectorStep(selected = uiState.selectedSector, onSelect = onSelectSector)
                        else -> StealthQuestionStep(questionEs = uiState.stealthQuestion.questionEs, options = uiState.stealthQuestion.options, selected = uiState.selectedStealthOption, onSelect = onSelectStealthOption)
                    }
                }
            }

            QuizNavigation(isLastStep, canProceed, onBack, onNext)
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun QuizNavigation(isLastStep: Boolean, canProceed: Boolean, onBack: () -> Unit, onNext: () -> Unit) {
    Row(
        modifier = Modifier.padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedIconButton(
            onClick = onBack,
            modifier = Modifier.size(48.dp).semantics { contentDescription = "Atrás" },
            border = BorderStroke(1.dp, HeroInk),
        ) {
            DropdownChevronIcon(Modifier.size(24.dp).rotate(CHEVRON_TURN))
        }
        if (isLastStep) {
            Button(
                onClick = onNext,
                enabled = canProceed,
                modifier = Modifier.heightIn(min = 48.dp),
                colors = ButtonDefaults.buttonColors(containerColor = HeroInk, contentColor = HeroCream),
            ) {
                Text("Emitir factura", fontWeight = FontWeight.Bold)
            }
        } else {
            FilledIconButton(
                onClick = onNext,
                modifier = Modifier.size(48.dp).semantics { contentDescription = "Siguiente" },
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = HeroInk),
            ) {
                DropdownChevronIcon(Modifier.size(24.dp).rotate(-CHEVRON_TURN), tint = HeroCream)
            }
        }
    }
}

@Composable
private fun ColumnScope.CountryStep(
    countries: List<CountryDebtProfile>,
    selected: CountryDebtProfile,
    onSelect: (CountryDebtProfile) -> Unit
) {
    Text(
        text = "País de origen",
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
        color = HeroCream
    )
    Spacer(modifier = Modifier.height(12.dp))
    Spacer(modifier = Modifier.height(8.dp))

    countries.forEach { country ->
        SelectableOptionCard(
            title = country.nameEs,
            subtitle = null,
            selected = country.code == selected.code,
            onClick = { onSelect(country) },
            leadingContent = { CountryBadge(country.code) }
        )
        Spacer(modifier = Modifier.height(10.dp))
    }
}

@Composable
private fun ColumnScope.BirthYearStep(
    birthYear: Int,
    onUpdateBirthYear: (Int) -> Unit
) {
    val estimatedAge = (2026 - birthYear).coerceAtLeast(0)

    Text(
        text = "¿En qué año nació?",
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
        color = HeroCream
    )
    Spacer(modifier = Modifier.height(12.dp))

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = HeroCream),
        border = BorderStroke(1.dp, HeroInk)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = birthYear.toString(),
                style = MaterialTheme.typography.displaySmall,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.ExtraBold,
                color = HeroInk
            )
            Text(
                text = "Edad estimada en 2026: $estimatedAge años",
                style = MaterialTheme.typography.bodyMedium,
                color = InkMuted
            )
            Spacer(modifier = Modifier.height(16.dp))
            Slider(
                value = birthYear.toFloat(),
                onValueChange = { onUpdateBirthYear(it.roundToInt()) },
                valueRange = MIN_BIRTH_YEAR.toFloat()..MAX_BIRTH_YEAR.toFloat(),
                colors = SliderDefaults.colors(
                    thumbColor = HeroInk,
                    activeTrackColor = HeroInk,
                    inactiveTrackColor = BabyBlue.copy(alpha = 0.45f)
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                OutlinedIconButton(
                    onClick = { onUpdateBirthYear(birthYear - 1) },
                    enabled = birthYear > MIN_BIRTH_YEAR,
                    modifier = Modifier.size(48.dp).semantics { contentDescription = "Restar un año" },
                ) {
                    Text("−", style = MaterialTheme.typography.titleLarge)
                }
                OutlinedIconButton(
                    onClick = { onUpdateBirthYear(birthYear + 1) },
                    enabled = birthYear < MAX_BIRTH_YEAR,
                    modifier = Modifier.size(48.dp).semantics { contentDescription = "Sumar un año" },
                ) {
                    Text("+", style = MaterialTheme.typography.titleLarge)
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.ChildrenStep(
    selected: ChildrenBracket,
    onSelect: (ChildrenBracket) -> Unit
) {
    Text(
        text = "¿Cuántos hijos tiene?",
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
        color = HeroCream
    )
    Spacer(modifier = Modifier.height(12.dp))
    Spacer(modifier = Modifier.height(8.dp))

    ChildrenBracket.entries.forEach { bracket ->
        SelectableOptionCard(
            title = bracket.labelEs,
            subtitle = null,
            selected = bracket == selected,
            onClick = { onSelect(bracket) }
        )
        Spacer(modifier = Modifier.height(10.dp))
    }
}

@Composable
private fun ColumnScope.WorkSectorStep(
    selected: WorkSector,
    onSelect: (WorkSector) -> Unit
) {
    Text(
        text = "¿En qué sector se desempeña?",
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
        color = HeroCream
    )
    Spacer(modifier = Modifier.height(12.dp))

    WorkSector.entries.forEach { sector ->
        SelectableOptionCard(
            title = sector.labelEs,
            subtitle = null,
            selected = sector == selected,
            onClick = { onSelect(sector) }
        )
        Spacer(modifier = Modifier.height(10.dp))
    }
}

@Composable
private fun ColumnScope.StealthQuestionStep(
    questionEs: String,
    options: List<StealthOption>,
    selected: StealthOption?,
    onSelect: (StealthOption) -> Unit
) {
    Text(
        text = "Pregunta final de perfil ciudadano",
        style = MaterialTheme.typography.labelMedium,
        fontFamily = FontFamily.Monospace,
        color = HeroCream
    )
    Spacer(modifier = Modifier.height(6.dp))
    Text(
        text = questionEs,
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
        color = HeroCream
    )
    Spacer(modifier = Modifier.height(12.dp))

    options.forEach { option ->
        SelectableOptionCard(
            title = option.textEs,
            subtitle = null,
            selected = selected?.id == option.id,
            onClick = { onSelect(option) }
        )
        Spacer(modifier = Modifier.height(10.dp))
    }
}

@Composable
private fun SelectableOptionCard(
    title: String,
    subtitle: String?,
    selected: Boolean,
    onClick: () -> Unit,
    leadingContent: (@Composable () -> Unit)? = null
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = HeroCream,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) HeroInk else HeroInk.copy(alpha = 0.22f)),
        shadowElevation = if (selected) 2.dp else 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            leadingContent?.invoke()
            Column(modifier = Modifier.padding(start = 8.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    color = HeroInk
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = if (selected) HeroCream.copy(alpha = 0.82f) else InkMuted
                    )
                }
            }
        }
    }
}

@Composable
private fun CountryBadge(countryCode: String) {
    val flagPainter = when (countryCode) {
        "VE" -> painterResource(Res.drawable.ve)
        "AR" -> painterResource(Res.drawable.ar)
        "US" -> painterResource(Res.drawable.us)
        "ES" -> painterResource(Res.drawable.es)
        else -> painterResource(Res.drawable.ve)
    }

    Row(
        modifier = Modifier.padding(end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        BoxWithConstraints {
            val isMobileFlag = maxWidth < 600.dp
            Image(
                painter = flagPainter,
                contentDescription = "$countryCode flag",
                modifier = Modifier
                    .width(if (isMobileFlag) 36.dp else 48.dp)
                    .height(if (isMobileFlag) 24.dp else 32.dp)
                    .clip(RoundedCornerShape(4.dp)),
                contentScale = ContentScale.Crop
            )
        }
        Text(
            text = countryCode,
            style = MaterialTheme.typography.labelMedium,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.ExtraBold,
            color = HeroCream
        )
    }
}
