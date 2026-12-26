package com.example.core

/**
 * Resolves static launcher long-press shortcuts ("New Tab" and "Private Tab") safely across
 * cold start, warm start, already-open singleTask delivery, and configuration/rotation recreation.
 */
enum class LauncherShortcutAction(val intentAction: String, val isPrivateTab: Boolean) {
    NEW_TAB("com.aistudio.lumabrowser.action.NEW_TAB", isPrivateTab = false),
    PRIVATE_TAB("com.aistudio.lumabrowser.action.PRIVATE_TAB", isPrivateTab = true);

    companion object {
        const val ACTION_NEW_TAB = "com.aistudio.lumabrowser.action.NEW_TAB"
        const val ACTION_PRIVATE_TAB = "com.aistudio.lumabrowser.action.PRIVATE_TAB"
        const val EXTRA_SHORTCUT_CONSUMED = "com.aistudio.lumabrowser.extra.SHORTCUT_CONSUMED"

        fun fromIntentAction(action: String?): LauncherShortcutAction? {
            if (action.isNullOrBlank()) return null
            return entries.firstOrNull { it.intentAction == action }
        }
    }
}

data class ShortcutDispatchDecision(
    val action: LauncherShortcutAction?,
    val shouldOpenTab: Boolean,
    val openPrivateSessionFlow: Boolean,
    val shouldFocusKeyboard: Boolean,
    val shouldConsumeIntent: Boolean
)

object LauncherShortcutPolicy {

    /**
     * Ensures each launcher shortcut intent opens exactly one tab (normal or private),
     * never auto-pops the keyboard on New Tab, always routes Private Tab into the existing
     * per-session private search picker flow, and skips duplicate execution after rotation
     * or process/activity state recreation.
     */
    fun resolveDispatch(
        intentAction: String?,
        alreadyConsumed: Boolean,
        isFromRecentsHistory: Boolean,
        isConfigurationRecreation: Boolean
    ): ShortcutDispatchDecision {
        val shortcut = LauncherShortcutAction.fromIntentAction(intentAction)
            ?: return ShortcutDispatchDecision(
                action = null,
                shouldOpenTab = false,
                openPrivateSessionFlow = false,
                shouldFocusKeyboard = false,
                shouldConsumeIntent = false
            )

        if (alreadyConsumed || isFromRecentsHistory || isConfigurationRecreation) {
            return ShortcutDispatchDecision(
                action = shortcut,
                shouldOpenTab = false,
                openPrivateSessionFlow = false,
                shouldFocusKeyboard = false,
                shouldConsumeIntent = true
            )
        }

        return ShortcutDispatchDecision(
            action = shortcut,
            shouldOpenTab = true,
            openPrivateSessionFlow = shortcut.isPrivateTab,
            shouldFocusKeyboard = false,
            shouldConsumeIntent = true
        )
    }
}
