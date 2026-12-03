@file:OptIn(ExperimentalOneConfigUiApi::class)

package triangled.tabgui.client

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import org.polyfrost.oneconfig.api.config.v1.Property
import org.polyfrost.oneconfig.api.config.v1.Visualizer
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.components.ControlSize
import org.polyfrost.oneconfig.api.ui.v1.components.ControlStyle
import org.polyfrost.oneconfig.api.ui.v1.components.KeybindField
import org.polyfrost.oneconfig.api.ui.v1.components.Select
import org.polyfrost.oneconfig.api.ui.v1.components.TextButton
import org.polyfrost.oneconfig.api.ui.v1.components.TextField
import org.polyfrost.oneconfig.api.ui.v1.keybind.OneConfigKeybind
import java.util.function.Predicate

/**
 * An ordered list mixing keybinds, messages and categories, drawn on OneConfig's own page.
 * Each entry is stored as [Entry.encode] gives it.
 */
class EntriesVisualizer : Visualizer {
	@Composable
	override fun visualize(prop: Property<*>) {
		@Suppress("UNCHECKED_CAST") val entriesProp = prop as Property<Array<String>>
		var entries by remember(entriesProp) { mutableStateOf(entriesProp.get().orEmpty().toList()) }
		// Follows changes made elsewhere too, such as a deleted category being taken out
		DisposableEffect(entriesProp) {
			val listener = Predicate<Array<String>> { entries = it.orEmpty().toList(); false }
			entriesProp.addCallback(listener)
			onDispose { entriesProp.removeCallback(listener) }
		}
		fun set(list: List<String>) {
			entries = list
			entriesProp.set(list.toTypedArray())
		}
		fun move(index: Int, step: Int) = set(entries.toMutableList().apply { add(index + step, removeAt(index)) })

		TabGui.version // redraw when a category is added, deleted or renamed
		// A category cannot list itself; deeper loops are cut off when the TabGUI is built
		val owner = prop.getMetadata<String>(TabGuiConfig.OWNER)
		val categories = TabGuiConfig.categories.filter { it.id != owner }.associate { it.id to it.name.ifBlank { "Category" } }
		val mappings = remember { Minecraft.getInstance().options.keyMappings.map(KeyMapping::getName).sortedBy(::keyLabel) }
		Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
			entries.forEachIndexed { index, raw ->
				Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
					val replace = { value: String -> set(entries.toMutableList().apply { this[index] = value }) }
					val entry = Entry.decode(raw)
					val categoryLabel = { id: String -> categories[id] ?: "Deleted category" }
					when (entry) {
						is Entry.Key -> Select(entry.mapping, mappings, { replace(entry.copy(mapping = it).encode()) }, Modifier.weight(2f), label = ::keyLabel)
						is Entry.Message -> {
							TextField(entry.text, { replace(entry.copy(text = it).encode()) }, Modifier.weight(2f), placeholder = "Chat message or /command")
							Select(entry.repeatTicks, REPEAT_CHOICES, { replace(entry.copy(repeatTicks = it).encode()) }, Modifier.weight(1f), label = ::repeatLabel)
						}
						is Entry.Category -> Select(entry.id, categories.keys.toList(), { replace(entry.copy(id = it).encode()) }, Modifier.weight(2f), label = categoryLabel)
						// OneConfig's own recorder: click it, then press the keys (Escape clears)
						is Entry.Chord -> KeybindField(
							chordKeybind(entry.keys, entry.mouse, entry.mods),
							{ kb -> replace(entry.copy(keys = kb?.keyCodes?.toList().orEmpty(), mouse = kb?.mouseBtns?.toList().orEmpty(), mods = kb?.mods?.toInt() ?: 0).encode()) },
							Modifier.weight(2f),
						)
					}
					// The name shown in the TabGUI; empty keeps the default, which the placeholder shows
					val default = when (entry) {
						is Entry.Key -> keyLabel(entry.mapping)
						is Entry.Message -> entry.text.ifBlank { "Name" }
						is Entry.Category -> categoryLabel(entry.id)
						is Entry.Chord -> chordLabel(entry.keys, entry.mouse, entry.mods)
					}
					TextField(entry.name, { replace(entry.named(it).encode()) }, Modifier.weight(1f), placeholder = default)
					TextButton("Up", { move(index, -1) }, size = ControlSize.Compact, enabled = index > 0)
					TextButton("Down", { move(index, 1) }, size = ControlSize.Compact, enabled = index < entries.lastIndex)
					TextButton("Delete", { set(entries.filterIndexed { i, _ -> i != index }) }, style = ControlStyle.Danger, size = ControlSize.Compact)
				}
			}
			Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
				TextButton("+ Keybind", { set(entries + Entry.Key("key.jump").encode()) }, Modifier.weight(1f), size = ControlSize.Compact, fillWidth = true)
				TextButton("+ Key press", { set(entries + Entry.Chord().encode()) }, Modifier.weight(1f), size = ControlSize.Compact, fillWidth = true)
				TextButton("+ Message", { set(entries + Entry.Message("").encode()) }, Modifier.weight(1f), size = ControlSize.Compact, fillWidth = true)
				TextButton(
					"+ Category", { set(entries + Entry.Category(categories.keys.first()).encode()) }, Modifier.weight(1f),
					size = ControlSize.Compact, enabled = categories.isNotEmpty(), fillWidth = true,
				)
			}
		}
	}
}

