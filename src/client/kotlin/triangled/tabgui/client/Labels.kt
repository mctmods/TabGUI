package triangled.tabgui.client

import net.minecraft.client.KeyMapping
import net.minecraft.client.resources.language.I18n
import org.polyfrost.oneconfig.api.ui.v1.keybind.OneConfigKeybind
import triangled.tabgui.model.Entry

/** The name shown in the TabGUI: the user's, or else [defaultLabel]. */
fun Entry.label(): String = name.ifBlank { defaultLabel() }

/** The name an entry gets when the user gives it none. */
fun Entry.defaultLabel(): String = when (this) {
	is Entry.Key -> keyLabel(mapping)
	is Entry.Message -> text
	is Entry.Chord -> chordLabel(keys, mouse, mods)
	is Entry.Config -> ModConfigs.title(id) ?: "Missing mod"
	is Entry.Category -> TabGuiConfig.slot(id)?.takeIf { it.used }?.name?.ifBlank { "Category" } ?: "Deleted category"
}

fun keyLabel(mapping: String): String = KeyMapping.get(mapping)?.let { I18n.get(it.name) } ?: mapping

/** A keybind holding [keys], [mouse] and [mods], only for OneConfig's recorder and labels; never registered. */
fun chordKeybind(keys: List<Int>, mouse: List<Int>, mods: Int) =
	OneConfigKeybind(keys.toIntArray().takeIf { it.isNotEmpty() }, mouse.toIntArray().takeIf { it.isNotEmpty() }, mods.toByte(), 0L) { true }

/** Like "Ctrl + G" or "F3 + H"; "None" when no key is set. */
fun chordLabel(keys: List<Int>, mouse: List<Int>, mods: Int): String = chordKeybind(keys, mouse, mods).displayName()
