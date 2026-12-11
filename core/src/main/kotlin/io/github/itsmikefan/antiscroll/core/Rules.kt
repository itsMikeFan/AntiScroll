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

data class AppRules(val packageName: String, val homeTab: NodeMatcher, val screens: List<ScreenRule>, val feedCovers: FeedCovers? = null) {
    companion object {
        fun parse(pkg: String, o: JsonObject) = AppRules(
            packageName = pkg,
            homeTab = NodeMatcher.parse(pkg, o["homeTab"]?.jsonObject ?: JsonObject(emptyMap())),
            screens = o["screens"]!!.jsonArray.map { ScreenRule.parse(pkg, it.jsonObject) },
            feedCovers = o["feedCovers"]?.jsonObject?.let { FeedCovers.parse(pkg, it) },
        )
    }
}

/**
 * Finds a node by any of its resource IDs or content descriptions, inside the [within] containers,
 * or else in the bottom [bottomFraction] of the screen (where the nav bar is).
 */
data class NodeMatcher(val ids: List<String>, val descriptions: List<String>, val within: List<String>, val bottomFraction: Double?) {
    companion object {
        fun parse(pkg: String, o: JsonObject) = NodeMatcher(
            ids = o.strings("ids").map { fullId(pkg, it) },
            descriptions = o.strings("descriptions"),
            within = o.strings("within").map { fullId(pkg, it) },
            bottomFraction = o["bottomFraction"]?.jsonPrimitive?.doubleOrNull,
        ).also { require(it.descriptions.isEmpty() || it.within.isNotEmpty() || it.bottomFraction != null) { "descriptions need within or bottomFraction" } }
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

    /**
     * Any on-screen node with one of these IDs (selected, if [selected] is set), inside one of the
     * [within] containers when that list is not empty.
     */
    data class ViewId(
        val ids: List<String>,
        val selected: Boolean?,
        val within: List<String>,
        val bottomFraction: Double?,
        override val weight: Double,
        /** The node must be at least this share of the screen's height (a full-screen pager, not a thumbnail). */
        val minHeightFraction: Double? = null,
        val topFraction: Double? = null,
    ) : Signal

    /**
     * An on-screen node with one of these exact content descriptions (per locale), inside a [within]
     * container, in the bottom [bottomFraction] or in the top [topFraction] of the screen.
     */
    data class Description(
        val values: List<String>,
        val selected: Boolean?,
        val within: List<String>,
        val bottomFraction: Double?,
        override val weight: Double,
        val topFraction: Double? = null,
    ) : Signal

    /** Like [Description], but matching the node's visible text (TikTok labels its tabs with text). */
    data class Text(
        val values: List<String>,
        val selected: Boolean?,
        val within: List<String>,
        val bottomFraction: Double?,
        val topFraction: Double?,
        override val weight: Double,
    ) : Signal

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
            val within = o.strings("within").map { fullId(pkg, it) }
            val bottom = o["bottomFraction"]?.jsonPrimitive?.doubleOrNull
            val top = o["topFraction"]?.jsonPrimitive?.doubleOrNull
            // Unscoped label matching hit captions and chats, so a container or a screen region is required.
            val scoped = within.isNotEmpty() || bottom != null || top != null
            return when (val t = o.str("type")) {
                "viewId" -> ViewId(o.strings("ids").map { fullId(pkg, it) }, sel, within, bottom, w, o["minHeightFraction"]?.jsonPrimitive?.doubleOrNull, top)
                "description" -> {
                    require(scoped) { "description signals need within, bottomFraction or topFraction" }
                    Description(o.strings("values"), sel, within, bottom, w, top)
                }
                "text" -> {
                    require(scoped) { "text signals need within, bottomFraction or topFraction" }
                    Text(o.strings("values"), sel, within, bottom, top, w)
                }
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

internal fun JsonObject.strings(key: String) = this[key]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList()
