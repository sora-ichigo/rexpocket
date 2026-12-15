package me.leaver.rexpocket.ui

import android.app.Activity
import android.content.Intent
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import me.leaver.rexpocket.MainActivity
import me.leaver.rexpocket.core.COPY_MODE_ACTION
import me.leaver.rexpocket.core.KeyBinding
import me.leaver.rexpocket.core.KeyChord
import me.leaver.rexpocket.core.terminalBindings
import me.leaver.rexpocket.terminal.TerminalSession
import me.leaver.rexpocket.terminal.TerminalView
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HardwareKeyboardTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val sent = StringBuffer()
    private lateinit var activity: Activity
    private lateinit var session: TerminalSession
    private lateinit var pane: TerminalView
    private lateinit var keyboard: TerminalImeView
    private lateinit var other: EditText

    @Before
    fun open() {
        val intent = Intent(instrumentation.targetContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        activity = instrumentation.startActivitySync(intent)
        onMain {
            session = requireNotNull(TerminalSession.create(80, 24))
            session.transport = object : TerminalSession.Transport {
                override fun sendInput(data: ByteArray) {
                    sent.append(String(data, Charsets.UTF_8))
                }

                override fun sendResize(columns: Int, rows: Int, widthPixels: Int, heightPixels: Int) = Unit
            }
            pane = TerminalView(activity)
            pane.session = session
            keyboard = TerminalImeView(activity)
            keyboard.pane = pane
            keyboard.hardwareKeys = true
            other = EditText(activity)
            activity.setContentView(
                FrameLayout(activity).apply {
                    addView(keyboard)
                    addView(pane)
                    addView(other, FrameLayout.LayoutParams(200, 100))
                },
            )
        }
        eventually("the editor has the window's input", timeoutMs = 60_000) { keyboard.hasWindowFocus() && keyboard.isFocused && imm().isActive(keyboard) }
    }

    @After
    fun close() = onMain {
        pane.session = null
        session.close()
        activity.finish()
    }

    @Test
    fun theInputMethodServesThePaneWithoutItsKeyboardOnScreen() {
        assertTrue(onMainResult { keyboard.onCheckIsTextEditor() })
        SystemClock.sleep(500)
        assertFalse(
            onMainResult { ViewCompat.getRootWindowInsets(keyboard)?.isVisible(WindowInsetsCompat.Type.ime()) == true },
        )
    }

    @Test
    fun lettersAndChordsReachTheProgramInOrder() {
        instrumentation.sendStringSync("teh ls")
        chord(KeyEvent.KEYCODE_C, KeyEvent.META_CTRL_ON)
        key(KeyEvent.KEYCODE_ESCAPE)
        key(KeyEvent.KEYCODE_ENTER)
        eventually("what was typed: ${sent.map { it.code }}") { sent.toString() == "teh ls\u0003\u001b\r" }
    }

    @Test
    fun latinLettersAreNeverCorrectedByTheInputMethod() {
        repeat(4) {
            instrumentation.sendStringSync("ls")
            SystemClock.sleep(300)
            key(KeyEvent.KEYCODE_ENTER)
            SystemClock.sleep(300)
        }
        eventually("the commands as typed") { sent.toString() == "ls\r".repeat(4) }
    }

    @Test
    fun theKanaKeyHandsLettersToTheInputMethodAndTheEisuKeyTakesThemBack() {
        key(KeyEvent.KEYCODE_KANA)
        assertFalse(reachesTerminalFirst())
        assertEquals("", sent.toString())
        key(KeyEvent.KEYCODE_EISU)
        assertTrue(reachesTerminalFirst())
        assertEquals("a", sent.toString())
    }

    @Test
    fun ctrlSpaceTogglesBetweenTheInputMethodAndTheTerminal() {
        chord(KeyEvent.KEYCODE_SPACE, KeyEvent.META_CTRL_ON)
        assertFalse(reachesTerminalFirst())
        chord(KeyEvent.KEYCODE_SPACE, KeyEvent.META_CTRL_ON)
        assertTrue(reachesTerminalFirst())
        assertEquals("a", sent.toString())
    }

    private fun reachesTerminalFirst() = onMainResult {
        keyboard.onKeyPreIme(KeyEvent.KEYCODE_A, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_A))
            .also { keyboard.onKeyPreIme(KeyEvent.KEYCODE_A, KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_A)) }
    }

    @Test
    fun aChordLeavesACompositionToTheInputMethod() {
        onMain { keyboard.onCreateInputConnection(android.view.inputmethod.EditorInfo()).setComposingText("に", 1) }
        val escape = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ESCAPE)
        assertFalse(onMainResult { keyboard.onKeyPreIme(KeyEvent.KEYCODE_ESCAPE, escape) })
        assertEquals("", sent.toString())
    }

    @Test
    fun copyModeTakesItsKeysBeforeTheInputMethod() {
        session.feedOutput("alpha beta".toByteArray())
        onMain { pane.keyBindings = listOf(KeyBinding(listOf(KeyChord.parse("ctrl+t"), KeyChord.parse("[")), COPY_MODE_ACTION)) }
        chord(KeyEvent.KEYCODE_T, KeyEvent.META_CTRL_ON)
        key(KeyEvent.KEYCODE_LEFT_BRACKET)
        instrumentation.sendStringSync("0ve")
        eventually("the selection") { session.selectionText() == "alpha" }
        assertEquals("", sent.toString())
    }

    @Test
    fun navigationKeysReachTheAppAndNotTheProgramInEitherLanguage() {
        val actions = mutableListOf<String>()
        val configured = listOf(KeyBinding(listOf(KeyChord.parse("ctrl+t"), KeyChord.parse("h")), "pane.focus.left"))
        onMain {
            pane.keyBindings = configured.terminalBindings()
            pane.onKeyAction = { actions += it }
        }
        val expected = listOf("client.tab.previous", "client.tab.next", "pane.focus.right", "client.tab.next", "pane.focus.left")
        for (language in listOf(KeyEvent.KEYCODE_EISU, KeyEvent.KEYCODE_KANA)) {
            key(language)
            onMain { actions.clear() }
            preIme(KeyEvent.KEYCODE_LEFT_BRACKET, KeyEvent.META_META_ON or KeyEvent.META_SHIFT_ON)
            preIme(KeyEvent.KEYCODE_RIGHT_BRACKET, KeyEvent.META_META_ON or KeyEvent.META_SHIFT_ON)
            preIme(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.META_META_ON or KeyEvent.META_ALT_ON)
            preIme(KeyEvent.KEYCODE_TAB, KeyEvent.META_CTRL_ON)
            preIme(KeyEvent.KEYCODE_T, KeyEvent.META_CTRL_ON)
            preIme(KeyEvent.KEYCODE_H, 0)
            assertEquals(expected, onMainResult { actions.toList() })
        }
        assertEquals("", sent.toString())
    }

    @Test
    fun aCommandKeyWithoutABindingIsLeftToTheSystem() {
        onMain { pane.keyBindings = emptyList<KeyBinding>().terminalBindings() }
        for (code in listOf(KeyEvent.KEYCODE_TAB, KeyEvent.KEYCODE_H, KeyEvent.KEYCODE_META_LEFT)) {
            val event = KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, 0, KeyEvent.META_META_ON)
            assertFalse(onMainResult { keyboard.onKeyPreIme(code, event) })
            assertFalse(onMainResult { keyboard.onKeyDown(code, event) })
        }
        assertEquals("", sent.toString())
    }

    private fun preIme(code: Int, meta: Int) = onMain {
        assertTrue(keyboard.onKeyPreIme(code, KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, 0, meta)))
        keyboard.onKeyPreIme(code, KeyEvent(0, 0, KeyEvent.ACTION_UP, code, 0, meta))
    }

    @Test
    fun anotherFieldKeepsTheFocusItTook() {
        onMain { other.requestFocus() }
        SystemClock.sleep(300)
        assertTrue(onMainResult { other.isFocused })
        onMain { other.visibility = View.GONE }
        eventually("the pane's editor is focused again") { keyboard.isFocused }
    }

    private fun imm() = activity.getSystemService(InputMethodManager::class.java)

    private fun key(code: Int) = instrumentation.sendKeyDownUpSync(code)

    private fun chord(code: Int, meta: Int) {
        val now = SystemClock.uptimeMillis()
        instrumentation.sendKeySync(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0, meta))
        instrumentation.sendKeySync(KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0, meta))
    }

    private fun eventually(what: String, timeoutMs: Long = 5_000, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (!onMainResult(condition)) {
            if (SystemClock.uptimeMillis() > deadline) throw AssertionError("$what; sent ${sent.map { it.code }}")
            SystemClock.sleep(50)
        }
    }

    private fun onMain(block: () -> Unit) = instrumentation.runOnMainSync(block)

    private fun <T> onMainResult(block: () -> T): T {
        var result: Result<T>? = null
        onMain { result = runCatching(block) }
        return result!!.getOrThrow()
    }
}
