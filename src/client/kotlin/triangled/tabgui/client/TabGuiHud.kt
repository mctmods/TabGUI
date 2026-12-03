package triangled.tabgui.client

import androidx.compose.runtime.Composable
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.LevelLoadingScreen
import net.minecraft.client.gui.screens.ProgressScreen
import org.polyfrost.compose.composables.NodeBox
import org.polyfrost.compose.composables.NodeColumn
import org.polyfrost.compose.composables.NodeMcText
import org.polyfrost.compose.composables.NodeRow
import org.polyfrost.compose.composables.NodeText
import org.polyfrost.compose.composables.PolyModifier
import org.polyfrost.compose.composables.align
import org.polyfrost.compose.composables.background
import org.polyfrost.compose.composables.clip
import org.polyfrost.compose.composables.margin
import org.polyfrost.compose.composables.padding
import org.polyfrost.compose.composables.width
import org.polyfrost.compose.layout.PolyAlign
import org.polyfrost.compose.layout.PolyInsets
import org.polyfrost.compose.render.PolyColor
import org.polyfrost.compose.render.PolyFont
import org.polyfrost.oneconfig.api.config.v1.Property
import org.polyfrost.oneconfig.api.config.v1.Tree
import org.polyfrost.oneconfig.api.config.v1.annotations.Color
import org.polyfrost.oneconfig.api.config.v1.annotations.Slider
import org.polyfrost.oneconfig.api.hud.v1.Font
import org.polyfrost.oneconfig.api.hud.v1.Hud
import org.polyfrost.oneconfig.api.hud.v1.HudAnchor
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.platform.OneConfigScreens
import triangled.tabgui.model.Node
import java.util.function.Predicate

/**
 * Classic TabGUI: one column per opened category, the active row highlighted.
 * Text uses OneConfig's HUD text style (font, size, case, color, shadow); only the selection colors are our own.
 */
class TabGuiHud : Hud("tabgui", "TabGUI", Category.INFO) {
	@field:Color(title = "Selected background", category = "General", subcategory = "Selection")
	var highlightColor: PolyColor = PolyColor(0xCC5555FF.toInt())

	@field:Color(title = "Selected text", category = "General", subcategory = "Selection")
	var selectedLabelColor: PolyColor = PolyColor.WHITE

	@field:Slider(title = "Arrow gap", category = "General", subcategory = "Layout", description = "Space between the longest name and the > or < marker", min = 0f, max = 20f, step = 1f)
	var arrowGap: Float = 8f

	@field:Slider(title = "Column gap", category = "General", subcategory = "Layout", description = "Space between the columns of opened categories", min = 0f, max = 20f, step = 1f)
	var columnGap: Float = 2f

	@field:Slider(title = "Row padding left", category = "General", subcategory = "Layout", description = "Space left of each row's text", min = 0f, max = 20f, step = 0.5f)
	var rowPaddingLeft: Float = 2f

	@field:Slider(title = "Row padding top", category = "General", subcategory = "Layout", description = "Space above each row's text", min = 0f, max = 20f, step = 0.5f)
	var rowPaddingTop: Float = 2f

	@field:Slider(title = "Row padding right", category = "General", subcategory = "Layout", description = "Space right of each row's text", min = 0f, max = 20f, step = 0.5f)
	var rowPaddingRight: Float = 2f

	@field:Slider(title = "Row padding bottom", category = "General", subcategory = "Layout", description = "Space below each row's text", min = 0f, max = 20f, step = 0.5f)
	var rowPaddingBottom: Float = 2f

	@field:Slider(title = "Selected row radius", category = "General", subcategory = "Selection", description = "Corner radius of the selected row's background", min = 0f, max = 10f, step = 0.5f)
	var highlightRadius: Float = 0f

	// These are plain fields, not Compose state, so redraw when the HUD editor changes one
	@Suppress("UNCHECKED_CAST") // the callback ignores the value, so its type does not matter
	override fun addCallbacks(tree: Tree) {
		for (id in arrayOf("highlightColor", "selectedLabelColor", "arrowGap", "columnGap", "rowPaddingLeft", "rowPaddingTop", "rowPaddingRight", "rowPaddingBottom", "highlightRadius")) {
			(tree.getProp(id) as Property<Any?>?)?.addCallback(Predicate { TabGui.redraw(); false })
		}
	}

	override fun multipleInstancesAllowed() = false

	override fun showByDefault() = true

	// Hidden until the world has finished loading; the HUD editor previews it regardless
	@OptIn(ExperimentalOneConfigUiApi::class)
	override fun shouldShow(): Boolean {
		val screen = OneConfigScreens.current()
		return TabGuiConfig.enabled && !TabGui.idleHidden && Minecraft.getInstance().player != null && screen !is LevelLoadingScreen && screen !is ProgressScreen
	}

	override fun defaultPosition() = 4f to 4f

	override fun update() = false

