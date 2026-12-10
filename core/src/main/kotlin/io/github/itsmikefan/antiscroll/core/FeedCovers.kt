package io.github.itsmikefan.antiscroll.core

import kotlinx.serialization.json.JsonObject

/**
 * Where to put covers over reels inside a feed: the on-screen bounds of every [ids] node (outermost
 * only), cut off above the top of the [clipAbove] container (the nav bar) so the tabs stay usable.
 */
data class FeedCovers(val screens: List<String>, val ids: List<String>, val clipAbove: List<String>) {
    /** Rectangles as [left, top, right, bottom] in screen pixels; empty when [screen] isn't covered. */
    fun rects(screen: String, q: UiQuery): List<List<Int>> {
        if (screen !in screens) return emptyList()
        val bottom = clipAbove.flatMap { q.nodesWithId(it) }.mapNotNull { it.bounds?.get(1) }.minOrNull() ?: Int.MAX_VALUE
        val all = ids.flatMap { q.nodesWithId(it) }.mapNotNull { it.bounds }.filter { it.size == 4 }.distinct()
        return all
            .filter { r -> all.none { o -> o != r && o[0] <= r[0] && o[1] <= r[1] && o[2] >= r[2] && o[3] >= r[3] } }
            .map { listOf(it[0], it[1], it[2], minOf(it[3], bottom)) }
            .filter { it[2] > it[0] && it[3] > it[1] }
    }

    companion object {
        fun parse(pkg: String, o: JsonObject) = FeedCovers(
            screens = o.strings("screens"),
            ids = o.strings("ids").map { fullId(pkg, it) },
            clipAbove = o.strings("clipAbove").map { fullId(pkg, it) },
        )
    }
}
