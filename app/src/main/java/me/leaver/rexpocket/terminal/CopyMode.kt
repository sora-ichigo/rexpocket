package me.leaver.rexpocket.terminal

import android.view.KeyEvent

internal class CopyMode private constructor(private val session: TerminalSession, start: TerminalFrame) {
    data class Point(val column: Int, val row: Int) : Comparable<Point> {
        override fun compareTo(other: Point): Int = compareValuesBy(this, other, Point::row, Point::column)
    }

    sealed interface Result {
        data object Stay : Result
        data object Exit : Result
        data class Copy(val text: String) : Result
    }

    private val columns = start.columns
    private val alternateScreen = start.alternateScreen
    private val startedAtBottom = start.atBottom
    private val startOffset = start.scrollOffset
    private var anchor: Point? = null
    private var lines = false
    private var count = 0
    private var pendingG = false
    private var wantedColumn = 0

    var cursor: Point = if (start.cursorX >= 0 && start.cursorY >= 0) {
        Point(start.cursorX.coerceAtMost(start.columns - 1), start.scrollOffset + start.cursorY)
    } else {
        Point(0, start.scrollOffset + start.contentBottomRow().coerceAtLeast(0))
    }
        private set

    init {
        wantedColumn = cursor.column
    }

    fun fits(frame: TerminalFrame): Boolean = frame.columns == columns && frame.alternateScreen == alternateScreen

    fun selected(frame: TerminalFrame, column: Int, row: Int): Boolean {
        val from = anchor ?: return false
        val at = Point(column, frame.scrollOffset + row)
        val first = minOf(from, cursor)
        val last = maxOf(from, cursor)
        if (lines) return at.row in first.row..last.row
        val head = if (column > 0 && frame.width(frame.index(column, row)) == 0) Point(column - 1, at.row) else at
        return head in first..last
    }

    fun reveal() {
        view(cursor.row)
    }

    fun restoreScroll() {
        if (startedAtBottom) session.scrollToBottom() else session.frame()?.let { session.scroll(startOffset - it.scrollOffset) }
    }

    fun moveRows(rows: Int) {
        val total = session.frame()?.scrollTotal ?: return
        val row = (cursor.row + rows).coerceIn(0, total - 1)
        cursor = snapped(wantedColumn, row)
        reveal()
    }

