package com.example.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TabGroupManagerTest {

    @Test
    fun `open link in group auto-creates host group and places tab after source`() {
        val initial = TabClusterState(
            tabs = listOf(
                BrowserTab(id = "t1", url = "https://www.nasa.gov/missions", title = "NASA"),
                BrowserTab(id = "t2", url = "https://wikipedia.org", title = "Wiki")
            ),
            groups = emptyList(),
            activeTabId = "t1"
        )

        val next = TabGroupManager.openLinkInGroup(
            state = initial,
            sourceTabId = "t1",
            url = "https://www.nasa.gov/artemis",
            newTabId = "t3",
            newGroupId = "g1"
        )

        assertEquals(listOf("t1", "t3", "t2"), next.tabs.map { it.id })
        assertEquals("t1", next.activeTabId)
        assertEquals(1, next.groups.size)
        val group = next.groups.first()
        assertEquals("nasa.gov", group.name)
        assertEquals("g1", next.tabs[0].groupId)
        assertEquals("g1", next.tabs[1].groupId)
        assertNull(next.tabs[2].groupId)
    }

    @Test
    fun `open link in existing group reuses group and cycles tabs`() {
        val state = TabClusterState(
            tabs = listOf(
                BrowserTab(id = "t1", url = "https://space.com", groupId = "g1"),
                BrowserTab(id = "t2", url = "https://space.com/news", groupId = "g1")
            ),
            groups = listOf(TabGroup(id = "g1", name = "space.com", color = GroupColor.LUNAR_CYAN, isPrivate = false)),
            activeTabId = "t1"
        )

        val withThird = TabGroupManager.openLinkInGroup(state, "t1", "https://space.com/moon", newTabId = "t3")
        assertEquals(listOf("t1", "t3", "t2"), withThird.tabs.map { it.id })
        assertTrue(withThird.tabs.all { it.groupId == "g1" })

        val cycled1 = TabGroupManager.cycleGroupTab(withThird, "t1")
        assertEquals("t3", cycled1.activeTabId)
        val cycled2 = TabGroupManager.cycleGroupTab(cycled1, "t3")
        assertEquals("t2", cycled2.activeTabId)
        val cycled3 = TabGroupManager.cycleGroupTab(cycled2, "t2")
        assertEquals("t1", cycled3.activeTabId)
    }

    @Test
    fun `ungroup clears groupId and removes group while keeping tabs`() {
        val state = TabClusterState(
            tabs = listOf(BrowserTab(id = "t1", url = "https://nasa.gov", groupId = "g1")),
            groups = listOf(TabGroup("g1", "nasa.gov", GroupColor.NEBULA_VIOLET, false)),
            activeTabId = "t1"
        )
        val ungrouped = TabGroupManager.ungroup(state, "g1")
        assertTrue(ungrouped.groups.isEmpty())
        assertNull(ungrouped.tabs.first().groupId)
        assertNotNull(ungrouped.activeTabId)
    }

    @Test
    fun `group strip operations reorder move remove and close picks nearest member`() {
        val state = TabClusterState(
            tabs = listOf(
                BrowserTab(id = "t1", url = "https://nasa.gov", groupId = "g1"),
                BrowserTab(id = "t2", url = "https://nasa.gov/2", groupId = "g1"),
                BrowserTab(id = "t3", url = "https://nasa.gov/3", groupId = "g1"),
                BrowserTab(id = "t4", url = "https://wikipedia.org", groupId = "g2")
            ),
            groups = listOf(
                TabGroup("g1", "nasa.gov", GroupColor.NEBULA_VIOLET, false),
                TabGroup("g2", "wikipedia.org", GroupColor.LUNAR_CYAN, false)
            ),
            activeTabId = "t2"
        )

        val addedBlank = TabGroupManager.openBlankTabInGroup(state, "g1", newTabId = "t5")
        assertEquals(listOf("t1", "t2", "t3", "t5", "t4"), addedBlank.tabs.map { it.id })
        assertEquals("t5", addedBlank.activeTabId)
        assertEquals("g1", addedBlank.tabs.first { it.id == "t5" }.groupId)

        val reordered = TabGroupManager.reorderTabInGroup(addedBlank, "g1", "t5", "t1")
        assertEquals(listOf("t5", "t1", "t2", "t3", "t4"), reordered.tabs.map { it.id })

        val moved = TabGroupManager.moveTabToGroup(reordered, "t5", "g2")
        assertEquals("g2", moved.tabs.first { it.id == "t5" }.groupId)

        val removed = TabGroupManager.removeTabFromGroup(moved, "t4")
        assertNull(removed.tabs.first { it.id == "t4" }.groupId)

        // Close active t5 (only remaining member of g2) -> falls back safely; close t2 inside g1 -> nearest t3
        val backToG1 = removed.copy(activeTabId = "t2")
        val afterClose = TabGroupManager.closeTab(backToG1, "t2")
        assertEquals("t3", afterClose.activeTabId)

        // Closing an inactive pill in the group leaves the current activeTabId untouched
        val afterCloseInactive = TabGroupManager.closeTab(afterClose, "t1")
        assertEquals("t3", afterCloseInactive.activeTabId)
    }

    @Test
    fun `closing popup tab returns focus to opener tab`() {
        val initial = TabClusterState(
            tabs = listOf(
                BrowserTab(id = "t1", url = "https://first.example", lastActiveAt = 100L),
                BrowserTab(id = "t2", url = "https://opener.example", lastActiveAt = 200L),
                BrowserTab(id = "t3", url = "https://other.example", lastActiveAt = 150L)
            ),
            groups = emptyList(),
            activeTabId = "t2"
        )

        val withPopup = TabGroupManager.openPopupTab(
            state = initial,
            openerTabId = "t2",
            url = "https://popup.example/window",
            isPrivate = false,
            newTabId = "p1"
        )
        assertEquals("p1", withPopup.activeTabId)
        val popup = withPopup.tabs.first { it.id == "p1" }
        assertTrue(popup.isPopupTab)
        assertEquals("t2", popup.openerTabId)

        val afterClose = TabGroupManager.closeTab(withPopup, "p1")
        assertEquals("t2", afterClose.activeTabId)
        assertEquals(3, afterClose.tabs.size)
    }

    @Test
    fun `closing popup tab when opener already closed returns to most recently active tab`() {
        val initial = TabClusterState(
            tabs = listOf(
                BrowserTab(id = "t1", url = "https://old.example", lastActiveAt = 100L),
                BrowserTab(id = "t2", url = "https://opener.example", lastActiveAt = 200L),
                BrowserTab(id = "t3", url = "https://recent.example", lastActiveAt = 350L)
            ),
            groups = emptyList(),
            activeTabId = "t2"
        )

        val withPopup = TabGroupManager.openPopupTab(
            state = initial,
            openerTabId = "t2",
            url = "https://popup.example/window",
            isPrivate = false,
            newTabId = "p1"
        )
        // Close opener in the background while popup stays active
        val openerClosed = TabGroupManager.closeTab(withPopup, "t2")
        assertEquals("p1", openerClosed.activeTabId)

        // Closing popup now falls back to most recent remaining tab (t3, lastActiveAt = 350L)
        val afterPopupClosed = TabGroupManager.closeTab(openerClosed, "p1")
        assertEquals("t3", afterPopupClosed.activeTabId)
    }
}

