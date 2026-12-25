package com.example.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AddressBarFocusPolicyTest {

    @Test
    fun `first tap selects all and requests keyboard, second tap clears selectAllPending`() {
        val initial = AddressBarState(displayUrl = "https://nasa.gov")
        val firstTap = AddressBarFocusPolicy.onTapAddressBar(initial)
        assertTrue(firstTap.isEditing)
        assertTrue(firstTap.selectAllPending)
        assertTrue(firstTap.requestFocusAndKeyboard)
        assertEquals("https://nasa.gov", firstTap.editingText)

        val secondTap = AddressBarFocusPolicy.onTapAddressBar(firstTap)
        assertTrue(secondTap.isEditing)
        assertFalse(secondTap.selectAllPending)
    }

    @Test
    fun `programmatic url update while typing does not overwrite editing text`() {
        val typing = AddressBarState(
            isEditing = true,
            displayUrl = "https://nasa.gov",
            editingText = "exoplanet",
            selectAllPending = false,
            requestFocusAndKeyboard = true
        )
        val updated = AddressBarFocusPolicy.onProgrammaticUrlUpdate(typing, "https://www.nasa.gov/redirected")
        assertEquals("exoplanet", updated.editingText)
        assertEquals("https://www.nasa.gov/redirected", updated.displayUrl)
        assertFalse(updated.selectAllPending)
    }

    @Test
    fun `opening link in new tab never pops up keyboard or editing`() {
        val state = AddressBarFocusPolicy.onTapAddressBar(AddressBarState(displayUrl = "https://nasa.gov"))
        val afterLinkOpen = AddressBarFocusPolicy.onLinkOpenedInNewTab(state)
        assertFalse(afterLinkOpen.isEditing)
        assertFalse(afterLinkOpen.requestFocusAndKeyboard)

        val afterBlankNewTab = AddressBarFocusPolicy.onExplicitNewBlankTab(afterLinkOpen)
        assertFalse(afterBlankNewTab.isEditing)
        assertFalse(afterBlankNewTab.requestFocusAndKeyboard)
    }

    @Test
    fun `stray post-submit IME callback cannot reopen editing mode or overwrite display URL`() {
        val homepage = AddressBarFocusPolicy.onHomepageShown()
        val tapped = AddressBarFocusPolicy.onTapAddressBar(homepage, activeTabUrl = "")
        val typed = AddressBarFocusPolicy.onUserTextChanged(tapped, "Tars")
        val searchUrl = UrlUtils.resolveInput(typed.editingText, SearchEngine.GOOGLE)
        val submitted = AddressBarFocusPolicy.onNavigationCommitted(typed, searchUrl)

        assertFalse(submitted.isEditing)
        assertFalse(submitted.requestFocusAndKeyboard)
        assertEquals("https://www.google.com/search?q=Tars", submitted.displayUrl)

        // Gboard finishComposingText emits "Tars" one frame after submit while not editing.
        val afterStrayIme = AddressBarFocusPolicy.onUserTextChanged(submitted, "Tars")
        assertFalse(afterStrayIme.isEditing)
        assertEquals("https://www.google.com/search?q=Tars", afterStrayIme.displayUrl)
        assertEquals("https://www.google.com/search?q=Tars", afterStrayIme.editingText)
    }

    @Test
    fun `five step URL bar lifecycle shows real URL or homepage placeholder at every step`() {
        // Step 1: Search from homepage
        val step0 = AddressBarFocusPolicy.onHomepageShown()
        assertFalse(step0.isEditing)
        assertEquals("", step0.displayUrl)

        val tapHome = AddressBarFocusPolicy.onTapAddressBar(step0, activeTabUrl = "")
        val typedHome = AddressBarFocusPolicy.onUserTextChanged(tapHome, "Tars")
        val googleResultsUrl = UrlUtils.resolveInput(typedHome.editingText, SearchEngine.GOOGLE)
        val step1 = AddressBarFocusPolicy.onNavigationCommitted(typedHome, googleResultsUrl)
        assertFalse(step1.isEditing)
        assertEquals("https://www.google.com/search?q=Tars", step1.displayUrl)
        val step1Formatted = UrlUtils.formatDisplayUrl(step1.displayUrl)
        assertEquals("www.google.com", step1Formatted.hostPart)
        assertEquals("/search?q=Tars", step1Formatted.restPart)

        // Step 2: Search from address bar
        val tapBar = AddressBarFocusPolicy.onTapAddressBar(step1, activeTabUrl = step1.displayUrl)
        assertTrue(tapBar.isEditing)
        assertTrue(tapBar.selectAllPending)
        assertEquals("https://www.google.com/search?q=Tars", tapBar.editingText)
        val typedBar = AddressBarFocusPolicy.onUserTextChanged(tapBar, "Interstellar TARS")
        val search2Url = UrlUtils.resolveInput(typedBar.editingText, SearchEngine.GOOGLE)
        val step2 = AddressBarFocusPolicy.onNavigationCommitted(typedBar, search2Url)
        assertFalse(step2.isEditing)
        assertEquals("https://www.google.com/search?q=Interstellar+TARS", step2.displayUrl)

        // Step 3: Open result
        val resultUrl = "https://interstellarfilm.fandom.com/wiki/TARS"
        val step3 = AddressBarFocusPolicy.onNavigationCommitted(step2, resultUrl)
        assertFalse(step3.isEditing)
        assertEquals(resultUrl, step3.displayUrl)
        val step3Formatted = UrlUtils.formatDisplayUrl(step3.displayUrl)
        assertEquals("interstellarfilm.fandom.com", step3Formatted.hostPart)
        assertEquals("/wiki/TARS", step3Formatted.restPart)

        // Step 4: Back to results
        val step4 = AddressBarFocusPolicy.onNavigationCommitted(step3, search2Url)
        assertFalse(step4.isEditing)
        assertEquals(search2Url, step4.displayUrl)

        // Step 5: Switch tab (e.g. to homepage or another site) and return
        val switchedToHome = AddressBarFocusPolicy.onHomepageShown()
        assertFalse(switchedToHome.isEditing)
        assertEquals("", switchedToHome.displayUrl)
        val returnedToTab = AddressBarFocusPolicy.onNavigationCommitted(switchedToHome, search2Url)
        assertFalse(returnedToTab.isEditing)
        assertEquals(search2Url, returnedToTab.displayUrl)
    }

    @Test
    fun `cancelling edit via back or outside tap restores current URL display`() {
        val browsing = AddressBarFocusPolicy.onNavigationCommitted(
            AddressBarState(),
            "https://hellotars.com/pricing"
        )
        val tapped = AddressBarFocusPolicy.onTapAddressBar(browsing, activeTabUrl = browsing.displayUrl)
        val typed = AddressBarFocusPolicy.onUserTextChanged(tapped, "unfinished query")
        val cancelled = AddressBarFocusPolicy.onSubmitOrDismiss(typed)

        assertFalse(cancelled.isEditing)
        assertFalse(cancelled.requestFocusAndKeyboard)
        assertEquals("https://hellotars.com/pricing", cancelled.displayUrl)
        assertEquals("https://hellotars.com/pricing", cancelled.editingText)
    }
}
