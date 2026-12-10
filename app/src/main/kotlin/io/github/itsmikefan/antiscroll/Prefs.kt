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
    var blockOtherReels by bool("block_other_reels", true)
    var inspector by bool("inspector", false)
    var pausedUntil by long("paused_until", 0)
    var bounces by long("stat_bounces", 0)
    var lastUpdateCheck by long("last_update_check", 0)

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
    }
}
