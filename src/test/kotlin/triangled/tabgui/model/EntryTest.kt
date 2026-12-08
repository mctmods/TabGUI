package triangled.tabgui.model

import kotlin.test.Test
import kotlin.test.assertEquals

class EntryTest {
    @Test
    fun roundTrip() {
        for (entry in
            listOf(
                Entry.Key("key.jump", "Hop"),
                Entry.Message("/help"),
                Entry.Chord(listOf(1, 2), listOf(0), 3, "Combo"),
                Entry.Config("tabgui"),
                Entry.Category("category1"),
            )) {
            assertEquals(entry, Entry.decode(entry.encode()))
        }
    }

    @Test
    fun unreadableBecomesMessage() {
        assertEquals(Entry.Message("not json"), Entry.decode("not json"))
        assertEquals(Entry.Message("[1]"), Entry.decode("[1]"))
        val wrongTypes = """{"type":"chord","keys":"a"}"""
        assertEquals(Entry.Message(wrongTypes), Entry.decode(wrongTypes))
    }
}
