package triangled.tabgui.gametest

import com.mojang.blaze3d.platform.InputConstants
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.CameraType
import org.polyfrost.compose.render.PolyColor
import org.polyfrost.oneconfig.api.hud.v1.Font
import triangled.tabgui.client.TabEditorScreen
import triangled.tabgui.client.TabGUIClient
import triangled.tabgui.client.TabGui
import triangled.tabgui.client.displayName

/** Drives the TabGUI with real arrow-key input in a fresh singleplayer world and saves screenshots for review. */
class TabGuiClientGameTest : FabricClientGameTest {
	override fun runTest(context: ClientGameTestContext) {
		check(!shown(context)) { "HUD hidden before any world is loaded" }
		context.worldBuilder().create().use { world ->
			world.connection.waitForChunksRender()
			check(shown(context)) { "HUD shown once the world has loaded" }

			context.takeScreenshot("tabgui-1-root")
			check(path(context) == listOf("Keys" to 0)) { "starts on the root column, got ${path(context)}" }

			tap(context, InputConstants.KEY_DOWN)
			tap(context, InputConstants.KEY_DOWN) // wraps back to the top
			tap(context, InputConstants.KEY_UP) // wraps to the bottom
			context.waitTick()
			check(path(context) == listOf("Chat" to 1)) { "up/down wrap, got ${path(context)}" }

			tap(context, InputConstants.KEY_UP)
			tap(context, InputConstants.KEY_RIGHT)
			context.waitTick()
			context.takeScreenshot("tabgui-2-keys-open")
			check(path(context) == listOf("Keys" to 0, "Toggle Perspective" to 0)) { "right opens a category, got ${path(context)}" }

			val before = context.computeOnClient<CameraType, RuntimeException> { it.options.cameraType }
			tap(context, InputConstants.KEY_RIGHT)
			context.waitTicks(3)
			val after = context.computeOnClient<CameraType, RuntimeException> { it.options.cameraType }
			check(before == CameraType.FIRST_PERSON && after == CameraType.THIRD_PERSON_BACK) { "Toggle Perspective fired: $before -> $after" }
			context.takeScreenshot("tabgui-3-perspective-fired")

			tap(context, InputConstants.KEY_LEFT)

			// OneConfig's padding settings and our arrow gap apply
			context.runOnClient<RuntimeException> {
				TabGUIClient.hud.apply {
					padLeft = 6f; padTop = 6f; padRight = 6f; padBottom = 6f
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
			check(path(context) == listOf("Keys" to 0)) { "left closes the category, got ${path(context)}" }

			// Style options live in the HUD's own settings and redraw it when changed
			context.runOnClient<RuntimeException> {
				val props = listOf("highlightColor", "selectedLabelColor", "arrowGap", "columnGap", "highlightRadius").map { TabGUIClient.hud.tree.getProp(it) }
				check(props.all { it != null }) { "HUD exposes its style options: $props" }
				props[0]!!.setAs(PolyColor.rgba(230, 60, 60, 220))
			}
			context.waitTicks(2)
			context.takeScreenshot("tabgui-3b-red-highlight")
			check(TabGUIClient.hud.highlightColor == PolyColor.rgba(230, 60, 60, 220)) { "highlight color applied" }

			// Text follows OneConfig's HUD text style
			context.runOnClient<RuntimeException> {
				TabGUIClient.hud.font = Font.Poppins
				TabGUIClient.hud.showShadow = true
			}
			tap(context, InputConstants.KEY_RIGHT)
			context.waitTicks(2)
			context.takeScreenshot("tabgui-3c-poppins-shadow")
			tap(context, InputConstants.KEY_LEFT)

			context.setScreen { TabEditorScreen() }
			context.waitTicks(10)
			context.takeScreenshot("tabgui-4-editor")
			// Mouse clicks injected by the gametest input do not reach PolyCompose screens, so editor clicks are checked by hand
			tap(context, InputConstants.KEY_DOWN)
			context.waitTick()
			check(path(context) == listOf("Keys" to 0)) { "arrows do nothing while a screen is open" }
			context.setScreen { null }
		}
	}

	/** A human-length key press: held for a couple of ticks, then released. */
	private fun tap(context: ClientGameTestContext, key: Int) {
		context.input.holdKeyFor(key, 2)
		context.waitTick()
	}

	private fun shown(context: ClientGameTestContext) = context.computeOnClient<Boolean, RuntimeException> { TabGUIClient.hud.shouldShow() }

	/** Selected entry name and index for each open column. */
	private fun path(context: ClientGameTestContext) = context.computeOnClient<List<Pair<String, Int>>, RuntimeException> {
		TabGui.navigator.columns.map { (category, index) -> category.children[index].displayName() to index }
	}
}
