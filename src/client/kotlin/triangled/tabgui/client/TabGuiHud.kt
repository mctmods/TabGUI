package triangled.tabgui.client

import androidx.compose.runtime.Composable
import java.util.function.Predicate
import org.polyfrost.compose.composables.NodeBox
import org.polyfrost.compose.composables.NodeCanvas
import org.polyfrost.compose.composables.NodeColumn
import org.polyfrost.compose.composables.NodeRow
import org.polyfrost.compose.composables.PolyModifier
import org.polyfrost.compose.composables.align
import org.polyfrost.compose.composables.background
import org.polyfrost.compose.composables.clip
import org.polyfrost.compose.composables.padding
import org.polyfrost.compose.composables.size
import org.polyfrost.compose.composables.width
import org.polyfrost.compose.layout.PolyAlign
import org.polyfrost.compose.layout.PolyInsets
import org.polyfrost.compose.render.PolyColor
import org.polyfrost.oneconfig.api.config.v1.Property
import org.polyfrost.oneconfig.api.config.v1.Tree
import org.polyfrost.oneconfig.api.config.v1.annotations.Color
import org.polyfrost.oneconfig.api.config.v1.annotations.Slider
import org.polyfrost.oneconfig.api.hud.v1.Hud
import org.polyfrost.oneconfig.api.hud.v1.HudAnchor
import triangled.tabgui.client.hud.HudTextStyle
import triangled.tabgui.client.hud.hudsVisible
import triangled.tabgui.model.Entry

/** Text uses OneConfig's HUD text style; only the selection colors are our own. */
class TabGuiHud : Hud("tabgui", "TabGUI", Category.INFO) {
    @field:Color(title = "Selected background", category = "General", subcategory = "Selection")
    var highlightColor: PolyColor = PolyColor(0xCC5555FF.toInt())

    @field:Color(title = "Selected text", category = "General", subcategory = "Selection")
    var selectedLabelColor: PolyColor = PolyColor.WHITE

    @field:Slider(
        title = "Arrow gap",
        category = "General",
        subcategory = "Layout",
        description = "Space between the longest name and the > or < marker",
        min = 0f,
        max = 20f,
        step = 1f,
    )
    var arrowGap: Float = 8f

    @field:Slider(
        title = "Column gap",
        category = "General",
        subcategory = "Layout",
        description = "Space between the columns of opened categories",
        min = 0f,
        max = 20f,
        step = 1f,
    )
    var columnGap: Float = 2f

    @field:Slider(
        title = "Row padding left",
        category = "General",
        subcategory = "Layout",
        description = "Space left of each row's text",
        min = 0f,
        max = 20f,
        step = 0.5f,
    )
    var rowPaddingLeft: Float = 2f

    @field:Slider(
        title = "Row padding top",
        category = "General",
        subcategory = "Layout",
        description = "Space above each row's text",
        min = 0f,
        max = 20f,
        step = 0.5f,
    )
    var rowPaddingTop: Float = 2f

    @field:Slider(
        title = "Row padding right",
        category = "General",
        subcategory = "Layout",
        description = "Space right of each row's text",
        min = 0f,
        max = 20f,
        step = 0.5f,
    )
    var rowPaddingRight: Float = 2f

    @field:Slider(
        title = "Row padding bottom",
        category = "General",
        subcategory = "Layout",
        description = "Space below each row's text",
        min = 0f,
        max = 20f,
        step = 0.5f,
    )
    var rowPaddingBottom: Float = 2f

    @field:Slider(
        title = "Selected row radius",
        category = "General",
        subcategory = "Selection",
        description = "Corner radius of the selected row's background",
        min = 0f,
        max = 10f,
        step = 0.5f,
    )
    var highlightRadius: Float = 0f

    // These are plain fields, not Compose state, so redraw when the HUD editor changes one
    @Suppress("UNCHECKED_CAST") // the callback ignores the value, so its type does not matter
    override fun addCallbacks(tree: Tree) {
        tree.onAll { _, node ->
            (node as? Property<Any?>)?.addCallback(
                Predicate {
                    TabGui.redraw()
                    false
                }
            )
        }
    }

    override fun multipleInstancesAllowed() = false

    override fun showByDefault() = true

    override fun shouldShow(): Boolean = hudsVisible(TabGuiConfig.enabled) && !TabGui.idleHidden

