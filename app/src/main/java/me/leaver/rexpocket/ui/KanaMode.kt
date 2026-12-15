package me.leaver.rexpocket.ui

internal class KanaMode {
    private var chosen: Boolean? = null
    private var chosenIn = ""

    fun choose(kana: Boolean, language: String) {
        chosen = kana
        chosenIn = language
    }

    fun toggle(language: String) = choose(!isOn(language), language)

    fun isOn(language: String): Boolean {
        if (language.isNotEmpty() && language != chosenIn) chosen = null
        return chosen ?: (language in COMPOSING_LANGUAGES)
    }

    private companion object {
        val COMPOSING_LANGUAGES = setOf("ja", "zh", "ko")
    }
}
