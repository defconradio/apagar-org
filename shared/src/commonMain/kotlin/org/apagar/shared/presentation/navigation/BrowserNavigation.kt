package org.apagar.shared.presentation.navigation

import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.toRoute
import org.apagar.shared.domain.service.replaceBrowserHistoryState

/** Mirrors the revealed destination into the browser URL after a programmatic pop. */
internal fun NavHostController.syncBrowserRoute() {
    val route = when {
        currentDestination?.hasRoute<AppDestination.Quiz>() == true ->
            AppDestination.Quiz.browserPath()
        currentDestination?.hasRoute<AppDestination.Invoice>() == true ->
            currentBackStackEntry?.toRoute<AppDestination.Invoice>()?.browserPath().orEmpty()
        else -> ""
    }
    replaceBrowserHistoryState(route)
}
