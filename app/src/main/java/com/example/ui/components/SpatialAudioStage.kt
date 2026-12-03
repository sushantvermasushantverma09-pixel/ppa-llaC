package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.RoomParticipant
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun SpatialAudioStage(
    participants: List<RoomParticipant>,
    spatialEnabled: Boolean,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    val onSurface = MaterialTheme.colorScheme.onSurface
    val onVariant = MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = surfaceVariant.copy(alpha = 0.65f),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (spatialEnabled) "3D Spatial Soundstage (4-Seat Arc)" else "Mono/Balanced Audio Stage",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = onSurface
                )
                Text(
                    text = "${participants.size}/4 active",
                    style = MaterialTheme.typography.labelMedium,
                    color = primary
                )
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(84.dp)
            ) {
                val cx = size.width / 2f
                val listenerY = size.height * 0.84f
                val arcRadius = size.minDimension * 0.72f

                // Soundstage arc
                drawCircle(
                    color = onVariant.copy(alpha = 0.25f),
                    radius = arcRadius,
                    center = Offset(cx, listenerY),
                    style = Stroke(
                        width = 1.5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                    )
                )

                // Listener dot at bottom center
                drawCircle(color = onSurface, radius = 6.dp.toPx(), center = Offset(cx, listenerY))

                val azimuths = listOf(-45.0, -15.0, 15.0, 45.0)
                for (slot in 0 until 4) {
                    val angleRad = Math.toRadians(azimuths[slot] - 90.0)
                    val px = cx + (arcRadius * cos(angleRad)).toFloat()
                    val py = listenerY + (arcRadius * sin(angleRad)).toFloat()
                    val occupant = participants.getOrNull(slot)
                    val seatColor = when {
                        occupant == null -> onVariant.copy(alpha = 0.22f)
                        occupant.audioMuted -> Color(0xFF94A3B8)
                        spatialEnabled -> primary
                        else -> secondary
                    }
                    if (occupant != null) {
                        drawLine(
                            color = seatColor.copy(alpha = 0.35f),
                            start = Offset(cx, listenerY),
                            end = Offset(px, py),
                            strokeWidth = 2.dp.toPx()
                        )
                    }
                    drawCircle(color = seatColor, radius = 11.dp.toPx(), center = Offset(px, py))
                    if (occupant != null && !occupant.audioMuted) {
                        drawCircle(
                            color = seatColor.copy(alpha = 0.25f),
                            radius = 17.dp.toPx(),
                            center = Offset(px, py)
                        )
                    }
                }
            }
        }
    }
}
