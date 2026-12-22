package org.apagar.shared.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.apagar.shared.domain.model.LocalModelMenu
import org.apagar.shared.domain.model.ModelChoice
import org.apagar.shared.presentation.ui.theme.DiscountGreen
import org.apagar.shared.presentation.ui.theme.HeroCream
import org.apagar.shared.presentation.ui.theme.HeroIceBlue
import org.apagar.shared.presentation.ui.theme.HeroInk
import org.apagar.shared.presentation.ui.theme.InkMuted
import org.apagar.shared.presentation.ui.theme.StampRed

private const val MENU_MAX_HEIGHT_DP = 320
private const val MENU_MAX_WIDTH_DP = 380
private const val TRIGGER_CORNER_DP = 10
private const val STATE_DOT_DP = 8
private const val CARET_SIZE_DP = 6

/**
 * A collapsed model chooser.
 *
 * The list of models is behind a single row that shows what is running right now, so the chat is not
 * pushed down by a permanent list. Opening it reveals every model the app could run — including the
 * ones this device cannot, which appear disabled with the reason spelled out.
 */
@Suppress("FunctionNaming")
@Composable
internal fun ModelChooser(
    menu: LocalModelMenu,
    enabled: Boolean,
    onSelectModel: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (menu.isEmpty) return
    var isOpen by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        ModelChooserTrigger(
            headline = menu.headline,
            isOpen = isOpen,
            enabled = enabled,
            onClick = { isOpen = true },
        )
        DropdownMenu(
            expanded = isOpen,
            onDismissRequest = { isOpen = false },
            modifier = Modifier
                .widthIn(max = MENU_MAX_WIDTH_DP.dp)
                .heightIn(max = MENU_MAX_HEIGHT_DP.dp)
                .background(HeroCream),
        ) {
            Text(
                text = "MODELO EN EL DISPOSITIVO",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = InkMuted,
                modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
            )
            menu.choices.forEach { choice ->
                ModelChooserRow(
                    choice = choice,
                    isSelected = choice.id == menu.effectiveId,
                    onSelect = {
                        isOpen = false
                        onSelectModel(choice.id)
                    },
                )
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun ModelChooserTrigger(
    headline: ModelChoice?,
    isOpen: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val canRun = headline?.enabled == true
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(TRIGGER_CORNER_DP.dp),
        color = HeroIceBlue,
        border = BorderStroke(1.dp, HeroInk.copy(alpha = TRIGGER_BORDER_ALPHA)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            StatusDot(color = if (canRun) DiscountGreen else StampRed)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = headline?.displayName ?: NO_MODEL_RUNNING,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = HeroInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    // When nothing can run, the trigger carries the reason itself, so the user does
                    // not have to open the menu to learn why the feature is unavailable.
                    text = headline?.blockedReason ?: headline?.subtitle ?: CHOOSER_HINT,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = if (canRun) InkMuted else StampRed,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Caret(isOpen = isOpen)
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun ModelChooserRow(
    choice: ModelChoice,
    isSelected: Boolean,
    onSelect: () -> Unit,
) {
    DropdownMenuItem(
        text = { ModelChooserRowText(choice = choice, isSelected = isSelected) },
        onClick = onSelect,
        enabled = choice.enabled,
        modifier = Modifier.semantics { if (!choice.enabled) disabled() },
    )
}

@Suppress("FunctionNaming")
@Composable
private fun ModelChooserRowText(
    choice: ModelChoice,
    isSelected: Boolean,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        StatusDot(
            color = when {
                !choice.enabled -> StampRed
                isSelected -> DiscountGreen
                else -> HeroInk.copy(alpha = DOT_IDLE_ALPHA)
            },
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = choice.displayName,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                // A disabled row is greyed rather than hidden, so it still reads as a model that
                // exists but cannot run here.
                color = if (choice.enabled) HeroInk else InkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = choice.blockedReason ?: choice.subtitle,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = if (choice.enabled) InkMuted else StampRed,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun StatusDot(color: androidx.compose.ui.graphics.Color) {
    Box(
        modifier = Modifier
            .size(STATE_DOT_DP.dp)
            .clip(CircleShape)
            .background(color),
    )
}

/** A small downward triangle, drawn rather than imported so no icon dependency is needed. */
@Suppress("FunctionNaming")
@Composable
private fun Caret(isOpen: Boolean) {
    Surface(
        modifier = Modifier.size(CARET_SIZE_DP.dp * 2),
        shape = CircleShape,
        color = HeroInk.copy(alpha = CARET_BACKGROUND_ALPHA),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = if (isOpen) "▴" else "▾",
                style = MaterialTheme.typography.labelSmall,
                color = HeroCream,
            )
        }
    }
}

private const val TRIGGER_BORDER_ALPHA = 0.25f
private const val DOT_IDLE_ALPHA = 0.25f
private const val CARET_BACKGROUND_ALPHA = 0.85f

private const val NO_MODEL_RUNNING = "Sin modelo"
private const val CHOOSER_HINT = "Toca para elegir modelo"
