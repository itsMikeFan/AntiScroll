package io.github.itsmikefan.antiscroll.core

const val UNKNOWN = "UNKNOWN"

data class Classification(val screen: String, val score: Double, val scores: Map<String, Double>)

/**
 * Decides which screen is showing from scored rules. Below every threshold the answer is
 * UNKNOWN, and UNKNOWN never triggers blocking: a broken rule lets the app work (fail open).
 * Keeps a short navigation history so rules can ask where the user came from.
 * Not thread-safe: call from one thread.
 */
class Classifier(private val rules: Rules, private val clock: () -> Long = System::currentTimeMillis) {
    private data class Entry(val screen: String, val since: Long)

    private val history = ArrayDeque<Entry>()

    val recent: List<String> get() = history.map { it.screen }

    fun classify(q: UiQuery, versionCode: Long): Classification {
        val now = clock()
        val app = rules.apps[q.packageName] ?: return Classification(UNKNOWN, 0.0, emptyMap())
        val scores = LinkedHashMap<String, Double>()
        var best = UNKNOWN
        var bestScore = 0.0
        for (rule in app.screens) {
            if (!rule.appliesTo(versionCode)) continue
            val s = rule.signals.sumOf { if (matches(it, q, now)) it.weight else 0.0 }
            scores[rule.screen] = maxOf(s, scores[rule.screen] ?: Double.NEGATIVE_INFINITY)
            if (s >= rule.threshold && s > bestScore) {
                best = rule.screen
                bestScore = s
            }
        }
        record(best, now)
        return Classification(best, bestScore, scores)
    }

    private fun record(screen: String, now: Long) {
        if (history.lastOrNull()?.screen == screen) return
        history.addLast(Entry(screen, now))
        if (history.size > 20) history.removeFirst()
    }

    private fun matches(s: Signal, q: UiQuery, now: Long): Boolean = when (s) {
        is Signal.ViewId -> s.ids.any { id -> q.nodesWithId(id, s.within).any { s.selected == null || it.selected == s.selected } }
        is Signal.Description -> s.values.any { d -> q.nodesWithDescription(d, s.within).any { s.selected == null || it.selected == s.selected } }
        is Signal.WindowClass -> q.windowClass?.let { c -> s.contains.any { it in c } } ?: false
        is Signal.PreviousScreen -> previousScreen(s, now) in s.screens
    }

    private fun previousScreen(s: Signal.PreviousScreen, now: Long): String? {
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
