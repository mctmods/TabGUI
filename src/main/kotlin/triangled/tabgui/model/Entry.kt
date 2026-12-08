package triangled.tabgui.model

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * One entry of the TabGUI, stored as JSON: its type, its value and the user's name for it (blank
 * means the default name).
 */
sealed class Entry {
    abstract val name: String

    abstract fun named(name: String): Entry

    /** Fires the KeyMapping whose translation key is [mapping], e.g. "key.jump". */
    data class Key(val mapping: String, override val name: String = "") : Entry() {
        override fun named(name: String) = copy(name = name)
    }

    /** Sends [text] to chat, or runs it as a command when it starts with "/". */
    data class Message(val text: String, override val name: String = "") : Entry() {
        override fun named(name: String) = copy(name = name)
    }

    /**
     * Presses keys as if they were typed, so whatever they do in game happens, including combos
     * like F3 + H. [keys] and [mouse] are platform input codes pressed in order after the modifier
     * keys in [mods] (OneConfig's flags).
     */
    data class Chord(
        val keys: List<Int> = emptyList(),
        val mouse: List<Int> = emptyList(),
        val mods: Int = 0,
        override val name: String = "",
    ) : Entry() {
        override fun named(name: String) = copy(name = name)
    }

    /** Opens the settings of the mod whose config is listed as [id]. */
    data class Config(val id: String, override val name: String = "") : Entry() {
        override fun named(name: String) = copy(name = name)
    }

    /** A category by the id of its option group, such as "category3". */
    data class Category(val id: String, override val name: String = "") : Entry() {
        override fun named(name: String) = copy(name = name)
    }

    fun encode(): String =
        JsonObject()
            .also { json ->
                val (type, value) =
                    when (this) {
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
            }
            .toString()

    companion object {
        /** Anything unreadable becomes a message holding the raw text, so nothing is lost. */
        fun decode(raw: String): Entry = runCatching {
            val json = JsonParser.parseString(raw).asJsonObject
            fun ints(array: JsonElement?) = array?.asJsonArray?.map { it.asInt }.orEmpty()
            val value = json["value"]?.asString.orEmpty()
            val name = json["name"]?.asString.orEmpty()
            when (json["type"]?.asString) {
                "key" -> Key(value, name)
                "category" -> Category(value, name)
                "config" -> Config(value, name)
                "chord" ->
                    Chord(ints(json["keys"]), ints(json["mouse"]), json["mods"]?.asInt ?: 0, name)
                else -> Message(value, name)
            }
        }
            .getOrElse { Message(raw) }
    }
}
