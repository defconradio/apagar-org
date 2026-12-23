package org.apagar.shared.presentation.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Kept in memory only while the dialog is open; passwords never enter saved instance state. */
internal class EmailFormState {
    var email by mutableStateOf("")
    var password by mutableStateOf("")
    var registering by mutableStateOf(false)
        private set

    fun selectMode(signUp: Boolean) {
        registering = signUp
        password = ""
    }
}
