package triangled.tabgui.model

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/** One entry of the TabGUI tree. [name] is the user's custom name; null means "show the default name". */
sealed class Node {
	var name: String? = null

	class Category(val children: MutableList<Node> = mutableListOf()) : Node()

	/** Fires the KeyMapping whose translation key is [mapping], e.g. "key.jump". */
	class Keybind(var mapping: String) : Node()

	/** Sends [text] to chat, or runs it as a command when it starts with "/". */
	class Message(var text: String) : Node()
}

/** Finds the category that directly contains [node], searching from this category down. */
fun Node.Category.parentOf(node: Node): Node.Category? {
	if (children.any { it === node }) return this
	return children.firstNotNullOfOrNull { (it as? Node.Category)?.parentOf(node) }
}

object TreeJson {
	fun write(root: Node.Category): String = toJson(root).toString()

	/** Throws on malformed input; callers decide the fallback. Unknown node types are skipped. */
	fun read(json: String): Node.Category =
		fromJson(JsonParser.parseString(json)) as? Node.Category
			?: throw IllegalArgumentException("Root of the TabGUI tree must be a category")

	private fun toJson(node: Node): JsonObject = JsonObject().apply {
		when (node) {
			is Node.Category -> {
				addProperty("type", "category")
				add("children", JsonArray().also { array -> node.children.forEach { array.add(toJson(it)) } })
			}
			is Node.Keybind -> {
				addProperty("type", "keybind")
				addProperty("mapping", node.mapping)
			}
			is Node.Message -> {
				addProperty("type", "message")
				addProperty("text", node.text)
			}
		}
		node.name?.let { addProperty("name", it) }
	}

	private fun fromJson(element: JsonElement): Node? {
		val obj = element.asJsonObject
		val node = when (obj["type"]?.asString) {
			"category" -> Node.Category(obj.getAsJsonArray("children")?.mapNotNull(::fromJson)?.toMutableList() ?: mutableListOf())
			"keybind" -> Node.Keybind(obj["mapping"].asString)
			"message" -> Node.Message(obj["text"].asString)
			else -> null
		}
		node?.name = obj["name"]?.takeUnless { it.isJsonNull }?.asString
		return node
	}
}
