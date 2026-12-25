package org.apagar.shared.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner

/**
 * Owns a child [ViewModelStoreOwner] that scopes the local-inference chat
 * ViewModel to the app root rather than the navigation destination. The child
 * store is created lazily — no engine or model is touched until a composable
 * actually requests the chat ViewModel — and survives leaving and re-entering
 * the AI route, so a warmed runtime, downloads and conversation stay resident
 * for the session. Switching account, deleting it or a memory trim while the
 * chat is hidden releases the store, which clears (and closes) the child
 * ViewModel so the next open rebuilds a fresh runtime lifecycle.
 */
class LocalInferenceSession : ViewModel() {

    private class ChatOwner : ViewModelStoreOwner {
        override val viewModelStore = ViewModelStore()
    }

    private var owner = ChatOwner()
    private var account: String? = null
    private var visibleChats = 0

    internal fun ownerFor(accountId: String?): ViewModelStoreOwner {
        if (account != accountId) {
            release()
            account = accountId
        }
        return owner
    }

    internal fun enterChat() {
        visibleChats++
    }

    internal fun leaveChat() {
        visibleChats--
    }

    /** Releases the retained chat only while no AI screen is visible. */
    fun trimIfHidden() {
        if (visibleChats == 0) release()
    }

    private fun release() {
        owner.viewModelStore.clear()
        owner = ChatOwner()
    }

    override fun onCleared() {
        owner.viewModelStore.clear()
    }
}
