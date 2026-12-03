package triangled.tabgui.client

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.client.resources.language.I18n
import org.polyfrost.oneconfig.api.event.v1.EventManager
import org.polyfrost.oneconfig.api.event.v1.events.TickEvent
import org.slf4j.LoggerFactory
import triangled.tabgui.model.Navigator
import triangled.tabgui.model.Node
import triangled.tabgui.model.TreeJson

/** Live TabGUI state shared by the HUD, the editor and the navigation keybinds. */
object TabGui {
	private val LOGGER = LoggerFactory.getLogger("TabGUI")

	val navigator by lazy { Navigator(loadTree()) }

	/** Bumped on every change; Compose content reads it so the HUD and editor redraw. */
	var version by mutableIntStateOf(0)
		private set

	private var heldKey: KeyMapping? = null
	private var tickedSincePress = false

	fun init() {
		EventManager.register(TickEvent.Start::class.java, Runnable { if (heldKey != null) tickedSincePress = true })
		// Release a fired keybind after the game has ticked once with it held, so held actions (jump, sneak) run once
		EventManager.register(TickEvent.End::class.java, Runnable {
			if (tickedSincePress) {
				heldKey?.setDown(false)
				heldKey = null
				tickedSincePress = false
			}
		})
	}

	fun up() = navigate { it.up() }

	fun down() = navigate { it.down() }

	fun left() = navigate { it.left() }

	fun right() = navigate { nav -> nav.right()?.let(::activate) }

	/** Redraws the HUD and editor without changing any state, e.g. after a style option changed. */
	fun redraw() {
		version++
	}

	/** Call after editing the tree. */
	fun changed() {
		navigator.sanitize()
		version++
	}

	fun save() {
		TabGuiConfig.treeJson = TreeJson.write(navigator.root)
		TabGuiConfig.save()
	}

	private fun navigate(action: (Navigator) -> Unit) {
		if (!TabGuiConfig.enabled) return
		action(navigator)
		version++
	}

	private fun activate(node: Node) {
		when (node) {
			is Node.Keybind -> {
				val key = KeyMapping.get(node.mapping) ?: return
				heldKey?.setDown(false)
				key.clickCount++
				key.setDown(true)
				heldKey = key
				tickedSincePress = false
			}
			is Node.Message -> {
				val connection = Minecraft.getInstance().player?.connection ?: return
				val text = node.text.trim()
				when {
					text.startsWith("/") -> connection.sendCommand(text.drop(1))
					text.isNotEmpty() -> connection.sendChat(text)
				}
			}
			is Node.Category -> Unit
		}
	}

	private fun loadTree(): Node.Category = try {
		TreeJson.read(TabGuiConfig.treeJson)
	} catch (e: Exception) {
		// shortcut: a corrupt tree is replaced by the default in memory; the broken JSON stays on disk until the next save
		LOGGER.error("Could not read the TabGUI tree, using the default one", e)
		defaultTree()
	}
}

fun defaultTree(): Node.Category = Node.Category(
	mutableListOf(
		Node.Category(mutableListOf(Node.Keybind("key.togglePerspective"), Node.Keybind("key.sneak"))).apply { name = "Keys" },
		Node.Category(mutableListOf(Node.Message("/help"))).apply { name = "Chat" },
	),
)

fun Node.displayName(): String = name ?: defaultName()

fun Node.defaultName(): String = when (this) {
	is Node.Category -> "Category"
	is Node.Keybind -> keyLabel(mapping)
	is Node.Message -> text.ifBlank { "Message" }
}

fun keyLabel(mapping: String): String = KeyMapping.get(mapping)?.let { I18n.get(it.name) } ?: mapping
