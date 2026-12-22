package org.apagar.shared.domain.repository

import org.apagar.shared.domain.model.LocalModelSelection

/**
 * Persistence seam for the user's choice of on-device model.
 *
 * The domain layer depends only on this interface, so it stays pure Kotlin and platform-portable.
 */
interface LocalModelSelectionRepository {

    /** Returns the stored selection, or null when the user has never chosen one. */
    suspend fun load(): LocalModelSelection?

    /** Stores [selection] as the user's choice. */
    suspend fun save(selection: LocalModelSelection)
}
