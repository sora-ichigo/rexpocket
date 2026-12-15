package me.leaver.rexpocket.terminal

import android.view.KeyEvent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CopyModeTest {
    private val sessions = mutableListOf<TerminalSession>()

    @After
    fun close() = sessions.forEach { it.close() }

    private fun terminal(columns: Int, rows: Int, output: String): TerminalSession =
        requireNotNull(TerminalSession.create(columns, rows)).also {
            sessions += it
            it.feedOutput(output.toByteArray())
        }

    private fun CopyMode.type(keys: String): CopyMode.Result =
        keys.map { key(KeyEvent.KEYCODE_UNKNOWN, it.code, ctrl = false) }.last()

    private fun numbered(count: Int) = (1..count).joinToString("\r\n") { "line $it" }

    @Test
    fun aSelectionReachesThroughTheScrollback() {
        val session = terminal(20, 5, numbered(100))
        val copy = requireNotNull(CopyMode.start(session))
        copy.type("20k0v")
        assertEquals(CopyMode.Point(0, 79), copy.cursor)

        assertEquals(CopyMode.Result.Copy((80..100).joinToString("\n") { "line $it" }), copy.type("G$" + "y"))
        copy.restoreScroll()
        assertTrue(requireNotNull(session.frame()).atBottom)
    }

    @Test
    fun theCursorPullsTheViewToTheOldestAndNewestRows() {
        val session = terminal(20, 5, numbered(100))
        val copy = requireNotNull(CopyMode.start(session))
        copy.type("gg")
        assertEquals(0, requireNotNull(session.frame()).scrollOffset)
        assertEquals(CopyMode.Point(0, 0), copy.cursor)
        copy.type("G")
        assertTrue(requireNotNull(session.frame()).atBottom)
        copy.key(KeyEvent.KEYCODE_U, 'u'.code, ctrl = true)
        assertEquals(97, copy.cursor.row)
    }

    @Test
    fun wordMotionsStopWhereViDoes() {
        val copy = requireNotNull(CopyMode.start(terminal(20, 3, "foo.bar baz\r\nnext")))
        copy.type("gg")
        val stops = List(5) { copy.type("w").let { copy.cursor } }
        assertEquals(listOf(3 to 0, 4 to 0, 8 to 0, 0 to 1, 0 to 1), stops.map { it.column to it.row })
        copy.type("b")
        assertEquals(CopyMode.Point(8, 0), copy.cursor)
        copy.type("e")
        assertEquals(CopyMode.Point(10, 0), copy.cursor)
    }

    @Test
    fun wholeLinesJoinWhereTheTerminalWrappedThem() {
        val copy = requireNotNull(CopyMode.start(terminal(5, 4, "abcdefgh\r\nxy")))
        assertEquals(CopyMode.Result.Copy("abcdefgh\nxy"), copy.type("ggVGy"))
    }

    @Test
    fun aWideCharacterIsOneStepAndIsCopiedWhole() {
        val copy = requireNotNull(CopyMode.start(terminal(10, 2, "日本語")))
        copy.type("gglv")
        assertEquals(2, copy.cursor.column)
        assertEquals(CopyMode.Result.Copy("本語"), copy.type("ly"))
    }

    @Test
    fun leavingOrYankingNothingCopiesNothing() {
        val copy = requireNotNull(CopyMode.start(terminal(10, 2, "text")))
        assertEquals(CopyMode.Result.Stay, copy.type("y"))
        assertEquals(CopyMode.Result.Exit, copy.type("q"))
        assertEquals(CopyMode.Result.Exit, copy.key(KeyEvent.KEYCODE_ESCAPE, 0, ctrl = false))
    }
}
