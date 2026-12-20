package com.example

import com.example.core.BackPressAction
import com.example.core.BackPressContext
import com.example.core.BrowserSettings
import com.example.core.ExitProtectionPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM unit tests for v1.0.13 accidental-exit protection and Back-handler priority order.
 */
class Round13ExitProtectionTest {

    @Test
    fun confirmBeforeExitDefaultsToTrue() {
        assertTrue(BrowserSettings().confirmBeforeExit)
    }

    @Test
    fun homepageWithNoHistoryPromptsWhenOnAndExitsWhenOff() {
        val homeContext = BackPressContext(
            confirmBeforeExit = true,
            hasActiveTab = true,
            isActiveTabHomepage = true,
            isActiveTabPopup = false,
            canActiveTabGoBack = false,
            totalTabCount = 1
        )
        assertEquals(
            BackPressAction.PROMPT_EXIT_CONFIRMATION,
            ExitProtectionPolicy.resolveBackAction(homeContext)
        )
        assertTrue(ExitProtectionPolicy.shouldInterceptBack(homeContext))

        val disabledContext = homeContext.copy(confirmBeforeExit = false)
        assertEquals(
            BackPressAction.EXIT_IMMEDIATELY,
            ExitProtectionPolicy.resolveBackAction(disabledContext)
        )
        assertFalse(ExitProtectionPolicy.shouldInterceptBack(disabledContext))
    }

    @Test
    fun noActiveTabPromptsWhenOnAndExitsWhenOff() {
        val ctx = BackPressContext(
            confirmBeforeExit = true,
            hasActiveTab = false,
            totalTabCount = 0
        )
        assertEquals(
            BackPressAction.PROMPT_EXIT_CONFIRMATION,
            ExitProtectionPolicy.resolveBackAction(ctx)
        )
        assertEquals(
            BackPressAction.EXIT_IMMEDIATELY,
            ExitProtectionPolicy.resolveBackAction(ctx.copy(confirmBeforeExit = false))
        )
    }

    @Test
    fun repeatedBackWhileDialogOpenDismissesSafelyAndNeverDoubleExits() {
        val dialogOpen = BackPressContext(
            confirmBeforeExit = true,
            isExitDialogVisible = true,
            isFullscreen = true,
            showMenuSheet = true,
            hasActiveTab = true,
            isActiveTabHomepage = true
        )
        assertEquals(
            BackPressAction.DISMISS_EXIT_DIALOG,
            ExitProtectionPolicy.resolveBackAction(dialogOpen)
        )
        assertTrue(ExitProtectionPolicy.shouldInterceptBack(dialogOpen))

        // Once Exit is confirmed and in flight, never intercept or re-open dialog.
        val exiting = dialogOpen.copy(isExiting = true)
        assertEquals(
            BackPressAction.EXIT_IMMEDIATELY,
            ExitProtectionPolicy.resolveBackAction(exiting)
        )
        assertFalse(ExitProtectionPolicy.shouldInterceptBack(exiting))
    }

    @Test
    fun webHistoryFtpAndNonHomeTabsNeverTriggerExitDialog() {
        // Active web page with history
        val withHistory = BackPressContext(
            confirmBeforeExit = true,
            hasActiveTab = true,
            isActiveTabHomepage = false,
            canActiveTabGoBack = true
        )
        assertEquals(
            BackPressAction.HANDLE_TAB_BACK,
            ExitProtectionPolicy.resolveBackAction(withHistory)
        )

        // Non-home page without history navigates back to homepage instead of exiting
        val nonHomeNoHistory = BackPressContext(
            confirmBeforeExit = true,
            hasActiveTab = true,
            isActiveTabHomepage = false,
            canActiveTabGoBack = false
        )
        assertEquals(
            BackPressAction.HANDLE_TAB_BACK,
            ExitProtectionPolicy.resolveBackAction(nonHomeNoHistory)
        )

        // FTP browser page navigates up or back to home instead of exiting
        val ftpPage = BackPressContext(
            confirmBeforeExit = true,
            hasActiveTab = true,
            isActiveTabHomepage = false,
            isActiveTabFtp = true
        )
        assertEquals(
            BackPressAction.HANDLE_TAB_BACK,
            ExitProtectionPolicy.resolveBackAction(ftpPage)
        )

        // Popup tab with parent tab available returns to previous tab
        val popupWithParent = BackPressContext(
            confirmBeforeExit = true,
            hasActiveTab = true,
            isActiveTabHomepage = true,
            isActiveTabPopup = true,
            totalTabCount = 2
        )
        assertEquals(
            BackPressAction.HANDLE_TAB_BACK,
            ExitProtectionPolicy.resolveBackAction(popupWithParent)
        )

        // Popup tab that is the only remaining tab on home truly exits -> prompt
        val solePopupOnHome = popupWithParent.copy(totalTabCount = 1)
        assertEquals(
            BackPressAction.PROMPT_EXIT_CONFIRMATION,
            ExitProtectionPolicy.resolveBackAction(solePopupOnHome)
        )
    }

