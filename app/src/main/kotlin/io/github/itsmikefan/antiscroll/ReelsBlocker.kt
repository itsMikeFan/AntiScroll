package io.github.itsmikefan.antiscroll

import android.accessibilityservice.AccessibilityService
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
 * Circuit breaker: if blocking looks wrong, it pauses itself rather than lock the user out.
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

    fun onScreen(screen: String, root: AccessibilityNodeInfo, homeTab: NodeMatcher, capture: () -> ScreenDump) {
        // A safe screen right after a bounce means we bounced off something that wasn't Reels.
        if (screen in SAFE_SCREENS && breaker.onSafeScreen()) {
            trip()
            return
        }
        if (!shouldBlock(screen)) {
            // UNKNOWN keeps the cover until its timeout; any recognised screen removes it.
            if (screen != UNKNOWN) main.post { overlays.hideCover() }
            return
        }
        if ((breaker.sinceLastBounce() ?: Long.MAX_VALUE) < 400) return // give the last bounce time to land
        lastBounceDump = runCatching(capture).getOrNull()
        prefs.bounces = prefs.bounces + 1
        if (breaker.onBounce()) {
            trip()
            return
        }
        main.post { overlays.showCover() }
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
        else -> false
    }

    /** The Home tab, only from inside the nav bar, climbing to its clickable parent. */
    private fun findClickable(root: AccessibilityNodeInfo, m: NodeMatcher): AccessibilityNodeInfo? {
        var n = m.ids.firstNotNullOfOrNull { root.findVisibleById(it, m.within).firstOrNull() }
            ?: m.descriptions.firstNotNullOfOrNull { root.findVisibleByDescription(it, m.within).firstOrNull() }
        while (n != null && !n.isClickable) n = n.parent
        return n
    }

    companion object {
        val SAFE_SCREENS = setOf("PROFILE", "DIRECT_INBOX", "DIRECT_THREAD")
        const val BREAKER_PAUSE_MS = 10 * 60_000L
    }
}
