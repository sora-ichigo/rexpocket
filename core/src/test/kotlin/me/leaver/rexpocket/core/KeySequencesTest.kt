package me.leaver.rexpocket.core

import me.leaver.rexpocket.core.KeySequenceMatcher.Match
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeySequencesTest {
    private val copyMode = listOf(KeyChord.parse("ctrl+t"), KeyChord.parse("["))

    @Test
    fun theKeymapNamesTheKeysOfAnAction() {
        val snapshot = parseKeymapSnapshot(
            JSONObject(
                """{"bindings":[
                {"keys":["ctrl+t","["],"action":"pane.copy_mode.enter"},
                {"keys":["cmd+c"],"action":"other"},
                {"keys":["cmd+c"],"action":"pane.copy_mode.enter"},
                {"keys":["v"],"action":"pane.copy_mode.enter","mode":"resize"}]}""",
            ),
        )
        val bindings = snapshot.bindings.terminalBindings()
        assertEquals(listOf(copyMode), bindings.filter { it.action == COPY_MODE_ACTION }.map { it.keys })
    }

    @Test
    fun theDefaultKeysMoveBetweenTabsAndPanesUnlessTheConfigurationTakesThem() {
        val tabKey = listOf(KeyChord.parse("cmd+shift+["))
        val paneKey = listOf(KeyChord.parse("cmd+["))
        val defaults = emptyList<KeyBinding>().terminalBindings().associate { it.keys to it.action }
        assertEquals("client.tab.previous", defaults[tabKey])
        assertEquals("client.tab.previous", defaults[listOf(KeyChord.parse("ctrl+shift+["))])
        assertEquals("pane.focus_previous", defaults[paneKey])
        val configured = listOf(KeyBinding(tabKey, "pane.focus.left"), KeyBinding(paneKey, "pane.zoom"))
            .terminalBindings().associate { it.keys to it.action }
        assertEquals("pane.focus.left", configured[tabKey])
        assertEquals(null, configured[paneKey])
    }

    @Test
    fun aChordIsReadWithItsModifiers() {
        assertEquals(KeyChord("t", setOf("ctrl")), KeyChord.parse("Ctrl+T"))
        assertEquals(KeyChord("\\", setOf("shift")), KeyChord.parse("shift+\\"))
        assertEquals(KeyChord("+", setOf("super")), KeyChord.parse("cmd++"))
        assertEquals(KeyChord("["), KeyChord.parse("["))
    }

    @Test
    fun aSequenceCompletesOnlyInOrder() {
        val matcher = KeySequenceMatcher(listOf(KeyBinding(copyMode, COPY_MODE_ACTION)))
        assertEquals(Match.None, matcher.press(copyMode[1]))
        assertEquals(Match.Partial, matcher.press(copyMode[0]))
        assertTrue(matcher.pending)
        assertEquals(Match.None, matcher.press(KeyChord("v")))
        assertFalse(matcher.pending)
        assertEquals(Match.Partial, matcher.press(copyMode[0]))
        assertEquals(Match.Complete(COPY_MODE_ACTION), matcher.press(copyMode[1]))
    }
}
