@file:OptIn(ExperimentalOneConfigUiApi::class)

package triangled.tabgui.client

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.components.ControlSize
import org.polyfrost.oneconfig.api.ui.v1.components.ControlStyle
import org.polyfrost.oneconfig.api.ui.v1.components.LabeledField
import org.polyfrost.oneconfig.api.ui.v1.components.ScrollContainer
import org.polyfrost.oneconfig.api.ui.v1.components.Select
import org.polyfrost.oneconfig.api.ui.v1.components.Text
import org.polyfrost.oneconfig.api.ui.v1.components.TextButton
import org.polyfrost.oneconfig.api.ui.v1.components.TextField
import org.polyfrost.oneconfig.api.ui.v1.platform.OneConfigComposeScreen
import org.polyfrost.oneconfig.api.ui.v1.theme.OneConfigTheme
import triangled.tabgui.model.Node
import triangled.tabgui.model.parentOf

/** Edits the TabGUI tree in place; the HUD updates live and the tree is saved when the screen closes. */
class TabEditorScreen : OneConfigComposeScreen(Component.literal("TabGUI tabs")) {
	private var selected by mutableStateOf<Node?>(null)

	private val root get() = TabGui.navigator.root

	override fun onClosed() = TabGui.save()

	@Composable
	override fun Content() {
		TabGui.version // redraw after edits
		val theme = OneConfigTheme.current
		Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
			Column(
				Modifier.widthIn(max = 720.dp).fillMaxWidth(0.9f).heightIn(max = 460.dp).fillMaxHeight(0.9f).background(theme.pageBackground, OneConfigTheme.shape(12.dp)).padding(16.dp),
				verticalArrangement = Arrangement.spacedBy(12.dp),
			) {
				Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
					Text("TabGUI tabs", style = OneConfigTheme.typography.title)
					Spacer(Modifier.weight(1f))
					TextButton("Done", onClick = ::dismiss, style = ControlStyle.Primary)
				}
				Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
					ScrollContainer(gutter = 0.dp, modifier = Modifier.weight(1f).fillMaxHeight().background(theme.componentBackground, OneConfigTheme.shape(8.dp))) {
						Column(Modifier.fillMaxWidth().padding(4.dp)) {
							if (root.children.isEmpty()) Text("No tabs yet. Add one on the right.", Modifier.padding(8.dp), color = theme.textColorSecondary)
							TreeRows(root, 0)
						}
					}
					Column(Modifier.width(300.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
						LabeledField("Add tab") {
							Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
								AddButton("Category") { Node.Category() }
								AddButton("Keybind") { Node.Keybind("key.jump") }
								AddButton("Message") { Node.Message("") }
							}
						}
						selected?.let { Details(it) } ?: Text("Select a tab to edit it.", color = theme.textColorSecondary)
					}
				}
			}
		}
	}

	@Composable
	private fun RowScope.AddButton(label: String, create: () -> Node) =
		TextButton(label, onClick = { add(create()) }, modifier = Modifier.weight(1f), size = ControlSize.Compact, fillWidth = true)

	@Composable
	private fun TreeRows(category: Node.Category, depth: Int) {
		val theme = OneConfigTheme.current
		for (node in category.children) {
			val isSelected = node === selected
			Row(
				Modifier.fillMaxWidth()
					.background(if (isSelected) OneConfigTheme.accent else theme.componentBackground.copy(alpha = 0f), OneConfigTheme.shape(6.dp))
					.clickable { selected = node }
					.padding(start = (8 + depth * 16).dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				Text(node.displayName(), Modifier.weight(1f), color = if (isSelected) theme.accentTextColor else theme.textColor, maxLines = 1)
				Text(typeLabel(node), color = if (isSelected) theme.accentTextColor else theme.textColorSecondary, style = OneConfigTheme.typography.small)
			}
			if (node is Node.Category) TreeRows(node, depth + 1)
		}
	}

	@Composable
	private fun Details(node: Node) {
		LabeledField("Name") {
			TextField(node.name.orEmpty(), { node.name = it.ifEmpty { null }; TabGui.changed() }, Modifier.fillMaxWidth(), placeholder = node.defaultName())
		}
		when (node) {
			is Node.Keybind -> LabeledField("Key") {
				val mappings = remember { Minecraft.getInstance().options.keyMappings.sorted().map(KeyMapping::getName) }
				Select(node.mapping, mappings, { node.mapping = it; TabGui.changed() }, Modifier.fillMaxWidth(), label = ::mappingLabel)
			}
			is Node.Message -> LabeledField("Message or /command") {
				TextField(node.text, { node.text = it; TabGui.changed() }, Modifier.fillMaxWidth(), placeholder = "/help")
			}
			is Node.Category -> Unit
		}
		Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
			TextButton("Up", onClick = { move(node, -1) }, modifier = Modifier.weight(1f), size = ControlSize.Compact, fillWidth = true)
			TextButton("Down", onClick = { move(node, 1) }, modifier = Modifier.weight(1f), size = ControlSize.Compact, fillWidth = true)
			TextButton("Delete", onClick = { delete(node) }, modifier = Modifier.weight(1f), style = ControlStyle.Danger, size = ControlSize.Compact, fillWidth = true)
		}
	}

	/** Adds into the selected category, after the selected tab, or at the end of the root. */
	private fun add(node: Node) {
		when (val target = selected) {
			is Node.Category -> target.children += node
			null -> root.children += node
			else -> root.parentOf(target)?.children?.let { it.add(it.indexOf(target) + 1, node) } ?: return
		}
		selected = node
		TabGui.changed()
	}

	private fun move(node: Node, delta: Int) {
		val siblings = root.parentOf(node)?.children ?: return
		val from = siblings.indexOf(node)
		val to = from + delta
		if (to !in siblings.indices) return
		siblings.add(to, siblings.removeAt(from))
		TabGui.changed()
	}

	private fun delete(node: Node) {
		root.parentOf(node)?.children?.remove(node) ?: return
		selected = null
		TabGui.changed()
	}

	private fun typeLabel(node: Node) = when (node) {
		is Node.Category -> "Category"
		is Node.Keybind -> "Keybind"
		is Node.Message -> if (node.text.trim().startsWith("/")) "Command" else "Message"
	}

	private fun mappingLabel(mapping: String): String =
		KeyMapping.get(mapping)?.let { "${keyLabel(mapping)} (${it.category.label().string})" } ?: mapping
}
