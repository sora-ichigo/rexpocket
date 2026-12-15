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

const val COPY_MODE_ACTION = "pane.copy_mode.enter"

private val DEFAULT_BINDINGS = listOf(
    "cmd+shift+]" to "client.tab.next",
    "ctrl+shift+]" to "client.tab.next",
    "ctrl+tab" to "client.tab.next",
    "cmd+shift+[" to "client.tab.previous",
    "ctrl+shift+[" to "client.tab.previous",
    "ctrl+shift+tab" to "client.tab.previous",
    "cmd+]" to "pane.focus_next",
    "cmd+[" to "pane.focus_previous",
    "alt+cmd+left" to "pane.focus.left",
    "alt+cmd+right" to "pane.focus.right",
    "alt+cmd+up" to "pane.focus.up",
    "alt+cmd+down" to "pane.focus.down",
).map { (keys, action) -> KeyBinding(listOf(KeyChord.parse(keys)), action) }

fun List<KeyBinding>.terminalBindings(): List<KeyBinding> =
    (this + DEFAULT_BINDINGS).distinctBy { it.keys }.filter { it.action == COPY_MODE_ACTION || it.action in NAVIGATION_ACTIONS }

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

class KeySequenceMatcher(private val bindings: List<KeyBinding>) {
    sealed interface Match {
        data object None : Match
        data object Partial : Match
        data class Complete(val action: String) : Match
    }

    private val typed = mutableListOf<KeyChord>()

    val pending: Boolean get() = typed.isNotEmpty()

    fun press(chord: KeyChord): Match {
        typed += chord
        val candidates = bindings.filter { it.keys.size >= typed.size && it.keys.subList(0, typed.size) == typed }
        val complete = candidates.firstOrNull { it.keys.size == typed.size }
        return when {
            complete != null -> Match.Complete(complete.action).also { reset() }
            candidates.isNotEmpty() -> Match.Partial
            else -> Match.None.also { reset() }
        }
    }

    fun reset() = typed.clear()
}
