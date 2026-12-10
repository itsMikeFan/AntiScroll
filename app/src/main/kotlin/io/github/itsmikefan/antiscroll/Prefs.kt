package io.github.itsmikefan.antiscroll

import android.content.Context
import android.content.SharedPreferences
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/** Settings and local stats. The service reads these directly, so changes apply immediately. */
class Prefs(context: Context) {
    val sp: SharedPreferences = context.getSharedPreferences("antiscroll", Context.MODE_PRIVATE)

    var consented by bool("consented", false)
    var blockReelsTab by bool("block_reels_tab", true)
    // Off until detection is verified on a real phone: in 0.1.2 it blocked profiles and Messages.
    var blockOtherReels by bool("block_other_reels", false)
    var blockDmSwipe by bool("block_dm_swipe", true)
    var coverFeedReels by bool("cover_feed_reels", true)
    var inspector by bool("inspector", false)
    var pausedUntil by long(PAUSED_UNTIL, 0)
    var bounces by long("stat_bounces", 0)
    var onboarded by bool("onboarded", false)
    private var bouncesDay by long("stat_bounces_day", 0)
    private var bouncesTodayRaw by long("stat_bounces_today", 0)

    /** Reels blocked since local midnight. */
    val bouncesToday: Long get() = if (bouncesDay == today()) bouncesTodayRaw else 0

    fun countBounce() {
        bounces += 1
        bouncesTodayRaw = bouncesToday + 1
        bouncesDay = today()
    }

    private fun today(): Long = java.time.LocalDate.now().toEpochDay()

    /** Inspector mode turns blocking off so every screen, Reels included, can be dumped. */
    fun protectionActive(now: Long = System.currentTimeMillis()) = consented && !inspector && now >= pausedUntil

    private fun bool(key: String, def: Boolean) = object : ReadWriteProperty<Any, Boolean> {
        override fun getValue(thisRef: Any, property: KProperty<*>) = sp.getBoolean(key, def)
        override fun setValue(thisRef: Any, property: KProperty<*>, value: Boolean) = sp.edit().putBoolean(key, value).apply()
    }

    private fun long(key: String, def: Long) = object : ReadWriteProperty<Any, Long> {
        override fun getValue(thisRef: Any, property: KProperty<*>) = sp.getLong(key, def)
        override fun setValue(thisRef: Any, property: KProperty<*>, value: Long) = sp.edit().putLong(key, value).apply()
    }

    companion object {
        const val INSPECTOR = "inspector"
        const val PAUSED_UNTIL = "paused_until"
    }
}
