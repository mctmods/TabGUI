package triangled.tabgui.client

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.polyfrost.oneconfig.api.ui.v1.keybind.OneConfigKeybind

/** One stored entry, as JSON: its type, its value and the user's name for it (blank means the default name). */
sealed class Entry {
	abstract val name: String

	abstract fun named(name: String): Entry

	data class Key(val mapping: String, override val name: String = "") : Entry() {
		override fun named(name: String) = copy(name = name)
	}

	data class Message(val text: String, override val name: String = "") : Entry() {
		override fun named(name: String) = copy(name = name)
	}

	/** Keys pressed as if typed: [keys] and [mouse] are platform input codes, [mods] OneConfig's modifier flags. */
	data class Chord(val keys: List<Int> = emptyList(), val mouse: List<Int> = emptyList(), val mods: Int = 0, override val name: String = "") : Entry() {
		override fun named(name: String) = copy(name = name)
	}

	/** Opens a mod's settings; [id] is its config's id, as [ModConfigs] lists it. */
	data class Config(val id: String, override val name: String = "") : Entry() {
		override fun named(name: String) = copy(name = name)
	}

	/** A category by the id of its option group, such as "category3". */
	data class Category(val id: String, override val name: String = "") : Entry() {
		override fun named(name: String) = copy(name = name)
	}

	fun encode(): String = JsonObject().also { json ->
		val (type, value) = when (this) {
			is Key -> "key" to mapping
			is Message -> "message" to text
			is Category -> "category" to id
			is Config -> "config" to id
			is Chord -> "chord" to null
		}
		json.addProperty("type", type)
		value?.let { json.addProperty("value", it) }
		if (this is Chord) {
			json.add("keys", JsonArray().apply { keys.forEach(::add) })
			json.add("mouse", JsonArray().apply { mouse.forEach(::add) })
			json.addProperty("mods", mods)
		}
		if (name.isNotBlank()) json.addProperty("name", name)
	}.toString()

	companion object {
		/** Also reads the short "key:", "msg:" and "cat:" form; anything unreadable becomes a message so nothing is lost. */
		fun decode(raw: String): Entry {
			val json = runCatching { JsonParser.parseString(raw).asJsonObject }.getOrNull()
				?: return when {
					raw.startsWith("key:") -> Key(raw.removePrefix("key:"))
					raw.startsWith("cat:") -> Category(raw.removePrefix("cat:"))
					else -> Message(raw.removePrefix("msg:"))
				}
			fun ints(array: JsonElement?) = array?.asJsonArray?.map { it.asInt }.orEmpty()
			val value = json["value"]?.asString.orEmpty()
			val name = json["name"]?.asString.orEmpty()
			return when (json["type"]?.asString) {
				"key" -> Key(value, name)
				"category" -> Category(value, name)
				"config" -> Config(value, name)
				"chord" -> Chord(ints(json["keys"]), ints(json["mouse"]), json["mods"]?.asInt ?: 0, name)
				else -> Message(value, name)
			}
		}
	}
}

/** A keybind holding [keys], [mouse] and [mods], only for OneConfig's recorder and labels; never registered. */
fun chordKeybind(keys: List<Int>, mouse: List<Int>, mods: Int) =
	OneConfigKeybind(keys.toIntArray().takeIf { it.isNotEmpty() }, mouse.toIntArray().takeIf { it.isNotEmpty() }, mods.toByte(), 0L) { true }

/** Like "Ctrl + G" or "F3 + H"; "None" when no key is set. */
fun chordLabel(keys: List<Int>, mouse: List<Int>, mods: Int): String = chordKeybind(keys, mouse, mods).displayName()
