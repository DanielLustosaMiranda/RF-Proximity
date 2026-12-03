package com.rfproximity.wifianalyzer.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rfproximity.wifianalyzer.domain.model.TrackingTarget
import com.rfproximity.wifianalyzer.domain.model.WifiApInfo
import com.rfproximity.wifianalyzer.domain.model.WifiBand
import com.rfproximity.wifianalyzer.domain.rf.ChannelCongestionLevel
import com.rfproximity.wifianalyzer.domain.rf.ChannelSpectrumMath
import com.rfproximity.wifianalyzer.ui.theme.SignalMedium
import com.rfproximity.wifianalyzer.ui.theme.SignalStrong
import com.rfproximity.wifianalyzer.ui.theme.SignalWeak

private val SpectrumColors = listOf(
    Color(0xFF38BDF8),
    Color(0xFF2DD4BF),
    Color(0xFFFBBF24),
    Color(0xFFA78BFA),
    Color(0xFFFB7185),
    Color(0xFF4ADE80),
    Color(0xFFF97316),
    Color(0xFF60A5FA)
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChannelSpectrumCard(
    allAps: List<WifiApInfo>,
    selectedBand: WifiBand,
    target: TrackingTarget,
    onSelectBand: (WifiBand) -> Unit,
    modifier: Modifier = Modifier
) {
    val apsInBand = remember(allAps, selectedBand) {
        allAps.filter { it.band == selectedBand }
    }
    val recommendations = remember(apsInBand, selectedBand) {
        ChannelSpectrumMath.recommendBestChannels(selectedBand, apsInBand, limit = 3)
    }
    val spec = remember(selectedBand) {
        ChannelSpectrumMath.specForBand(selectedBand)
    }

    val textMeasurer = rememberTextMeasurer()
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val axisLabelStyle = TextStyle(color = labelColor, fontSize = 10.sp)

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Espectro e Sobreposição de Canais",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "${apsInBand.size} AP(s)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    WifiBand.BAND_2_4_GHZ,
                    WifiBand.BAND_5_GHZ,
                    WifiBand.BAND_6_GHZ
                ).forEach { band ->
                    val count = allAps.count { it.band == band }
                    FilterChip(
                        selected = selectedBand == band,
                        onClick = { onSelectBand(band) },
                        label = { Text("${band.label} ($count)") }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .padding(end = 4.dp, bottom = 22.dp)
                        .layout { measurable, constraints ->
                            val placeable = measurable.measure(constraints)
                            layout(placeable.height, placeable.width) {
                                placeable.place(
                                    x = -(placeable.width - placeable.height) / 2,
                                    y = (placeable.width - placeable.height) / 2
                                )
                            }
                        }
                        .graphicsLayer { rotationZ = -90f }
                ) {
                    Text(
                        text = "Sinal (dBm)",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = labelColor
                    )
                }

                Column(
                    modifier = Modifier
                        .height(178.dp)
                        .padding(end = 6.dp, bottom = 22.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.End
                ) {
                    listOf("-30", "-50", "-70", "-90", "-100").forEach { dbm ->
                        Text(
                            text = dbm,
                            style = MaterialTheme.typography.labelSmall,
                            color = labelColor
                        )
                    }
                }

                Canvas(
                    modifier = Modifier
                        .weight(1f)
                        .height(178.dp)
                ) {
                    val chartBottom = size.height - 22.dp.toPx()
                    val chartHeight = chartBottom.coerceAtLeast(40f)
                    val freqSpan = (spec.maxFreqMhz - spec.minFreqMhz).coerceAtLeast(1f)
                    val dbmRange = ChannelSpectrumMath.SPECTRUM_CEIL_DBM - ChannelSpectrumMath.SPECTRUM_FLOOR_DBM

                    fun freqToX(freqMhz: Float): Float =
                        ((freqMhz - spec.minFreqMhz) / freqSpan) * size.width

                    fun dbmToY(dbm: Float): Float {
                        val norm = ((dbm - ChannelSpectrumMath.SPECTRUM_FLOOR_DBM) / dbmRange)
                            .coerceIn(0f, 1f)
                        return chartHeight * (1f - norm)
                    }

                    // Horizontal dBm grid
                    listOf(-30f, -50f, -70f, -90f, -100f).forEach { dbm ->
                        val y = dbmToY(dbm)
                        drawLine(
                            color = gridColor,
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = 1.dp.toPx()
                        )
                    }

                    // Vertical channel ticks + labels
                    spec.axisTicks.forEach { tick ->
                        val x = freqToX(tick.frequencyMhz)
                        drawLine(
                            color = gridColor.copy(alpha = 0.25f),
                            start = Offset(x, 0f),
                            end = Offset(x, chartBottom),
                            strokeWidth = 1.dp.toPx()
                        )
                        val measured = textMeasurer.measure(
                            text = tick.channel.toString(),
                            style = axisLabelStyle
                        )
                        val labelX = (x - measured.size.width / 2f)
                            .coerceIn(0f, (size.width - measured.size.width).coerceAtLeast(0f))
                        drawText(
                            textLayoutResult = measured,
                            topLeft = Offset(labelX, chartBottom + 3.dp.toPx())
                        )
                    }

                    // Draw parabolic channel curves for each AP in band
                    val sampleSteps = 72
                    apsInBand.forEachIndexed { index, ap ->
                        val isTarget = target is TrackingTarget.SpecificAp &&
                            target.bssid.equals(ap.bssid, ignoreCase = true)
                        val color = SpectrumColors[index % SpectrumColors.size]
                        val fillAlpha = if (ap.isConnected || isTarget) 0.28f else 0.14f
                        val strokePx = if (ap.isConnected || isTarget) 2.8.dp.toPx() else 1.7.dp.toPx()

                        val strokePath = Path()
                        val fillPath = Path()
                        var started = false

                        for (step in 0..sampleSteps) {
                            val freq = spec.minFreqMhz + (freqSpan * step / sampleSteps.toFloat())
                            val dbm = ChannelSpectrumMath.evaluateSpectralDbm(
                                sampleFreqMhz = freq,
                                centerFreqMhz = ap.centerFrequencyMhz.toFloat(),
                                channelWidthMhz = ap.channelWidthMhz,
                                peakRssiDbm = ap.rssiDbm
                            )
                            val x = freqToX(freq)
                            val y = dbmToY(dbm)
                            if (!started) {
                                strokePath.moveTo(x, y)
                                fillPath.moveTo(x, chartBottom)
                                fillPath.lineTo(x, y)
                                started = true
                            } else {
                                strokePath.lineTo(x, y)
                                fillPath.lineTo(x, y)
                            }
                        }
                        fillPath.lineTo(size.width, chartBottom)
                        fillPath.close()

                        drawPath(path = fillPath, color = color.copy(alpha = fillAlpha))
                        drawPath(
                            path = strokePath,
                            color = color,
                            style = Stroke(
                                width = strokePx,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )

                        // Label strongest / connected / targeted APs near their peak
                        if (ap.isConnected || isTarget || index < 4) {
                            val peakX = freqToX(ap.centerFrequencyMhz.toFloat())
                            val peakY = dbmToY(ap.rssiDbm.toFloat())
                            val shortName = if (ap.ssid.length > 10) ap.ssid.take(9) + "…" else ap.ssid
                            val badge = textMeasurer.measure(
                                text = shortName,
                                style = TextStyle(
                                    color = color,
                                    fontSize = 9.sp,
                                    fontWeight = if (ap.isConnected || isTarget) FontWeight.Bold else FontWeight.Medium
                                )
                            )
                            val tx = (peakX - badge.size.width / 2f)
                                .coerceIn(0f, (size.width - badge.size.width).coerceAtLeast(0f))
                            val ty = (peakY - badge.size.height - 2.dp.toPx()).coerceAtLeast(0f)
                            drawText(textLayoutResult = badge, topLeft = Offset(tx, ty))
                        }
                    }
                }
            }

            Text(
                text = "Canal Wi-Fi (${selectedBand.label})",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = labelColor,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                text = "Canais recomendados (${selectedBand.label})",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                recommendations.forEach { rec ->
                    val recColor = when (rec.congestionLevel) {
                        ChannelCongestionLevel.CLEAN -> SignalStrong
                        ChannelCongestionLevel.MODERATE -> SignalMedium
                        ChannelCongestionLevel.CROWDED -> SignalWeak
                    }
                    Surface(
                        color = recColor.copy(alpha = 0.14f),
                        shape = MaterialTheme.shapes.small
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Ch ${rec.channel}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = recColor
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "${rec.congestionLevel.label} (${rec.overlappingApCount} AP)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}
