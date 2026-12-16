package com.example.profiles.utils

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * A snackbar message. [text] is a string resource, or a plurals resource when [quantity] is set.
 * [onAction] runs in the app scope, so Undo still works after the screen is closed.
 */
data class UiMessage(
    val text: Int,
    val args: List<Any> = emptyList(),
    val quantity: Int? = null,
    val action: Int? = null,
    val onAction: (suspend () -> Unit)? = null
)

/** ViewModels post messages here; MainActivity shows them as snackbars. */
class Messenger {
    private val _messages = MutableSharedFlow<UiMessage>(extraBufferCapacity = 8)
    val messages: SharedFlow<UiMessage> = _messages.asSharedFlow()

    fun show(message: UiMessage) {
        _messages.tryEmit(message)
    }
}
