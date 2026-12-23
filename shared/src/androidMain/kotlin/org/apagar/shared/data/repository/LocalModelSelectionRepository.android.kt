package org.apagar.shared.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import org.apagar.shared.domain.model.LocalModelSelection
import org.apagar.shared.domain.repository.LocalModelSelectionRepository as SelectionRepository

/** DataStore for the user's model choice, scoped to the app's private storage. */
private val Context.modelSelectionStore: DataStore<Preferences> by preferencesDataStore(
    name = "apagar_local_model_selection",
)

/**
 * Persists the user's choice of on-device model.
 *
 * The choice has to survive a restart: re-downloading a multi-gigabyte model because a preference
 * was lost would waste the user's data allowance and storage.
 */
class LocalModelSelectionRepository(
    private val context: Context,
) : SelectionRepository {

    override suspend fun load(): LocalModelSelection? {
        val stored = context.modelSelectionStore.data.first()[MODEL_ID_KEY]
        return stored?.let { LocalModelSelection(modelId = it) }
    }

    override suspend fun save(selection: LocalModelSelection) {
        context.modelSelectionStore.edit { preferences ->
            val id = selection.modelId
            if (id.isNullOrBlank()) {
                preferences.remove(MODEL_ID_KEY)
            } else {
                preferences[MODEL_ID_KEY] = id
            }
        }
    }

    private companion object {
        /** Key under which the chosen model id is stored. */
        val MODEL_ID_KEY = stringPreferencesKey("model_id")
    }
}