    fun key(keyCode: Int, char: Int, ctrl: Boolean): Result {
        val frame = session.frame() ?: return Result.Exit
        if (!fits(frame)) return Result.Exit
        if (!ctrl && (char in '1'.code..'9'.code || char == '0'.code && count > 0)) {
            count = (count * 10 + (char - '0'.code)).coerceAtMost(MAX_COUNT)
            return Result.Stay
        }
        val times = count.coerceAtLeast(1)
        val counted = count > 0
        count = 0
        val afterG = pendingG
        pendingG = false
        when (keyCode) {
            KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_BACK -> return Result.Exit
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> return yank()
            KeyEvent.KEYCODE_DPAD_LEFT -> return stay { left(times) }
            KeyEvent.KEYCODE_DPAD_RIGHT -> return stay { right(times) }
            KeyEvent.KEYCODE_DPAD_UP -> return stay { moveRows(-times) }
            KeyEvent.KEYCODE_DPAD_DOWN -> return stay { moveRows(times) }
            KeyEvent.KEYCODE_PAGE_UP -> return stay { moveRows(-times * frame.rows) }
            KeyEvent.KEYCODE_PAGE_DOWN -> return stay { moveRows(times * frame.rows) }
            KeyEvent.KEYCODE_MOVE_HOME -> return stay { to(0, cursor.row) }
            KeyEvent.KEYCODE_MOVE_END -> return stay { to(lineEnd(cursor.row), cursor.row) }
        }
        if (char <= 0) return Result.Stay
        if (ctrl) {
            when (char.toChar()) {
                'u' -> moveRows(-times * (frame.rows / 2).coerceAtLeast(1))
                'd' -> moveRows(times * (frame.rows / 2).coerceAtLeast(1))
                'b' -> moveRows(-times * frame.rows)
                'f' -> moveRows(times * frame.rows)
                'c', '[' -> return Result.Exit
            }
            return Result.Stay
        }
        when (char.toChar()) {
            'q' -> return Result.Exit
            'y' -> return yank()
            'D' -> return Result.Copy(text(cursor, Point(columns - 1, cursor.row)))
            'h' -> left(times)
            'l' -> right(times)
            'k' -> moveRows(-times)
            'j' -> moveRows(times)
            'w' -> repeat(times) { wordForward(big = false) }
            'W' -> repeat(times) { wordForward(big = true) }
            'b' -> repeat(times) { wordBackward(big = false) }
            'B' -> repeat(times) { wordBackward(big = true) }
            'e' -> repeat(times) { wordEnd(big = false) }
            'E' -> repeat(times) { wordEnd(big = true) }
            '0' -> to(0, cursor.row)
            '^' -> to(firstNonBlank(cursor.row), cursor.row)
            '$' -> to(lineEnd(cursor.row), cursor.row)
            'H' -> to(wantedColumn, frame.scrollOffset)
            'M' -> to(wantedColumn, frame.scrollOffset + frame.rows / 2)
            'L' -> to(wantedColumn, frame.scrollOffset + frame.rows - 1)
            'g' -> if (afterG) to(0, if (counted) times - 1 else 0) else {
                pendingG = true
                count = if (counted) times else 0
            }
            'G' -> to(0, if (counted) times - 1 else frame.scrollTotal - 1)
            'v' -> toggle(line = false)
            'V' -> toggle(line = true)
            'o' -> anchor?.let {
                anchor = cursor
                to(it.column, it.row)
            }
        }
        return Result.Stay
    }

    private inline fun stay(move: () -> Unit): Result {
        move()
        return Result.Stay
    }

    private fun toggle(line: Boolean) {
        if (anchor != null && lines == line) anchor = null else if (anchor == null) anchor = cursor
        lines = line
    }

    private fun yank(): Result = selectedText()?.let { Result.Copy(it) } ?: Result.Stay

    fun selectedText(): String? {
        val from = anchor ?: return null
        val first = minOf(from, cursor)
        val last = maxOf(from, cursor)
        val text = if (lines) text(Point(0, first.row), Point(columns - 1, last.row)) else text(first, last)
        reveal()
        return text
    }

    private fun text(first: Point, last: Point): String {
        val out = StringBuilder()
        for (row in first.row..last.row) {
            val (frame, at) = view(row, atTop = true) ?: break
            val start = if (row == first.row) first.column else 0
            val end = if (row == last.row) last.column else columns - 1
            val joinsNext = row < last.row && frame.wrapped(at)
            var line = frame.rowText(at, start, end)
            if (end >= columns - 1 && !joinsNext) line = line.trimEnd()
            out.append(line)
            if (row < last.row && !joinsNext) out.append('\n')
        }
        return out.toString().trimEnd('\n')
    }

    private fun view(row: Int, atTop: Boolean = false): Pair<TerminalFrame, Int>? {
        var frame = session.frame() ?: return null
        val below = row - (frame.scrollOffset + frame.rows - 1)
        val move = when {
            row < frame.scrollOffset -> row - frame.scrollOffset
            below > 0 -> if (atTop) row - frame.scrollOffset else below
            else -> 0
        }
        if (move != 0) {
            session.scroll(move)
            frame = session.frame() ?: return null
        }
        return frame to (row - frame.scrollOffset).coerceIn(0, frame.rows - 1)
    }

    private fun snapped(column: Int, row: Int): Point {
        val (frame, at) = view(row) ?: return cursor
        val c = column.coerceIn(0, frame.columns - 1)
        return Point(if (c > 0 && frame.width(frame.index(c, at)) == 0) c - 1 else c, row)
    }

