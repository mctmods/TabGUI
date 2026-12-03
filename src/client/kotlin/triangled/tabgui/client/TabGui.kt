package triangled.tabgui.client

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import net.minecraft.client.KeyMapping
import com.mojang.blaze3d.platform.InputConstants
import net.minecraft.client.Minecraft
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonInfo
import org.lwjgl.sdl.SDLKeyboard
import org.polyfrost.oneconfig.api.platform.v1.Platform
import org.polyfrost.oneconfig.api.ui.v1.keybind.KeyModifiers
import net.minecraft.client.resources.language.I18n
import org.polyfrost.oneconfig.api.event.v1.EventManager
import org.polyfrost.oneconfig.api.event.v1.events.TickEvent
import triangled.tabgui.model.Navigator
import triangled.tabgui.model.Node

/** Live TabGUI state shared by the HUD and the navigation keybinds. */
object TabGui {
	val navigator by lazy { Navigator(buildTree()) }

	/** Bumped on every change; Compose content reads it so the HUD redraws. */
	var version by mutableIntStateOf(0)
		private set

	/** Lets go of the keybind or keys held down while the activation key is; called when it is let go. */
	private var heldRelease: (() -> Unit)? = null
	private var tickedSincePress = false
	private var releaseWanted = false

	/** The message sent again while the activation key is held, and the ticks until it is. */
	private var heldMessage: Node.Message? = null
	private var ticksToRepeat = 0

	/** Navigation keys held down, by name; a set so a missed release clears on the next press and release. */
	private val keysDown = mutableSetOf<String>()

	/** When a navigation key was last pressed or let go; [System.nanoTime]. */
	private var lastInput = System.nanoTime()
	private var resetSinceInput = false

	/** True while TabGUI presses keys itself, so its own navigation keybinds ignore them. */
	var simulating = false
		private set

	/** Seconds since the last input; none pass while a navigation key, or a keybind it holds, is down. */
	private val idleSeconds: Float
		get() = if (keysDown.isNotEmpty() || heldRelease != null) 0f else (System.nanoTime() - lastInput) / 1e9f

	/** Whether the TabGUI is hidden after the configured time without input. */
	val idleHidden: Boolean get() = TabGuiConfig.hideAfter?.let { idleSeconds >= it } ?: false

	fun init() {
		EventManager.register(TickEvent.Start::class.java, Runnable { if (heldRelease != null) tickedSincePress = true })
		// A quick tap still holds the key for one game tick, so actions that read the held state (jump, sneak) run
		EventManager.register(TickEvent.End::class.java, Runnable {
			if (releaseWanted && tickedSincePress) releaseKey()
			heldMessage?.let { if (--ticksToRepeat <= 0) send(it) }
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
			if (heldRelease == null) return
			releaseWanted = true
			if (tickedSincePress) releaseKey()
		}
	}

	private fun releaseKey() {
		val release = heldRelease
		heldRelease = null
		release?.invoke()
		releaseWanted = false
		tickedSincePress = false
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

	/** Call on every press and release of a navigation key; restarts the inactivity timers. */
	fun input(key: String, pressed: Boolean) {
		if (pressed) keysDown += key else keysDown -= key
		lastInput = System.nanoTime()
		resetSinceInput = false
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
				releaseKey()
				key.clickCount++
				key.setDown(true)
				heldRelease = { key.setDown(false) }
			}
			is Node.Chord -> {
				releaseKey()
				heldRelease = press(node)
			}
			// Once per press, like CommandKeys' Send mode
			// Sent on press, then again every repeat delay while held
			is Node.Message -> {
				heldMessage = node
				send(node)
			}
			is Node.Category -> Unit
		}
	}

	/**
	 * Presses [chord]'s keys through the game's own keyboard and mouse handlers, exactly as real presses arrive,
	 * so bound keybinds, screens and F3 combos all see them; returns what lets them go again, in reverse order.
	 */
	private fun press(chord: Node.Chord): () -> Unit {
		val mc = Minecraft.getInstance()
		val window = mc.window.handle()
		val platformKeys = Platform.compatibility().keys()
		val modifierKeys = listOf(
			KeyModifiers.CTRL to platformKeys.keyLeftControl,
			KeyModifiers.SHIFT to platformKeys.keyLeftShift,
			KeyModifiers.ALT to platformKeys.keyLeftAlt,
			KeyModifiers.META to platformKeys.keyLeftSuper,
		).filter { (flag, _) -> KeyModifiers.has(chord.mods.toByte(), flag) }.map { it.second }
		val keys = modifierKeys + chord.keys
		var mods = 0
		fun key(code: Int, action: Int) =
			mc.keyboardHandler.keyPress(window, action, KeyEvent(code, SDLKeyboard.SDL_GetKeyFromScancode(code, 0.toShort(), false), mods))
		fun mouse(button: Int, action: Int) = mc.mouseHandler.onButton(window, MouseButtonInfo(button, mods), action)
		simulating(Runnable {
			for (code in keys) {
				mods = mods or sdlModifier(code)
				key(code, InputConstants.PRESS)
			}
			for (button in chord.mouse) mouse(button, InputConstants.PRESS)
		})
		return {
			simulating(Runnable {
				for (button in chord.mouse.asReversed()) mouse(button, InputConstants.RELEASE)
				for (code in keys.asReversed()) {
					mods = mods and sdlModifier(code).inv()
					key(code, InputConstants.RELEASE)
				}
			})
		}
	}

	private fun simulating(block: Runnable) {
		simulating = true
		try {
			block.run()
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

	private fun buildTree() = Node.Category(nodes(TabGuiConfig.rootEntries, emptySet()))

	/** Turns [entries] into nodes, skipping switched-off and deleted categories and any category already in [path]. */
	private fun nodes(entries: List<Entry>, path: Set<String>): MutableList<Node> = entries.mapNotNullTo(mutableListOf()) { entry ->
		when (entry) {
			is Entry.Key -> Node.Keybind(entry.mapping, entry.name.ifBlank { null })
			is Entry.Chord -> Node.Chord(entry.keys, entry.mouse, entry.mods, entry.name.ifBlank { null }).takeIf { entry.keys.isNotEmpty() || entry.mouse.isNotEmpty() }
			is Entry.Message -> entry.text.takeIf(String::isNotBlank)?.let { Node.Message(it, entry.name.ifBlank { null }) }
			is Entry.Category -> TabGuiConfig.slot(entry.id)?.takeIf { it.used && it.shown && entry.id !in path }?.let { slot ->
				Node.Category(nodes(slot.entries, path + entry.id), entry.name.ifBlank { slot.name }.ifBlank { null })
			}
		}
	}
}

fun Node.displayName(): String = when (this) {
	is Node.Category -> name ?: "Category"
	is Node.Keybind -> name ?: keyLabel(mapping)
	is Node.Message -> name ?: text
	is Node.Chord -> name ?: chordLabel(keys, mouse, mods)
}

fun keyLabel(mapping: String): String = KeyMapping.get(mapping)?.let { I18n.get(it.name) } ?: mapping
