package triangled.tabgui.client

import com.mojang.blaze3d.platform.InputConstants
import net.minecraft.client.Minecraft
import org.polyfrost.oneconfig.api.config.v1.Config
import org.polyfrost.oneconfig.api.config.v1.ENABLE_TOGGLE_KEY
import org.polyfrost.oneconfig.api.config.v1.MetaKey
import org.polyfrost.oneconfig.api.config.v1.MetaKeys
import org.polyfrost.oneconfig.api.config.v1.Properties
import org.polyfrost.oneconfig.api.config.v1.Property
import org.polyfrost.oneconfig.api.config.v1.Tree
import org.polyfrost.oneconfig.api.config.v1.Visualizer
import org.polyfrost.oneconfig.api.config.v1.button
import org.polyfrost.oneconfig.api.config.v1.hidden
import org.polyfrost.oneconfig.api.config.v1.keybind
import org.polyfrost.oneconfig.api.config.v1.set
import org.polyfrost.oneconfig.api.config.v1.switch
import org.polyfrost.oneconfig.api.config.v1.text
import org.polyfrost.oneconfig.api.ui.v1.keybind.KeybindHelper
import org.polyfrost.oneconfig.api.ui.v1.keybind.OneConfigKeybind
import triangled.tabgui.model.Entry
import java.util.function.Predicate

/**
 * TabGUI's settings, all on OneConfig's own page. The top level is an ordered list of keybinds, key presses,
 * messages and categories; each category is a group of options with its own such list, so categories can nest.
 * OneConfig cannot add options while its page is open, so the groups come from a fixed pool: "Add category"
 * shows the next unused one and "Delete" hides it again.
 */
object TabGuiConfig : Config("tabgui", null, "TabGUI", Category.UTILITY) {
	// shortcut: at most this many categories, raise it if someone needs more
	const val MAX_CATEGORIES = 32

	private val DEFAULTS = listOf(
		Defaults("Keys", listOf(Entry.Key("key.togglePerspective"), Entry.Key("key.sneak"))),
		Defaults("Chat", listOf(Entry.Message("/help"))),
	)

	// Only the press: TabGui.init reads the release from the key itself
	private val activate = NavKey("right", "In / Activate", InputConstants.KEY_RIGHT) { if (it) TabGui.right() }

	private val navKeys = listOf(
		NavKey("up", "Up", InputConstants.KEY_UP) { if (it) TabGui.up() },
		NavKey("down", "Down", InputConstants.KEY_DOWN) { if (it) TabGui.down() },
		NavKey("left", "Out", InputConstants.KEY_LEFT) { if (it) TabGui.left() },
		activate,
	)

	/** The activation keybind; TabGui reads its release from the bound keys and mouse buttons themselves. */
	val activation: OneConfigKeybind get() = activate.keybind

	fun repeat(key: Int) {
		if (Minecraft.getInstance().gui.screen() != null) return
		navKeys.find { it !== activate && it.keybind.keyCodes?.contains(key) == true }?.action?.invoke(true)
	}

	val enabled: Boolean get() = tree?.getProp("enabled")?.get() as? Boolean ?: true

	/** Idle seconds before the TabGUI hides, or null when it never does. Idle means no navigation key or held entry is down. */
	val hideAfter: Float? get() = idleOption("hideAfter")

	/** Idle seconds before the TabGUI closes every column and selects the first row, or null when it never does. */
	val resetAfter: Float? get() = idleOption("resetAfter")

	private fun idleOption(id: String): Float? = (tree?.getProp(id)?.get() as? Float)?.takeIf { it > 0f }

	/** Least game ticks between sends of a held message; a tick is 0.05s. */
	val repeatTicks: Int get() = (((tree?.getProp("repeatDelay")?.get() as? Float) ?: 1f) * 20).toInt().coerceAtLeast(0)

	/** The top level of the TabGUI. */
	@Suppress("UNCHECKED_CAST")
	val rootEntries: List<Entry> get() = ((tree?.getProp(TOP, "root")?.get() as Array<String>?) ?: emptyArray()).map(Entry::decode)

