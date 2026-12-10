package io.github.itsmikefan.antiscroll

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Handler
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import io.github.itsmikefan.antiscroll.core.CircuitBreaker
import io.github.itsmikefan.antiscroll.core.NodeMatcher
import io.github.itsmikefan.antiscroll.core.ScreenDump
import io.github.itsmikefan.antiscroll.core.UNKNOWN

/**
 * Feature 1: the Reels tab (and, when switched on, reels from Explore, Search, profiles or links)
 * sends the user back to the Home feed behind an opaque cover. Runs on the worker thread.
 *
 * Circuit breaker: repeated bounces off a weak match (fallback clues only, no selected Reels tab)
 * pause blocking rather than risk locking the user out. A confident Reels tab match never pauses:
 * the user tapping Reels again and again is exactly what this app is for.
 */
class ReelsBlocker(
    private val service: AccessibilityService,
    private val overlays: Overlays,
    private val prefs: Prefs,
    private val main: Handler,
    private val onTrip: (ScreenDump?) -> Unit,
) {
    private val breaker = CircuitBreaker(SystemClock::uptimeMillis)
    private var lastBounceDump: ScreenDump? = null

    fun onScreen(screen: String, score: Double, root: AccessibilityNodeInfo, homeTab: NodeMatcher, capture: () -> ScreenDump) {
        if (!shouldBlock(screen)) {
            // UNKNOWN keeps the cover until its timeout; any recognised screen removes it.
            if (screen != UNKNOWN) main.post { overlays.hideCover() }
            return
        }
        if ((breaker.sinceLastBounce() ?: Long.MAX_VALUE) < 400) return // give the last bounce time to land
        lastBounceDump = runCatching(capture).getOrNull()
        prefs.countBounce()
        // Going back from a swiped DM reel can't lock anyone out, so it never counts towards a pause.
        if (screen != DM_NEXT && score < CONFIDENT_SCORE && breaker.onBounce()) {
            trip()
            return
        }
        main.post { overlays.showCover() }
        if (screen == DM_NEXT) {
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK) // back to the friend's reel or the chat
            return
        }
        val clicked = findClickable(root, homeTab)?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        if (!clicked) service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
    }

    private fun trip() {
        prefs.pausedUntil = System.currentTimeMillis() + BREAKER_PAUSE_MS
        main.post { overlays.hideCover() }
        onTrip(lastBounceDump)
        lastBounceDump = null
    }

    private fun shouldBlock(screen: String) = prefs.protectionActive() && when (screen) {
        "REELS_TAB" -> prefs.blockReelsTab
        "REEL_VIEWER_OTHER" -> prefs.blockOtherReels
        DM_NEXT -> prefs.blockDmSwipe
        else -> false
    }

    /** The Home tab: inside the nav bar container, or else in the bottom strip of the screen. Climbs to its clickable parent. */
    private fun findClickable(root: AccessibilityNodeInfo, m: NodeMatcher): AccessibilityNodeInfo? {
        val inNavBar = { _: AccessibilityNodeInfo -> true }
        val fraction = m.bottomFraction
        val inBottom = { n: AccessibilityNodeInfo ->
            val screen = Rect().also { root.getBoundsInScreen(it) }
            val r = Rect().also { n.getBoundsInScreen(it) }
            fraction != null && screen.height() > 0 && r.top >= screen.bottom - screen.height() * fraction
        }
        fun find(within: List<String>, accept: (AccessibilityNodeInfo) -> Boolean) =
            m.ids.firstNotNullOfOrNull { id -> root.findVisibleById(id, within).firstOrNull(accept) }
                ?: m.descriptions.firstNotNullOfOrNull { d -> root.findVisibleByDescription(d, within).firstOrNull(accept) }
        var n = (if (m.within.isNotEmpty()) find(m.within, inNavBar) else null) ?: find(emptyList(), inBottom)
        while (n != null && !n.isClickable) n = n.parent
        return n
    }

    companion object {
        /** A selected Reels tab alone scores 2+; pager and unselected-Home clues alone score 1. */
        const val CONFIDENT_SCORE = 2.0
        const val DM_NEXT = "REEL_VIEWER_DM_NEXT"
        const val BREAKER_PAUSE_MS = 10 * 60_000L
    }
}
