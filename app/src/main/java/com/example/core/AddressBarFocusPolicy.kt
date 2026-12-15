package com.example.core

/**
 * Pure state machine governing address bar focus, keyboard popup, and URL select-all behavior.
 */
data class AddressBarState(
    val isEditing: Boolean = false,
    val displayUrl: String = "",
    val editingText: String = "",
    val selectAllPending: Boolean = false,
    val requestFocusAndKeyboard: Boolean = false
)

object AddressBarFocusPolicy {

    fun onTapAddressBar(current: AddressBarState): AddressBarState {
        return if (!current.isEditing) {
            current.copy(
                isEditing = true,
                editingText = current.displayUrl,
                selectAllPending = current.displayUrl.isNotEmpty(),
                requestFocusAndKeyboard = true
            )
        } else {
            // Second tap while already editing places cursor normally without re-selecting all.
            current.copy(
                selectAllPending = false,
                requestFocusAndKeyboard = true
            )
        }
    }

    fun onSelectionApplied(current: AddressBarState): AddressBarState {
        return current.copy(selectAllPending = false)
    }

    fun onUserTextChanged(current: AddressBarState, newText: String): AddressBarState {
        return current.copy(
            isEditing = true,
            editingText = newText,
            selectAllPending = false
        )
    }

    /**
     * Programmatic URL updates (e.g. redirects, page loads) must never reset text or selection while typing.
     */
    fun onProgrammaticUrlUpdate(current: AddressBarState, newUrl: String): AddressBarState {
        return if (current.isEditing) {
            current.copy(displayUrl = newUrl)
        } else {
            current.copy(displayUrl = newUrl, editingText = newUrl)
        }
    }

    fun onSubmitOrDismiss(current: AddressBarState): AddressBarState {
        return current.copy(
            isEditing = false,
            editingText = current.displayUrl,
            selectAllPending = false,
            requestFocusAndKeyboard = false
        )
    }

    /**
     * Opening a link in a new tab or group tab must never popup the address bar or keyboard.
     */
    fun onLinkOpenedInNewTab(current: AddressBarState): AddressBarState {
        return current.copy(
            isEditing = false,
            selectAllPending = false,
            requestFocusAndKeyboard = false
        )
    }

    /**
     * Tapping the explicit New Tab button for a blank homepage focuses the address bar.
     */
    fun onExplicitNewBlankTab(current: AddressBarState): AddressBarState {
        return current.copy(
            isEditing = true,
            displayUrl = "",
            editingText = "",
            selectAllPending = false,
            requestFocusAndKeyboard = true
        )
    }
}