    @Test
    fun fullscreenDialogsPopupsDownloadsAndPanelsAlwaysTakePriorityOverExit() {
        val baseHome = BackPressContext(
            confirmBeforeExit = true,
            hasActiveTab = true,
            isActiveTabHomepage = true,
            canActiveTabGoBack = false,
            totalTabCount = 1
        )

        // Fullscreen beats dialogs, panels, and exit prompt
        assertEquals(
            BackPressAction.FULLSCREEN_BACK,
            ExitProtectionPolicy.resolveBackAction(
                baseHome.copy(
                    isFullscreen = true,
                    showMenuSheet = true,
                    showBlockedPopupsDialog = true,
                    hasOpenPanel = true
                )
            )
        )

        // Modals, sheets, menus, popups, and prompts
        assertEquals(BackPressAction.DISMISS_MENU_SHEET, ExitProtectionPolicy.resolveBackAction(baseHome.copy(showMenuSheet = true)))
        assertEquals(BackPressAction.DISMISS_SHIELD_DIALOG, ExitProtectionPolicy.resolveBackAction(baseHome.copy(showShieldDialog = true)))
        assertEquals(BackPressAction.DISMISS_BLOCKED_POPUPS_DIALOG, ExitProtectionPolicy.resolveBackAction(baseHome.copy(showBlockedPopupsDialog = true)))
        assertEquals(BackPressAction.DISMISS_UPDATE_DIALOG, ExitProtectionPolicy.resolveBackAction(baseHome.copy(showUpdateDialog = true)))
        assertEquals(BackPressAction.DISMISS_ENTRY_UPDATE_PROMPT, ExitProtectionPolicy.resolveBackAction(baseHome.copy(hasEntryUpdatePrompt = true)))
        assertEquals(BackPressAction.DISMISS_CONTEXT_MENU, ExitProtectionPolicy.resolveBackAction(baseHome.copy(hasContextMenu = true)))
        assertEquals(BackPressAction.DISMISS_GROUP_EDITOR, ExitProtectionPolicy.resolveBackAction(baseHome.copy(hasEditingGroup = true)))
        assertEquals(BackPressAction.DISMISS_MOVE_TAB_DIALOG, ExitProtectionPolicy.resolveBackAction(baseHome.copy(hasMovingTabDialog = true)))
        assertEquals(BackPressAction.DISMISS_SHORTCUT_ACTIONS, ExitProtectionPolicy.resolveBackAction(baseHome.copy(hasShortcutActions = true)))
        assertEquals(BackPressAction.DISMISS_SHORTCUT_DIALOG, ExitProtectionPolicy.resolveBackAction(baseHome.copy(showShortcutDialog = true)))
        assertEquals(BackPressAction.DISMISS_WEB_PROMPT, ExitProtectionPolicy.resolveBackAction(baseHome.copy(hasWebPrompt = true)))
        assertEquals(BackPressAction.DISMISS_SITE_PERMISSION, ExitProtectionPolicy.resolveBackAction(baseHome.copy(hasSitePermissionPrompt = true)))
        assertEquals(BackPressAction.DISMISS_ADDON_INSTALL, ExitProtectionPolicy.resolveBackAction(baseHome.copy(hasAddonInstallPrompt = true)))

        // In-page editing & secondary panels (e.g., Downloads, Settings, History, Bookmarks)
        assertEquals(BackPressAction.CLOSE_FIND_BAR, ExitProtectionPolicy.resolveBackAction(baseHome.copy(showFindBar = true)))
        assertEquals(BackPressAction.DISMISS_ADDRESS_EDITING, ExitProtectionPolicy.resolveBackAction(baseHome.copy(isAddressBarEditing = true)))
        assertEquals(BackPressAction.CLOSE_PANEL, ExitProtectionPolicy.resolveBackAction(baseHome.copy(hasOpenPanel = true)))

        // Even with exit protection OFF, every in-app Back target still works normally
        assertEquals(
            BackPressAction.CLOSE_PANEL,
            ExitProtectionPolicy.resolveBackAction(baseHome.copy(confirmBeforeExit = false, hasOpenPanel = true))
        )
        assertEquals(
            BackPressAction.FULLSCREEN_BACK,
            ExitProtectionPolicy.resolveBackAction(baseHome.copy(confirmBeforeExit = false, isFullscreen = true))
        )
    }
}
