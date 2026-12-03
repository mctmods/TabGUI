package triangled.tabgui.model

/**
 * Arrow-key navigation state over a [Node.Category] tree.
 * [open] is the chain of opened categories (root first); [selected] holds the selected child index for each of them.
 */
class Navigator(root: Node.Category) {
	var root: Node.Category = root
		set(value) {
			field = value
			reset()
		}

	private val open = mutableListOf(root)
	private val selected = mutableListOf(0)

	/** Opened categories, outermost first, paired with their selected child index. */
	val columns: List<Pair<Node.Category, Int>> get() = open.zip(selected)

	private val current get() = open.last()

	fun up() = move(-1)

	fun down() = move(1)

	/** Opens the selected category, or returns the selected leaf for the caller to activate. */
	fun right(): Node? {
		val node = current.children.getOrNull(selected.last()) ?: return null
		if (node !is Node.Category) return node
		if (node.children.isNotEmpty()) {
			open += node
			selected += 0
		}
		return null
	}

	/** Closes every opened category and selects the first row. */
	fun reset() {
		open.clear()
		selected.clear()
		sanitize()
	}

	fun left() {
		if (open.size > 1) {
			open.removeLast()
			selected.removeLast()
		}
	}

	/** Re-validates the state after the tree was edited: drops removed categories and clamps indices. */
	fun sanitize() {
		if (open.firstOrNull() !== root) {
			open.clear()
			selected.clear()
			open += root
			selected += 0
		}
		for (i in 1 until open.size) {
			val index = open[i - 1].children.indexOfFirst { it === open[i] }
			if (index < 0 || open[i].children.isEmpty()) {
				while (open.size > i) {
					open.removeLast()
					selected.removeLast()
				}
				break
			}
			selected[i - 1] = index
		}
		for (i in open.indices) selected[i] = selected[i].coerceIn(0, (open[i].children.size - 1).coerceAtLeast(0))
	}

	private fun move(delta: Int) {
		val size = current.children.size
		if (size == 0) return
		selected[selected.lastIndex] = Math.floorMod(selected.last() + delta, size)
	}
}
