package com.studytimer.app.ui.focus

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.studytimer.app.data.os.ClockAnimation
import com.studytimer.app.domain.model.ClockBackgroundFraming
import com.studytimer.app.ui.theme.StudyColors

@Composable
internal fun ClockBackgroundImage(
    bitmap: Bitmap,
    animation: ClockAnimation?,
    framing: ClockBackgroundFraming,
    scrim: Color,
    modifier: Modifier = Modifier,
) {
    Box(modifier.clipToBounds()) {
        if (animation == null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                alignment = if (framing.fill) {
                    BiasAbsoluteAlignment(framing.horizontal * 2 - 1, framing.vertical * 2 - 1)
                } else {
                    Alignment.Center
                },
                contentScale = if (framing.fill) ContentScale.Crop else ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            key(animation) { AnimatedClockBackground(animation, framing, Modifier.fillMaxSize()) }
        }
        Box(Modifier.fillMaxSize().background(scrim))
    }
}

@Composable
internal fun ClockBackgroundPreview(
    bitmap: Bitmap,
    animation: ClockAnimation?,
    formattedTime: String,
    clockStyle: TextStyle,
    clockColor: Color,
    background: Brush,
    scrim: Color,
    saving: Boolean,
    onDismiss: () -> Unit,
    onSave: (ClockBackgroundFraming) -> Unit,
) {
    var framing by remember(bitmap) { mutableStateOf(ClockBackgroundFraming(fill = false)) }
    val currentFraming by rememberUpdatedState(framing)
    Dialog(
        onDismissRequest = { if (!saving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(Modifier.fillMaxSize().background(background)) {
            ClockBackgroundImage(bitmap, animation, framing, scrim, Modifier.fillMaxSize())
            Text(
                formattedTime,
                style = clockStyle,
                color = clockColor,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.align(Alignment.Center),
            )
            if (framing.fill && !saving) {
                Box(
                    Modifier.fillMaxSize().pointerInput(bitmap) {
                        detectDragGestures { change, delta ->
                            change.consume()
                            val placement = currentFraming
                            val layout = placement.layout(bitmap.width, bitmap.height, size.width, size.height)
                            framing = placement.pan(delta.x, delta.y, layout)
                        }
                    }
                )
            }

            Surface(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                color = StudyColors.SurfaceElevated,
            ) {
                Column(
                    Modifier.safeDrawingPadding().padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("Preview background", style = MaterialTheme.typography.titleMedium, color = StudyColors.TextPrimary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = StudyColors.FocusAccentDim,
                            selectedLabelColor = StudyColors.TextPrimary,
                            labelColor = StudyColors.TextSecondary,
                        )
                        FilterChip(
                            selected = !framing.fill, enabled = !saving,
                            onClick = { framing = framing.copy(fill = false) },
                            label = { Text("Fit") }, colors = colors,
                        )
                        FilterChip(
                            selected = framing.fill, enabled = !saving,
                            onClick = { framing = framing.copy(fill = true) },
                            label = { Text("Fill") }, colors = colors,
                        )
                        if (framing.fill) {
                            TextButton(
                                onClick = { framing = ClockBackgroundFraming() },
                                enabled = !saving,
                            ) { Text("Center") }
                        }
                    }
                    if (framing.fill) Text(
                        "Drag the image to adjust the crop.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudyColors.TextSecondary,
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = onDismiss, enabled = !saving) { Text("Cancel") }
                        Button(onClick = { onSave(framing) }, enabled = !saving) { Text("Use background") }
                    }
                }
            }
        }
    }
}
