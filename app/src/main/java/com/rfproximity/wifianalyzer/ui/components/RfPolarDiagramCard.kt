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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.rfproximity.wifianalyzer.domain.rf.RfSignalMath
import com.rfproximity.wifianalyzer.ui.theme.SignalStrong
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun RfPolarDiagramCard(
    polarBinsDbm: List<Float?>,
    azimuthDegrees: Float?,
    effectiveRssiDbm: Float?,
    thresholdDbm: Int,
    isSensorAvailable: Boolean,
    onClearPolar: () -> Unit,
    modifier: Modifier = Modifier
) {
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    val lobeColor = MaterialTheme.colorScheme.primary
    val thresholdColor = MaterialTheme.colorScheme.tertiary
    val headingColor = MaterialTheme.colorScheme.secondary

    val sampledCount = polarBinsDbm.count { it != null }
    val peakEntry = polarBinsDbm
        .mapIndexedNotNull { idx, value -> value?.let { idx to it } }
        .maxByOrNull { it.second }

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
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Diagrama Polar RF (360°)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    val infoLine = when {
                        !isSensorAvailable -> "Sensor de orientação indisponível"
                        azimuthDegrees == null -> "Aguardando orientação da bússola..."
                        peakEntry != null ->
                            "Azimute: ${azimuthDegrees.roundToInt()}° • Pico: ${peakEntry.first * 10}° (${peakEntry.second.roundToInt()} dBm) • $sampledCount/36 setores"
                        else -> "Azimute atual: ${azimuthDegrees.roundToInt()}° • $sampledCount/36 setores"
                    }
                    Text(
                        text = infoLine,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(
                    onClick = onClearPolar,
                    enabled = sampledCount > 0
                ) {
                    Text("Limpar")
                }
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
            ) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val maxRadius = (minOf(size.width, size.height) / 2f) - 14.dp.toPx()

                fun dbmToRadius(dbm: Float): Float {
                    val norm = RfSignalMath.normalizeProximity(dbm)
                    return (0.12f + 0.88f * norm) * maxRadius
                }

                // Concentric RF power rings (-85, -70, -55, -35 dBm)
                listOf(-85f, -70f, -55f, -35f).forEach { ringDbm ->
                    drawCircle(
                        color = gridColor,
                        radius = dbmToRadius(ringDbm),
                        center = center,
                        style = Stroke(width = 1.dp.toPx())
                    )
                }

                // Cardinal & diagonal radials
                for (deg in 0 until 360 step 45) {
                    val rad = Math.toRadians((deg - 90).toDouble())
                    val end = Offset(
                        x = center.x + (maxRadius * cos(rad)).toFloat(),
                        y = center.y + (maxRadius * sin(rad)).toFloat()
                    )
                    drawLine(
                        color = gridColor,
                        start = center,
                        end = end,
                        strokeWidth = 1.dp.toPx()
                    )
                }

                // Threshold dashed circle
                drawCircle(
                    color = thresholdColor,
                    radius = dbmToRadius(thresholdDbm.toFloat()),
                    center = center,
                    style = Stroke(
                        width = 1.5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                    )
                )

                // Draw sampled polar points & closed lobe when >= 3 sectors sampled
                val points = polarBinsDbm.mapIndexedNotNull { idx, rssi ->
                    rssi?.let {
                        val angleRad = (idx * 10.0 - 90.0) * PI / 180.0
                        val r = dbmToRadius(it)
                        Offset(
                            x = center.x + (r * cos(angleRad)).toFloat(),
                            y = center.y + (r * sin(angleRad)).toFloat()
                        )
                    }
                }

                if (points.size >= 3) {
                    val lobePath = Path().apply {
                        points.forEachIndexed { i, pt ->
                            if (i == 0) moveTo(pt.x, pt.y) else lineTo(pt.x, pt.y)
                        }
                        close()
                    }
                    drawPath(
                        path = lobePath,
                        color = lobeColor.copy(alpha = 0.22f)
                    )
                    drawPath(
                        path = lobePath,
                        color = lobeColor,
                        style = Stroke(width = 2.dp.toPx())
                    )
                }

                points.forEach { pt ->
                    drawCircle(
                        color = lobeColor,
                        radius = 3.dp.toPx(),
                        center = pt
                    )
                }

                // Peak direction marker
                peakEntry?.let { (idx, rssi) ->
                    val angleRad = (idx * 10.0 - 90.0) * PI / 180.0
                    val r = dbmToRadius(rssi)
                    val peakPt = Offset(
                        x = center.x + (r * cos(angleRad)).toFloat(),
                        y = center.y + (r * sin(angleRad)).toFloat()
                    )
                    drawCircle(
                        color = SignalStrong,
                        radius = 5.5.dp.toPx(),
                        center = peakPt
                    )
                }

                // Live heading needle + current scalar RSSI dot
                azimuthDegrees?.let { heading ->
                    val rad = (heading - 90.0) * PI / 180.0
                    val needleEnd = Offset(
                        x = center.x + (maxRadius * cos(rad)).toFloat(),
                        y = center.y + (maxRadius * sin(rad)).toFloat()
                    )
                    drawLine(
                        color = headingColor,
                        start = center,
                        end = needleEnd,
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    effectiveRssiDbm?.let { rssi ->
                        val curR = dbmToRadius(rssi)
                        val curPt = Offset(
                            x = center.x + (curR * cos(rad)).toFloat(),
                            y = center.y + (curR * sin(rad)).toFloat()
                        )
                        drawCircle(
                            color = Color.White,
                            radius = 6.dp.toPx(),
                            center = curPt
                        )
                        drawCircle(
                            color = headingColor,
                            radius = 4.5.dp.toPx(),
                            center = curPt
                        )
                    }
                } ?: run {
                    // Fallback scalar pulse ring when no compass is available
                    effectiveRssiDbm?.let { rssi ->
                        drawCircle(
                            color = lobeColor.copy(alpha = 0.35f),
                            radius = dbmToRadius(rssi),
                            center = center,
                            style = Stroke(width = 3.dp.toPx())
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Centro: -95 dBm", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Borda: -30 dBm", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                text = "Gire 360° segurando o aparelho junto ao corpo para mapear o lóbulo de recepção por azimute (atenuação corporal/antena). O chip Wi-Fi mede RSSI escalar, não o padrão anecoico isolado do roteador.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
