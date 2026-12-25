package com.example.core

/**
 * Defines search engine choices and isolated session state for Private tabs.
 * Every private session requires an explicit search engine choice.
 * Private search engine selections never overwrite or bypass the normal default.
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
    val selectionRevealNonce: Int = 0
)

object PrivateSessionPolicy {

    const val BRAVE_LABEL = "Brave (Recommended)"
    const val STARTPAGE_LABEL = "Startpage (Best in class)"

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
        // Never allow any saved normal default to bypass or skip the private picker.
        return if (!hadExistingPrivateTabs || !current.hasChosenForSession) {
            PrivateSessionSearchState(
                selectedEngine = SearchEngine.BRAVE,
                hasChosenForSession = false,
                pickerVisible = true,
                selectionRevealNonce = current.selectionRevealNonce
            )
        } else {
            current
        }
    }

    fun onPickerRequested(current: PrivateSessionSearchState): PrivateSessionSearchState {
        return current.copy(pickerVisible = true)
    }

    fun onEngineSelected(
        current: PrivateSessionSearchState,
        engine: SearchEngine
    ): PrivateSessionSearchState {
        return current.copy(
            selectedEngine = engine,
            hasChosenForSession = true,
            pickerVisible = false,
            selectionRevealNonce = current.selectionRevealNonce + 1
        )
    }

    fun onPickerDismissed(current: PrivateSessionSearchState): PrivateSessionSearchState {
        // Selection is required when starting a new private session.
        if (!current.hasChosenForSession) return current
        return current.copy(pickerVisible = false)
    }

    fun onPrivateSessionEnded(normalDefault: SearchEngine): PrivateSessionSearchState {
        return PrivateSessionSearchState(
            selectedEngine = SearchEngine.BRAVE,
            hasChosenForSession = false,
            pickerVisible = false,
            selectionRevealNonce = 0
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
