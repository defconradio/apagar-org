package org.apagar.shared

import org.apagar.shared.domain.model.DeviceSupport
import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.domain.model.LocalModelChooser
import org.apagar.shared.domain.model.LocalModelMenu
import org.apagar.shared.presentation.LocalInferenceUiState
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LocalInferenceUiStateTest {
    @Test
    fun platformModelCanDownloadButCannotBeDeleted() {
        val support = DeviceSupport(EngineAvailability.DOWNLOADABLE, "Nano", canDownload = true)
        val state = LocalInferenceUiState(support = support, modelMenu = LocalModelChooser.platformMenu(support))
        assertTrue(state.canDownload)
        assertFalse(state.canChat)
        assertFalse(state.canStartDeletion)
        assertFalse(state.copy(isDownloading = true).canDownload)
        assertFalse(state.copy(isSwitching = true).canDownload)
    }

    @Test
    fun installedFileAllowsChatUntilModelChanges() {
        val model = LocalModelChooser.choices(Long.MAX_VALUE).first()
        val menu = LocalModelMenu(listOf(model), model.id, effectiveModelBytes = 100L)
        val state = LocalInferenceUiState(DeviceSupport(EngineAvailability.AVAILABLE, ""), modelMenu = menu)
        assertTrue(state.canChat)
        assertTrue(state.canStartDeletion)
        val deleting = state.copy(isDownloading = true)
        assertTrue(deleting.hasDownloadedModel)
        assertFalse(deleting.canStartDeletion)
        assertFalse(state.canDownload)
        assertFalse(state.copy(isSwitching = true).canChat)
        assertFalse(state.copy(isDownloading = true).canChat)
    }
}
