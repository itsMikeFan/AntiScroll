package io.github.itsmikefan.antiscroll.core

import kotlinx.serialization.json.*

/**
 * Screen rules for every supported app, keyed by package name. Loaded from rules/rules.json,
 * so most app layout changes are a JSON edit, not a code change.
 */
data class Rules(val rulesVersion: Int, val apps: Map<String, AppRules>) {
    companion object {
        fun parse(text: String): Rules {
            val o = Json.parseToJsonElement(text).jsonObject
            require(o["schema"]?.jsonPrimitive?.int == 1) { "Unsupported rules schema" }
            val apps = o["apps"]!!.jsonObject.mapValues { (pkg, v) -> AppRules.parse(pkg, v.jsonObject) }
            return Rules(o["rulesVersion"]?.jsonPrimitive?.int ?: 0, apps)
        }
    }
}

data class AppRules(val packageName: String, val homeTab: NodeMatcher, val screens: List<ScreenRule>) {
    companion object {
        fun parse(pkg: String, o: JsonObject) = AppRules(
            packageName = pkg,
            homeTab = NodeMatcher.parse(pkg, o["homeTab"]?.jsonObject ?: JsonObject(emptyMap())),
            screens = o["screens"]!!.jsonArray.map { ScreenRule.parse(pkg, it.jsonObject) },
        )
    }
}

/** Finds a node by any of its resource IDs or content descriptions. */
data class NodeMatcher(val ids: List<String>, val descriptions: List<String>) {
    companion object {
        fun parse(pkg: String, o: JsonObject) = NodeMatcher(
            ids = o.strings("ids").map { fullId(pkg, it) },
            descriptions = o.strings("descriptions"),
        )
    }
}

data class ScreenRule(
    val screen: String,
    val threshold: Double,
    val minVersionCode: Long?,
    val maxVersionCode: Long?,
    val signals: List<Signal>,
) {
    fun appliesTo(versionCode: Long) =
        (minVersionCode == null || versionCode >= minVersionCode) &&
            (maxVersionCode == null || versionCode <= maxVersionCode)

    companion object {
        fun parse(pkg: String, o: JsonObject) = ScreenRule(
            screen = o.str("screen")!!,
            threshold = o["threshold"]!!.jsonPrimitive.double,
            minVersionCode = o["minVersionCode"]?.jsonPrimitive?.longOrNull,
            maxVersionCode = o["maxVersionCode"]?.jsonPrimitive?.longOrNull,
            signals = o["signals"]!!.jsonArray.map { Signal.parse(pkg, it.jsonObject) },
        )
    }
}

/** One piece of evidence for a screen. Negative weights count against it. */
sealed interface Signal {
    val weight: Double

    /** Any node with one of these IDs is on screen (and selected, if [selected] is set). */
    data class ViewId(val ids: List<String>, val selected: Boolean?, override val weight: Double) : Signal

    /** Any node with one of these content descriptions (per locale) is on screen. */
    data class Description(val values: List<String>, val selected: Boolean?, override val weight: Double) : Signal

    /** The last window-state class name contains one of these strings. */
    data class WindowClass(val contains: List<String>, override val weight: Double) : Signal

    /**
     * The screen the user came from is one of [screens]. Looking back through history, it skips
     * the [skip] screens and any UNKNOWN shorter than [transientMs] (screen transitions).
     */
    data class PreviousScreen(
        val screens: Set<String>,
        val skip: Set<String>,
        val transientMs: Long,
        override val weight: Double,
    ) : Signal

    companion object {
        fun parse(pkg: String, o: JsonObject): Signal {
            val w = o["weight"]!!.jsonPrimitive.double
            val sel = o["selected"]?.jsonPrimitive?.booleanOrNull
            return when (val t = o.str("type")) {
                "viewId" -> ViewId(o.strings("ids").map { fullId(pkg, it) }, sel, w)
                "description" -> Description(o.strings("values"), sel, w)
                "windowClass" -> WindowClass(o.strings("contains"), w)
                "previousScreen" -> PreviousScreen(
                    o.strings("screens").toSet(),
                    o.strings("skip").toSet(),
                    o["transientMs"]?.jsonPrimitive?.longOrNull ?: 1500,
                    w,
                )
                else -> error("Unknown signal type $t")
            }
        }
    }
}

/** Rules may write "clips_tab"; the tree reports "com.instagram.android:id/clips_tab". */
internal fun fullId(pkg: String, id: String) = if (':' in id) id else "$pkg:id/$id"

private fun JsonObject.strings(key: String) = this[key]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList()
