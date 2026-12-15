package me.leaver.rexpocket.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KanaModeTest {
    @Test
    fun theInputMethodsLanguageDecidesUntilAKeyDoes() {
        val mode = KanaMode()
        assertFalse(mode.isOn("en"))
        assertTrue(mode.isOn("ja"))
        mode.choose(kana = false, language = "ja")
        assertFalse(mode.isOn("ja"))
    }

    @Test
    fun togglingWorksWhenTheInputMethodStaysInOneLanguage() {
        val mode = KanaMode()
        mode.toggle("ja")
        assertFalse(mode.isOn("ja"))
        mode.toggle("ja")
        assertTrue(mode.isOn("ja"))
    }

    @Test
    fun togglingFollowsAnInputMethodThatSwitchesItself() {
        val mode = KanaMode()
        mode.toggle("ja")
        assertFalse(mode.isOn("en"))
        mode.toggle("en")
        assertTrue(mode.isOn("en"))
        assertTrue(mode.isOn("ja"))
        mode.toggle("ja")
        assertFalse(mode.isOn("en"))
    }

    @Test
    fun anUnknownLanguageKeepsTheChoice() {
        val mode = KanaMode()
        mode.choose(kana = true, language = "en")
        assertTrue(mode.isOn(""))
    }
}
