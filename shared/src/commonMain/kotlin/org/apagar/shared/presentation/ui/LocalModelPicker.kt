package org.apagar.shared.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.apagar.shared.domain.model.LocalModelMenu
import org.apagar.shared.domain.model.LocalModelOption
import org.apagar.shared.presentation.ui.theme.DiscountGreen
import org.apagar.shared.presentation.ui.theme.HeroCream
import org.apagar.shared.presentation.ui.theme.HeroIceBlue
import org.apagar.shared.presentation.ui.theme.HeroInk
import org.apagar.shared.presentation.ui.theme.InkMuted
import org.apagar.shared.presentation.ui.theme.StampRed

private const val PICKER_CORNER_DP = 10
private const val PICKER_DOT_SIZE_DP = 8
private const val PICKER_SPACING_DP = 8

/**
 * Lets the user pick which on-device model runs the chat.
 *
 * Every option in the catalogue is listed with its size and RAM requirement, because the two
 * differ wildly and the user is the only one who knows how much storage and memory the device
 * really has left. The currently pinned option is marked; when nothing is pinned the device picks
 * the best option it can run and that is what the header says.
 */
@Suppress("FunctionNaming")
@Composable
internal fun ModelPickerSection(
    menu: LocalModelMenu,
    enabled: Boolean,
    onSelectModel: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (menu.isEmpty) return
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(PICKER_SPACING_DP.dp),
    ) {
        Text(
            text = "MODELO",
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            color = InkMuted,
        )
        menu.options.forEach { option ->
            ModelPickerRow(
                option = option,
                isSelected = option.id == menu.selectedId,
                // A model the device cannot hold is shown, but not offered: picking it would end
                // in a kill by the kernel halfway through the answer.
                enabled = enabled && menu.fits(option),
                onClick = { onSelectModel(option.id) },
            )
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun ModelPickerRow(
    option: LocalModelOption,
    isSelected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val fits = enabled || isSelected
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(PICKER_CORNER_DP.dp),
        color = if (isSelected) HeroIceBlue else HeroCream,
        border = BorderStroke(1.dp, if (isSelected) HeroInk else HeroInk.copy(alpha = 0.25f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PICKER_SPACING_DP.dp),
        ) {
            Surface(
                modifier = Modifier
                    .size(PICKER_DOT_SIZE_DP.dp)
                    .clip(CircleShape),
                color = if (isSelected) DiscountGreen else HeroInk.copy(alpha = 0.25f),
                shape = CircleShape,
            ) {}
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = option.displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = HeroInk,
                )
                Text(
                    text = modelSubtitle(option, fits),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = if (fits) InkMuted else StampRed,
                )
            }
        }
    }
}

/**
 * The subtitle of a picker row: the download size, the RAM the model needs, and a warning when
 * this device does not have that much.
 */
private fun modelSubtitle(option: LocalModelOption, fits: Boolean): String {
    val size = "${option.sizeMegabytes} MB · necesita ${ramGigabytes(option)} GB de RAM"
    return if (fits) size else "$size · no cabe en este dispositivo"
}

/** The RAM an option needs, in whole gigabytes, for the row subtitle. */
private fun ramGigabytes(option: LocalModelOption): Long =
    option.minTotalMemoryBytes / BYTES_PER_GIGABYTE

private const val BYTES_PER_GIGABYTE = 1024L * 1024L * 1024L