	@Composable
	override fun Content() {
		TabGui.version // redraw on navigation and edits
		// Columns grow away from the growth anchor: right to left when anchored right, lined up on its vertical edge
		val anchor = effectiveGrowthAnchor
		val rightToLeft = anchor == HudAnchor.TopRight || anchor == HudAnchor.Right || anchor == HudAnchor.BottomRight
		val columnAlign = anchor.toAlign() ?: PolyAlign.TopLeft // never Auto, since effective
		// Passed down whole, since Compose skips a Row whose arguments are unchanged and would miss a plain field's change
		val padding = PolyInsets(rowPaddingLeft, rowPaddingTop, rowPaddingRight, rowPaddingBottom)
		val style = RowStyle(textStyle(), highlightColor, selectedLabelColor, arrowGap, highlightRadius, padding, rightToLeft)
		val columns = TabGui.navigator.columns
		NodeRow(gap = columnGap) {
			for ((category, selected) in if (rightToLeft) columns.asReversed() else columns) {
				// Only the root can be an open empty category, since the navigator never enters one
				val names = category.children.map { it.displayName() }.ifEmpty { listOf(EMPTY_HINT) }
				// Every row gets the width of the longest name, plus the arrow gap and marker if any row has one
				val arrowSpace = if (category.children.any { it is Node.Category }) style.arrowGap + measure(style.arrow, style.text) else 0f
				val contentWidth = names.maxOf { measure(it, style.text) } + arrowSpace
				// OneConfig's padding settings go around each column; clipping keeps the highlight inside rounded corners
				NodeColumn(modifier = hudBackground().clip(bgRadius).align(columnAlign).padding(PolyInsets(padLeft, padTop, padRight, padBottom))) {
					if (category.children.isEmpty()) Row(EMPTY_HINT, contentWidth, false, false, style)
					category.children.forEachIndexed { i, node -> Row(names[i], contentWidth, i == selected, node is Node.Category, style) }
				}
			}
		}
	}

	@Composable
	private fun Row(text: String, contentWidth: Float, selected: Boolean, isCategory: Boolean, style: RowStyle) {
		// null keeps OneConfig's text color (including chroma); the selected row uses our own color
		val color = if (selected) style.selectedLabel else null
		NodeBox(PolyModifier.background(if (selected) style.highlight else PolyColor.TRANSPARENT, style.highlightRadius).padding(style.padding)) {
			NodeBox(PolyModifier.width(contentWidth)) {
				// Right to left mirrors the row: name on the right, "<" on the left
				NodeBox(PolyModifier.align(if (style.rightToLeft) PolyAlign.TopRight else PolyAlign.TopLeft)) { StyledText(text, color, style.text) }
				if (isCategory) NodeBox(PolyModifier.align(if (style.rightToLeft) PolyAlign.Left else PolyAlign.Right)) { StyledText(style.arrow, color, style.text) }
			}
		}
	}

	/** Draws [text] the way OneConfig's own text HUDs do; a null [color] means OneConfig's text color. */
	@Composable
	private fun StyledText(text: String, color: PolyColor?, style: TextStyle) {
		val shown = style.applyCase(text)
		if (style.poppinsFont != null) {
			// shortcut: OneConfig's Poppins node is private, so underline and the outline ("full") shadow are not drawn;
			// switch to its node if OneConfig makes it public
			val size = POPPINS_SIZE * style.scale
			NodeBox {
				// Our own shadow copy: NodeText's built-in shadow is drawn far below the text
				style.shadow?.let { NodeText(shown, it, size, font = style.poppinsFont, modifier = PolyModifier.margin(style.shadowX, style.shadowY, 0f, 0f)) }
				NodeText(shown, color ?: style.color, size, font = style.poppinsFont)
			}
		} else {
			NodeMcText(
				text = style.mcFormat + shown,
				outlineColor = style.shadow.takeIf { style.fullShadow },
				color = color ?: style.color,
				shadow = style.shadow != null && !style.fullShadow,
				scale = style.scale,
			)
		}
	}

	/** Width of [text] as [StyledText] draws it. */
	private fun measure(text: String, style: TextStyle): Float {
		val shown = style.applyCase(text)
		return if (style.poppinsFont != null) PolyFont(style.poppinsFont, POPPINS_SIZE * style.scale).measureTextWidth(shown)
		else Minecraft.getInstance().font.width(style.mcFormat + shown) * style.scale
	}

	/** OneConfig's HUD text settings, read the same way its TextHud reads them. */
	private fun textStyle() = TextStyle(
		poppinsFont = if (font == Font.Poppins) getPoppinsFontName() else null,
		mcFormat = buildString {
			if (textBold) append("§l")
			if (textItalic) append("§o")
			if (textUnderline) append("§n")
		},
		case = caseType,
		scale = textScale,
		color = PolyColor(textColor, textChroma, textChromaSpeed),
		shadow = if (showShadow) PolyColor(shadowColor, shadowChroma, shadowChromaSpeed) else null,
		fullShadow = fullShadow,
		shadowX = shadowOffsetX,
		shadowY = shadowOffsetY,
	)

	private data class TextStyle(
		val poppinsFont: String?,
		val mcFormat: String,
		val case: Int,
		val scale: Float,
		val color: PolyColor,
		val shadow: PolyColor?,
		val fullShadow: Boolean,
		val shadowX: Float,
		val shadowY: Float,
	) {
		fun applyCase(text: String) = when (case) {
			1 -> text.uppercase()
			2 -> text.lowercase()
			else -> text
		}
	}

	private data class RowStyle(
		val text: TextStyle,
		val highlight: PolyColor,
		val selectedLabel: PolyColor,
		val arrowGap: Float,
		val highlightRadius: Float,
		val padding: PolyInsets,
		val rightToLeft: Boolean,
	) {
		val arrow get() = if (rightToLeft) "<" else ">"
	}

	private companion object {
		const val POPPINS_SIZE = 8f // OneConfig's TextHud size for Poppins at scale 1
		const val EMPTY_HINT = "No tabs (Right Shift > TabGUI)"
	}
}
