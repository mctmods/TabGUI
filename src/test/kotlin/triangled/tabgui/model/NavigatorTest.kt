package triangled.tabgui.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class NavigatorTest {
	private val jump = Node.Keybind("key.jump")
	private val hello = Node.Message("hello")
	private val empty = Node.Category()
	private val inner = Node.Category(mutableListOf(jump, hello))
	private val root = Node.Category(mutableListOf(inner, empty, Node.Message("/help")))

	@Test
	fun upDownWrap() {
		val nav = Navigator(root)
		nav.up()
		assertEquals(2, nav.columns.last().second)
		nav.down()
		assertEquals(0, nav.columns.last().second)
	}

	@Test
	fun enterLeaveAndActivate() {
		val nav = Navigator(root)
		assertNull(nav.right())
		assertSame(inner, nav.columns.last().first)
		nav.down()
		assertSame(hello, nav.right())
		nav.left()
		assertEquals(listOf(root to 0), nav.columns)
		nav.left() // already at root: no-op
		assertEquals(1, nav.columns.size)
	}

	@Test
	fun resetClosesAllAndSelectsFirst() {
		val nav = Navigator(root)
		nav.right()
		nav.down()
		nav.reset()
		assertEquals(listOf(root to 0), nav.columns)
	}

	@Test
	fun emptyCategoryIsNotEntered() {
		val nav = Navigator(root)
		nav.down()
		assertNull(nav.right())
		assertEquals(1, nav.columns.size)
	}

	@Test
	fun sanitizeAfterEdits() {
		val nav = Navigator(root)
		nav.right()
		nav.down()
		inner.children.remove(hello)
		nav.sanitize()
		assertEquals(0, nav.columns.last().second)

		root.children.remove(inner)
		nav.sanitize()
		assertEquals(1, nav.columns.size)
	}

	@Test
	fun sanitizeFollowsMovedCategory() {
		val nav = Navigator(root)
		nav.right()
		root.children.remove(inner)
		root.children.add(inner)
		nav.sanitize()
		assertEquals(listOf(root to 2, inner to 0), nav.columns)
	}
}
