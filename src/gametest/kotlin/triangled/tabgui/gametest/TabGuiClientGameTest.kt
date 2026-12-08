@file:OptIn(ExperimentalOneConfigUiApi::class)

package triangled.tabgui.gametest

import com.mojang.blaze3d.platform.InputConstants
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.CameraType
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.input.KeyEvent
import net.minecraft.world.level.Level
import org.lwjgl.sdl.SDLKeyboard
import org.polyfrost.compose.render.PolyColor
import org.polyfrost.oneconfig.api.config.v1.Config
import org.polyfrost.oneconfig.api.config.v1.ConfigManager
import org.polyfrost.oneconfig.api.config.v1.TreeList
import org.polyfrost.oneconfig.api.hud.v1.Font
import org.polyfrost.oneconfig.api.hud.v1.HudAnchor
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.OneConfigUI
import org.polyfrost.oneconfig.api.ui.v1.keybind.OneConfigKeybind
import org.polyfrost.oneconfig.api.ui.v1.page.OneConfigDestination
import org.polyfrost.oneconfig.api.ui.v1.page.OneConfigPages
import org.polyfrost.oneconfig.internal.ui.api.ConfigData
import org.polyfrost.oneconfig.internal.ui.api.ConfigRegistry
import org.polyfrost.oneconfig.internal.ui.api.ConfigSource
import org.polyfrost.oneconfig.internal.ui.navigation.graph.ModConfigRoute
import triangled.tabgui.client.ModConfigs
import triangled.tabgui.client.TabGUIClient
import triangled.tabgui.client.TabGui
import triangled.tabgui.client.TabGuiConfig
import triangled.tabgui.client.label
import triangled.tabgui.model.Entry

/**
 * Drives the TabGUI with real arrow-key input in a fresh singleplayer world and saves screenshots
 * for review.
 */
class TabGuiClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        // Cheats on, so a command entry can be checked through its effect
        context
            .worldBuilder()
            .adjustSettings { it.setAllowCommands(true) }
            .create()
            .use { world ->
                world.connection.waitForChunksRender()
                check(shown(context)) { "HUD shown once the world has loaded" }

                context.takeScreenshot("tabgui-1-root")
                check(path(context) == listOf("Keys" to 0)) {
                    "starts on the root column, got ${path(context)}"
                }

                tap(context, InputConstants.KEY_DOWN)
                tap(context, InputConstants.KEY_DOWN) // wraps back to the top
                tap(context, InputConstants.KEY_UP) // wraps to the bottom
                context.waitTick()
                check(path(context) == listOf("Chat" to 1)) { "up/down wrap, got ${path(context)}" }

                // A held navigation key moves again on each OS key repeat, as in any list
                holdWithRepeat(context, InputConstants.KEY_DOWN)
                check(path(context) == listOf("Chat" to 1)) {
                    "a held down key moves on its repeat too, got ${path(context)}"
                }

                tap(context, InputConstants.KEY_UP)
                tap(context, InputConstants.KEY_RIGHT)
                context.waitTick()
                context.takeScreenshot("tabgui-2-keys-open")
                check(path(context) == listOf("Keys" to 0, "Toggle Perspective" to 0)) {
                    "right opens a category, got ${path(context)}"
                }

                val before =
                    context.computeOnClient<CameraType, RuntimeException> { it.options.cameraType }
                tap(context, InputConstants.KEY_RIGHT)
                context.waitTicks(3)
                val after =
                    context.computeOnClient<CameraType, RuntimeException> { it.options.cameraType }
                check(before == CameraType.FIRST_PERSON && after == CameraType.THIRD_PERSON_BACK) {
                    "Toggle Perspective fired: $before -> $after"
                }
                context.takeScreenshot("tabgui-3-perspective-fired")

                // Holding the activation key repeats like holding the bound key does: every OS key
                // repeat clicks again
                val vanillaSteps =
                    perspectiveSteps(context) { holdWithRepeat(context, InputConstants.KEY_F5) }
                val tabGuiSteps =
                    perspectiveSteps(context) { holdWithRepeat(context, InputConstants.KEY_RIGHT) }
                check(vanillaSteps == 2 && tabGuiSteps == vanillaSteps) {
                    "a key repeat clicks again, like vanilla: vanilla F5 stepped $vanillaSteps, TabGUI $tabGuiSteps"
                }

                // Holding the activation key holds the keybind; letting go lets go of it
                tap(context, InputConstants.KEY_DOWN)
                context.input.holdKey(InputConstants.KEY_RIGHT)
                context.waitTicks(10)
                check(
                    context.computeOnClient<Boolean, RuntimeException> {
                        it.options.keyShift.isDown
                    }
                ) {
                    "Sneak stays down while the activation key is held"
                }
                context.input.releaseKey(InputConstants.KEY_RIGHT)
                context.waitTicks(2)
                check(
                    !context.computeOnClient<Boolean, RuntimeException> {
                        it.options.keyShift.isDown
                    }
                ) {
                    "Sneak is let go with the activation key"
                }
                tap(context, InputConstants.KEY_UP)

                // Holding the activation key on a message sends it on press and on key repeats, at
                // most once per repeat delay
                context.runOnClient<RuntimeException> {
                    setEntries(1, Entry.Message("/experience add @s 1 levels").encode())
                }
                tap(context, InputConstants.KEY_DOWN)
                tap(context, InputConstants.KEY_RIGHT)
                check(path(context) == listOf("Chat" to 1, "/experience add @s 1 levels" to 0)) {
                    "on the message entry, got ${path(context)}"
                }
                /**
                 * Holds the activation key with key repeats [gaps] ticks apart and returns how many
                 * times the message was sent.
                 */
                fun sendsWhileHeld(delay: Float, vararg gaps: Int): Int {
                    context.runOnClient<RuntimeException> {
                        TabGuiConfig.tree.getProp("repeatDelay")!!.setAs(delay)
                    }
                    val before =
                        context.computeOnClient<Int, RuntimeException> {
                            it.player!!.experienceLevel
                        }
                    context.input.holdKey(InputConstants.KEY_RIGHT)
                    context.waitTick()
                    for (gap in gaps) {
                        context.waitTicks(gap)
                        repeat(context, InputConstants.KEY_RIGHT)
                    }
                    context.input.releaseKey(InputConstants.KEY_RIGHT)
                    context.waitTicks(30)
                    return context.computeOnClient<Int, RuntimeException> {
                        it.player!!.experienceLevel
                    } - before
                }
                val throttled = sendsWhileHeld(0.5f, 0, 10, 0)
                check(throttled == 2) {
                    "with a 0.5s delay, only the repeat 10 ticks later sends again: sent $throttled times"
                }
                val unthrottled = sendsWhileHeld(0f, 0, 0, 0)
                check(unthrottled == 4) {
                    "with no delay, every key repeat sends: sent $unthrottled times"
                }
                context.runOnClient<RuntimeException> {
                    setEntries(1, Entry.Message("/help").encode())
                }

                tap(context, InputConstants.KEY_LEFT)

                // OneConfig's padding settings and our arrow gap apply
                context.runOnClient<RuntimeException> {
                    TabGUIClient.hud.apply {
                        padLeft = 6f
                        padTop = 6f
                        padRight = 6f
                        padBottom = 6f
                    }
                    TabGUIClient.hud.tree.getProp("arrowGap")!!.setAs(20f)
                    TabGUIClient.hud.tree.getProp("columnGap")!!.setAs(10f)
                    TabGUIClient.hud.tree.getProp("highlightRadius")!!.setAs(4f)
                }
                tap(context, InputConstants.KEY_RIGHT)
                context.waitTicks(2)
                context.takeScreenshot("tabgui-3d-padding-gap")

                tap(context, InputConstants.KEY_LEFT)
                context.waitTick()
                check(path(context) == listOf("Keys" to 0)) {
                    "left closes the category, got ${path(context)}"
                }

                // Row paddings apply, and a bottom-right growth anchor mirrors the TabGUI: columns
                // open right to left with
                // "<" markers, lined up at the bottom (Keys gets a third row so the columns differ
                // in height)
                context.runOnClient<RuntimeException> {
                    setEntries(
                        0,
                        Entry.Key("key.togglePerspective").encode(),
                        Entry.Key("key.sneak").encode(),
                        Entry.Key("key.jump").encode(),
                    )
                    TabGUIClient.hud.apply {
                        for ((id, value) in
                            listOf("Left" to 10f, "Top" to 4f, "Right" to 2f, "Bottom" to 6f)) tree
                            .getProp("rowPadding$id")!!
                            .setAs(value)
                        setGrowthAnchorKeepingPosition(HudAnchor.BottomRight)
                        val window = it.window
                        setAbsolutePosition(
                            window.guiScaledWidth - scaledWidth - 4f,
                            window.guiScaledHeight / 2f - scaledHeight,
                        )
                    }
                }
                tap(context, InputConstants.KEY_RIGHT)
                context.waitTicks(2)
                context.takeScreenshot("tabgui-3e-bottom-right-anchor")
                tap(context, InputConstants.KEY_LEFT)
                context.runOnClient<RuntimeException> {
                    setEntries(0, *DEFAULT_KEYS)
                    TabGUIClient.hud.apply {
                        for (id in listOf("Left", "Top", "Right", "Bottom")) tree
                            .getProp("rowPadding$id")!!
                            .setAs(2f)
                        setGrowthAnchorKeepingPosition(HudAnchor.Auto)
                        setAbsolutePosition(4f, 4f)
                    }
                }

                // After the idle time the TabGUI hides until a key is pressed, and closes its
                // columns
                context.runOnClient<RuntimeException> {
                    for (id in listOf("hideAfter", "resetAfter")) TabGuiConfig.tree
                        .getProp(id)!!
                        .setAs(0.5f)
                }
                tap(context, InputConstants.KEY_RIGHT)
                context.waitTick()
                check(path(context).size == 2 && shown(context)) {
                    "a key press opens and shows the TabGUI, got ${path(context)}"
                }
                context.waitTicks(20)
                check(path(context) == listOf("Keys" to 0)) {
                    "idle resets to the first row, got ${path(context)}"
                }
                check(!shown(context)) { "idle hides the TabGUI" }
                context.takeScreenshot("tabgui-3f-idle-hidden")
                // Arrow keys typed in another screen are not TabGUI input, so they neither show nor
                // reset it
                context.setScreen { ChatScreen("", false) }
                tap(context, InputConstants.KEY_UP)
                context.setScreen { null }
                check(!shown(context)) { "arrows in another screen leave the TabGUI hidden" }
                tap(context, InputConstants.KEY_DOWN)
                check(shown(context)) { "a key press shows the TabGUI again" }
                tap(context, InputConstants.KEY_UP) // back to Keys for the steps below
                context.runOnClient<RuntimeException> {
                    for (id in listOf("hideAfter", "resetAfter")) TabGuiConfig.tree
                        .getProp(id)!!
                        .setAs(0f) // off
                }

                // A key press entry presses real keys: F3 + H toggles advanced tooltips without
                // opening the F3 screen
                context.runOnClient<RuntimeException> {
                    setEntries(
                        0,
                        *DEFAULT_KEYS,
                        Entry.Chord(listOf(InputConstants.KEY_F3, InputConstants.KEY_H)).encode(),
                        Entry.Chord(listOf(InputConstants.KEY_F5)).encode(),
                    )
                }
                tap(context, InputConstants.KEY_RIGHT)
                tap(context, InputConstants.KEY_UP)
                tap(context, InputConstants.KEY_UP)
                context.waitTick()
                check(path(context).last() == ("F3 + H" to 2)) {
                    "key press entry is named after its keys, got ${path(context)}"
                }
                val tooltipsBefore =
                    context.computeOnClient<Boolean, RuntimeException> {
                        it.options.advancedItemTooltips
                    }
                tap(context, InputConstants.KEY_RIGHT)
                context.waitTicks(3)
                context.takeScreenshot("tabgui-3g-key-press")
                context.runOnClient<RuntimeException> {
                    check(it.options.advancedItemTooltips != tooltipsBefore) {
                        "F3 + H toggled advanced tooltips"
                    }
                    check(!it.debugOverlay.showDebugScreen()) {
                        "F3 used as a modifier does not open the F3 screen"
                    }
                }
                tap(context, InputConstants.KEY_DOWN)
                val chordSteps =
                    perspectiveSteps(context) { holdWithRepeat(context, InputConstants.KEY_RIGHT) }
                check(chordSteps == 2) {
                    "a key repeat repeats a key press entry like holding F5 does, stepped $chordSteps"
                }
                context.runOnClient<RuntimeException> { setEntries(0, *DEFAULT_KEYS) }
                context.waitTick()
                check(path(context) == listOf("Keys" to 0)) {
                    "editing the entries starts over at the root, got ${path(context)}"
                }

                // A OneConfig keybind (listed in Controls through OneConfig's mirror) fires its own
                // action, like
                // other mods' OneConfig toggles; here TabGUI's own "Down" keybind moves the
                // selection
                context.runOnClient<RuntimeException> {
                    setEntries(0, Entry.Key("TabGUI Down").encode(), *DEFAULT_KEYS)
                }
                tap(context, InputConstants.KEY_RIGHT)
                tap(context, InputConstants.KEY_RIGHT)
                context.waitTicks(2)
                check(path(context).last().second == 1) {
                    "the OneConfig keybind entry fired, got ${path(context)}"
                }

                // A bound keybind entry presses its real key, so screens react as they do to that
                // key: holding E with a key
                // repeat ends in the same screen state as holding the activation key on Open/Close
                // Inventory
                fun screenAfter(key: Int): String {
                    holdWithRepeat(context, key)
                    val screen =
                        context.computeOnClient<String, RuntimeException> {
                            it.gui.screen()?.javaClass?.simpleName ?: "none"
                        }
                    context.setScreen { null }
                    return screen
                }
                val vanillaScreen = screenAfter(InputConstants.KEY_E)
                context.runOnClient<RuntimeException> {
                    setEntries(0, Entry.Key("key.inventory").encode())
                }
                tap(context, InputConstants.KEY_RIGHT)
                val tabGuiScreen = screenAfter(InputConstants.KEY_RIGHT)
                check(tabGuiScreen == vanillaScreen) {
                    "a keybind entry acts like its real key: vanilla E left $vanillaScreen, TabGUI $tabGuiScreen"
                }

                // Holding the activation key on a key press entry holds its keys down, like a
                // keybind entry
                context.runOnClient<RuntimeException> {
                    setEntries(
                        0,
                        Entry.Chord(listOf(InputConstants.KEY_LSHIFT)).encode(),
                        Entry.Chord(listOf(InputConstants.KEY_W)).encode(),
                    )
                }
                tap(context, InputConstants.KEY_RIGHT)
                for ((index, label) in listOf(0 to "Shift", 1 to "W")) {
                    fun down() =
                        context.computeOnClient<Boolean, RuntimeException> {
                            if (index == 0) it.options.keyShift.isDown && it.player!!.isShiftKeyDown
                            else it.options.keyUp.isDown
                        }
                    val start = context.computeOnClient<Double, RuntimeException> { it.player!!.z }
                    context.input.holdKey(InputConstants.KEY_RIGHT)
                    context.waitTicks(10)
                    val heldDown = down()
                    val moved =
                        context.computeOnClient<Double, RuntimeException> { it.player!!.z } != start
                    context.input.releaseKey(InputConstants.KEY_RIGHT)
                    context.waitTicks(2)
                    check(heldDown && !down()) {
                        "$label stays down while the activation key is held and is let go with it: held $heldDown, after ${down()}"
                    }
                    if (index == 1) check(moved) { "holding W walks the player" }
                    tap(context, InputConstants.KEY_DOWN)
                }
                context.runOnClient<RuntimeException> { setEntries(0, *DEFAULT_KEYS) }

                // A config entry opens a mod's settings, named after the mod; one whose mod has no
                // config is left out
                val configIds =
                    context.computeOnClient<List<String>, RuntimeException> { ModConfigs.ids() }
                println("TabGUI config entries can open: $configIds")
                check("tabgui.json" in configIds) {
                    "TabGUI's own OneConfig page is listed, got $configIds"
                }
                context.runOnClient<RuntimeException> {
                    setEntries(
                        0,
                        Entry.Config("tabgui.json").encode(),
                        Entry.Config("no-such-mod").encode(),
                    )
                }
                check(children(context, 0) == listOf("TabGUI")) {
                    "a config entry is named after its mod and a missing one is left out, got ${children(context, 0)}"
                }
                // OneConfig keeps registering configs after startup (compat layers, Mod Menu); a
                // late one still shows up
                context.runOnClient<RuntimeException> {
                    ConfigRegistry.register(
                        object : ConfigData {
                            override val id = "no-such-mod"
                            override val title: Any = "Late Mod"
                            override val icon: String? = null
                            override val source = ConfigSource.Compat
                            override val category = Config.Category.OTHER
                        }
                    )
                }
                context.waitTick()
                check(children(context, 0) == listOf("TabGUI", "Late Mod")) {
                    "a config registered after the tree was built shows up, got ${children(context, 0)}"
                }
                context.runOnClient<RuntimeException> { ConfigRegistry.unregister("no-such-mod") }
                context.waitTick()
                check(children(context, 0) == listOf("TabGUI")) {
                    "an unregistered config is left out again, got ${children(context, 0)}"
                }
                tap(context, InputConstants.KEY_RIGHT)
                tap(context, InputConstants.KEY_RIGHT)
                context.waitTicks(20)
                context.takeScreenshot("tabgui-3h-config-opened")
                check(
                    context.computeOnClient<Boolean, RuntimeException> {
                        OneConfigUI.isOneConfigScreen(it.gui.screen())
                    }
                ) {
                    "the config entry opened TabGUI's OneConfig page"
                }
                context.setScreen { null }
                tap(context, InputConstants.KEY_LEFT)
                context.runOnClient<RuntimeException> { setEntries(0, *DEFAULT_KEYS) }

                // Style options live in the HUD's own settings and redraw it when changed
                context.runOnClient<RuntimeException> {
                    val props =
                        listOf(
                                "highlightColor",
                                "selectedLabelColor",
                                "arrowGap",
                                "columnGap",
                                "highlightRadius",
                            )
                            .map { TabGUIClient.hud.tree.getProp(it) }
                    check(props.all { it != null }) { "HUD exposes its style options: $props" }
                    props[0]!!.setAs(PolyColor.rgba(230, 60, 60, 220))
                }
                context.waitTicks(2)
                context.takeScreenshot("tabgui-3b-red-highlight")
                check(TabGUIClient.hud.highlightColor == PolyColor.rgba(230, 60, 60, 220)) {
                    "highlight color applied"
                }

                // Text follows OneConfig's HUD text style
                context.runOnClient<RuntimeException> {
                    TabGUIClient.hud.font = Font.Poppins
                    TabGUIClient.hud.showShadow = true
                }
                tap(context, InputConstants.KEY_RIGHT)
                context.waitTicks(2)
                context.takeScreenshot("tabgui-3c-poppins-shadow")
                // A custom font family wins over Poppins, as in OneConfig's TextHud. OneConfig only
                // loads fonts installed
                // in its own fonts folder, loading in the background, so install Windows' Arial
                // there first
                context.runOnClient<RuntimeException> {
                    val fonts = ConfigManager.core().folder.resolve("OneConfig/fonts")
                    Files.createDirectories(fonts)
                    Files.copy(
                        Path.of("C:/Windows/Fonts/arial.ttf"),
                        fonts.resolve("arial.ttf"),
                        StandardCopyOption.REPLACE_EXISTING,
                    )
                    TabGUIClient.hud.fontFamily = "Arial"
                }
                context.waitTicks(40)
                context.takeScreenshot("tabgui-3i-custom-font")
                context.runOnClient<RuntimeException> { TabGUIClient.hud.fontFamily = "" }
                tap(context, InputConstants.KEY_LEFT)

                // Categories are edited on OneConfig's own page; its buttons are pressed through
                // their actions,
                // since mouse clicks injected by the gametest do not reach OneConfig screens
                // A config entry in the list, to check how its row looks
                context.runOnClient<RuntimeException> {
                    setEntries(0, *DEFAULT_KEYS, Entry.Config("tabgui.json").encode())
                }
                context.runOnClient<RuntimeException> {
                    OneConfigUI.open(
                        OneConfigDestination.ModConfig(OneConfigPages.modConfig("tabgui.json"))
                    )
                }
                context.waitTicks(20)
                context.takeScreenshot("tabgui-4-config-page")
                tap(context, InputConstants.KEY_DOWN)
                context.waitTick()
                check(path(context) == listOf("Keys" to 0)) {
                    "arrows do nothing while a screen is open"
                }

                context.runOnClient<RuntimeException> { categoryList().add() }
                context.waitTicks(10)
                context.runOnClient<RuntimeException> {
                    val added = TabGuiConfig.categories[2]
                    check(added.name.isEmpty() && added.entries.isEmpty()) {
                        "Add category adds an empty category"
                    }
                    added.tree.getProp("name")!!.setAs("Moves")
                    // Mixed order, plus Chat nested inside; Chat in turn lists Moves, a loop the
                    // TabGUI must cut off
                    setEntries(
                        2,
                        Entry.Message("hi").encode(),
                        Entry.Key("key.jump", "Hop").encode(),
                        ref(1),
                    )
                    setEntries(1, Entry.Message("/help").encode(), ref(2))
                    root().setAs(arrayOf(ref(0), ref(1), ref(2)))
                }
                context.runOnClient<RuntimeException> {
                    @Suppress("DEPRECATION")
                    OneConfigUI.open(ModConfigRoute("tabgui.json", submenu = "categories[2]"))
                }
                context.waitTicks(20)
                context.takeScreenshot("tabgui-5-category-page")
                check(rootNames(context) == listOf("Keys", "Chat", "Moves")) {
                    "a new category shows once it is in the top level, got ${rootNames(context)}"
                }
                check(children(context, 2) == listOf("hi", "Hop", "Chat")) {
                    "entries keep their order and categories nest, got ${children(context, 2)}"
                }
                val nestedChat =
                    context.computeOnClient<List<String>, RuntimeException> {
                        TabGui.navigator.root.children[2].children[2].children.map {
                            it.entry.label()
                        }
                    }
                check(nestedChat == listOf("/help")) {
                    "a category is not listed inside itself, got $nestedChat"
                }

                // Categories survive a save and load: wiped, then read back from the file as
                // OneConfig does on startup
                context.runOnClient<RuntimeException> {
                    ConfigManager.active().save(TabGuiConfig.tree)
                    categoryList().replace(emptyList())
                    TabGuiConfig.tree.overwrite(ConfigManager.active().load("tabgui.json")!!, true)
                }
                check(rootNames(context) == listOf("Keys", "Chat", "Moves")) {
                    "categories load back from the file, got ${rootNames(context)}"
                }
                check(children(context, 2) == listOf("hi", "Hop", "Chat")) {
                    "category entries load back from the file, got ${children(context, 2)}"
                }

                // The top level orders everything, and needs no categories at all
                context.runOnClient<RuntimeException> {
                    root().setAs(arrayOf(ref(2), Entry.Message("/help").encode(), ref(0)))
                }
                check(rootNames(context) == listOf("Moves", "/help", "Keys")) {
                    "the top level sets the order, got ${rootNames(context)}"
                }
                context.runOnClient<RuntimeException> {
                    root().setAs(arrayOf(Entry.Key("key.jump").encode()))
                }
                check(rootNames(context) == listOf("Jump")) {
                    "the top level works without categories, got ${rootNames(context)}"
                }
                context.runOnClient<RuntimeException> {
                    root().setAs(arrayOf(ref(0), ref(1), ref(2)))
                }

                context.runOnClient<RuntimeException> {
                    TabGuiConfig.categories[0].tree.getProp("enabled")!!.setAs(false)
                }
                check(rootNames(context) == listOf("Chat", "Moves")) {
                    "a switched-off category leaves the HUD, got ${rootNames(context)}"
                }

                val moves = context.computeOnClient<String, RuntimeException> { ref(2) }
                context.runOnClient<RuntimeException> { categoryList().remove(2) }
                context.waitTicks(10)
                check(rootNames(context) == listOf("Chat")) {
                    "Delete removes the category, got ${rootNames(context)}"
                }
                check(children(context, 0) == listOf("/help")) {
                    "Delete also takes the category out of other categories, got ${children(context, 0)}"
                }
                val topLevel =
                    context.computeOnClient<List<Entry>, RuntimeException> {
                        TabGuiConfig.rootEntries
                    }
                check(Entry.decode(moves) !in topLevel) {
                    "Delete also takes the category out of the top level, got $topLevel"
                }

                context.runOnClient<RuntimeException> {
                    OneConfigUI.open(
                        OneConfigDestination.ModConfig(OneConfigPages.modConfig("tabgui.json"))
                    )
                }
                context.runOnClient<RuntimeException> { repeat(2) { categoryList().remove(0) } }
                context.waitTicks(20)
                context.takeScreenshot("tabgui-6-no-categories")
                check(
                    context
                        .computeOnClient<List<Entry>, RuntimeException> { TabGuiConfig.rootEntries }
                        .isEmpty()
                ) {
                    "the top level is empty once every category is deleted"
                }
                context.setScreen { null }

                // A held key acts like a real held key across screens: let go while one is open,
                // down again once it closes,
                // even though closing it re-reads every keybind from the physical keyboard; a
                // dimension change does the same
                context.runOnClient<RuntimeException> {
                    root().setAs(arrayOf(Entry.Chord(listOf(InputConstants.KEY_W)).encode()))
                }
                context.waitTick()
                fun forwardDown() =
                    context.computeOnClient<Boolean, RuntimeException> { it.options.keyUp.isDown }
                context.input.holdKey(InputConstants.KEY_RIGHT)
                context.waitTicks(2)
                check(forwardDown()) { "W is held" }
                context.setScreen { ChatScreen("", false) }
                context.waitTicks(2)
                check(!forwardDown()) { "W is let go while a screen is open, as vanilla does" }
                context.setScreen { null }
                context.waitTicks(2)
                check(forwardDown()) { "W is down again once the screen closes" }
                context.runOnClient<RuntimeException> {
                    it.player!!
                        .connection
                        .sendCommand("execute in minecraft:the_nether run tp @s ~ 128 ~")
                }
                context.waitFor { it.level?.dimension() == Level.NETHER && it.gui.screen() == null }
                world.connection.waitForChunksRender()
                context.waitTicks(2)
                check(forwardDown()) { "W is still held after a dimension change" }
                context.input.releaseKey(InputConstants.KEY_RIGHT)
                context.waitTicks(2)
                check(!forwardDown()) { "W is let go with the activation key" }

                // The real key and the entry holding the same key: W stays down until both are let
                // go, whichever came first
                context.input.holdKey(InputConstants.KEY_W)
                context.input.holdKey(InputConstants.KEY_RIGHT)
                context.waitTicks(2)
                context.input.releaseKey(InputConstants.KEY_RIGHT)
                context.waitTicks(2)
                check(forwardDown()) { "real W first: still down after the entry is let go" }
                context.input.releaseKey(InputConstants.KEY_W)
                context.waitTicks(2)
                check(!forwardDown()) { "real W first: up once both are let go" }
                context.input.holdKey(InputConstants.KEY_RIGHT)
                context.input.holdKey(InputConstants.KEY_W)
                context.waitTicks(2)
                context.input.releaseKey(InputConstants.KEY_W)
                context.waitTicks(2)
                check(forwardDown()) { "entry first: still down after the real W is let go" }
                context.input.releaseKey(InputConstants.KEY_RIGHT)
                context.waitTicks(2)
                check(!forwardDown()) { "entry first: up once both are let go" }

                // An activation key bound to a mouse button lets the entry go with the button
                val activation =
                    context.computeOnClient<OneConfigKeybind, RuntimeException> {
                        TabGuiConfig.activation
                    }
                val keys = activation.keyCodes
                context.runOnClient<RuntimeException> {
                    activation.keyCodes = null
                    activation.mouseBtns = intArrayOf(3)
                }
                context.input.holdMouse(3)
                context.waitTicks(2)
                check(forwardDown()) { "W is held with a mouse activation button" }
                context.input.releaseMouse(3)
                context.waitTicks(2)
                check(!forwardDown()) { "W is let go with the mouse activation button" }
                context.runOnClient<RuntimeException> {
                    activation.keyCodes = keys
                    activation.mouseBtns = null
                }

                // The same for a mouse button entry: the real button and the entry, in either order
                context.runOnClient<RuntimeException> {
                    root()
                        .setAs(
                            arrayOf(
                                Entry.Chord(mouse = listOf(InputConstants.MOUSE_BUTTON_LEFT))
                                    .encode()
                            )
                        )
                }
                context.waitTick()
                fun attackDown() =
                    context.computeOnClient<Boolean, RuntimeException> {
                        it.options.keyAttack.isDown
                    }
                context.input.holdMouse(InputConstants.MOUSE_BUTTON_LEFT)
                context.input.holdKey(InputConstants.KEY_RIGHT)
                context.waitTicks(2)
                context.input.releaseKey(InputConstants.KEY_RIGHT)
                context.waitTicks(2)
                check(attackDown()) { "real button first: still down after the entry is let go" }
                context.input.releaseMouse(InputConstants.MOUSE_BUTTON_LEFT)
                context.waitTicks(2)
                check(!attackDown()) { "real button first: up once both are let go" }
                context.input.holdKey(InputConstants.KEY_RIGHT)
                context.input.holdMouse(InputConstants.MOUSE_BUTTON_LEFT)
                context.waitTicks(2)
                context.input.releaseMouse(InputConstants.MOUSE_BUTTON_LEFT)
                context.waitTicks(2)
                check(attackDown()) { "entry first: still down after the real button is let go" }
                context.input.releaseKey(InputConstants.KEY_RIGHT)
                context.waitTicks(2)
                check(!attackDown()) { "entry first: up once both are let go" }
            }
    }

    /** A human-length key press: held for a couple of ticks, then released. */
    private fun tap(context: ClientGameTestContext, key: Int) {
        context.input.holdKeyFor(key, 2)
        context.waitTick()
    }

    /**
     * Holds [key] with one OS key repeat in between, the way a held key arrives from the keyboard.
     */
    private fun holdWithRepeat(context: ClientGameTestContext, key: Int) {
        context.input.holdKey(key)
        context.waitTicks(10) // the OS waits about half a second before the first repeat
        repeat(context, key)
        context.waitTick()
        context.input.releaseKey(key)
        context.waitTicks(2)
    }

    /** Sends one OS key repeat of [key], as the keyboard does while a key is held. */
    private fun repeat(context: ClientGameTestContext, key: Int) =
        context.runOnClient<RuntimeException> {
            val event =
                KeyEvent(key, SDLKeyboard.SDL_GetKeyFromScancode(key, 0.toShort(), false), 0)
            it.keyboardHandler.keyPress(it.window.handle(), InputConstants.REPEAT, event)
        }

    /** How many perspectives [action] moved through, counted modulo the three perspectives. */
    private fun perspectiveSteps(context: ClientGameTestContext, action: () -> Unit): Int {
        val before = context.computeOnClient<CameraType, RuntimeException> { it.options.cameraType }
        action()
        val after = context.computeOnClient<CameraType, RuntimeException> { it.options.cameraType }
        return Math.floorMod(after.ordinal - before.ordinal, CameraType.entries.size)
    }

    /** Sets the entries of the category at [category] in the list; call on the client thread. */
    private fun setEntries(category: Int, vararg raw: String) =
        TabGuiConfig.categories[category].entriesProp.set(arrayOf(*raw))

    private fun root() = TabGuiConfig.tree.getProp("root")!!

    private fun categoryList() = TreeList.of(TabGuiConfig.tree.getProp("categories")!!)!!

    /** A reference to the category at [index] in the list; call on the client thread. */
    private fun ref(index: Int) = Entry.Category(TabGuiConfig.categories[index].id).encode()

    private fun rootNames(context: ClientGameTestContext) =
        context.computeOnClient<List<String>, RuntimeException> {
            TabGui.navigator.root.children.map { it.entry.label() }
        }

    private fun children(context: ClientGameTestContext, index: Int) =
        context.computeOnClient<List<String>, RuntimeException> {
            TabGui.navigator.root.children[index].children.map { it.entry.label() }
        }

    private fun shown(context: ClientGameTestContext) =
        context.computeOnClient<Boolean, RuntimeException> { TabGUIClient.hud.shouldShow() }

    /** Selected entry name and index for each open column. */
    private fun path(context: ClientGameTestContext) =
        context.computeOnClient<List<Pair<String, Int>>, RuntimeException> {
            TabGui.navigator.columns.map { (category, index) ->
                category.children[index].entry.label() to index
            }
        }

    private companion object {
        val DEFAULT_KEYS =
            arrayOf(Entry.Key("key.togglePerspective").encode(), Entry.Key("key.sneak").encode())
    }
}
