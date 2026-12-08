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
import java.util.concurrent.atomic.AtomicInteger
import java.util.function.Predicate
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import org.polyfrost.design.ui.ExperimentalDesignUiApi
import org.polyfrost.design.ui.components.ControlSize
import org.polyfrost.design.ui.components.ControlStyle
import org.polyfrost.design.ui.components.Icon
import org.polyfrost.design.ui.components.Select
import org.polyfrost.design.ui.components.TextButton
import org.polyfrost.design.ui.components.TextField
import org.polyfrost.design.ui.components.rememberReorderState
import org.polyfrost.design.ui.components.reorderHandle
import org.polyfrost.design.ui.components.reorderItem
import org.polyfrost.design.ui.components.withItemMoved
import org.polyfrost.design.ui.theme.PolyTheme
import org.polyfrost.oneconfig.api.config.v1.Property
import org.polyfrost.oneconfig.api.config.v1.Visualizer
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.components.KeybindField
import triangled.tabgui.model.Entry

/** Each entry is stored as [Entry.encode] gives it. */
class EntriesVisualizer : Visualizer {
    @Composable
    override fun visualize(prop: Property<*>) {
        @Suppress("UNCHECKED_CAST") val entriesProp = prop as Property<Array<String>>
        val nextKey = remember(entriesProp) { AtomicInteger() }
        fun keyed(raws: List<String>) = raws.map { ListRow(nextKey.getAndIncrement(), it) }
        var rows by
            remember(entriesProp) { mutableStateOf(keyed(entriesProp.get().orEmpty().toList())) }
        // Follows changes made elsewhere too, such as a deleted category being taken out
        DisposableEffect(entriesProp) {
            val listener =
                Predicate<Array<String>> { values ->
                    if (values.orEmpty().toList() != rows.map { it.raw })
                        rows = keyed(values.orEmpty().toList())
                    false
                }
            entriesProp.addCallback(listener)
            onDispose { entriesProp.removeCallback(listener) }
        }
        fun set(list: List<ListRow>) {
            rows = list
            entriesProp.set(list.map { it.raw }.toTypedArray())
        }
        // A drag moves the rows on screen and saves the order once let go, as OneConfig's own lists
        // do
        val reorder =
            rememberReorderState(
                Orientation.Vertical,
                { from, to -> rows.withItemMoved(from, to)?.let { rows = it } },
                {
                    if (rows.map { it.raw } != entriesProp.get().orEmpty().toList()) set(rows)
                },
            )
        val handleColor = PolyTheme.current.textColorSecondary

        TabGui.version // redraw when a category is added, deleted or renamed
        // A category cannot list itself; deeper loops are cut off when the TabGUI is built
        val owner = prop.getMetadata<Property<String>>(TabGuiConfig.OWNER)?.get()
        val categories = TabGuiConfig.categories.map { it.id }.filter { it != owner }
        val configs = remember { ModConfigs.ids() }
        val mappings = remember {
            Minecraft.getInstance()
                .options
                .keyMappings
                .map(KeyMapping::getName)
                .sortedBy(::keyLabel)
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            rows.forEachIndexed { index, row ->
                key(row.key) {
                    Row(
                        Modifier.fillMaxWidth().reorderItem(reorder, row.key, index, false),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            "dots-grid",
                            "Drag to reorder",
                            Modifier.size(16.dp)
                                .pointerHoverIcon(PointerIcon.Hand)
                                .reorderHandle(reorder, row.key),
                            tint = handleColor,
                        )
                        val replace = { value: String ->
                            set(rows.toMutableList().apply { this[index] = row.copy(raw = value) })
                        }
                        val entry = Entry.decode(row.raw)
                        when (entry) {
                            is Entry.Key ->
                                Select(
                                    entry.mapping,
                                    mappings,
                                    { replace(entry.copy(mapping = it).encode()) },
                                    Modifier.weight(2f),
                                    label = ::keyLabel,
                                )
                            is Entry.Message ->
                                TextField(
                                    entry.text,
                                    { replace(entry.copy(text = it).encode()) },
                                    Modifier.weight(2f),
                                    placeholder = "Chat message or /command",
                                )
                            is Entry.Category ->
                                Select(
                                    entry.id,
                                    categories,
                                    { replace(entry.copy(id = it).encode()) },
                                    Modifier.weight(2f),
                                    label = { Entry.Category(it).defaultLabel() },
                                )
                            is Entry.Config ->
                                Select(
                                    entry.id,
                                    (configs + entry.id).distinct(),
                                    { replace(entry.copy(id = it).encode()) },
                                    Modifier.weight(2f),
                                    label = { Entry.Config(it).defaultLabel() },
                                )
                            is Entry.Chord ->
                                KeybindField(
                                    chordKeybind(entry.keys, entry.mouse, entry.mods),
                                    { kb ->
                                        replace(
                                            entry
                                                .copy(
                                                    keys = kb?.keyCodes?.toList().orEmpty(),
                                                    mouse = kb?.mouseBtns?.toList().orEmpty(),
                                                    mods = kb?.mods?.toInt() ?: 0,
                                                )
                                                .encode()
                                        )
                                    },
                                    Modifier.weight(2f),
                                )
                        }
                        TextField(
                            entry.name,
                            { replace(entry.named(it).encode()) },
                            Modifier.weight(1f),
                            placeholder = entry.defaultLabel().ifBlank { "Name" },
                        )
                        TextButton(
                            "Delete",
                            { set(rows.filterIndexed { i, _ -> i != index }) },
                            style = ControlStyle.Danger,
                            size = ControlSize.Compact,
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(
                    "+ Keybind",
                    { set(rows + keyed(listOf(Entry.Key("key.jump").encode()))) },
                    Modifier.weight(1f),
                    size = ControlSize.Compact,
                    fillWidth = true,
                )
                TextButton(
                    "+ Key press",
                    { set(rows + keyed(listOf(Entry.Chord().encode()))) },
                    Modifier.weight(1f),
                    size = ControlSize.Compact,
                    fillWidth = true,
                )
                TextButton(
                    "+ Message",
                    { set(rows + keyed(listOf(Entry.Message("").encode()))) },
                    Modifier.weight(1f),
                    size = ControlSize.Compact,
                    fillWidth = true,
                )
                TextButton(
                    "+ Category",
                    { set(rows + keyed(listOf(Entry.Category(categories.first()).encode()))) },
                    Modifier.weight(1f),
                    size = ControlSize.Compact,
                    enabled = categories.isNotEmpty(),
                    fillWidth = true,
                )
                TextButton(
                    "+ Config",
                    { set(rows + keyed(listOf(Entry.Config(configs.first()).encode()))) },
                    Modifier.weight(1f),
                    size = ControlSize.Compact,
                    enabled = configs.isNotEmpty(),
                    fillWidth = true,
                )
            }
        }
    }
}

/** One row of the list; [key] follows it through moves, since two rows may hold the same entry. */
private data class ListRow(val key: Int, val raw: String)
