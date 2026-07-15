package com.example.drowsyguard.ui.camera

import android.graphics.RectF
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.Canvas
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.drowsyguard.ml.DrowsinessLevel
import com.example.drowsyguard.viewmodel.DrowsinessUiState
import kotlin.math.max
import kotlin.math.roundToInt

private val AlertColor = Color(0xFF4CAF50)
private val WarningColor = Color(0xFFFFC107)
private val DrowsyColor = Color(0xFFF44336)

private fun DrowsinessLevel.color(): Color = when (this) {
    DrowsinessLevel.ALERT -> AlertColor
    DrowsinessLevel.WARNING -> WarningColor
    DrowsinessLevel.DROWSY -> DrowsyColor
}

/** Draws the detected face and eye boxes, mapped from image space to the mirrored preview. */
@Composable
fun FaceOverlay(state: DrowsinessUiState, modifier: Modifier = Modifier) {
    val result = state.faceResult ?: return
    if (!result.faceDetected) return
    val levelColor = state.level.color()

    Canvas(modifier = modifier) {
        val srcW = result.sourceWidth.toFloat().takeIf { it > 0f } ?: return@Canvas
        val srcH = result.sourceHeight.toFloat().takeIf { it > 0f } ?: return@Canvas

        // Match PreviewView FILL_CENTER: scale to cover, centered.
        val scale = max(size.width / srcW, size.height / srcH)
        val dx = (size.width - srcW * scale) / 2f
        val dy = (size.height - srcH * scale) / 2f

        fun mapRect(rect: RectF): Pair<Offset, Size> {
            // Scale then mirror horizontally (front camera preview is mirrored).
            val left = size.width - (rect.right * scale + dx)
            val top = rect.top * scale + dy
            val width = rect.width() * scale
            val height = rect.height() * scale
            return Offset(left, top) to Size(width, height)
        }

        result.faceBounds?.let { face ->
            val (offset, boxSize) = mapRect(face)
            drawRect(
                color = Color.White.copy(alpha = 0.6f),
                topLeft = offset,
                size = boxSize,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3f),
            )
        }

        listOfNotNull(result.leftEyeBox, result.rightEyeBox).forEach { eye ->
            val (offset, boxSize) = mapRect(eye)
            drawRect(
                color = levelColor,
                topLeft = offset,
                size = boxSize,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 4f),
            )
        }
    }
}

/** Top status panel: drowsiness level, PERCLOS, closure time, model source, FPS. */
@Composable
fun StatusPanel(state: DrowsinessUiState, modifier: Modifier = Modifier) {
    val levelColor = state.level.color()
    Column(
        modifier = modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(levelColor.copy(alpha = 0.85f), RoundedCornerShape(12.dp))
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = state.level.name,
                color = Color.White,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
            )
            val face = state.faceResult
            val subtitle = when {
                face == null || !face.faceDetected -> "No face detected"
                state.level == DrowsinessLevel.DROWSY -> "Wake up! Eyes closed too long"
                else -> "Monitoring"
            }
            Text(text = subtitle, color = Color.White, fontSize = 14.sp)
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            MetricRow("PERCLOS", "${(state.perclos * 100).roundToInt()}%")
            MetricRow("Eyes closed", "${state.continuousClosedMs} ms")
            MetricRow("Model", if (state.usingTfliteModel) "TFLite eye-state" else "ML Kit fallback")
            MetricRow("Frame rate", "${state.fps} fps")
        }
    }
}

@Composable
private fun MetricRow(label: String, value: String) {
    Row(label = label, value = value)
}

@Composable
private fun Row(label: String, value: String) {
    androidx.compose.foundation.layout.Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = label, color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
        Text(text = value, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}
