package io.github.itsmikefan.antiscroll.core

import kotlinx.serialization.json.*

/**
 * One on-screen view, as the accessibility tree reports it. Text is recorded only for short labels
 * in the tab and title strips (see [DumpLabels]), never for chats, captions or comments.
 */
data class UiNode(
    val id: String? = null,
    val cls: String? = null,
    val desc: String? = null,
    val text: String? = null,
    val selected: Boolean = false,
    val clickable: Boolean = false,
    val bounds: List<Int>? = null, // left, top, right, bottom in screen pixels
    /** Whether Android reports the view as on screen. Off-screen views never count as evidence. */
    val visible: Boolean = true,
    val children: List<UiNode> = emptyList(),
) {
    fun flatten(): Sequence<UiNode> = sequence {
        yield(this@UiNode)
        children.forEach { yieldAll(it.flatten()) }
    }
}

/**
 * What the classifier can ask about the current screen. The app answers it from the live tree.
 * Only on-screen nodes are returned. [within], when given, keeps only nodes inside a container
 * with one of those IDs (for example the bottom navigation bar).
 */
interface UiQuery {
    val packageName: String
    val windowClass: String?

    /** Height of the app's window in pixels, for position clues; null if unknown. */
    val screenHeight: Int?
    fun nodesWithId(fullId: String, within: List<String> = emptyList()): List<UiNode>

    /** Exact content-description match, inside the [within] containers when given. */
    fun nodesWithDescription(desc: String, within: List<String>): List<UiNode>

    /** Exact visible-text match, inside the [within] containers when given. */
    fun nodesWithText(text: String, within: List<String>): List<UiNode>
}

/** Text kept in dumps: labels up to this length in the top 20% or bottom 15% of the screen. */
object DumpLabels {
    const val TOP = 0.2
    const val BOTTOM = 0.15
    const val MAX_LENGTH = 24

    fun keep(text: CharSequence?, top: Int, bottom: Int, screenHeight: Int): Boolean =
        text != null && text.length <= MAX_LENGTH && screenHeight > 0 &&
            (bottom <= screenHeight * TOP || top >= screenHeight * (1 - BOTTOM))
}

/** [UiQuery] over a saved tree: used by tests and golden dumps. */
class TreeQuery(
    root: UiNode,
    override val packageName: String,
    override val windowClass: String? = null,
) : UiQuery {
    private class Entry(val node: UiNode, val ancestors: List<String>)

    override val screenHeight = root.bounds?.let { it[3] - it[1] }

    private val all = buildList {
        fun walk(n: UiNode, ancestors: List<String>, parentVisible: Boolean) {
            val visible = parentVisible && n.visible
            if (visible) add(Entry(n, ancestors))
            val next = if (n.id != null) ancestors + n.id else ancestors
            n.children.forEach { walk(it, next, visible) }
        }
        walk(root, emptyList(), true)
    }

    private fun List<Entry>.inside(within: List<String>) =
        if (within.isEmpty()) this else filter { e -> e.ancestors.any { it in within } }

    override fun nodesWithId(fullId: String, within: List<String>) =
        all.filter { it.node.id == fullId }.inside(within).map { it.node }

    override fun nodesWithDescription(desc: String, within: List<String>) =
        all.filter { it.node.desc.equals(desc, ignoreCase = true) }.inside(within).map { it.node }

    override fun nodesWithText(text: String, within: List<String>) =
        all.filter { it.node.text.equals(text, ignoreCase = true) }.inside(within).map { it.node }
}

/** A screen dump as the in-app Inspector saves it. */
data class ScreenDump(
    val packageName: String,
    val versionCode: Long,
    val windowClass: String?,
    val classifiedAs: String?,
    val root: UiNode,
) {
    fun query() = TreeQuery(root, packageName, windowClass)

    fun toJson(): String = json.encodeToString(JsonElement.serializer(), buildJsonObject {
        put("format", 1)
        put("packageName", packageName)
        put("versionCode", versionCode)
        windowClass?.let { put("windowClass", it) }
        classifiedAs?.let { put("classifiedAs", it) }
        put("root", nodeToJson(root))
    })

    companion object {
        private val json = Json { prettyPrint = true }

        fun fromJson(text: String): ScreenDump {
            val o = Json.parseToJsonElement(text).jsonObject
            return ScreenDump(
                packageName = o.str("packageName")!!,
                versionCode = o["versionCode"]?.jsonPrimitive?.longOrNull ?: 0,
                windowClass = o.str("windowClass"),
                classifiedAs = o.str("classifiedAs"),
                root = nodeFromJson(o["root"]!!.jsonObject),
            )
        }

        private fun nodeToJson(n: UiNode): JsonObject = buildJsonObject {
            n.id?.let { put("id", it) }
            n.cls?.let { put("cls", it) }
            n.desc?.let { put("desc", it) }
            n.text?.let { put("text", it) }
            if (n.selected) put("selected", true)
            if (n.clickable) put("clickable", true)
            if (!n.visible) put("visible", false)
            n.bounds?.let { b -> putJsonArray("bounds") { b.forEach { add(it) } } }
            if (n.children.isNotEmpty()) putJsonArray("children") { n.children.forEach { add(nodeToJson(it)) } }
        }

        private fun nodeFromJson(o: JsonObject): UiNode = UiNode(
            id = o.str("id"),
            cls = o.str("cls"),
            desc = o.str("desc"),
            text = o.str("text"),
            selected = o["selected"]?.jsonPrimitive?.booleanOrNull ?: false,
            clickable = o["clickable"]?.jsonPrimitive?.booleanOrNull ?: false,
            visible = o["visible"]?.jsonPrimitive?.booleanOrNull ?: true,
            bounds = o["bounds"]?.jsonArray?.map { it.jsonPrimitive.int },
            children = o["children"]?.jsonArray?.map { nodeFromJson(it.jsonObject) } ?: emptyList(),
        )
    }
}

internal fun JsonObject.str(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull
