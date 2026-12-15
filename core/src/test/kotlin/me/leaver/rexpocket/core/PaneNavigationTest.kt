package me.leaver.rexpocket.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PaneNavigationTest {
    private fun block(id: String) = BlockInfo(id, id, null, null, null)

    private fun tab(id: String, focused: String, vararg placements: PanePlacement) =
        WindowInfo(id, id, focused, null, placements.map { block(it.blockId) }, placements.toList())

    private fun dashboard(focused: String) = tab(
        "dashboard",
        focused,
        PanePlacement("top", 0f, 0f, 1f, 0.3f),
        PanePlacement("left", 0f, 0.3f, 0.4f, 0.7f),
        PanePlacement("right", 0.4f, 0.3f, 0.6f, 0.7f),
    )

    private fun view(active: String, vararg tabs: WindowInfo) = SessionView(1, "s", "s", active, tabs.toList())

    private fun paneFrom(focused: String, action: String) =
        (view("dashboard", dashboard(focused)).navigationTarget(action) as NavigationTarget.Pane?)?.blockId

    @Test
    fun tabsCycleInBothDirections() {
        val tabs = listOf("a", "b", "c").map { tab(it, it, PanePlacement(it, 0f, 0f, 1f, 1f)) }.toTypedArray()
        assertEquals(NavigationTarget.Tab("b"), view("a", *tabs).navigationTarget("client.tab.next"))
        assertEquals(NavigationTarget.Tab("a"), view("c", *tabs).navigationTarget("client.tab.next"))
        assertEquals(NavigationTarget.Tab("c"), view("a", *tabs).navigationTarget("client.tab.previous"))
    }

    @Test
    fun panesCycleWithinTheirTab() {
        assertEquals("left", paneFrom("top", "pane.focus_next"))
        assertEquals("top", paneFrom("right", "pane.focus_next"))
        assertEquals("right", paneFrom("top", "pane.focus_previous"))
    }

    @Test
    fun aDirectionFollowsTheLayout() {
        assertEquals("right", paneFrom("left", "pane.focus.right"))
        assertEquals("left", paneFrom("right", "pane.focus.left"))
        assertEquals("top", paneFrom("right", "pane.focus.up"))
        assertEquals("right", paneFrom("top", "pane.focus.down"))
    }

    @Test
    fun nothingMovesWhereThereIsNowhereToGo() {
        assertNull(paneFrom("left", "pane.focus.left"))
        assertNull(paneFrom("top", "pane.focus.up"))
        val single = view("a", tab("a", "a", PanePlacement("a", 0f, 0f, 1f, 1f)))
        assertNull(single.navigationTarget("client.tab.next"))
        assertNull(single.navigationTarget("pane.focus_next"))
        assertNull(single.navigationTarget("pane.zoom"))
    }
}
