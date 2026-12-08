package triangled.tabgui.client.hud

import org.polyfrost.oneconfig.api.hud.v1.Hud

data class Bounds(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width
        get() = right - left

    val height
        get() = bottom - top

    fun union(other: Bounds) =
        Bounds(
            minOf(left, other.left),
            minOf(top, other.top),
            maxOf(right, other.right),
            maxOf(bottom, other.bottom),
        )

    fun overlaps(other: Bounds) =
        left < other.right && other.left < right && top < other.bottom && other.top < bottom

    companion object {
        fun ofSize(x: Float, y: Float, width: Float, height: Float) =
            Bounds(x, y, x + width, y + height)

        fun of(hud: Hud) = ofSize(hud.frameX, hud.frameY, hud.scaledWidth, hud.scaledHeight)
    }
}
