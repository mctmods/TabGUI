package triangled.tabgui.model

/** One entry of the TabGUI tree. */
sealed class Node {
	/** [name] is the user's name for it; null means the default name. */
	class Category(val children: MutableList<Node> = mutableListOf(), val name: String? = null) : Node()

	/** Fires the KeyMapping whose translation key is [mapping], e.g. "key.jump". */
	class Keybind(val mapping: String, val name: String? = null) : Node()

	/** Sends [text] to chat, or runs it as a command when it starts with "/"; [repeatTicks] above zero repeats it. */
	class Message(val text: String, val name: String? = null, val repeatTicks: Int = 0) : Node()
}
