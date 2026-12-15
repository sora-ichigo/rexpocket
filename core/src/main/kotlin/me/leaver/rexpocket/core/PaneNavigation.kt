package me.leaver.rexpocket.core

private const val EDGE_TOLERANCE = 0.001f

private enum class Direction { Left, Right, Up, Down }

private val DIRECTIONS = mapOf(
    "pane.focus.left" to Direction.Left,
    "pane.focus.right" to Direction.Right,
    "pane.focus.up" to Direction.Up,
    "pane.focus.down" to Direction.Down,
)

private val TAB_STEPS = mapOf("client.tab.next" to 1, "client.tab.previous" to -1)

private val PANE_STEPS = mapOf("pane.focus_next" to 1, "pane.focus_previous" to -1)

val NAVIGATION_ACTIONS: Set<String> = DIRECTIONS.keys + TAB_STEPS.keys + PANE_STEPS.keys

sealed interface NavigationTarget {
    data class Tab(val windowId: String) : NavigationTarget
    data class Pane(val blockId: String) : NavigationTarget
}

fun SessionView.navigationTarget(action: String): NavigationTarget? {
    val tab = activeWindow() ?: return null
    TAB_STEPS[action]?.let { step ->
        return windows.stepFrom(windows.indexOf(tab), step)?.let { NavigationTarget.Tab(it.id) }
    }
    PANE_STEPS[action]?.let { step ->
        return tab.blocks.stepFrom(tab.focusedIndex(), step)?.let { NavigationTarget.Pane(it.id) }
    }
    return DIRECTIONS[action]?.let { tab.paneTowards(it) }?.let { NavigationTarget.Pane(it) }
}

private fun <T> List<T>.stepFrom(index: Int, step: Int): T? =
    if (size < 2 || index < 0) null else this[(index + step).mod(size)]

private fun WindowInfo.paneTowards(direction: Direction): String? {
    val from = placements.firstOrNull { it.blockId == focusedBlock()?.id } ?: return null
    return placements
        .filter { it !== from && from.distanceTo(it, direction) >= -EDGE_TOLERANCE && from.overlapWith(it, direction) > EDGE_TOLERANCE }
        .minWithOrNull(
            compareBy<PanePlacement> { (from.distanceTo(it, direction) / EDGE_TOLERANCE).toInt() }
                .thenByDescending { from.overlapWith(it, direction) },
        )?.blockId
}

private fun PanePlacement.distanceTo(other: PanePlacement, direction: Direction): Float = when (direction) {
    Direction.Left -> x - (other.x + other.width)
    Direction.Right -> other.x - (x + width)
    Direction.Up -> y - (other.y + other.height)
    Direction.Down -> other.y - (y + height)
}

private fun PanePlacement.overlapWith(other: PanePlacement, direction: Direction): Float = when (direction) {
    Direction.Left, Direction.Right -> minOf(y + height, other.y + other.height) - maxOf(y, other.y)
    Direction.Up, Direction.Down -> minOf(x + width, other.x + other.width) - maxOf(x, other.x)
}
