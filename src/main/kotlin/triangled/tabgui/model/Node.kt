package triangled.tabgui.model

/** One entry of the TabGUI tree. */
sealed class Node {
	/** [name] is the user's name for it; null means the default name. */
	class Category(val children: MutableList<Node> = mutableListOf(), val name: String? = null) : Node()

	/** Fires the KeyMapping whose translation key is [mapping], e.g. "key.jump". */
	class Keybind(val mapping: String, val name: String? = null) : Node()

	/**
	 * Presses keys as if they were typed, so whatever they do in game happens, including combos like F3 + H.
	 * [keys] and [mouse] are platform input codes pressed in order after the modifier keys in [mods] (OneConfig's flags).
	 */
	class Chord(val keys: List<Int>, val mouse: List<Int>, val mods: Int, val name: String? = null) : Node()

	/** Sends [text] to chat, or runs it as a command when it starts with "/". */
	class Message(val text: String, val name: String? = null) : Node()

	/** Opens the settings of the mod whose config is listed as [id]. */
	class Config(val id: String, val name: String? = null) : Node()
}
