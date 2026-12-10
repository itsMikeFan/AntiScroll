package io.github.itsmikefan.antiscroll

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import io.github.itsmikefan.antiscroll.core.NodeMatcher
import io.github.itsmikefan.antiscroll.core.UNKNOWN

/**
 * Feature 1: Reels tab, and reels opened from Explore, Search, profiles or outside links,
 * send the user back to the Home feed behind an opaque cover. Runs on the worker thread.
 */
class ReelsBlocker(
    private val service: AccessibilityService,
    private val overlays: Overlays,
    private val prefs: Prefs,
    private val main: Handler,
) {
    private val bounces = ArrayDeque<Long>()

    fun onScreen(screen: String, root: AccessibilityNodeInfo, homeTab: NodeMatcher) {
        if (!shouldBlock(screen)) {
            // UNKNOWN keeps the cover until its timeout; any recognised screen removes it.
            if (screen != UNKNOWN) main.post { overlays.hideCover() }
            return
        }
        val now = SystemClock.uptimeMillis()
        if (bounces.isNotEmpty() && now - bounces.last() < 400) return // give the last bounce time to land
        while (bounces.isNotEmpty() && now - bounces.first() > 5000) bounces.removeFirst()
        bounces.addLast(now)
        prefs.bounces = prefs.bounces + 1
        main.post { overlays.showCover() }

        // Loop guard: Instagram sometimes restores the Reels tab. After three tries, leave to the launcher.
        if (bounces.size > 3) {
            bounces.clear()
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            return
        }
        val clicked = findClickable(root, homeTab)?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        if (!clicked) service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
    }

    private fun shouldBlock(screen: String) = prefs.protectionActive() && when (screen) {
        "REELS_TAB" -> prefs.blockReelsTab
        "REEL_VIEWER_OTHER" -> prefs.blockOtherReels
        else -> false
    }

    private fun findClickable(root: AccessibilityNodeInfo, m: NodeMatcher): AccessibilityNodeInfo? {
        val node = m.ids.firstNotNullOfOrNull { root.findAccessibilityNodeInfosByViewId(it).firstOrNull() }
            ?: m.descriptions.firstNotNullOfOrNull { d ->
                root.findAccessibilityNodeInfosByText(d).firstOrNull { it.contentDescription?.toString().equals(d, true) }
            }
        var n = node
        while (n != null && !n.isClickable) n = n.parent
        return n
    }
}
