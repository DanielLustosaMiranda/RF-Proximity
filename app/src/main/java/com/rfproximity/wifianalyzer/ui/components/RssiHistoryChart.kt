package com.rfproximity.wifianalyzer.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.rfproximity.wifianalyzer.domain.model.SignalSample
import com.rfproximity.wifianalyzer.domain.rf.RfSignalMath

@Composable
fun RssiHistoryChart(
    samples: List<SignalSample>,
    thresholdDbm: Int,
    showRawOverlay: Boolean,
    modifier: Modifier = Modifier
) {
    val lineColor = MaterialTheme.colorScheme.primary
    val rawColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f)
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    val thresholdColor = MaterialTheme.colorScheme.tertiary

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Histórico em Tempo Real",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Limiar: $thresholdDbm dBm",
                    style = MaterialTheme.typography.labelMedium,
                    color = thresholdColor
                )
            }

            Row(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .height(140.dp)
                        .padding(end = 8.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    listOf("-30", "-50", "-70", "-95").forEach { label ->
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Canvas(
                    modifier = Modifier
                        .weight(1f)
                        .height(140.dp)
                ) {
                    val minDbm = RfSignalMath.DISPLAY_MIN_RSSI_DBM.toFloat()
                    val maxDbm = RfSignalMath.DISPLAY_MAX_RSSI_DBM.toFloat()
                    val range = maxDbm - minDbm

                    fun dbmToY(dbm: Float): Float {
                        val norm = ((dbm - minDbm) / range).coerceIn(0f, 1f)
                        return size.height * (1f - norm)
                    }

                    // Reference grid lines
                    listOf(-30f, -50f, -70f, -95f).forEach { ref ->
                        val y = dbmToY(ref)
                        drawLine(
                            color = gridColor,
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = 1.dp.toPx()
                        )
                    }

                    // Threshold dashed line
                    val threshY = dbmToY(thresholdDbm.toFloat())
                    drawLine(
                        color = thresholdColor,
                        start = Offset(0f, threshY),
                        end = Offset(size.width, threshY),
                        strokeWidth = 1.5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
                    )

                    if (samples.size < 2) return@Canvas

                    val stepX = size.width / (samples.size - 1).coerceAtLeast(1)

                    if (showRawOverlay) {
                        val rawPath = Path()
                        samples.forEachIndexed { index, sample ->
                            val x = index * stepX
                            val y = dbmToY(sample.rawRssiDbm.toFloat())
                            if (index == 0) rawPath.moveTo(x, y) else rawPath.lineTo(x, y)
                        }
                        drawPath(
                            path = rawPath,
                            color = rawColor,
                            style = Stroke(width = 1.2.dp.toPx())
                        )
                    }

                    val smoothPath = Path()
                    val fillPath = Path()
                    samples.forEachIndexed { index, sample ->
                        val x = index * stepX
                        val y = dbmToY(sample.smoothedRssiDbm)
                        if (index == 0) {
                            smoothPath.moveTo(x, y)
                            fillPath.moveTo(x, size.height)
                            fillPath.lineTo(x, y)
                        } else {
                            smoothPath.lineTo(x, y)
                            fillPath.lineTo(x, y)
                        }
                        if (index == samples.lastIndex) {
                            fillPath.lineTo(x, size.height)
                            fillPath.close()
                        }
                    }

                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                lineColor.copy(alpha = 0.28f),
                                lineColor.copy(alpha = 0.02f)
                            )
                        )
                    )
                    drawPath(
                        path = smoothPath,
                        color = lineColor,
                        style = Stroke(
                            width = 2.5.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )

                    val lastX = (samples.size - 1) * stepX
                    val lastY = dbmToY(samples.last().smoothedRssiDbm)
                    drawCircle(
                        color = lineColor,
                        radius = 4.dp.toPx(),
                        center = Offset(lastX, lastY)
                    )
                }
            }
        }
    }
}
