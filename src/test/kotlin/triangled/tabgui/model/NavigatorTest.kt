package triangled.tabgui.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class NavigatorTest {
    private val hello = Entry.Message("hello")
    private val inner =
        Node(Entry.Category("inner"), listOf(Node(Entry.Key("key.jump")), Node(hello)))
    private val empty = Node(Entry.Category("empty"))
    private val root = Node(Entry.Category(""), listOf(inner, empty, Node(Entry.Message("/help"))))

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
}
