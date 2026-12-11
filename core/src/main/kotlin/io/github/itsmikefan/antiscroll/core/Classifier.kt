package io.github.itsmikefan.antiscroll.core

const val UNKNOWN = "UNKNOWN"

data class Classification(val screen: String, val score: Double, val scores: Map<String, Double>)

/**
 * Decides which screen is showing from scored rules. Below every threshold the answer is
 * UNKNOWN, and UNKNOWN never triggers blocking: a broken rule lets the app work (fail open).
 * Keeps a short navigation history so rules can ask where the user came from.
 * Not thread-safe: call from one thread.
 */
/** True when the node's top edge lies in the bottom [fraction] of the screen. Unknown positions never count. */
fun inBottom(n: UiNode, fraction: Double, q: UiQuery): Boolean {
    val h = q.screenHeight ?: return false
    val top = n.bounds?.getOrNull(1) ?: return false
    return h > 0 && top >= h * (1 - fraction)
}

/** True when the node's bottom edge lies in the top [fraction] of the screen (feed tabs, title bars). */
fun inTop(n: UiNode, fraction: Double, q: UiQuery): Boolean {
    val h = q.screenHeight ?: return false
    val bottom = n.bounds?.getOrNull(3) ?: return false
    return h > 0 && bottom <= h * fraction
}

private fun tallEnough(n: UiNode, fraction: Double, q: UiQuery): Boolean {
    val h = q.screenHeight ?: return false
    val b = n.bounds ?: return false
    return h > 0 && b[3] - b[1] >= h * fraction
}

class Classifier(private val rules: Rules, private val clock: () -> Long = System::currentTimeMillis) {
    private data class Entry(val screen: String, val since: Long)

    // Per app, so one app's screens never count as another's previous screen.
    private val histories = HashMap<String, ArrayDeque<Entry>>()

    fun recent(packageName: String): List<String> = histories[packageName]?.map { it.screen }.orEmpty()

    fun classify(q: UiQuery, versionCode: Long): Classification {
        val now = clock()
        val app = rules.apps[q.packageName] ?: return Classification(UNKNOWN, 0.0, emptyMap())
        val history = histories.getOrPut(q.packageName) { ArrayDeque() }
        val scores = LinkedHashMap<String, Double>()
        var best = UNKNOWN
        var bestScore = 0.0
        for (rule in app.screens) {
            if (!rule.appliesTo(versionCode)) continue
            val s = rule.signals.sumOf { if (matches(it, q, now, history)) it.weight else 0.0 }
            scores[rule.screen] = maxOf(s, scores[rule.screen] ?: Double.NEGATIVE_INFINITY)
            if (s >= rule.threshold && s > bestScore) {
                best = rule.screen
                bestScore = s
            }
        }
        record(history, best, now)
        return Classification(best, bestScore, scores)
    }

    private fun record(history: ArrayDeque<Entry>, screen: String, now: Long) {
        if (history.lastOrNull()?.screen == screen) return
        history.addLast(Entry(screen, now))
        if (history.size > 20) history.removeFirst()
    }

    private fun matches(s: Signal, q: UiQuery, now: Long, history: ArrayDeque<Entry>): Boolean = when (s) {
        is Signal.ViewId -> s.ids.any { id ->
            q.nodesWithId(id, s.within).any { it.fits(s.selected, s.bottomFraction, s.topFraction, q) && (s.minHeightFraction == null || tallEnough(it, s.minHeightFraction, q)) }
        }
        is Signal.Description -> s.values.any { d -> q.nodesWithDescription(d, s.within).any { it.fits(s.selected, s.bottomFraction, s.topFraction, q) } }
        is Signal.Text -> s.values.any { t -> q.nodesWithText(t, s.within).any { it.fits(s.selected, s.bottomFraction, s.topFraction, q) } }
        is Signal.WindowClass -> q.windowClass?.let { c -> s.contains.any { it in c } } ?: false
        is Signal.PreviousScreen -> previousScreen(history, s, now) in s.screens
    }

    private fun UiNode.fits(selected: Boolean?, bottomFraction: Double?, topFraction: Double?, q: UiQuery) =
        (selected == null || this.selected == selected) &&
            (bottomFraction == null || inBottom(this, bottomFraction, q)) &&
            (topFraction == null || inTop(this, topFraction, q))

    private fun previousScreen(history: ArrayDeque<Entry>, s: Signal.PreviousScreen, now: Long): String? {
        for (i in history.indices.reversed()) {
            val e = history[i]
            val end = history.getOrNull(i + 1)?.since ?: now
            val transient = e.screen == UNKNOWN && end - e.since < s.transientMs
            if (e.screen in s.skip || transient) continue
            return e.screen
        }
        return null
    }
}
