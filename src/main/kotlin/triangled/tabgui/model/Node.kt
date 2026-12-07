package triangled.tabgui.model

/** One row of the TabGUI: its [entry] and, for a category, the rows inside it. */
class Node(val entry: Entry, val children: List<Node> = emptyList())
