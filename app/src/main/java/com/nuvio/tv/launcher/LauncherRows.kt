package com.nuvio.tv.launcher

/** Keys of the rows the launcher adds to Home; everything else keeps the key it already has. */
const val LAUNCHER_LIVE_ROW_KEY = "launcher_live"
const val LAUNCHER_APPS_ROW_KEY = "launcher_apps"

fun isLauncherRowKey(key: String): Boolean = key == LAUNCHER_LIVE_ROW_KEY || key == LAUNCHER_APPS_ROW_KEY

/**
 * The order Home starts with: Live TV, the Continue Watching rows, Apps, then the rest as they come.
 * [leading] are the rows that count as Continue Watching.
 */
internal fun defaultRowOrder(keys: List<String>, leading: Set<String>, live: Boolean, apps: Boolean): List<String> {
    val head = keys.takeWhile { it in leading }
    return buildList {
        if (live) add(LAUNCHER_LIVE_ROW_KEY)
        addAll(head)
        if (apps) add(LAUNCHER_APPS_ROW_KEY)
        addAll(keys.drop(head.size))
    }
}

/**
 * Puts [present] in the viewer's order. A row they never placed (a new add-on's, say) stays right
 * after the row it would normally follow, so it never jumps to the end or to the top.
 */
internal fun arrangeRows(present: List<String>, order: List<String>): List<String> {
    if (order.isEmpty()) return present
    val here = present.toSet()
    val placed = order.distinct().filter { it in here }
    val result = placed.toMutableList()
    val known = placed.toHashSet()
    present.forEachIndexed { index, key ->
        if (known.add(key)) {
            val before = present.getOrNull(index - 1)
            result.add(if (before == null) 0 else result.indexOf(before) + 1, key)
        }
    }
    return result
}

/**
 * [order] with [key] moved one place among the rows on screen ([shown]). Rows that are hidden are
 * stepped over, so every press moves it past a row the viewer can see.
 */
internal fun movedPast(order: List<String>, shown: Set<String>, key: String, by: Int): List<String> {
    val from = order.indexOf(key)
    if (from < 0 || by == 0) return order
    var to = from + by
    while (to in order.indices && order[to] !in shown) to += by
    if (to !in order.indices) return order
    return order.toMutableList().apply { removeAt(from); add(to, key) }
}

/** [list] with the item at [from] moved [by] places, staying inside the list. */
internal fun <T> moved(list: List<T>, from: Int, by: Int): List<T> {
    if (from !in list.indices) return list
    val to = (from + by).coerceIn(list.indices)
    if (to == from) return list
    return list.toMutableList().apply { add(to, removeAt(from)) }
}
