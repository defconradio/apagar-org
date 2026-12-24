package org.apagar.shared.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.apagar.shared.domain.model.AccountStoreState
import org.apagar.shared.domain.model.SavedAccount
import org.apagar.shared.presentation.navigation.AppDestination
import org.apagar.shared.presentation.ui.theme.HeroCream
import org.apagar.shared.presentation.ui.theme.HeroDeepBlue
import org.apagar.shared.presentation.ui.theme.HeroInk
import org.apagar.shared.presentation.ui.theme.InkMuted
import org.apagar.shared.presentation.ui.theme.PaperVariant
import org.apagar.shared.presentation.ui.theme.StampRed

private const val DRAWER_WIDTH_DP = 300
private const val AVATAR_SIZE_DP = 40

/** Which navigation item is highlighted in the drawer. */
enum class DrawerSelection { HOME, CALCULATOR, AI }

data class AppDrawerActions(
    val onGoHome: () -> Unit,
    val onOpenCalculator: () -> Unit,
    val onOpenAiTest: () -> Unit,
    val onOpenSignIn: () -> Unit,
    val onSwitchAccount: (String) -> Unit,
    val onSignOut: () -> Unit,
    val onDeleteAccount: () -> Unit,
)

/** A single drawer navigation entry: a destination plus its (localized) label. */
private data class DrawerNavEntry(
    val destination: AppDestination,
    val label: String,
)

private val DrawerNavEntries = listOf(
    DrawerNavEntry(AppDestination.Home, "Inicio"),
    DrawerNavEntry(AppDestination.Quiz, "Calculadora de Deuda"),
    DrawerNavEntry(AppDestination.AiTest, "AI local"),
)

@Suppress("FunctionNaming")
@Composable
fun AppDrawerSheet(
    accountStore: AccountStoreState,
    selection: DrawerSelection,
    actions: AppDrawerActions,
    modifier: Modifier = Modifier,
) {
    val activeAccount = accountStore.accounts.find { it.userId == accountStore.activeUserId }
    val otherAccounts = accountStore.accounts.filterNot { it.userId == accountStore.activeUserId }

    ModalDrawerSheet(
        modifier = modifier.width(DRAWER_WIDTH_DP.dp),
        drawerContainerColor = HeroCream,
        drawerContentColor = HeroInk,
    ) {
        AppDrawerContent(
            activeAccount = activeAccount,
            otherAccounts = otherAccounts,
            selection = selection,
            actions = actions,
        )
    }
}

/**
 * Wraps the drawer body in a single [Column] emitter. This keeps [AppDrawerSheet] to one top-level
 * content source, satisfying Compose's "do not emit multiple pieces of content" rule.
 */
@Suppress("FunctionNaming")
@Composable
private fun AppDrawerContent(
    activeAccount: SavedAccount?,
    otherAccounts: List<SavedAccount>,
    selection: DrawerSelection,
    actions: AppDrawerActions,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        DrawerAccountCard(
            activeAccount = activeAccount,
            onOpenSignIn = actions.onOpenSignIn,
            onSignOut = actions.onSignOut,
        )
        if (otherAccounts.isNotEmpty()) {
            DrawerOtherAccounts(
                accounts = otherAccounts,
                onSwitchAccount = actions.onSwitchAccount,
            )
        }
        HorizontalDivider(color = HeroInk.copy(alpha = 0.2f))
        DrawerNavigationItems(selection = selection, actions = actions)
        if (activeAccount != null) {
            OutlinedButton(
                onClick = actions.onDeleteAccount,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, StampRed),
            ) {
                Text(
                    text = "Eliminar mis datos",
                    color = StampRed,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun DrawerAccountCard(
    activeAccount: SavedAccount?,
    onOpenSignIn: () -> Unit,
    onSignOut: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = PaperVariant,
        border = BorderStroke(1.5.dp, HeroInk),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    modifier = Modifier.size(AVATAR_SIZE_DP.dp),
                    shape = CircleShape,
                    color = if (activeAccount != null) HeroDeepBlue else HeroCream,
                    border = BorderStroke(1.5.dp, HeroInk),
                ) {
                    Column(
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        UserAccountIcon(
                            tint = if (activeAccount != null) HeroCream else HeroInk,
                            size = 22.dp,
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (activeAccount != null) "Cuenta activa" else "Invitado",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkMuted,
                    )
                    Text(
                        text = activeAccount?.email ?: "Inicia sesión con Google",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = HeroInk,
                    )
                }
            }
            DrawerAccountButtons(
                isSignedIn = activeAccount != null,
                onOpenSignIn = onOpenSignIn,
                onSignOut = onSignOut,
            )
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun DrawerAccountButtons(
    isSignedIn: Boolean,
    onOpenSignIn: () -> Unit,
    onSignOut: () -> Unit,
) {
    if (!isSignedIn) {
        Button(
            onClick = onOpenSignIn,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(containerColor = HeroInk, contentColor = HeroCream),
        ) {
            Text("Iniciar sesión", fontWeight = FontWeight.Bold)
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = onOpenSignIn,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, HeroInk),
            ) {
                Text("Otra cuenta", color = HeroInk, style = MaterialTheme.typography.labelMedium)
            }
            OutlinedButton(
                onClick = onSignOut,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, HeroInk),
            ) {
                Text(
                    text = "Salir",
                    color = HeroInk,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun DrawerOtherAccounts(
    accounts: List<SavedAccount>,
    onSwitchAccount: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "Cambiar cuenta",
            style = MaterialTheme.typography.labelSmall,
            color = InkMuted,
        )
        accounts.forEach { account ->
            OutlinedButton(
                onClick = { onSwitchAccount(account.userId) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, HeroInk.copy(alpha = 0.35f)),
            ) {
                Text(account.email, color = HeroInk, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun DrawerNavigationItems(
    selection: DrawerSelection,
    actions: AppDrawerActions,
) {
    val itemColors = NavigationDrawerItemDefaults.colors(
        selectedContainerColor = HeroInk,
        selectedTextColor = HeroCream,
        unselectedContainerColor = Color.Transparent,
        unselectedTextColor = HeroInk,
    )
    DrawerNavEntries.forEachIndexed { index, entry ->
        NavigationDrawerItem(
            label = { Text(entry.label, fontWeight = FontWeight.Bold) },
            selected = selection.matches(entry.destination),
            onClick = { actions.navigate(entry.destination) },
            colors = itemColors,
            shape = RoundedCornerShape(10.dp),
        )
        if (index < DrawerNavEntries.lastIndex) {
            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}

private fun AppDrawerActions.navigate(destination: AppDestination) = when (destination) {
    AppDestination.Home -> onGoHome()
    AppDestination.Quiz -> onOpenCalculator()
    AppDestination.AiTest -> onOpenAiTest()
    is AppDestination.Invoice -> Unit
}

private fun DrawerSelection.matches(destination: AppDestination): Boolean = when (destination) {
    AppDestination.Home -> this == DrawerSelection.HOME
    AppDestination.Quiz -> this == DrawerSelection.CALCULATOR
    AppDestination.AiTest -> this == DrawerSelection.AI
    is AppDestination.Invoice -> false
}
