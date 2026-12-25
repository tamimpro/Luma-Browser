package com.example.core

/**
 * Defines search engine choices and isolated session state for Private tabs.
 * Private search engine selections never overwrite the user's normal default
 * unless the user explicitly checks the save-as-default checkbox.
 */
data class PrivateSearchEngineOption(
    val engine: SearchEngine,
    val label: String,
    val subtitle: String,
    val isRecommended: Boolean = false
)

data class PrivateSessionSearchState(
    val selectedEngine: SearchEngine = SearchEngine.BRAVE,
    val hasChosenForSession: Boolean = false,
    val pickerVisible: Boolean = false,
    val saveAsDefaultChecked: Boolean = false
)

data class PrivateEngineSelectionResult(
    val state: PrivateSessionSearchState,
    val persistAsNormalDefault: Boolean
)

object PrivateSessionPolicy {

    const val BRAVE_LABEL = "Brave (Recommended)"
    const val STARTPAGE_LABEL = "Startpage (Best in class)"
    const val SAVE_DEFAULT_CHECKBOX_LABEL = "Also save as my normal default"

    val ENGINE_OPTIONS: List<PrivateSearchEngineOption> = listOf(
        PrivateSearchEngineOption(
            engine = SearchEngine.BRAVE,
            label = BRAVE_LABEL,
            subtitle = "Independent private index with no profiling",
            isRecommended = true
        ),
        PrivateSearchEngineOption(
            engine = SearchEngine.STARTPAGE,
            label = STARTPAGE_LABEL,
            subtitle = "High-quality results with private proxy protection",
            isRecommended = false
        ),
        PrivateSearchEngineOption(
            engine = SearchEngine.DUCKDUCKGO,
            label = "DuckDuckGo",
            subtitle = "Simple private search without search history"
        ),
        PrivateSearchEngineOption(
            engine = SearchEngine.GOOGLE,
            label = "Google",
            subtitle = "Standard Google web search"
        ),
        PrivateSearchEngineOption(
            engine = SearchEngine.WIKIPEDIA,
            label = "Wikipedia",
            subtitle = "Direct encyclopedia search"
        )
    )

    fun optionFor(engine: SearchEngine): PrivateSearchEngineOption {
        return ENGINE_OPTIONS.firstOrNull { it.engine == engine } ?: ENGINE_OPTIONS.first()
    }

    fun labelFor(engine: SearchEngine): String = optionFor(engine).label

    fun onPrivateSessionStarted(
        current: PrivateSessionSearchState,
        hadExistingPrivateTabs: Boolean,
        normalDefault: SearchEngine
    ): PrivateSessionSearchState {
        return if (!hadExistingPrivateTabs || !current.hasChosenForSession) {
            PrivateSessionSearchState(
                selectedEngine = SearchEngine.BRAVE,
                hasChosenForSession = false,
                pickerVisible = true,
                saveAsDefaultChecked = false
            )
        } else {
            current
        }
    }

    fun onPickerRequested(current: PrivateSessionSearchState): PrivateSessionSearchState {
        return current.copy(
            pickerVisible = true,
            saveAsDefaultChecked = false
        )
    }

    fun onSaveAsDefaultToggled(
        current: PrivateSessionSearchState,
        checked: Boolean
    ): PrivateSessionSearchState {
        return current.copy(saveAsDefaultChecked = checked)
    }

    fun onEngineSelected(
        current: PrivateSessionSearchState,
        engine: SearchEngine
    ): PrivateEngineSelectionResult {
        val next = current.copy(
            selectedEngine = engine,
            hasChosenForSession = true,
            pickerVisible = false,
            saveAsDefaultChecked = false
        )
        return PrivateEngineSelectionResult(
            state = next,
            persistAsNormalDefault = current.saveAsDefaultChecked
        )
    }

    fun onPickerDismissed(current: PrivateSessionSearchState): PrivateSessionSearchState {
        return current.copy(
            pickerVisible = false,
            saveAsDefaultChecked = false
        )
    }

    fun onPrivateSessionEnded(normalDefault: SearchEngine): PrivateSessionSearchState {
        return PrivateSessionSearchState(
            selectedEngine = SearchEngine.BRAVE,
            hasChosenForSession = false,
            pickerVisible = false,
            saveAsDefaultChecked = false
        )
    }

    fun resolveEffectiveSearchEngine(
        isPrivateTab: Boolean,
        normalDefault: SearchEngine,
        sessionState: PrivateSessionSearchState
    ): SearchEngine {
        return if (isPrivateTab) sessionState.selectedEngine else normalDefault
    }
}
