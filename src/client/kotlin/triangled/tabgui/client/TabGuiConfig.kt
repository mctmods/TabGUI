package triangled.tabgui.client

import com.mojang.blaze3d.platform.InputConstants
import java.util.UUID
import java.util.function.Predicate
import net.minecraft.client.Minecraft
import org.polyfrost.oneconfig.api.config.v1.Config
import org.polyfrost.oneconfig.api.config.v1.MetaKeys
import org.polyfrost.oneconfig.api.config.v1.Properties
import org.polyfrost.oneconfig.api.config.v1.Property
import org.polyfrost.oneconfig.api.config.v1.Tree
import org.polyfrost.oneconfig.api.config.v1.TreeList
import org.polyfrost.oneconfig.api.config.v1.annotations.Keybind
import org.polyfrost.oneconfig.api.config.v1.annotations.MasterToggle
import org.polyfrost.oneconfig.api.config.v1.annotations.Number
import org.polyfrost.oneconfig.api.config.v1.hidden
import org.polyfrost.oneconfig.api.config.v1.set
import org.polyfrost.oneconfig.api.config.v1.text
import org.polyfrost.oneconfig.api.ui.v1.keybind.KeybindHelper
import org.polyfrost.oneconfig.api.ui.v1.keybind.OneConfigKeybind
import triangled.tabgui.model.Entry

/**
 * TabGUI's settings, all on OneConfig's own page. The top level is an ordered list of keybinds, key
 * presses, messages, mod configs and categories. Categories are a OneConfig tree list: each has its
 * own page with such a list, and is referenced by id, so categories can nest and appear in several
 * places.
 */
object TabGuiConfig : Config("tabgui.json", null, "TabGUI", Category.UTILITY) {
    private fun defaults() =
        listOf(
            CategoryEntry(
                "keys",
                "Keys",
                encode(Entry.Key("key.togglePerspective"), Entry.Key("key.sneak")),
            ),
            CategoryEntry("chat", "Chat", encode(Entry.Message("/help"))),
        )

    /**
     * Only holds the list; each category's values live in its tree, which OneConfig saves and
     * loads.
     */
    private var categoryList: List<CategoryEntry> = defaults()

    // @JvmField keeps these as static fields, which OneConfig reads reflectively; field names are
    // the saved option ids.
    @JvmField @MasterToggle var enabled = true

    @JvmField
    @Keybind(title = "TabGUI Up", category = GENERAL, subcategory = CONTROLS)
    var up: OneConfigKeybind = navKey("up", InputConstants.KEY_UP, TabGui::up)

    @JvmField
    @Keybind(title = "TabGUI Down", category = GENERAL, subcategory = CONTROLS)
    var down: OneConfigKeybind = navKey("down", InputConstants.KEY_DOWN, TabGui::down)

    @JvmField
    @Keybind(title = "TabGUI Out", category = GENERAL, subcategory = CONTROLS)
    var left: OneConfigKeybind = navKey("left", InputConstants.KEY_LEFT, TabGui::left)

    // Only the press: TabGui.init reads the release from the key itself
    @JvmField
    @Keybind(title = "TabGUI In / Activate", category = GENERAL, subcategory = CONTROLS)
    var right: OneConfigKeybind = navKey("right", InputConstants.KEY_RIGHT, TabGui::right)

    // Number fields rather than sliders: the range is too wide to pick short delays on a slider
    @JvmField
    @Number(
        title = "Message repeat delay",
        description = "Least seconds between sends of a held message. 0 sends on key repeat rate.",
        unit = "s",
        min = 0f,
        max = ONE_DAY,
        category = GENERAL,
        subcategory = CONTROLS,
    )
    var repeatDelay = 1f

    @JvmField
    @Number(
        title = "Hide when idle",
        description =
            "Seconds without input before the TabGUI hides until a navigation key is pressed. 0 never hides it",
        unit = "s",
        min = 0f,
        max = ONE_DAY,
        category = GENERAL,
        subcategory = IDLE,
    )
    var hideAfter = 0f

    @JvmField
    @Number(
        title = "Reset when idle",
        description =
            "Seconds without input before every opened category closes and the first row is selected. 0 never resets",
        unit = "s",
        min = 0f,
        max = ONE_DAY,
        category = GENERAL,
        subcategory = IDLE,
    )
    var resetAfter = 0f

    val activation: OneConfigKeybind
        get() = right

    fun repeat(key: Int) {
        if (Minecraft.getInstance().gui.screen() != null) return
        val repeatable = listOf(up to TabGui::up, down to TabGui::down, left to TabGui::left)
        repeatable
            .find { (keybind, _) -> keybind.keyCodes?.contains(key) == true }
            ?.second
            ?.invoke()
    }

    /**
     * Idle seconds before the TabGUI hides, or null when it never does. Idle means no navigation
     * key or held entry is down.
     */
    val hideAfterSeconds: Float?
        get() = hideAfter.takeIf { it > 0f }

    /**
     * Idle seconds before the TabGUI closes every column and selects the first row, or null when it
     * never does.
     */
    val resetAfterSeconds: Float?
        get() = resetAfter.takeIf { it > 0f }

    /** Least game ticks between sends of a held message. */
    val repeatTicks: Int
        get() = (repeatDelay * 20).toInt().coerceAtLeast(0)

    @Suppress("UNCHECKED_CAST")
    val rootEntries: List<Entry>
        get() =
            ((tree?.getProp("root")?.get() as Array<String>?) ?: emptyArray()).map(Entry::decode)

