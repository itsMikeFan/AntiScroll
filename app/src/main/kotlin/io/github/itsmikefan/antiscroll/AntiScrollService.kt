package io.github.itsmikefan.antiscroll

import android.accessibilityservice.AccessibilityService
import android.content.SharedPreferences
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import io.github.itsmikefan.antiscroll.core.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

const val INSTAGRAM = "com.instagram.android"

/** Display name for a watched package, for Diagnostics and messages. */
fun appName(pkg: String?) = when (pkg) {
    INSTAGRAM -> "Instagram"
    null -> "—"
    else -> if ("musically" in pkg || "trill" in pkg) "TikTok" else pkg
}

/**
 * Receives the watched apps' accessibility events (every package in rules.json), classifies the screen on a background thread
 * and hands the result to the feature controllers.
 */
class AntiScrollService : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var thread: HandlerThread
    private lateinit var worker: Handler
    private lateinit var prefs: Prefs
    private lateinit var rules: Rules
    private lateinit var classifier: Classifier
    private lateinit var overlays: Overlays
    private lateinit var reels: ReelsBlocker
    private val pending = AtomicBoolean(false)
    private val recheck = Runnable { process() }
    @Volatile private var windowClass: String? = null
    private var lastScreen = UNKNOWN
    private val versions = HashMap<String, Pair<Long, Long>>() // package to (version code, read at)

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == Prefs.INSPECTOR) main.post { syncInspector(); refreshStatus() }
        if (key == Prefs.PAUSED_UNTIL) main.post(::refreshStatus)
    }

    private val statusRefresh = Runnable { refreshStatus() }

    /** The ongoing notification with its Pause / Resume action; refreshed again when a pause ends. */
    private fun refreshStatus() {
        main.removeCallbacks(statusRefresh)
        Notifier.showStatus(this, prefs)
        val left = prefs.pausedUntil - System.currentTimeMillis()
        if (left > 0) main.postDelayed(statusRefresh, left + 500)
    }

    override fun onServiceConnected() {
        thread = HandlerThread("antiscroll").apply { start() }
        worker = Handler(thread.looper)
        prefs = Prefs(this)
        Notifier.cancelServiceOff(this)
        rules = Rules.parse(assets.open("rules.json").bufferedReader().use { it.readText() })
        classifier = Classifier(rules)
        overlays = Overlays(this)
        reels = ReelsBlocker(this, overlays, prefs, main) { dump ->
            Diagnostics.pendingDump = dump
            Notifier.showTripped(this)
        }
        prefs.sp.registerOnSharedPreferenceChangeListener(prefsListener)
        syncInspector()
        refreshStatus()
        instance = java.lang.ref.WeakReference(this)
        Diagnostics.state.value = Diagnostics.state.value.copy(running = true, rulesVersion = rules.rulesVersion)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val stateChanged = event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        if (stateChanged) windowClass = event.className?.toString()
        // Throttle: at most one classification queued; content changes during scrolling are batched.
        if (pending.compareAndSet(false, true)) worker.postDelayed(::process, if (stateChanged) 0 else 80)
    }

    private fun process() {
        pending.set(false)
        val root = watchedRoot()
        if (root == null) {
            main.post { overlays.showFeedCovers(emptyList()) }
            return
        }
        val pkg = root.packageName.toString()
        val version = appVersion(pkg)
        val q = AndroidUiQuery(root, windowClass)
        val c = classifier.classify(q, version)
        lastScreen = c.screen
        Diagnostics.state.value = Diagnostics.state.value.copy(
            app = appName(pkg), screen = c.screen, score = c.score, appVersion = version, recent = classifier.recent(pkg),
        )
        rules.apps[pkg]?.let { app ->
            reels.onScreen(c.screen, c.score, root, app.homeTab) { ScreenDump(pkg, version, windowClass, c.screen, root.dumpTree()) }
            // Only while the app is in front: covers must never sit over another app.
            val inFront = rootInActiveWindow?.packageName == pkg
            val rects = if (inFront && prefs.coverFeedReels && prefs.protectionActive()) app.feedCovers?.rects(c.screen, q).orEmpty() else emptyList()
            main.post { overlays.showFeedCovers(rects) }
            // Re-check while covers are up: leaving Instagram or a still feed sends no events.
            worker.removeCallbacks(recheck)
            if (rects.isNotEmpty()) worker.postDelayed(recheck, 700)
        }
    }

    /** The window of a watched app (Instagram, TikTok), not our own overlays. */
    private fun watchedRoot(): AccessibilityNodeInfo? =
        rootInActiveWindow?.takeIf { it.packageName?.toString() in rules.apps }
            ?: windows.firstNotNullOfOrNull { w -> w.root?.takeIf { it.packageName?.toString() in rules.apps } }

    private fun appVersion(pkg: String): Long {
        val now = System.currentTimeMillis()
        versions[pkg]?.let { (code, readAt) -> if (now - readAt <= 60_000) return code }
        val code = runCatching {
            val info = packageManager.getPackageInfo(pkg, 0)
            if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
        }.getOrDefault(0)
        versions[pkg] = code to now
        return code
    }

    private fun syncInspector() {
        if (prefs.inspector) overlays.showInspectorButton { requestDump() } else overlays.hideInspectorButton()
    }

    /** From the floating button, or from the notification's Dump screen action (which closes the shade first). */
    fun requestDump(fromNotification: Boolean = false) {
        if (!fromNotification) {
            worker.post(::dumpScreen)
            return
        }
        performGlobalAction(if (Build.VERSION.SDK_INT >= 31) GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE else GLOBAL_ACTION_BACK)
        worker.postDelayed(::dumpScreen, 800)
    }

    /** Saves Instagram's current view tree (IDs, classes, descriptions, bounds; no text) to app storage. */
    private fun dumpScreen() {
        val root = watchedRoot()
        val msg = if (root == null) {
            "Open Instagram or TikTok first"
        } else {
            val pkg = root.packageName.toString()
            val file = saveDump(this, ScreenDump(pkg, appVersion(pkg), windowClass, lastScreen, root.dumpTree()))
            "Saved ${file.name}"
        }
        main.post { Toast.makeText(this, msg, Toast.LENGTH_SHORT).show() }
    }

    override fun onInterrupt() {}

    companion object {
        /** The running service, for notification actions; null when it isn't running. */
        @Volatile var instance: java.lang.ref.WeakReference<AntiScrollService>? = null
    }

    override fun onDestroy() {
        if (::prefs.isInitialized) {
            prefs.sp.unregisterOnSharedPreferenceChangeListener(prefsListener)
            overlays.hideAll()
            main.removeCallbacks(statusRefresh)
            Notifier.cancelAll(this)
            thread.quitSafely()
        }
        Diagnostics.state.value = Diagnostics.state.value.copy(running = false)
        instance = null
        // Switched off or killed: say so now rather than at the next watch alarm. It clears on reconnect.
        if (Prefs(this).consented) Notifier.showServiceOff(this)
        super.onDestroy()
    }
}

