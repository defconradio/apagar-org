package org.apagar.shared

import androidx.compose.runtime.Composable

/**
 * Web-only home affordances: inline links below the hero artwork and the floating
 * chat launcher overlay. Native builds leave this null.
 */
class WebHomeActions(
    val links: @Composable () -> Unit,
    val launcher: @Composable (onOpenAi: () -> Unit) -> Unit,
    val onDismissReceipt: () -> Unit,
    val replaceRoute: (String) -> Unit,
)