    private fun to(column: Int, row: Int) {
        val total = session.frame()?.scrollTotal ?: return
        cursor = snapped(column, row.coerceIn(0, total - 1))
        wantedColumn = cursor.column
        reveal()
    }

    private fun left(times: Int) = to(cursor.column - times, cursor.row)

    private fun right(times: Int) {
        var column = cursor.column
        repeat(times.coerceAtMost(columns)) {
            val (frame, at) = view(cursor.row) ?: return
            val next = column + maxOf(1, frame.width(frame.index(column, at)))
            if (next < columns) column = next
        }
        to(column, cursor.row)
    }

    private fun firstNonBlank(row: Int): Int {
        val (frame, at) = view(row) ?: return 0
        return (0 until columns).firstOrNull { !blank(frame, it, at) } ?: 0
    }

    private fun lineEnd(row: Int): Int {
        val (frame, at) = view(row) ?: return 0
        return (columns - 1 downTo 0).firstOrNull { !blank(frame, it, at) } ?: 0
    }

    private fun blank(frame: TerminalFrame, column: Int, row: Int): Boolean {
        val i = frame.index(column, row)
        return frame.width(i) == 0 || frame.isBlank(i)
    }

    private fun kind(point: Point, big: Boolean): Int {
        val (frame, at) = view(point.row) ?: return BLANK
        val i = frame.index(point.column, at)
        if (frame.isBlank(i)) return BLANK
        if (big) return WORD
        val code = frame.cellText(i).codePointAt(0)
        return if (Character.isLetterOrDigit(code) || code == '_'.code) WORD else PUNCTUATION
    }

    private fun next(point: Point): Point? {
        val (frame, at) = view(point.row) ?: return null
        val column = point.column + maxOf(1, frame.width(frame.index(point.column, at)))
        if (column < columns) return Point(column, point.row)
        return if (point.row + 1 < frame.scrollTotal) Point(0, point.row + 1) else null
    }

    private fun previous(point: Point): Point? = when {
        point.column > 0 -> snapped(point.column - 1, point.row)
        point.row > 0 -> snapped(columns - 1, point.row - 1)
        else -> null
    }

    private fun joined(from: Point, to: Point): Boolean {
        if (from.row == to.row) return true
        val (frame, at) = view(from.row) ?: return false
        return frame.wrapped(at)
    }

    private fun wordForward(big: Boolean) {
        var at = cursor
        val kind = kind(at, big)
        if (kind != BLANK) {
            while (true) {
                val next = next(at) ?: return reveal()
                val same = joined(at, next) && kind(next, big) == kind
                at = next
                if (!same) break
            }
        }
        while (kind(at, big) == BLANK) at = next(at) ?: return reveal()
        to(at.column, at.row)
    }

    private fun wordEnd(big: Boolean) {
        var at = next(cursor) ?: return
        while (kind(at, big) == BLANK) at = next(at) ?: return reveal()
        val kind = kind(at, big)
        while (true) {
            val next = next(at) ?: break
            if (!joined(at, next) || kind(next, big) != kind) break
            at = next
        }
        to(at.column, at.row)
    }

    private fun wordBackward(big: Boolean) {
        var at = previous(cursor) ?: return
        while (kind(at, big) == BLANK) at = previous(at) ?: return to(0, 0)
        val kind = kind(at, big)
        while (true) {
            val previous = previous(at) ?: break
            if (!joined(previous, at) || kind(previous, big) != kind) break
            at = previous
        }
        to(at.column, at.row)
    }

    companion object {
        private const val BLANK = 0
        private const val WORD = 1
        private const val PUNCTUATION = 2
        private const val MAX_COUNT = 99_999

        fun start(session: TerminalSession): CopyMode? = session.frame()?.let { CopyMode(session, it) }
    }
}