/** Answers classifier questions from the live tree, memoised for one classification. */
class AndroidUiQuery(private val root: AccessibilityNodeInfo, override val windowClass: String?) : UiQuery {
    override val packageName = root.packageName?.toString().orEmpty()
    override val screenHeight = Rect().also { root.getBoundsInScreen(it) }.height().takeIf { it > 0 }
    private val byId = HashMap<Pair<String, List<String>>, List<UiNode>>()
    private val byDesc = HashMap<Pair<String, List<String>>, List<UiNode>>()
    private val byText = HashMap<Pair<String, List<String>>, List<UiNode>>()

    override fun nodesWithId(fullId: String, within: List<String>) = byId.getOrPut(fullId to within) {
        root.findVisibleById(fullId, within).map { it.toUiNode() }
    }

    override fun nodesWithDescription(desc: String, within: List<String>) = byDesc.getOrPut(desc to within) {
        root.findVisibleByDescription(desc, within).map { it.toUiNode() }
    }

    override fun nodesWithText(text: String, within: List<String>) = byText.getOrPut(text to within) {
        root.findAccessibilityNodeInfosByText(text)
            .filter { it.isVisibleToUser && it.text?.toString().equals(text, ignoreCase = true) && it.isInside(within) }
            .map { it.toUiNode() }
    }
}

