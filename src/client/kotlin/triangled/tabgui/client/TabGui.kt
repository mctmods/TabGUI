package triangled.tabgui.client

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.mojang.blaze3d.platform.InputConstants
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonInfo
import net.minecraft.client.resources.language.I18n
import org.lwjgl.sdl.SDLKeyboard
import org.polyfrost.oneconfig.api.event.v1.EventManager
import org.polyfrost.oneconfig.api.event.v1.events.KeyInputEvent
import org.polyfrost.oneconfig.api.event.v1.events.TickEvent
import org.polyfrost.oneconfig.api.platform.v1.Platform
import org.polyfrost.oneconfig.api.ui.v1.keybind.KeyModifiers
import org.polyfrost.oneconfig.api.ui.v1.keybind.OneConfigKeybind
import org.polyfrost.oneconfig.api.ui.v1.keybind.internal.MinecraftKeybindBridgeImpl
import triangled.tabgui.model.Navigator
import triangled.tabgui.model.Node
import java.util.function.Consumer

/** Live TabGUI state shared by the HUD and the navigation keybinds. */
object TabGui {
	val navigator by lazy { Navigator(buildTree()) }

	/** Bumped on every change; Compose content reads it so the HUD redraws. */
	var version by mutableIntStateOf(0)
		private set

	/** The keybind or keys held down while the activation key is. */
	private var held: Held? = null

	/** The message sent again while the activation key is held, and the ticks until it is. */
	private var heldMessage: Node.Message? = null
	private var ticksToRepeat = 0

	/** Navigation keys held down, by name; a set so a missed release clears on the next press and release. */
	private val keysDown = mutableSetOf<String>()

	/** When a navigation key was last pressed or let go; [System.nanoTime]. */
	private var lastInput = System.nanoTime()
	private var resetSinceInput = false

	/** The mod configs, and their [ModConfigs.revision], the tree was last built with. */
	private var configIds = emptyList<String>()
	private var configRevision = -1

	/** True while TabGUI presses keys itself, so its own navigation keybinds ignore them. */
	var simulating = false
		private set

	/** Seconds since the last input; none pass while a navigation key, or a keybind it holds, is down. */
	private val idleSeconds: Float
		get() = if (keysDown.isNotEmpty() || held != null) 0f else (System.nanoTime() - lastInput) / 1e9f

	val idleHidden: Boolean get() = TabGuiConfig.hideAfter?.let { idleSeconds >= it } ?: false

	fun init() {
		// Like holding the key itself: every OS key repeat of the activation key repeats the held entry
		EventManager.register(KeyInputEvent::class.java, Consumer { event ->
			if (event.state == KeyInputEvent.REPEAT && !simulating && event.key in TabGuiConfig.activationKeys) held?.repeat?.invoke()
		})
		EventManager.register(TickEvent.End::class.java, Runnable {
			heldMessage?.let { if (--ticksToRepeat <= 0) send(it) }
			// Mods keep registering configs after the tree is first built; rebuild only when the list really changed
			if (ModConfigs.revision != configRevision) {
				configRevision = ModConfigs.revision
				if (ModConfigs.ids() != configIds) changed()
			}
			if (!resetSinceInput && TabGuiConfig.resetAfter?.let { idleSeconds >= it } == true) {
				resetSinceInput = true
				navigator.reset()
				version++
			}
		})
	}

	fun up() = navigate { it.up() }

	fun down() = navigate { it.down() }

	fun left() = navigate { it.left() }

	/** The activation key: [pressed] is false when it is let go, which lets go of a held keybind too. */
	fun right(pressed: Boolean) {
		if (pressed) navigate { nav -> nav.right()?.let(::activate) }
		else {
			heldMessage = null
			release()
		}
	}

	/** Redraws the HUD without changing any state, e.g. after a style option changed. */
	fun redraw() {
		version++
	}

	/** Call after a category option changed; navigation starts over on the new tree. */
	fun changed() {
		navigator.root = buildTree()
		version++
	}

	/**
	 * Call on every press and release of a navigation key; restarts the inactivity timers. A release whose press was
	 * not input, such as an arrow typed in another screen, is ignored.
	 */
	fun input(key: String, pressed: Boolean) {
		if (pressed) keysDown += key else if (!keysDown.remove(key)) return
		lastInput = System.nanoTime()
		resetSinceInput = false
	}

	private fun navigate(action: (Navigator) -> Unit) {
		if (!TabGuiConfig.enabled) return
		action(navigator)
		version++
	}

	private fun release() {
		val release = held?.release
		held = null
		release?.invoke()
	}

	private fun activate(node: Node) {
		release()
		when (node) {
			is Node.Keybind -> {
				val mapping = KeyMapping.get(node.mapping)
				if (mapping != null && !mapping.isUnbound) {
					// Its bound key, pressed for real, so everything that key does in game happens
					val key = mapping.key
					held = if (key.type == InputConstants.Type.MOUSE) press(emptyList(), listOf(key.value)) else press(listOf(key.value), emptyList())
				} else if (mapping != null) {
					// Unbound, so there is no key to press: queue its click directly, as a real press would
					mapping.clickCount++
					mapping.setDown(true)
					held = Held(repeat = { mapping.clickCount++ }, release = { mapping.setDown(false) })
				} else {
					// A OneConfig keybind: its Controls entry is a detached mirror, so run its own action instead.
					// OneConfig ignores key repeats, so holding it does not repeat either
					val bind = oneConfigKeybind(node.mapping) ?: return
					val _ = bind.action(true)
					held = Held(repeat = {}, release = { val _ = bind.action(false) })
				}
			}
			is Node.Chord -> held = press(modifierKeys(node.mods) + node.keys, node.mouse)
			// Sent on press, then again every repeat delay while held
			is Node.Message -> {
				heldMessage = node
				send(node)
			}
			is Node.Config -> ModConfigs.open(node.id)
			is Node.Category -> Unit
		}
	}

