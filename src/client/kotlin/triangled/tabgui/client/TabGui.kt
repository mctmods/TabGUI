package triangled.tabgui.client

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.mojang.blaze3d.platform.InputConstants
import java.util.function.Consumer
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonInfo
import org.lwjgl.sdl.SDLKeyboard
import org.polyfrost.oneconfig.api.event.v1.EventManager
import org.polyfrost.oneconfig.api.event.v1.events.KeyInputEvent
import org.polyfrost.oneconfig.api.event.v1.events.MouseInputEvent
import org.polyfrost.oneconfig.api.event.v1.events.TickEvent
import org.polyfrost.oneconfig.api.platform.v1.Platform
import org.polyfrost.oneconfig.api.ui.v1.keybind.KeyModifiers
import org.polyfrost.oneconfig.api.ui.v1.keybind.OneConfigKeybind
import org.polyfrost.oneconfig.api.ui.v1.keybind.internal.MinecraftKeybindBridgeImpl
import triangled.tabgui.model.Entry
import triangled.tabgui.model.Navigator
import triangled.tabgui.model.Node

object TabGui {
    val navigator by lazy { Navigator(buildTree()) }

    /** Bumped on every change; Compose content reads it so the HUD redraws. */
    var version by mutableIntStateOf(0)
        private set

    /** The entry held down while the activation key is. */
    private var held: Held? = null

    /**
     * Mouse buttons the player is really holding; the game has no physical mouse state to ask, as
     * it has for keys.
     */
    private val buttonsDown = mutableSetOf<Int>()

    /**
     * Navigation keys held down, by name; a set so a missed release clears on the next press and
     * release.
     */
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

    /** Seconds since the last input; none pass while a navigation key or a held entry is down. */
    private val idleSeconds: Float
        get() =
            if (keysDown.isNotEmpty() || held != null) 0f
            else (System.nanoTime() - lastInput) / 1e9f

    val idleHidden: Boolean
        get() = TabGuiConfig.hideAfterSeconds?.let { idleSeconds >= it } ?: false

    fun init() {
        // Read from the key itself: OneConfig releases its keybinds whenever a screen opens, but
        // the entry stays held
        // until the activation key is really let go, and each OS key repeat repeats it
        EventManager.register(
            KeyInputEvent::class.java,
            Consumer { event ->
                if (simulating) return@Consumer
                if (TabGuiConfig.activation.keyCodes?.contains(event.key) != true) {
                    if (event.state == KeyInputEvent.REPEAT) TabGuiConfig.repeat(event.key)
                    return@Consumer
                }
                when (event.state) {
                    KeyInputEvent.REPEAT -> held?.repeat?.invoke()
                    KeyInputEvent.RELEASED -> release()
                }
            },
        )
        // Mouse buttons have no OS repeat, only the release
        EventManager.register(
            MouseInputEvent::class.java,
            Consumer { event ->
                if (simulating) return@Consumer
                if (event.state == MouseInputEvent.PRESSED) buttonsDown += event.button
                else buttonsDown -= event.button
                if (
                    event.state == MouseInputEvent.RELEASED &&
                        TabGuiConfig.activation.mouseBtns?.contains(event.button) == true
                )
                    release()
            },
        )
        // At the start of the tick, so held keys are down again before the game reads them
        EventManager.register(TickEvent.Start::class.java, Runnable { held?.tick?.invoke() })
        EventManager.register(
            TickEvent.End::class.java,
            Runnable {
                // Mods keep registering configs after the tree is first built; rebuild only when
                // the list really changed
                if (ModConfigs.revision != configRevision) {
                    configRevision = ModConfigs.revision
                    if (ModConfigs.ids() != configIds) changed()
                }
                if (
                    !resetSinceInput &&
                        TabGuiConfig.resetAfterSeconds?.let { idleSeconds >= it } == true
                ) {
                    resetSinceInput = true
                    navigator.reset()
                    version++
                }
            },
        )
    }

    fun up() = navigate { it.up() }

    fun down() = navigate { it.down() }

    fun left() = navigate { it.left() }

    /**
     * Opens the selected category, or activates the selected entry until the activation key is let
     * go.
     */
    fun right() = navigate { nav -> nav.right()?.let(::activate) }

    fun redraw() {
        version++
    }

    /** Call after a category option changed; navigation starts over on the new tree. */
    fun changed() {
        navigator.root = buildTree()
        version++
    }

