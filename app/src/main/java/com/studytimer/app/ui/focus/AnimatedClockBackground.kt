package com.studytimer.app.ui.focus

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Movie
import android.graphics.drawable.AnimatedImageDrawable
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.widget.ImageView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.withScale
import androidx.core.graphics.withTranslation
import com.studytimer.app.data.os.ClockAnimation
import com.studytimer.app.domain.model.ClockBackgroundFraming

@Composable
internal fun AnimatedClockBackground(
    animation: ClockAnimation,
    framing: ClockBackgroundFraming,
    modifier: Modifier,
) {
    when (animation) {
        is ClockAnimation.Drawable -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            AndroidView(
                modifier = modifier,
                factory = { ClockGifImageView(it) },
                update = { view ->
                    if (view.drawable !== animation.image) view.setImageDrawable(animation.image)
                    view.framing = framing
                    view.updateMatrix()
                },
            )
            DisposableEffect(animation) {
                animation.image.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                animation.image.start()
                onDispose { animation.image.stop() }
            }
        }
        is ClockAnimation.Legacy -> AndroidView(
            modifier = modifier,
            factory = { LegacyGifView(it, animation.movie) },
            update = { it.framing = framing; it.invalidate() },
        )
    }
}

private class ClockGifImageView(context: Context) : ImageView(context) {
    var framing = ClockBackgroundFraming()

    init {
        scaleType = ScaleType.MATRIX
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateMatrix()
    }

    fun updateMatrix() {
        val image = drawable ?: return
        if (width == 0 || height == 0 || image.intrinsicWidth <= 0 || image.intrinsicHeight <= 0) return
        val layout = framing.layout(image.intrinsicWidth, image.intrinsicHeight, width, height)
        imageMatrix = Matrix().apply {
            setScale(layout.scale, layout.scale)
            postTranslate(
                layout.freeWidth * if (framing.fill) framing.horizontal else 0.5f,
                layout.freeHeight * if (framing.fill) framing.vertical else 0.5f,
            )
        }
    }
}

@SuppressLint("ViewConstructor")
@Suppress("DEPRECATION")
private class LegacyGifView(context: Context, private val movie: Movie) : View(context) {
    private val startedAt = SystemClock.uptimeMillis()
    var framing = ClockBackgroundFraming()

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val layout = framing.layout(movie.width(), movie.height(), width, height)
        val x = layout.freeWidth * if (framing.fill) framing.horizontal else 0.5f
        val y = layout.freeHeight * if (framing.fill) framing.vertical else 0.5f
        val elapsed = (SystemClock.uptimeMillis() - startedAt) % movie.duration().coerceAtLeast(1)
        movie.setTime(elapsed.toInt())
        canvas.withTranslation(x, y) {
            withScale(layout.scale, layout.scale) { movie.draw(this, 0f, 0f) }
        }
        if (windowVisibility == VISIBLE && isShown) postInvalidateDelayed(32)
    }
}
