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
        assertEquals(listOf(copyMode), snapshot.bindings.sequencesFor("pane.copy_mode.enter"))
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
        val matcher = KeySequenceMatcher(listOf(copyMode))
        assertEquals(Match.None, matcher.press(copyMode[1]))
        assertEquals(Match.Partial, matcher.press(copyMode[0]))
        assertTrue(matcher.pending)
        assertEquals(Match.None, matcher.press(KeyChord("v")))
        assertFalse(matcher.pending)
        assertEquals(Match.Partial, matcher.press(copyMode[0]))
        assertEquals(Match.Complete, matcher.press(copyMode[1]))
    }
}