    /**
     * Call on every press and release of a navigation key; restarts the inactivity timers. A
     * release without a press is ignored.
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

    private fun activate(entry: Entry) {
        release()
        when (entry) {
            is Entry.Key -> {
                val mapping = KeyMapping.get(entry.mapping)
                if (mapping != null && !mapping.isUnbound) {
                    // Its bound key, pressed for real, so everything that key does in game happens
                    val key = mapping.key
                    held =
                        if (key.type == InputConstants.Type.MOUSE)
                            press(emptyList(), listOf(key.value))
                        else press(listOf(key.value), emptyList())
                } else if (mapping != null) {
                    // Unbound, so there is no key to press: queue its click directly, as a real
                    // press would
                    mapping.clickCount++
                    mapping.setDown(true)
                    held =
                        Held(
                            repeat = { mapping.clickCount++ },
                            release = { mapping.setDown(false) },
                            // Down again after a screen closes, like a real held key
                            tick = {
                                if (Minecraft.getInstance().gui.screen() == null)
                                    mapping.setDown(true)
                            },
                        )
                } else {
                    // A OneConfig keybind: its Controls entry is a detached mirror, so run its own
                    // action instead.
                    // OneConfig ignores key repeats, so holding it does not repeat either
                    val bind = oneConfigKeybind(entry.mapping) ?: return
                    val _ = bind.action(true)
                    held =
                        Held(
                            release = {
                                val _ = bind.action(false)
                            }
                        )
                }
            }
            is Entry.Chord -> held = press(modifierKeys(entry.mods) + entry.keys, entry.mouse)
            // Sent on press, then on key repeats like a held key, but at most once per repeat delay
            is Entry.Message -> {
                val mc = Minecraft.getInstance()
                var lastSend = mc.clientTickCount
                send(entry.text)
                held =
                    Held(
                        repeat = {
                            if (mc.clientTickCount - lastSend >= TabGuiConfig.repeatTicks) {
                                lastSend = mc.clientTickCount
                                send(entry.text)
                            }
                        }
                    )
            }
            is Entry.Config -> ModConfigs.open(entry.id)
            is Entry.Category -> Unit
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
            )
            .filter { (flag, _) -> KeyModifiers.has(mods.toByte(), flag) }
            .map { it.second }
    }

    /**
     * Presses [keys] then [mouse] buttons through the game's own keyboard and mouse handlers,
     * exactly as real presses arrive, so keybinds, screens and F3 combos all see them. A repeat
     * repeats the last key, as the OS does for a held key; the release lets them all go in reverse
     * order.
     */
    private fun press(keys: List<Int>, mouse: List<Int>): Held {
        val mc = Minecraft.getInstance()
        val window = mc.window.handle()
        var mods = 0
        fun sendKey(code: Int, action: Int) =
            mc.keyboardHandler.keyPress(
                window,
                action,
                KeyEvent(code, SDLKeyboard.SDL_GetKeyFromScancode(code, 0.toShort(), false), mods),
            )
        fun sendButton(button: Int, action: Int) =
            mc.mouseHandler.onButton(window, MouseButtonInfo(button, mods), action)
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
                    for (button in mouse.asReversed()) if (button !in buttonsDown)
                        sendButton(button, InputConstants.RELEASE)
                    for (code in keys.asReversed()) {
                        mods = mods and sdlModifier(code).inv()
                        if (!InputConstants.isKeyDown(code)) sendKey(code, InputConstants.RELEASE)
                    }
                }
            },
            // Down again after the player lets go of one too, or a screen closes: that re-reads
            // keybinds from the physical keyboard
            tick = {
                if (mc.gui.screen() == null) {
                    for (code in keys) KeyMapping.set(
                        InputConstants.Type.KEYBOARD.getOrCreate(code),
                        true,
                    )
                    for (button in mouse) KeyMapping.set(
                        InputConstants.Type.MOUSE.getOrCreate(button),
                        true,
                    )
                }
            },
        )
    }

    // shortcut: OneConfig's only exact lookup from a Controls entry to its keybind is in its
    // internal package;
    // switch if it exposes one publicly
    private fun oneConfigKeybind(name: String): OneConfigKeybind? {
        val mirror =
            Minecraft.getInstance().options.keyMappings.firstOrNull { it.name == name }
                ?: return null
        return MinecraftKeybindBridgeImpl.instance()?.bindFor(mirror)
    }

    /**
     * [repeat] runs on each OS key repeat of the activation key, [release] when it is let go,
     * [tick] every game tick.
     */
    private class Held(
        val repeat: () -> Unit = {},
        val release: () -> Unit = {},
        val tick: () -> Unit = {},
    )

    private inline fun simulate(block: () -> Unit) {
        simulating = true
        try {
            block()
        } finally {
            simulating = false
        }
    }

    /**
     * The modifier bits the game reads from a key event for [code] (SDL's left-hand bits), or 0 for
     * other keys.
     */
    private fun sdlModifier(code: Int): Int =
        when (KeyModifiers.of(code)) {
            KeyModifiers.SHIFT -> 0x1
            KeyModifiers.CTRL -> 0x40
            KeyModifiers.ALT -> 0x100
            KeyModifiers.META -> 0x400
            else -> 0
        }

    private fun send(message: String) {
        val connection = Minecraft.getInstance().player?.connection ?: return
        val text = message.trim()
        when {
            text.startsWith("/") -> connection.sendCommand(text.drop(1))
            text.isNotEmpty() -> connection.sendChat(text)
        }
    }

    private fun buildTree(): Node {
        configIds = ModConfigs.ids()
        return Node(Entry.Category(""), nodes(TabGuiConfig.rootEntries, emptySet()))
    }

    private fun nodes(entries: List<Entry>, path: Set<String>): List<Node> =
        entries.mapNotNull { entry ->
            when (entry) {
                is Entry.Key -> Node(entry)
                is Entry.Chord ->
                    if (entry.keys.isEmpty() && entry.mouse.isEmpty()) null else Node(entry)
                is Entry.Message -> if (entry.text.isBlank()) null else Node(entry)
                is Entry.Config -> if (ModConfigs.title(entry.id) == null) null else Node(entry)
                is Entry.Category ->
                    TabGuiConfig.category(entry.id)
                        ?.takeIf { it.shown && entry.id !in path }
                        ?.let { slot ->
                            Node(entry, nodes(slot.entries, path + entry.id))
                        }
            }
        }
}