    override fun defaultPosition() = 4f to 4f

    override fun update() = false

    @Composable
    override fun Content() {
        TabGui.version // redraw on navigation and edits
        // Columns grow away from the growth anchor: right to left when anchored right, lined up on
        // its vertical edge
        val anchor = effectiveGrowthAnchor
        val rightToLeft =
            anchor == HudAnchor.TopRight ||
                anchor == HudAnchor.Right ||
                anchor == HudAnchor.BottomRight
        val columnAlign = anchor.toAlign() ?: PolyAlign.TopLeft // never Auto, since effective
        // Passed down whole, since Compose skips a Row whose arguments are unchanged and would miss
        // a plain field's change
        val padding = PolyInsets(rowPaddingLeft, rowPaddingTop, rowPaddingRight, rowPaddingBottom)
        val style =
            RowStyle(
                HudTextStyle(this),
                highlightColor,
                selectedLabelColor,
                arrowGap,
                highlightRadius,
                padding,
                rightToLeft,
            )
        val columns = TabGui.navigator.columns
        NodeRow(gap = columnGap) {
            for ((category, selected) in if (rightToLeft) columns.asReversed() else columns) {
                // Only the root can be an open empty category, since the navigator never enters one
                val names =
                    category.children.map { it.entry.label() }.ifEmpty { listOf(EMPTY_HINT) }
                // Every row gets the width of the longest name, plus the arrow gap and marker if
                // any row has one
                val arrowSpace =
                    if (category.children.any { it.entry is Entry.Category })
                        style.arrowGap + style.text.width(style.arrow)
                    else 0f
                val contentWidth = names.maxOf { style.text.width(it) } + arrowSpace
                // OneConfig's padding settings go around each column; clipping keeps the highlight
                // inside rounded corners
                NodeColumn(
                    modifier =
                        hudBackground()
                            .clip(bgRadius)
                            .align(columnAlign)
                            .padding(PolyInsets(padLeft, padTop, padRight, padBottom))
                ) {
                    if (category.children.isEmpty())
                        Row(EMPTY_HINT, contentWidth, false, false, style)
                    category.children.forEachIndexed { i, node ->
                        Row(
                            names[i],
                            contentWidth,
                            i == selected,
                            node.entry is Entry.Category,
                            style,
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun Row(
        text: String,
        contentWidth: Float,
        selected: Boolean,
        isCategory: Boolean,
        style: RowStyle,
    ) {
        // null keeps OneConfig's text color (including chroma); the selected row uses our own color
        val color = if (selected) style.selectedLabel else null
        NodeBox(
            PolyModifier.background(
                    if (selected) style.highlight else PolyColor.TRANSPARENT,
                    style.highlightRadius,
                )
                .padding(style.padding)
        ) {
            NodeBox(PolyModifier.width(contentWidth)) {
                // Right to left mirrors the row: name on the right, "<" on the left
                NodeBox(
                    PolyModifier.align(
                        if (style.rightToLeft) PolyAlign.TopRight else PolyAlign.TopLeft
                    )
                ) {
                    StyledText(text, color, style.text)
                }
                if (isCategory)
                    NodeBox(
                        PolyModifier.align(
                            if (style.rightToLeft) PolyAlign.Left else PolyAlign.Right
                        )
                    ) {
                        StyledText(style.arrow, color, style.text)
                    }
            }
        }
    }

    /**
     * Draws [text] the way OneConfig's own text HUDs do; a null [color] means OneConfig's text
     * color.
     */
    @Composable
    private fun StyledText(text: String, color: PolyColor?, style: HudTextStyle) {
        NodeCanvas(PolyModifier.size(style.width(text), style.height())) { x, y, _, _ ->
            style.draw(this, text, x, y, color ?: style.textColor)
        }
    }

    private data class RowStyle(
        val text: HudTextStyle,
        val highlight: PolyColor,
        val selectedLabel: PolyColor,
        val arrowGap: Float,
        val highlightRadius: Float,
        val padding: PolyInsets,
        val rightToLeft: Boolean,
    ) {
        val arrow
            get() = if (rightToLeft) "<" else ">"
    }

    private companion object {
        const val EMPTY_HINT = "No tabs (Right Shift > TabGUI)"
    }
}
