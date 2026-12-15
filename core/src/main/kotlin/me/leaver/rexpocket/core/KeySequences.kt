package me.leaver.rexpocket.core

import org.json.JSONObject

data class KeyChord(val key: String, val mods: Set<String> = emptySet()) {
    companion object {
        private val MODIFIERS = mapOf(
            "shift" to "shift",
            "ctrl" to "ctrl", "control" to "ctrl",
            "alt" to "alt", "opt" to "alt", "option" to "alt",
            "cmd" to "super", "command" to "super", "super" to "super",
        )

        fun parse(spec: String): KeyChord {
            var rest = spec.trim().lowercase()
            val mods = mutableSetOf<String>()
            while (true) {
                val plus = rest.indexOf('+')
                if (plus <= 0 || plus == rest.lastIndex) break
                mods += MODIFIERS[rest.substring(0, plus)] ?: break
                rest = rest.substring(plus + 1)
            }
            return KeyChord(rest, mods)
        }
    }
}

data class KeyBinding(val keys: List<KeyChord>, val action: String)

fun List<KeyBinding>.sequencesFor(action: String): List<List<KeyChord>> =
    distinctBy { it.keys }.filter { it.action == action }.map { it.keys }

internal fun parseKeyBindings(keymap: JSONObject): List<KeyBinding> {
    val bindings = keymap.optJSONArray("bindings") ?: return emptyList()
    return buildList {
        for (i in 0 until bindings.length()) {
            val item = bindings.optJSONObject(i) ?: continue
            if (item.optString("mode").isNotEmpty()) continue
            val action = item.optString("action").ifEmpty { null } ?: continue
            val keys = item.optJSONArray("keys") ?: continue
            if (keys.length() == 0) continue
            add(KeyBinding(List(keys.length()) { KeyChord.parse(keys.optString(it)) }, action))
        }
    }
}

class KeySequenceMatcher(private val sequences: List<List<KeyChord>>) {
    enum class Match { None, Partial, Complete }

    private val typed = mutableListOf<KeyChord>()

    val pending: Boolean get() = typed.isNotEmpty()

    fun press(chord: KeyChord): Match {
        typed += chord
        val candidates = sequences.filter { it.size >= typed.size && it.subList(0, typed.size) == typed }
        return when {
            candidates.any { it.size == typed.size } -> Match.Complete.also { reset() }
            candidates.isNotEmpty() -> Match.Partial
            else -> Match.None.also { reset() }
        }
    }

    fun reset() = typed.clear()
}
