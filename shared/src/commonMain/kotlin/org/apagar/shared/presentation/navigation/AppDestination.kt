package org.apagar.shared.presentation.navigation

import kotlinx.serialization.Serializable

/**
 * Type-safe Navigation Compose routes backed by Kotlinx Serialization.
 */
@Serializable
sealed interface AppDestination {

    fun browserPath(): String = when (this) {
        Home -> "home"
        Quiz -> "quiz"
        AiTest -> "ai-test"
        is Invoice -> "invoice/$invoiceId"
    }

    @Serializable
    data object Home : AppDestination

    @Serializable
    data object Quiz : AppDestination

    @Serializable
    data object AiTest : AppDestination

    @Serializable
    data class Invoice(val invoiceId: String) : AppDestination
}
