package io.github.itsmikefan.antiscroll

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.PixelFormat
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.widget.TextView

/** Owns every overlay window, so features never stack windows. Main thread only. */
class Overlays(private val service: AccessibilityService) {
    private val wm = service.getSystemService(WindowManager::class.java)
    private val audio = service.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val autoHide = Runnable { hideCover() }
    private var cover: View? = null
    private var inspectorButton: View? = null
    private val feedCovers = ArrayList<View>()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
        .setOnAudioFocusChangeListener { }
        .build()

    /**
     * Opaque full-screen card shown while bouncing out of Reels, so no video frames are visible.
     * Always hides itself within [maxMs]: if detection goes wrong the user is never locked out.
     */
    fun showCover(maxMs: Long = 1500) {
        if (cover == null) {
            cover = TextView(service).apply {
                text = "Reels are blocked\n\nAntiScroll"
                gravity = Gravity.CENTER
                textSize = 20f
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.rgb(16, 20, 24))
                isClickable = true // swallow touches while it is up
            }
            wm.addView(cover, params(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, touchable = true))
            audio.requestAudioFocus(focus) // mutes a reel that started playing, on most devices
        }
        main.removeCallbacks(autoHide)
        main.postDelayed(autoHide, maxMs)
    }

    fun hideCover() {
        main.removeCallbacks(autoHide)
        cover?.let { wm.removeView(it); audio.abandonAudioFocusRequest(focus) }
        cover = null
    }

    fun showInspectorButton(onTap: () -> Unit) {
        if (inspectorButton != null) return
        val button = TextView(service).apply {
            text = "Dump screen"
            textSize = 16f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(61, 90, 254))
            setPadding(36, 28, 36, 28)
            isClickable = true
            setOnClickListener { onTap() }
        }
        val p = params(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, touchable = true).apply {
            gravity = Gravity.TOP or Gravity.END
            y = 300
        }
        // If the system refuses the overlay, the notification's Dump screen action still works.
        runCatching { wm.addView(button, p) }.onSuccess { inspectorButton = button }
    }

    fun hideInspectorButton() {
        inspectorButton?.let { wm.removeView(it) }
        inspectorButton = null
    }

    /**
     * Opaque boxes over reels in the feed, one per [rects] entry ([left, top, right, bottom] in screen
     * pixels); an empty list removes them. Touches pass through, so the feed still scrolls.
     */
    fun showFeedCovers(rects: List<List<Int>>) {
        while (feedCovers.size > rects.size) wm.removeView(feedCovers.removeAt(feedCovers.lastIndex))
        rects.forEachIndexed { i, r ->
            val p = params(r[2] - r[0], r[3] - r[1], touchable = false).apply {
                gravity = Gravity.TOP or Gravity.START
                x = r[0]
                y = r[1]
            }
            val view = feedCovers.getOrNull(i)
            if (view != null) {
                wm.updateViewLayout(view, p)
                return@forEachIndexed
            }
            val v = TextView(service).apply {
                text = "Reel hidden by AntiScroll"
                gravity = Gravity.CENTER
                textSize = 16f
                setTextColor(Color.rgb(180, 186, 196))
                setBackgroundColor(Color.rgb(16, 20, 24))
            }
            runCatching { wm.addView(v, p) }.onSuccess { feedCovers += v }
        }
    }

    fun hideAll() {
        hideCover()
        hideInspectorButton()
        showFeedCovers(emptyList())
    }

    private fun params(w: Int, h: Int, touchable: Boolean) = LayoutParams(
        w, h,
        LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        LayoutParams.FLAG_LAYOUT_IN_SCREEN or LayoutParams.FLAG_NOT_FOCUSABLE or
            (if (touchable) 0 else LayoutParams.FLAG_NOT_TOUCHABLE),
        PixelFormat.TRANSLUCENT,
    ).apply {
        if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    }
}
