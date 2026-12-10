package io.github.itsmikefan.antiscroll.core

import kotlinx.serialization.json.*

/** One on-screen view, as the accessibility tree reports it. Text content is never recorded. */
data class UiNode(
    val id: String? = null,
    val cls: String? = null,
    val desc: String? = null,
    val selected: Boolean = false,
    val clickable: Boolean = false,
    val bounds: List<Int>? = null, // left, top, right, bottom in screen pixels
    val children: List<UiNode> = emptyList(),
) {
    fun flatten(): Sequence<UiNode> = sequence {
        yield(this@UiNode)
        children.forEach { yieldAll(it.flatten()) }
    }
}

/** What the classifier can ask about the current screen. The app answers it from the live tree. */
interface UiQuery {
    val packageName: String
    val windowClass: String?
    fun nodesWithId(fullId: String): List<UiNode>
    fun nodesWithDescription(desc: String): List<UiNode>
}

/** [UiQuery] over a saved tree: used by tests and golden dumps. */
class TreeQuery(
    root: UiNode,
    override val packageName: String,
    override val windowClass: String? = null,
) : UiQuery {
    private val all = root.flatten().toList()
    override fun nodesWithId(fullId: String) = all.filter { it.id == fullId }
    override fun nodesWithDescription(desc: String) = all.filter { it.desc.equals(desc, ignoreCase = true) }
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
            if (n.selected) put("selected", true)
            if (n.clickable) put("clickable", true)
            n.bounds?.let { b -> putJsonArray("bounds") { b.forEach { add(it) } } }
            if (n.children.isNotEmpty()) putJsonArray("children") { n.children.forEach { add(nodeToJson(it)) } }
        }

        private fun nodeFromJson(o: JsonObject): UiNode = UiNode(
            id = o.str("id"),
            cls = o.str("cls"),
            desc = o.str("desc"),
            selected = o["selected"]?.jsonPrimitive?.booleanOrNull ?: false,
            clickable = o["clickable"]?.jsonPrimitive?.booleanOrNull ?: false,
            bounds = o["bounds"]?.jsonArray?.map { it.jsonPrimitive.int },
            children = o["children"]?.jsonArray?.map { nodeFromJson(it.jsonObject) } ?: emptyList(),
        )
    }
}

internal fun JsonObject.str(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull
