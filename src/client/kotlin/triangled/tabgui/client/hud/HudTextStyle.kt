package triangled.tabgui.client.hud

import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import org.polyfrost.compose.render.PolyColor
import org.polyfrost.compose.render.PolyFont
import org.polyfrost.compose.render.RenderContext
import org.polyfrost.oneconfig.api.hud.v1.Hud

class HudTextStyle(hud: Hud) {
    // Same lookup as OneConfig's TextHud; null means the Minecraft font.
    private val poppinsFontName = OneConfigFonts.nameOf(hud)
    private val usePoppins = poppinsFontName != null
    private val textScale = hud.textScale
    private val underlined = hud.textUnderline
    private val caseType = hud.caseType
    private val dropShadow = hud.showShadow && !hud.fullShadow
    private val outline = hud.showShadow && hud.fullShadow
    private val shadowColor = PolyColor(hud.shadowColor, hud.shadowChroma, hud.shadowChromaSpeed)
    private val shadowOffsetX = hud.shadowOffsetX
    private val shadowOffsetY = hud.shadowOffsetY
    val textColor = PolyColor(hud.textColor, hud.textChroma, hud.textChromaSpeed)
    private val hudFormatCodes =
        (if (hud.textBold) "§l" else "") +
            (if (hud.textItalic) "§o" else "") +
            (if (underlined) "§n" else "")

    private val mcFont
        get() = Minecraft.getInstance().font

    private fun cased(text: String) =
        when (caseType) {
            1 -> text.uppercase()
            2 -> text.lowercase()
            else -> text
        }

    private fun mcString(text: String): String {
        val casedText = cased(text)
        return if (hudFormatCodes.isEmpty()) casedText
        else hudFormatCodes + casedText.replace("§r", "§r$hudFormatCodes")
    }

    private fun plain(text: String) = ChatFormatting.stripFormatting(cased(text)) ?: ""

    private fun poppinsFont(extraScale: Float) =
        PolyFont(poppinsFontName!!, 8f * textScale * extraScale)

    private fun outlineInset(scaledPixel: Float) = if (outline) scaledPixel else 0f

    // Extra space a shadow or outline adds on the right/bottom; Poppins shadows use their own
    // offset.
    private fun shadowInset(scaledPixel: Float, poppinsOffset: Float) =
        when {
            outline -> scaledPixel
            !dropShadow -> 0f
            usePoppins -> maxOf(0f, poppinsOffset)
            else -> scaledPixel
        }

    private fun rawWidth(text: String, extraScale: Float) =
        if (usePoppins) poppinsFont(extraScale).measureTextWidth(plain(text))
        else mcFont.width(mcString(text)) * textScale * extraScale

    private fun rawHeight(extraScale: Float): Float {
        if (usePoppins) {
            val metrics = poppinsFont(extraScale).metrics
            return metrics.descent - metrics.ascent
        }
        return (mcFont.lineHeight - 1) * textScale * extraScale
    }

    fun width(text: String, extraScale: Float = 1f): Float {
        val scaledPixel = textScale * extraScale
        return rawWidth(text, extraScale) +
            outlineInset(scaledPixel) +
            shadowInset(scaledPixel, shadowOffsetX)
    }

    fun height(extraScale: Float = 1f): Float {
        val scaledPixel = textScale * extraScale
        return rawHeight(extraScale) +
            outlineInset(scaledPixel) +
            shadowInset(scaledPixel, shadowOffsetY)
    }

    fun bounds(text: String, x: Float, y: Float, extraScale: Float) =
        Bounds.ofSize(x, y, width(text, extraScale), height(extraScale))

    fun draw(
        renderContext: RenderContext,
        text: String,
        x: Float,
        y: Float,
        color: PolyColor = textColor,
        extraScale: Float = 1f,
    ) {
        if (text.isEmpty()) return
        val scaledPixel = textScale * extraScale
        val left = x + outlineInset(scaledPixel)
        val top = y + outlineInset(scaledPixel)
        if (usePoppins) {
            val preparedText = plain(text)
            drawLive(renderContext, color) {
                drawPoppins(it, preparedText, left, top, color, extraScale)
            }
        } else {
            val preparedText = mcString(text)
            drawLive(renderContext, color) {
                drawMc(it, preparedText, left, top, color, scaledPixel)
            }
        }
    }

    // Runs the drawing every frame when chroma is on so the colors animate.
    private fun drawLive(
        renderContext: RenderContext,
        color: PolyColor,
        drawAction: (RenderContext) -> Unit,
    ) {
        if (color.chroma || ((dropShadow || outline) && shadowColor.chroma)) {
            renderContext.live(drawAction)
        } else {
            drawAction(renderContext)
        }
    }

    private fun drawMc(
        renderContext: RenderContext,
        text: String,
        x: Float,
        y: Float,
        color: PolyColor,
        scaledPixel: Float,
    ) {
        if (outline) {
            renderContext.mcTextOutline(text, x, y, color.argb, shadowColor.argb, scaledPixel)
        } else {
            renderContext.mcText(text, x, y, color.argb, dropShadow, scaledPixel)
        }
    }

    private fun drawPoppins(
        renderContext: RenderContext,
        text: String,
        x: Float,
        y: Float,
        fillColor: PolyColor,
        extraScale: Float,
    ) {
        val font = poppinsFont(extraScale)
        val metrics = font.metrics
        val baseline = y - metrics.ascent
        val textWidth = font.measureTextWidth(text)
        val underlineY = baseline + metrics.underlinePosition
        val underlineThickness = metrics.underlineThickness
        if (outline) {
            val outlineWidth = textScale * extraScale
            renderContext.textOutline(text, x, baseline, shadowColor, font, outlineWidth)
            if (underlined) {
                renderContext.line(
                    x - outlineWidth,
                    underlineY,
                    x + textWidth + outlineWidth,
                    underlineY,
                    shadowColor,
                    underlineThickness + outlineWidth * 2f,
                )
            }
        } else if (dropShadow) {
            renderContext.text(text, x + shadowOffsetX, baseline + shadowOffsetY, shadowColor, font)
            if (underlined) {
                renderContext.line(
                    x + shadowOffsetX,
                    underlineY + shadowOffsetY,
                    x + shadowOffsetX + textWidth,
                    underlineY + shadowOffsetY,
                    shadowColor,
                    underlineThickness,
                )
            }
        }
        renderContext.text(text, x, baseline, fillColor, font)
        if (underlined) {
            renderContext.line(
                x,
                underlineY,
                x + textWidth,
                underlineY,
                fillColor,
                underlineThickness,
            )
        }
    }
}
