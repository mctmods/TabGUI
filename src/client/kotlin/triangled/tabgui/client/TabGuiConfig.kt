@file:OptIn(ExperimentalOneConfigUiApi::class)

package triangled.tabgui.client

import com.mojang.blaze3d.platform.InputConstants
import org.polyfrost.oneconfig.api.config.v1.KtConfig
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.keybind.KeybindHelper
import org.polyfrost.oneconfig.api.ui.v1.keybind.OneConfigKeybind
import org.polyfrost.oneconfig.api.ui.v1.platform.OneConfigScreens
import triangled.tabgui.model.TreeJson

object TabGuiConfig : KtConfig("tabgui", "TabGUI", Category.UTILITY) {
	var enabled by masterToggle()

	val editTabs by button("Tabs", text = "Edit", description = "Add, rename, reorder and delete tabs", subcategory = "Tabs") {
		OneConfigScreens.display(TabEditorScreen())
	}

	val upKey by keybind("Up", navKey(InputConstants.KEY_UP, "Up", TabGui::up), subcategory = "Controls")
	val downKey by keybind("Down", navKey(InputConstants.KEY_DOWN, "Down", TabGui::down), subcategory = "Controls")
	val leftKey by keybind("Out", navKey(InputConstants.KEY_LEFT, "Out", TabGui::left), subcategory = "Controls")
	val rightKey by keybind("In / Activate", navKey(InputConstants.KEY_RIGHT, "In / Activate", TabGui::right), subcategory = "Controls")

	var treeJson by text("Tree", def = TreeJson.write(defaultTree()))

	init {
		hideIf(::treeJson) { true }
	}

	private fun navKey(key: Int, name: String, action: () -> Unit): OneConfigKeybind =
		KeybindHelper.builder().key(key).name("TabGUI $name").category("TabGUI").action(action).register()
}
