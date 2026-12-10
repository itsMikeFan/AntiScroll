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

/**
 * Receives Instagram's accessibility events, classifies the screen on a background thread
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
    @Volatile private var windowClass: String? = null
    private var lastScreen = UNKNOWN
    private var igVersion = 0L
    private var igVersionReadAt = 0L

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == Prefs.INSPECTOR) main.post(::syncInspector)
    }

    override fun onServiceConnected() {
        thread = HandlerThread("antiscroll").apply { start() }
        worker = Handler(thread.looper)
        prefs = Prefs(this)
        rules = Rules.parse(assets.open("rules.json").bufferedReader().use { it.readText() })
        classifier = Classifier(rules)
        overlays = Overlays(this)
        reels = ReelsBlocker(this, overlays, prefs, main)
        prefs.sp.registerOnSharedPreferenceChangeListener(prefsListener)
        syncInspector()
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
        val root = instagramRoot() ?: return
        val version = instagramVersion()
        val c = classifier.classify(AndroidUiQuery(root, windowClass), version)
        lastScreen = c.screen
        Diagnostics.state.value = Diagnostics.state.value.copy(
            screen = c.screen, score = c.score, instagramVersion = version, recent = classifier.recent,
        )
        rules.apps[INSTAGRAM]?.let { reels.onScreen(c.screen, root, it.homeTab) }
    }

    /** Instagram's window, not our own overlays. */
    private fun instagramRoot(): AccessibilityNodeInfo? =
        rootInActiveWindow?.takeIf { it.packageName == INSTAGRAM }
            ?: windows.firstNotNullOfOrNull { w -> w.root?.takeIf { it.packageName == INSTAGRAM } }

    private fun instagramVersion(): Long {
        val now = System.currentTimeMillis()
        if (now - igVersionReadAt > 60_000) {
            igVersionReadAt = now
            igVersion = runCatching {
                val info = packageManager.getPackageInfo(INSTAGRAM, 0)
                if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
            }.getOrDefault(0)
        }
        return igVersion
    }

    private fun syncInspector() {
        if (prefs.inspector) overlays.showInspectorButton { worker.post(::dumpScreen) } else overlays.hideInspectorButton()
    }

    /** Saves Instagram's current view tree (IDs, classes, descriptions, bounds; no text) to app storage. */
    private fun dumpScreen() {
        val root = instagramRoot()
        val msg = if (root == null) {
            "Open Instagram first"
        } else {
            val dump = ScreenDump(INSTAGRAM, instagramVersion(), windowClass, lastScreen, root.dumpTree())
            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
            val file = File(filesDir, "dumps/${stamp}_$lastScreen.json").apply { parentFile?.mkdirs() }
            file.writeText(dump.toJson())
            Diagnostics.state.value = Diagnostics.state.value.copy(lastDump = file.name)
            "Saved ${file.name}"
        }
        main.post { Toast.makeText(this, msg, Toast.LENGTH_SHORT).show() }
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        if (::prefs.isInitialized) {
            prefs.sp.unregisterOnSharedPreferenceChangeListener(prefsListener)
            overlays.hideAll()
            thread.quitSafely()
        }
        Diagnostics.state.value = Diagnostics.state.value.copy(running = false)
        super.onDestroy()
    }
}

/** Answers classifier questions from the live tree, memoised for one classification. */
class AndroidUiQuery(private val root: AccessibilityNodeInfo, override val windowClass: String?) : UiQuery {
    override val packageName = root.packageName?.toString().orEmpty()
    private val byId = HashMap<String, List<UiNode>>()
    private val byDesc = HashMap<String, List<UiNode>>()

    override fun nodesWithId(fullId: String) = byId.getOrPut(fullId) {
        root.findAccessibilityNodeInfosByViewId(fullId).map { it.toUiNode() }
    }

    override fun nodesWithDescription(desc: String) = byDesc.getOrPut(desc) {
        root.findAccessibilityNodeInfosByText(desc) // matches text too; keep exact descriptions only
            .filter { it.contentDescription?.toString().equals(desc, ignoreCase = true) }
            .map { it.toUiNode() }
    }
}

// shortcut: nodes are not recycled on API < 33 (GC reclaims them), recycle if profiling shows pressure.
fun AccessibilityNodeInfo.toUiNode(children: List<UiNode> = emptyList()): UiNode {
    val r = Rect().also { getBoundsInScreen(it) }
    return UiNode(
        id = viewIdResourceName,
        cls = className?.toString(),
        desc = contentDescription?.toString(),
        selected = isSelected,
        clickable = isClickable,
        bounds = listOf(r.left, r.top, r.right, r.bottom),
        children = children,
    )
}

fun AccessibilityNodeInfo.dumpTree(depth: Int = 0): UiNode =
    toUiNode(if (depth > 80) emptyList() else (0 until childCount).mapNotNull { getChild(it)?.dumpTree(depth + 1) })