    val categories: List<CategorySlot>
        get() =
            tree
                ?.getProp("categories")
                ?.let { TreeList.of(it) }
                ?.trees()
                .orEmpty()
                .map(::CategorySlot)

    fun category(id: String): CategorySlot? = categories.find { it.id == id }

    private val changed =
        Predicate<Any?> {
            TabGui.changed()
            false
        }

    override fun makeTree(): Tree =
        super.makeTree().apply {
            // The lists go first, so the Tabs subcategory stays at the top of the page
            val fields = map.values.toList()
            for (field in fields) remove(field.id)
            val root =
                entriesProp(
                    "root",
                    "Top level",
                    "What the TabGUI shows first",
                    encode(*defaults().map { Entry.Category(it.id) }.toTypedArray()),
                    owner = null,
                )
            root[MetaKeys.CATEGORY] = GENERAL
            root[MetaKeys.SUBCATEGORY] = TABS
            put(root)
            val categoriesProp =
                TreeList.property(
                        "categories",
                        "Categories",
                        "Each category opens as a column of its own; add it to a list to show it",
                        { categoryList },
                        { categoryList = it },
                        { CategoryEntry() },
                        { entry, _ -> categoryTree(entry) },
                        ::defaults,
                    )
                    .apply {
                        this[MetaKeys.CATEGORY] = GENERAL
                        this[MetaKeys.SUBCATEGORY] = TABS
                        this[MetaKeys.FULL_WIDTH] = true
                        // Without a number, which would not follow a category dragged elsewhere in
                        // the list
                        addMetadata(TreeList.ENTRY_TITLE, "Category")
                        this[MetaKeys.VISUALIZER] = CategoriesVisualizer()
                    }
            put(categoriesProp)
            put(*fields.toTypedArray())
            TreeList.of(categoriesProp)!!.addListener { removeDangling(root) }
            @Suppress("UNCHECKED_CAST")
            for (prop in listOf(root, categoriesProp)) (prop as Property<Any?>).addCallback(changed)
        }

    /** One category's page; OneConfig keeps it for as long as the category is in the list. */
    private fun categoryTree(entry: CategoryEntry): Tree =
        Tree.tree().apply {
            val id = hidden("id", entry.id)
            text("name", "Name", entry.name, placeholder = "Category")
            // Set on the category's row in the list
            hidden(ENABLED, true)
            put(entriesProp("entries", "Entries", null, entry.entries, owner = id))
            @Suppress("UNCHECKED_CAST")
            onAll { _, node -> (node as? Property<Any?>)?.addCallback(changed) }
        }

    /** Takes references to deleted categories out of the top level and every category. */
    private fun removeDangling(root: Property<Array<String>>) {
        val ids = categories.map { it.id }.toSet()
        // Compared decoded, since a reference may also carry a name
        fun dangling(raw: String) =
            (Entry.decode(raw) as? Entry.Category)?.id?.let { it !in ids } == true
        for (prop in listOf(root) + categories.map { it.entriesProp }) {
            val values = prop.get().orEmpty()
            if (values.any(::dangling)) prop.set(values.filterNot(::dangling).toTypedArray())
        }
    }

    /**
     * An ordered list of entries; [owner] holds the id of the category it belongs to, which it
     * cannot contain.
     */
    private fun entriesProp(
        id: String,
        title: String,
        description: String?,
        def: Array<String>,
        owner: Property<String>?,
    ) =
        Properties.simple(id, title, description, def, Array<String>::class.java).apply {
            addMetadata("visualizer", EntriesVisualizer())
            this[MetaKeys.FULL_WIDTH] = true
            if (owner != null) addMetadata(OWNER, owner)
        }

    /** A navigation keybind, ignored in screens; [onPress] runs on press only. */
    // No .name() on the builder: a named bind gets its vanilla Controls copy before the saved key
    // loads,
    // and OneConfig then resets the bind to that stale default. Unnamed, OneConfig names it after
    // loading.
    private fun navKey(id: String, key: Int, onPress: () -> Unit): OneConfigKeybind =
        KeybindHelper.builder()
            .key(key)
            .action { pressed ->
                // A key press entry may press a navigation key itself; acting on it would activate
                // the entry again
                if (!TabGui.simulating) {
                    TabGui.input(id, pressed)
                    if (pressed) onPress()
                }
                true
            }
            .register()

    const val OWNER = "owner"

    private const val GENERAL = "General"
    private const val TABS = "Tabs"
    private const val CONTROLS = "Controls"
    private const val IDLE = "Inactivity"
    private const val ONE_DAY = 86_400f
    private const val ENABLED = "enabled"

    private fun encode(vararg entries: Entry) = entries.map(Entry::encode).toTypedArray()

    /**
     * A category's starting values; [id] is how lists refer to it. Plain, settable fields so
     * OneConfig can copy it.
     */
    private class CategoryEntry(
        var id: String = UUID.randomUUID().toString(),
        var name: String = "",
        var entries: Array<String> = emptyArray(),
    )

    @Suppress("UNCHECKED_CAST")
    class CategorySlot(val tree: Tree) {
        val id: String
            get() = (tree.getProp("id")?.get() as String?).orEmpty()

        val shownProp
            get() = tree.getProp(ENABLED) as Property<Boolean>

        val shown
            get() = shownProp.get() != false

        val nameProp
            get() = tree.getProp("name") as Property<String>

        val name: String
            get() = nameProp.get().orEmpty()

        val entriesProp
            get() = tree.getProp("entries") as Property<Array<String>>

        val entries: List<Entry>
            get() = entriesProp.get().orEmpty().map(Entry::decode)
    }
}
