package org.apagar.shared.presentation.ui.theme

import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * Single app-wide outlined text-field style: no container fill so the field sits flush on the
 * cream card, HeroInk text/label/cursor, and HeroInk borders (slightly softer when unfocused).
 */
@Suppress("FunctionNaming")
@Composable
fun appTextFieldColors(): TextFieldColors = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = Color.Transparent,
    unfocusedContainerColor = Color.Transparent,
    focusedTextColor = HeroInk,
    unfocusedTextColor = HeroInk,
    errorTextColor = HeroInk,
    disabledTextColor = InkMuted,
    focusedLabelColor = HeroInk,
    unfocusedLabelColor = HeroInk,
    focusedPlaceholderColor = InkMuted,
    unfocusedPlaceholderColor = InkMuted,
    focusedSupportingTextColor = InkMuted,
    unfocusedSupportingTextColor = InkMuted,
    focusedBorderColor = HeroInk,
    unfocusedBorderColor = HeroInk.copy(alpha = 0.75f),
    cursorColor = HeroInk,
)
