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
        assertTrue(afterBlankNewTab.isEditing)
        assertTrue(afterBlankNewTab.requestFocusAndKeyboard)
    }
}
