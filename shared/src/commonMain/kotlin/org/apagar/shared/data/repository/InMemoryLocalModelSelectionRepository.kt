package org.apagar.shared.data.repository

import org.apagar.shared.domain.model.LocalModelSelection
import org.apagar.shared.domain.repository.LocalModelSelectionRepository

/**
 * In-memory [LocalModelSelectionRepository] for targets without persistent storage and for tests.
 *
 * The choice lasts for the lifetime of the process only, which is acceptable on the platforms that
 * do not run an on-device model at all.
 */
class InMemoryLocalModelSelectionRepository : LocalModelSelectionRepository {

    private var stored: LocalModelSelection? = null

    override suspend fun load(): LocalModelSelection? = stored

    override suspend fun save(selection: LocalModelSelection) {
        stored = selection
    }
}