/** On-screen nodes with this ID, inside one of the [within] containers when given. */
fun AccessibilityNodeInfo.findVisibleById(id: String, within: List<String> = emptyList()): List<AccessibilityNodeInfo> =
    findAccessibilityNodeInfosByViewId(id).filter { it.isVisibleToUser && it.isInside(within) }

/**
 * On-screen nodes whose content description is exactly [desc], inside the [within] containers.
 * With no containers it searches the whole screen; rules then require a screen region (bottomFraction),
 * so captions and chat text that merely contain the word never count.
 */
fun AccessibilityNodeInfo.findVisibleByDescription(desc: String, within: List<String>): List<AccessibilityNodeInfo> {
    val candidates = if (within.isEmpty()) findAccessibilityNodeInfosByText(desc)
    else within.flatMap { findVisibleById(it) }.flatMap { it.descendants() }
    return candidates.filter { it.isVisibleToUser && it.contentDescription?.toString().equals(desc, ignoreCase = true) }
}

private fun AccessibilityNodeInfo.isInside(within: List<String>): Boolean {
    if (within.isEmpty()) return true
    var p = parent
    var depth = 0
    while (p != null && depth++ < 40) {
        if (p.viewIdResourceName in within) return true
        p = p.parent
    }
    return false
}

/** Breadth-first, bounded: containers such as the nav bar are small. */
private fun AccessibilityNodeInfo.descendants(maxNodes: Int = 200): List<AccessibilityNodeInfo> {
    val out = ArrayList<AccessibilityNodeInfo>()
    val queue = ArrayDeque(listOf(this))
    while (queue.isNotEmpty() && out.size < maxNodes) {
        val n = queue.removeFirst()
        out += n
        for (i in 0 until n.childCount) n.getChild(i)?.let { queue.addLast(it) }
    }
    return out
}

/** Writes a dump to app storage, where Diagnostics lists and shares it. */
fun saveDump(context: android.content.Context, dump: ScreenDump): File {
    val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
    val file = File(context.filesDir, "dumps/${stamp}_${dump.classifiedAs}.json").apply { parentFile?.mkdirs() }
    file.writeText(dump.toJson())
    Diagnostics.state.value = Diagnostics.state.value.copy(lastDump = file.name)
    return file
}

// shortcut: nodes are not recycled on API < 33 (GC reclaims them), recycle if profiling shows pressure.
/** [screenHeight] > 0 keeps the node's text when it is a short label in a tab strip ([DumpLabels]). */
fun AccessibilityNodeInfo.toUiNode(children: List<UiNode> = emptyList(), screenHeight: Int = 0): UiNode {
    val r = Rect().also { getBoundsInScreen(it) }
    return UiNode(
        id = viewIdResourceName,
        cls = className?.toString(),
        desc = contentDescription?.toString(),
        text = text?.takeIf { DumpLabels.keep(it, r.top, r.bottom, screenHeight) }?.toString(),
        selected = isSelected,
        clickable = isClickable,
        visible = isVisibleToUser,
        bounds = listOf(r.left, r.top, r.right, r.bottom),
        children = children,
    )
}

fun AccessibilityNodeInfo.dumpTree(depth: Int = 0, screenHeight: Int = Rect().also { getBoundsInScreen(it) }.height()): UiNode =
    toUiNode(if (depth > 80) emptyList() else (0 until childCount).mapNotNull { getChild(it)?.dumpTree(depth + 1, screenHeight) }, screenHeight)
