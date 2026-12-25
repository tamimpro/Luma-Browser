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

    fun onTapAddressBar(
        current: AddressBarState,
        activeTabUrl: String = current.displayUrl
    ): AddressBarState {
        return if (!current.isEditing) {
            current.copy(
                isEditing = true,
                displayUrl = activeTabUrl,
                editingText = activeTabUrl,
                selectAllPending = activeTabUrl.isNotEmpty(),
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

    /**
     * Only accept user text edits while in Editing state.
     * Prevents stray Android IME finishComposingText callbacks after submit from re-opening editing mode.
     */
    fun onUserTextChanged(current: AddressBarState, newText: String): AddressBarState {
        if (!current.isEditing) return current
        return current.copy(
            isEditing = true,
            editingText = newText,
            selectAllPending = false
        )
    }

    /**
     * Navigation commit, redirect, back, forward, or tab switch exits Editing state,
     * closes the keyboard, and displays the real active tab URL.
     */
    fun onNavigationCommitted(current: AddressBarState, newUrl: String): AddressBarState {
        return current.copy(
            isEditing = false,
            displayUrl = newUrl,
            editingText = newUrl,
            selectAllPending = false,
            requestFocusAndKeyboard = false
        )
    }

    /**
     * Homepage always shows placeholder text in Browsing state, never the last search words.
     */
    fun onHomepageShown(): AddressBarState {
        return AddressBarState(
            isEditing = false,
            displayUrl = "",
            editingText = "",
            selectAllPending = false,
            requestFocusAndKeyboard = false
        )
    }

    /**
     * Programmatic URL updates that should not disturb active typing (e.g. background metadata sync).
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
     * Opening a new blank tab shows the homepage calmly without autofocusing the URL bar
     * or popping up the keyboard until the user taps the search/URL field.
     */
    fun onExplicitNewBlankTab(current: AddressBarState): AddressBarState {
        return current.copy(
            isEditing = false,
            displayUrl = "",
            editingText = "",
            selectAllPending = false,
            requestFocusAndKeyboard = false
        )
    }
}
