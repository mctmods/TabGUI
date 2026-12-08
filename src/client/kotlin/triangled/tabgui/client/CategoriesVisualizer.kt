@file:OptIn(ExperimentalOneConfigUiApi::class, ExperimentalDesignUiApi::class)

package triangled.tabgui.client

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.unit.dp
import org.polyfrost.design.ui.ExperimentalDesignUiApi
import org.polyfrost.design.ui.components.ControlSize
import org.polyfrost.design.ui.components.ControlStyle
import org.polyfrost.design.ui.components.Icon
import org.polyfrost.design.ui.components.Switch
import org.polyfrost.design.ui.components.TextButton
import org.polyfrost.design.ui.components.TextField
import org.polyfrost.design.ui.components.rememberReorderState
import org.polyfrost.design.ui.components.reorderHandle
import org.polyfrost.design.ui.components.reorderItem
import org.polyfrost.design.ui.components.withItemMoved
import org.polyfrost.design.ui.theme.PolyTheme
import org.polyfrost.oneconfig.api.config.v1.Property
import org.polyfrost.oneconfig.api.config.v1.TreeList
import org.polyfrost.oneconfig.api.config.v1.Visualizer
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.OneConfigUI
import org.polyfrost.oneconfig.internal.ui.navigation.graph.ModConfigRoute

/**
 * Only draws the list; OneConfig's tree list still holds, saves and loads the categories and their
 * pages.
 */
class CategoriesVisualizer : Visualizer {
    @Composable
    override fun visualize(prop: Property<*>) {
        @Suppress("UNCHECKED_CAST") val list = TreeList.of(prop) as TreeList<Any?>
        // The entries themselves key the rows: the tree list keeps each one, and its page, through
        // moves
        var order by remember(list) { mutableStateOf(list.entries()) }
        DisposableEffect(list) {
            val listener = Runnable { order = list.entries() }
            list.addListener(listener)
            onDispose { list.removeListener(listener) }
        }
        // A drag moves the rows on screen and saves the order once let go, as OneConfig's own lists
        // do
        val reorder =
            rememberReorderState(
                Orientation.Vertical,
                { from, to -> order.withItemMoved(from, to)?.let { order = it } },
                {
                    if (order != list.entries()) list.replace(order)
                },
            )
        val handleColor = PolyTheme.current.textColorSecondary
        TabGui.version // redraw when a category is renamed or switched
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            order.forEachIndexed { index, entry ->
                val category =
                    list.treeOf(entry)?.let(TabGuiConfig::CategorySlot) ?: return@forEachIndexed
                key(entry) {
                    Row(
                        Modifier.fillMaxWidth().reorderItem(reorder, entry as Any, index, false),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            "dots-grid",
                            "Drag to reorder",
                            Modifier.size(16.dp)
                                .pointerHoverIcon(PointerIcon.Hand)
                                .reorderHandle(reorder, entry),
                            tint = handleColor,
                        )
                        Switch(category.shown, category.shownProp::set, stateLabel = false)
                        TextField(
                            category.name,
                            category.nameProp::set,
                            Modifier.weight(1f),
                            placeholder = "Category",
                        )
                        TextButton(
                            "Edit",
                            {
                                val at = list.indexOf(entry)
                                // shortcut: OneConfig opens a list entry's page only through its
                                // internal route; switch if it exposes one
                                @Suppress("DEPRECATION")
                                if (at >= 0)
                                    OneConfigUI.open(
                                        ModConfigRoute(TabGuiConfig.id, submenu = "${prop.id}[$at]")
                                    )
                            },
                            size = ControlSize.Compact,
                        )
                        TextButton(
                            "Delete",
                            { list.remove(list.indexOf(entry)) },
                            style = ControlStyle.Danger,
                            size = ControlSize.Compact,
                        )
                    }
                }
            }
            TextButton(
                "+ New category",
                { list.add() },
                Modifier.fillMaxWidth(),
                size = ControlSize.Compact,
                fillWidth = true,
            )
        }
    }
}