/** A keybind holding [keys], [mouse] and [mods], only for OneConfig's recorder and labels; never registered. */
fun chordKeybind(keys: List<Int>, mouse: List<Int>, mods: Int) =
	OneConfigKeybind(keys.toIntArray().takeIf { it.isNotEmpty() }, mouse.toIntArray().takeIf { it.isNotEmpty() }, mods.toByte(), 0L) { true }

/** Like "Ctrl + G" or "F3 + H"; "None" when no key is set. */
fun chordLabel(keys: List<Int>, mouse: List<Int>, mods: Int): String = chordKeybind(keys, mouse, mods).displayName()

/** Like CommandKeys: send once per activation, or repeat until activated again. In ticks; 0 sends once. */
private val REPEAT_CHOICES = listOf(0, 10, 20, 40, 100, 200, 600, 1200)

private fun repeatLabel(ticks: Int): String = when {
	ticks <= 0 -> "Send once"
	ticks < 1200 -> "Repeat every ${(ticks / 20.0).toString().removeSuffix(".0")}s"
	else -> "Repeat every ${ticks / 1200}min"
}

/** One stored entry, as JSON: its type, its value and the user's name for it (blank means the default name). */
sealed class Entry {
	abstract val name: String

	abstract fun named(name: String): Entry

	data class Key(val mapping: String, override val name: String = "") : Entry() {
		override fun named(name: String) = copy(name = name)
	}

	/** [repeatTicks] above zero makes activating it start repeating every that many ticks, until activated again. */
	data class Message(val text: String, override val name: String = "", val repeatTicks: Int = 0) : Entry() {
		override fun named(name: String) = copy(name = name)
	}

	/** Keys pressed as if typed: [keys] and [mouse] are platform input codes, [mods] OneConfig's modifier flags. */
	data class Chord(val keys: List<Int> = emptyList(), val mouse: List<Int> = emptyList(), val mods: Int = 0, override val name: String = "") : Entry() {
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
			is Chord -> "chord" to null
		}
		json.addProperty("type", type)
		if (value != null) json.addProperty("value", value)
		if (this is Chord) {
			json.add("keys", JsonArray().apply { keys.forEach(::add) })
			json.add("mouse", JsonArray().apply { mouse.forEach(::add) })
			json.addProperty("mods", mods)
		}
		if (name.isNotBlank()) json.addProperty("name", name)
		if (this is Message && repeatTicks > 0) json.addProperty("repeat", repeatTicks)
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
				"chord" -> Chord(ints(json["keys"]), ints(json["mouse"]), json["mods"]?.asInt ?: 0, name)
				else -> Message(value, name, json["repeat"]?.asInt ?: 0)
			}
		}
	}
}
