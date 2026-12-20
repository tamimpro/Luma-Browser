package com.example.core

/**
 * Resolution of a system Back press in LumaBrowser, ordered strictly from highest
 * in-app priority (already-open exit dialog, fullscreen video/overlay, dialogs/sheets,
 * find bar, URL editing, panels, tab/page back) down to exiting the browser.
 */
enum class BackPressAction {
    DISMISS_EXIT_DIALOG,
    FULLSCREEN_BACK,
    DISMISS_MENU_SHEET,
    DISMISS_SHIELD_DIALOG,
    DISMISS_BLOCKED_POPUPS_DIALOG,
    DISMISS_UPDATE_DIALOG,
    DISMISS_ENTRY_UPDATE_PROMPT,
    DISMISS_CONTEXT_MENU,
    DISMISS_GROUP_EDITOR,
    DISMISS_MOVE_TAB_DIALOG,
    DISMISS_SHORTCUT_ACTIONS,
    DISMISS_SHORTCUT_DIALOG,
    DISMISS_WEB_PROMPT,
    DISMISS_SITE_PERMISSION,
    DISMISS_ADDON_INSTALL,
    CLOSE_FIND_BAR,
    DISMISS_ADDRESS_EDITING,
    CLOSE_PANEL,
    HANDLE_TAB_BACK,
    PROMPT_EXIT_CONFIRMATION,
    EXIT_IMMEDIATELY
}

data class BackPressContext(
    val confirmBeforeExit: Boolean = true,
    val isExitDialogVisible: Boolean = false,
    val isExiting: Boolean = false,
    val isFullscreen: Boolean = false,
    val showMenuSheet: Boolean = false,
    val showShieldDialog: Boolean = false,
    val showBlockedPopupsDialog: Boolean = false,
    val showUpdateDialog: Boolean = false,
    val hasEntryUpdatePrompt: Boolean = false,
    val hasContextMenu: Boolean = false,
    val hasEditingGroup: Boolean = false,
    val hasMovingTabDialog: Boolean = false,
    val hasShortcutActions: Boolean = false,
    val showShortcutDialog: Boolean = false,
    val hasWebPrompt: Boolean = false,
    val hasSitePermissionPrompt: Boolean = false,
    val hasAddonInstallPrompt: Boolean = false,
    val showFindBar: Boolean = false,
    val isAddressBarEditing: Boolean = false,
    val hasOpenPanel: Boolean = false,
    val hasActiveTab: Boolean = false,
    val isActiveTabHomepage: Boolean = true,
    val isActiveTabPopup: Boolean = false,
    val canActiveTabGoBack: Boolean = false,
    val isActiveTabFtp: Boolean = false,
    val totalTabCount: Int = 1
) {
    /**
     * Mirrors `BrowserViewModel.goBack()` tab-level handling so we prompt for exit
     * only when pressing Back has no in-app navigation target left.
     */
    val hasTabBackTarget: Boolean
        get() = hasActiveTab && (
            !isActiveTabHomepage ||
                isActiveTabFtp ||
                canActiveTabGoBack ||
                (isActiveTabPopup && totalTabCount > 1)
            )
}

/**
 * Pure policy deciding whether a Back press handles an in-app target,
 * opens the accidental-exit warning dialog, or exits immediately.
 */
object ExitProtectionPolicy {

    fun resolveBackAction(context: BackPressContext): BackPressAction = when {
        // Once exit is confirmed and in flight, never intercept or re-open the dialog.
        context.isExiting -> BackPressAction.EXIT_IMMEDIATELY

        // Repeated Back while the exit confirmation dialog is open cancels cleanly and stays in app.
        context.isExitDialogVisible -> BackPressAction.DISMISS_EXIT_DIALOG

        // Fullscreen playback & its in-player settings overlay always have top in-app priority.
        context.isFullscreen -> BackPressAction.FULLSCREEN_BACK

        // Modals, sheets, menus, and prompts close before any navigation or exit happens.
        context.showMenuSheet -> BackPressAction.DISMISS_MENU_SHEET
        context.showShieldDialog -> BackPressAction.DISMISS_SHIELD_DIALOG
        context.showBlockedPopupsDialog -> BackPressAction.DISMISS_BLOCKED_POPUPS_DIALOG
        context.showUpdateDialog -> BackPressAction.DISMISS_UPDATE_DIALOG
        context.hasEntryUpdatePrompt -> BackPressAction.DISMISS_ENTRY_UPDATE_PROMPT
        context.hasContextMenu -> BackPressAction.DISMISS_CONTEXT_MENU
        context.hasEditingGroup -> BackPressAction.DISMISS_GROUP_EDITOR
        context.hasMovingTabDialog -> BackPressAction.DISMISS_MOVE_TAB_DIALOG
        context.hasShortcutActions -> BackPressAction.DISMISS_SHORTCUT_ACTIONS
        context.showShortcutDialog -> BackPressAction.DISMISS_SHORTCUT_DIALOG
        context.hasWebPrompt -> BackPressAction.DISMISS_WEB_PROMPT
        context.hasSitePermissionPrompt -> BackPressAction.DISMISS_SITE_PERMISSION
        context.hasAddonInstallPrompt -> BackPressAction.DISMISS_ADDON_INSTALL

        // In-page overlays and editing states.
        context.showFindBar -> BackPressAction.CLOSE_FIND_BAR
        context.isAddressBarEditing -> BackPressAction.DISMISS_ADDRESS_EDITING

        // Secondary screens (Settings, Downloads, History, Bookmarks, Add-ons, About, QR).
        context.hasOpenPanel -> BackPressAction.CLOSE_PANEL

        // Active tab navigation (history, FTP parent, non-home -> home, popup tab -> previous tab).
        context.hasTabBackTarget -> BackPressAction.HANDLE_TAB_BACK

        // No in-app target remains: pressing Back would truly exit the browser.
        context.confirmBeforeExit -> BackPressAction.PROMPT_EXIT_CONFIRMATION
        else -> BackPressAction.EXIT_IMMEDIATELY
    }

    /**
     * Whether the root Compose BackHandler should be enabled for the current state.
     * When disabled (truly exiting with protection OFF, or already exiting), Android exits immediately.
     */
    fun shouldInterceptBack(context: BackPressContext): Boolean =
        resolveBackAction(context) != BackPressAction.EXIT_IMMEDIATELY
}
