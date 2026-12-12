package com.studytimer.app.domain.model

import kotlin.math.max
import kotlin.math.min

/** Anchors describe the visible portion of a filled image, from the start to the end of each axis. */
data class ClockBackgroundFraming(
    val fill: Boolean = true,
    val horizontal: Float = 0.5f,
    val vertical: Float = 0.5f,
) {
    fun encode(): String = if (fill) "fill,$horizontal,$vertical" else "fit"

    fun layout(imageWidth: Int, imageHeight: Int, width: Int, height: Int): ClockBackgroundLayout {
        val scaleX = width.toFloat() / imageWidth
        val scaleY = height.toFloat() / imageHeight
        val scale = if (fill) max(scaleX, scaleY) else min(scaleX, scaleY)
        return ClockBackgroundLayout(
            scale,
            width - imageWidth * scale,
            height - imageHeight * scale,
        )
    }

    fun pan(dx: Float, dy: Float, layout: ClockBackgroundLayout): ClockBackgroundFraming {
        if (!fill) return this
        return copy(
            horizontal = panAxis(horizontal, dx, layout.freeWidth),
            vertical = panAxis(vertical, dy, layout.freeHeight),
        )
    }

    private fun panAxis(anchor: Float, delta: Float, freeSpace: Float): Float =
        if (freeSpace < -0.5f) (anchor + delta / freeSpace).coerceIn(0f, 1f) else anchor

    companion object {
        fun decode(value: String?): ClockBackgroundFraming {
            if (value == "fit") return ClockBackgroundFraming(fill = false)
            val parts = value?.split(',', limit = 3)
            if (parts?.firstOrNull() != "fill" || parts.size != 3) return ClockBackgroundFraming()
            return ClockBackgroundFraming(
                horizontal = readAnchor(parts[1]),
                vertical = readAnchor(parts[2]),
            )
        }

        private fun readAnchor(value: String): Float =
            value.toFloatOrNull()?.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.5f
    }
}

data class ClockBackgroundLayout(val scale: Float, val freeWidth: Float, val freeHeight: Float)
