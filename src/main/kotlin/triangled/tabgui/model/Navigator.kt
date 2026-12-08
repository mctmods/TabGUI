package triangled.tabgui.model

/**
 * Arrow-key navigation state over a [Node] tree. [open] is the chain of opened categories (root
 * first); [selected] holds the selected child index for each of them.
 */
class Navigator(root: Node) {
    var root: Node = root
        set(value) {
            field = value
            reset()
        }

    private val open = mutableListOf(root)
    private val selected = mutableListOf(0)

    val columns: List<Pair<Node, Int>>
        get() = open.zip(selected)

    private val current
        get() = open.last()

    fun up() = move(-1)

    fun down() = move(1)

    /** Opens the selected category, or returns the selected leaf for the caller to activate. */
    fun right(): Entry? {
        val node = current.children.getOrNull(selected.last()) ?: return null
        if (node.entry !is Entry.Category) return node.entry
        if (node.children.isNotEmpty()) {
            open += node
            selected += 0
        }
        return null
    }

    fun left() {
        if (open.size > 1) {
            open.removeLast()
            selected.removeLast()
        }
    }

    /** Closes every opened category and selects the first row. */
    fun reset() {
        open.clear()
        open += root
        selected.clear()
        selected += 0
    }

    private fun move(delta: Int) {
        val size = current.children.size
        if (size == 0) return
        selected[selected.lastIndex] = Math.floorMod(selected.last() + delta, size)
    }
}