	/** The categories in use, in the order they were added. */
	val categories: List<CategorySlot> get() = (0 until MAX_CATEGORIES).mapNotNull(::slot).filter { it.used }

	fun slot(index: Int): CategorySlot? = slot("category$index")

	fun slot(id: String): CategorySlot? = (tree?.get(id) as? Tree)?.let(::CategorySlot)

	override fun makeTree(): Tree = Tree.tree(id).apply {
		switch("enabled", "Enabled", true).apply {
			addMetadata("hidden", true)
			addMetadata("masterToggle", true)
		}
		val defaultRoot = DEFAULTS.indices.map { Entry.Category("category$it") }
		// A group like the categories below it, so the page spaces and separates them all the same way
		put(Tree(TOP, "Top level", "What the TabGUI shows first", null).apply {
			this[MetaKeys.CATEGORY] = "General"
			this[MetaKeys.SUBCATEGORY] = TABS
			put(entriesProp("root", defaultRoot, owner = null))
		})
		for ((index, defaults) in (0 until MAX_CATEGORIES).map { it to DEFAULTS.getOrNull(it) }) put(categoryGroup(index, defaults))
		button("add", "Categories", "Add category", "Adds an empty category and puts it at the end of the top level", "General", TABS) { addCategory() }
		for (nav in navKeys) keybind(nav.id, nav.title, nav.keybind, category = "General", subcategory = "Controls")
		put(secondsField(
			"repeatDelay", "Message repeat delay",
			"Least seconds between sends of a held message. 0 sends on key repeat rate.",
			1f, min = 0f, subcategory = "Controls",
		))
		put(secondsField(
			"hideAfter", "Hide when idle",
			"Seconds without input before the TabGUI hides until a navigation key is pressed. 0 never hides it",
			0f, min = 0f, subcategory = IDLE,
		))
		put(secondsField(
			"resetAfter", "Reset when idle",
			"Seconds without input before every opened category closes and the first row is selected. 0 never resets",
			0f, min = 0f, subcategory = IDLE,
		))
		val changed = Predicate<Any?> { TabGui.changed(); false }
		@Suppress("UNCHECKED_CAST")
		onAll { _, node -> (node as? Tree)?.onAll { _, child -> (child as? Property<Any?>)?.addCallback(changed) } }
	}

	// A number field rather than a slider: the range is too wide to pick short delays on a slider
	private fun secondsField(id: String, title: String, description: String, default: Float, min: Float, subcategory: String) =
		Properties.simple(id, title, description, default, Float::class.java).apply {
			this[MetaKeys.VISUALIZER] = Visualizer.NumberVisualizer::class.java
			this[MetaKeys.MIN] = min
			this[MetaKeys.MAX] = 86_400f // one day
			this[MetaKeys.UNIT] = "s"
			this[MetaKeys.CATEGORY] = "General"
			this[MetaKeys.SUBCATEGORY] = subcategory
		}

	private fun addCategory() {
		val slots = (0 until MAX_CATEGORIES).mapNotNull(::slot)
		// Fill the pool in order so the page lists categories in the order they were added, reusing gaps last
		val free = slots.drop(slots.indexOfLast { it.used } + 1).firstOrNull() ?: slots.firstOrNull { !it.used } ?: return
		free.used = true
		root().set((root().get().orEmpty().toList() + Entry.Category(free.id).encode()).toTypedArray())
	}

	@Suppress("UNCHECKED_CAST")
	private fun root() = tree.getProp(TOP, "root") as Property<Array<String>>

	/** Takes out every reference to the category [id], at the top level and inside other categories. */
	private fun removeReferences(id: String) {
		// Compared decoded, since a reference may also carry a name
		fun isRef(raw: String) = (Entry.decode(raw) as? Entry.Category)?.id == id
		for (prop in listOf(root()) + categories.map { it.entriesProp }) {
			val values = prop.get().orEmpty()
			if (values.any(::isRef)) prop.set(values.filterNot(::isRef).toTypedArray())
		}
	}

