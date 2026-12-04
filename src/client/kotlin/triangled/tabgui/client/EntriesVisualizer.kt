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
import java.util.function.Predicate

/**
 * An ordered list mixing keybinds, key presses, messages, mod configs and categories, drawn on OneConfig's own page.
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
		val categoryLabel = { id: String -> categories[id] ?: "Deleted category" }
		val configs = remember { ModConfigs.ids() }
		val configLabel = { id: String -> ModConfigs.title(id) ?: "Missing mod" }
		val mappings = remember { Minecraft.getInstance().options.keyMappings.map(KeyMapping::getName).sortedBy(::keyLabel) }
		Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
			entries.forEachIndexed { index, raw ->
				Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
					val replace = { value: String -> set(entries.toMutableList().apply { this[index] = value }) }
					val entry = Entry.decode(raw)
					when (entry) {
						is Entry.Key -> Select(entry.mapping, mappings, { replace(entry.copy(mapping = it).encode()) }, Modifier.weight(2f), label = ::keyLabel)
						is Entry.Message -> TextField(entry.text, { replace(entry.copy(text = it).encode()) }, Modifier.weight(2f), placeholder = "Chat message or /command")
						is Entry.Category -> Select(entry.id, categories.keys.toList(), { replace(entry.copy(id = it).encode()) }, Modifier.weight(2f), label = categoryLabel)
						is Entry.Config -> Select(entry.id, (configs + entry.id).distinct(), { replace(entry.copy(id = it).encode()) }, Modifier.weight(2f), label = configLabel)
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
						is Entry.Config -> configLabel(entry.id)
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
				TextButton(
					"+ Config", { set(entries + Entry.Config(configs.first()).encode()) }, Modifier.weight(1f),
					size = ControlSize.Compact, enabled = configs.isNotEmpty(), fillWidth = true,
				)
			}
		}
	}
}