	/** The left-hand keys for OneConfig's modifier flags [mods]. */
	private fun modifierKeys(mods: Int): List<Int> {
		val platformKeys = Platform.compatibility().keys()
		return listOf(
			KeyModifiers.CTRL to platformKeys.keyLeftControl,
			KeyModifiers.SHIFT to platformKeys.keyLeftShift,
			KeyModifiers.ALT to platformKeys.keyLeftAlt,
			KeyModifiers.META to platformKeys.keyLeftSuper,
		).filter { (flag, _) -> KeyModifiers.has(mods.toByte(), flag) }.map { it.second }
	}

	/**
	 * Presses [keys] then [mouse] buttons through the game's own keyboard and mouse handlers, exactly as real presses
	 * arrive, so keybinds, screens and F3 combos all see them. A repeat repeats the last key, as the OS does for a
	 * held key; the release lets them all go in reverse order.
	 */
	private fun press(keys: List<Int>, mouse: List<Int>): Held {
		val mc = Minecraft.getInstance()
		val window = mc.window.handle()
		var mods = 0
		fun sendKey(code: Int, action: Int) =
			mc.keyboardHandler.keyPress(window, action, KeyEvent(code, SDLKeyboard.SDL_GetKeyFromScancode(code, 0.toShort(), false), mods))
		fun sendButton(button: Int, action: Int) = mc.mouseHandler.onButton(window, MouseButtonInfo(button, mods), action)
		simulate {
			for (code in keys) {
				mods = mods or sdlModifier(code)
				sendKey(code, InputConstants.PRESS)
			}
			for (button in mouse) sendButton(button, InputConstants.PRESS)
		}
		return Held(
			repeat = { keys.lastOrNull()?.let { simulate { sendKey(it, InputConstants.REPEAT) } } },
			release = {
				simulate {
					for (button in mouse.asReversed()) sendButton(button, InputConstants.RELEASE)
					for (code in keys.asReversed()) {
						mods = mods and sdlModifier(code).inv()
						sendKey(code, InputConstants.RELEASE)
					}
				}
			},
		)
	}

	/** The OneConfig keybind behind the Controls entry named [name]. */
	// shortcut: OneConfig's only exact lookup from a Controls entry to its keybind is in its internal package;
	// switch if it exposes one publicly
	private fun oneConfigKeybind(name: String): OneConfigKeybind? {
		val mirror = Minecraft.getInstance().options.keyMappings.firstOrNull { it.name == name } ?: return null
		return MinecraftKeybindBridgeImpl.instance()?.bindFor(mirror)
	}

	private class Held(val repeat: () -> Unit, val release: () -> Unit)

	private inline fun simulate(block: () -> Unit) {
		simulating = true
		try {
			block()
		} finally {
			simulating = false
		}
	}

	/** The modifier bits the game reads from a key event for [code] (SDL's left-hand bits), or 0 for other keys. */
	private fun sdlModifier(code: Int): Int = when (KeyModifiers.of(code)) {
		KeyModifiers.SHIFT -> 0x1
		KeyModifiers.CTRL -> 0x40
		KeyModifiers.ALT -> 0x100
		KeyModifiers.META -> 0x400
		else -> 0
	}

	private fun send(message: Node.Message) {
		ticksToRepeat = TabGuiConfig.repeatTicks
		val connection = Minecraft.getInstance().player?.connection ?: return
		val text = message.text.trim()
		when {
			text.startsWith("/") -> connection.sendCommand(text.drop(1))
			text.isNotEmpty() -> connection.sendChat(text)
		}
	}

	private fun buildTree(): Node.Category {
		configIds = ModConfigs.ids()
		return Node.Category(nodes(TabGuiConfig.rootEntries, emptySet()))
	}

	/** Turns [entries] into nodes, skipping empty entries, switched-off and deleted categories, and any category already in [path]. */
	private fun nodes(entries: List<Entry>, path: Set<String>): MutableList<Node> = entries.mapNotNullTo(mutableListOf()) { entry ->
		val name = entry.name.ifBlank { null }
		when (entry) {
			is Entry.Key -> Node.Keybind(entry.mapping, name)
			is Entry.Chord -> if (entry.keys.isEmpty() && entry.mouse.isEmpty()) null else Node.Chord(entry.keys, entry.mouse, entry.mods, name)
			is Entry.Message -> if (entry.text.isBlank()) null else Node.Message(entry.text, name)
			// A removed mod, or one whose config is gone, is left out like a deleted category
			is Entry.Config -> if (ModConfigs.title(entry.id) == null) null else Node.Config(entry.id, name)
			is Entry.Category -> TabGuiConfig.slot(entry.id)?.takeIf { it.used && it.shown && entry.id !in path }?.let { slot ->
				Node.Category(nodes(slot.entries, path + entry.id), name ?: slot.name.ifBlank { null })
			}
		}
	}
}

fun Node.displayName(): String = when (this) {
	is Node.Category -> name ?: "Category"
	is Node.Keybind -> name ?: keyLabel(mapping)
	is Node.Message -> name ?: text
	is Node.Chord -> name ?: chordLabel(keys, mouse, mods)
	is Node.Config -> name ?: ModConfigs.title(id) ?: id
}

fun keyLabel(mapping: String): String = KeyMapping.get(mapping)?.let { I18n.get(it.name) } ?: mapping