	private fun categoryGroup(index: Int, defaults: Defaults?): Tree {
		val id = "category$index"
		val group = Tree(id, null, null, null)
		group[MetaKeys.CATEGORY] = "General"
		group[MetaKeys.SUBCATEGORY] = TABS
		val used = group.hidden("used", defaults != null)
		val nameProp = group.text("name", "Name", defaults?.name.orEmpty(), placeholder = "Category")
		// OneConfig renders any title object with toString, so the group header follows the category's name
		val title = object {
			override fun toString() = nameProp.get().orEmpty().ifBlank { "Category" }
		}
		group[MetaKeys.TITLE.forAny()] = title
		// The group's switch: shown only while the category is in use, and hiding it hides the whole group
		val toggle = group.switch(ENABLED, "", true, "Show this category in the TabGUI")
		toggle[MetaKeys.TITLE.forAny()] = title
		toggle.addDisplayCondition(used, true)
		group.addMetadata(ENABLE_TOGGLE_KEY, toggle)
		val delete = group.button("delete", "Delete category", "Delete", "Also takes it out of every list it is in") {
			removeReferences(id)
			CategorySlot(group).clear()
		}
		val entries = entriesProp("entries", defaults?.entries.orEmpty(), owner = id)
		group.put(entries)
		// Like OneConfig's own group switch: the options are greyed out while the category is switched off
		for (prop in listOf(nameProp, entries, delete)) {
			prop.addDisplayCondition(toggle, false)
			// An unused group must have nothing showing at all: OneConfig only leaves a group out of the page when
			// every option in it is hidden, and otherwise draws it as a 1px line across the card
			prop.addDisplayCondition(used, true)
		}
		return group
	}

	/** An ordered list of entries; [owner] is the category it belongs to, which it cannot contain. */
	private fun entriesProp(id: String, def: List<Entry>, owner: String?) =
		Properties.simple(id, "Entries", null, def.map(Entry::encode).toTypedArray(), Array<String>::class.java).apply {
			addMetadata("visualizer", EntriesVisualizer())
			this[MetaKeys.FULL_WIDTH] = true
			addMetadata("controlWidth", 10_000) // wider than any column, so the list gets a row of its own
			if (owner != null) addMetadata(OWNER, owner)
		}

	/** A navigation keybind, ignored in screens; [action] runs with true on press and false on release. */
	private class NavKey(val id: String, val title: String, key: Int, val action: (Boolean) -> Unit) {
		val keybind: OneConfigKeybind = KeybindHelper.builder().key(key).name("TabGUI $title").category("TabGUI").action { pressed ->
			// A key press entry may press a navigation key itself; acting on it would activate the entry again
			if (!TabGui.simulating) {
				TabGui.input(id, pressed)
				action(pressed)
			}
			true
		}.register()
	}

	const val OWNER = "owner"
	const val TOP = "top"
	private const val TABS = "Tabs"
	private const val IDLE = "Inactivity"
	private const val ENABLED = "enabled"

	private class Defaults(val name: String, val entries: List<Entry>)

	@Suppress("UNCHECKED_CAST") // titles may be any object: OneConfig shows them with toString
	private fun <T> MetaKey<T>.forAny() = this as MetaKey<Any>

	/** One category's options. */
	@Suppress("UNCHECKED_CAST")
	class CategorySlot(private val group: Tree) {
		val id: String get() = group.id
		private val usedProp get() = group.getProp("used") as Property<Boolean>

		var used: Boolean
			get() = usedProp.get() == true
			set(value) { usedProp.set(value) }
		val shown get() = group.getProp(ENABLED)?.get() != false
		val name: String get() = (group.getProp("name")?.get() as String?).orEmpty()
		val entriesProp get() = group.getProp("entries") as Property<Array<String>>
		val entries: List<Entry> get() = entriesProp.get().orEmpty().map(Entry::decode)

		/** Hides the group and clears it, so adding a category later starts empty. */
		fun clear() {
			(group.getProp(ENABLED) as Property<Boolean>).set(true)
			(group.getProp("name") as Property<String>).set("")
			entriesProp.set(emptyArray())
			used = false
		}
	}
}
