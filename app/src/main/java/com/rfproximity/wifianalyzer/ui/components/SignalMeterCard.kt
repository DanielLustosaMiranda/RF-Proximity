package com.rfproximity.wifianalyzer.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rfproximity.wifianalyzer.domain.model.ProximityTier
import com.rfproximity.wifianalyzer.domain.model.TrackingTarget
import com.rfproximity.wifianalyzer.domain.rf.RfSignalMath
import com.rfproximity.wifianalyzer.ui.TrackingSessionState
import com.rfproximity.wifianalyzer.ui.theme.SignalCritical
import com.rfproximity.wifianalyzer.ui.theme.SignalGood
import com.rfproximity.wifianalyzer.ui.theme.SignalMedium
import com.rfproximity.wifianalyzer.ui.theme.SignalStrong
import com.rfproximity.wifianalyzer.ui.theme.SignalWeak
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
fun SignalMeterCard(
    state: TrackingSessionState,
    onSwitchToConnected: () -> Unit,
    modifier: Modifier = Modifier
) {
    val effectiveRssi = state.effectiveRssiDbm
    val normalized = effectiveRssi?.let { RfSignalMath.normalizeProximity(it) } ?: 0f
    val animatedProgress by animateFloatAsState(
        targetValue = normalized,
        animationSpec = tween(durationMillis = 220),
        label = "rssiProgress"
    )

    val tierColor = when {
        effectiveRssi == null -> MaterialTheme.colorScheme.outline
        state.proximityTier == ProximityTier.IMMEDIATE -> SignalStrong
        state.proximityTier == ProximityTier.VERY_CLOSE -> SignalGood
        state.proximityTier == ProximityTier.CLOSE -> SignalGood
        state.proximityTier == ProximityTier.MEDIUM -> SignalMedium
        state.proximityTier == ProximityTier.FAR -> SignalWeak
        else -> SignalCritical
    }
    val animatedColor by animateColorAsState(
        targetValue = tierColor,
        animationSpec = tween(durationMillis = 250),
        label = "tierColor"
    )

    var pulseFlash by remember { mutableStateOf(false) }
    LaunchedEffect(state.beepPulseCount) {
        if (state.beepPulseCount > 0L) {
            pulseFlash = true
            delay(90L)
            pulseFlash = false
        }
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (state.target is TrackingTarget.ConnectedNetwork) {
                            Icons.Rounded.Wifi
                        } else {
                            Icons.Rounded.Router
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = state.activeSourceLabel,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = state.activeSourceDetail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (state.target is TrackingTarget.SpecificAp) {
                    Spacer(modifier = Modifier.width(8.dp))
                    AssistChip(
                        onClick = onSwitchToConnected,
                        label = { Text("Rede conectada") }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = effectiveRssi?.let { "${it.roundToInt()}" } ?: "--",
                        style = MaterialTheme.typography.displayMedium,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = animatedColor
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "dBm",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Surface(
                        color = animatedColor.copy(alpha = 0.16f),
                        shape = MaterialTheme.shapes.small
                    ) {
                        Text(
                            text = if (effectiveRssi != null) {
                                "${state.proximityTier.label} • ${state.proximityPercent}%"
                            } else if (state.isReadingPaused) {
                                "Leitura pausada"
                            } else {
                                "Sem sinal"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = animatedColor,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    if (state.useEmaSmoothing && state.currentRawRssiDbm != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Bruto: ${state.currentRawRssiDbm} dBm",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            SignalMeterBar(
                progress = animatedProgress,
                thresholdProgress = RfSignalMath.normalizeProximity(state.thresholdDbm.toFloat()),
                barColor = animatedColor,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                thresholdColor = MaterialTheme.colorScheme.tertiary
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${RfSignalMath.DISPLAY_MIN_RSSI_DBM} dBm",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    pulseFlash -> SignalStrong
                                    state.isBeepEnabled && state.beepParams.active -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                                }
                            )
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    val beepSummary = when {
                        state.isReadingPaused -> "Leituras pausadas"
                        !state.isBeepEnabled -> "Bip desligado"
                        effectiveRssi == null -> "Aguardando sinal"
                        !state.beepParams.active -> "Abaixo do limiar (${state.thresholdDbm} dBm)"
                        else -> "${state.beepParams.intervalMs} ms • ${state.beepParams.frequencyHz.roundToInt()} Hz"
                    }
                    Text(
                        text = beepSummary,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = "${RfSignalMath.DISPLAY_MAX_RSSI_DBM} dBm",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SignalMeterBar(
    progress: Float,
    thresholdProgress: Float,
    barColor: Color,
    trackColor: Color,
    thresholdColor: Color
) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(18.dp)
    ) {
        val barHeight = 12.dp.toPx()
        val top = (size.height - barHeight) / 2f
        val radius = CornerRadius(barHeight / 2f, barHeight / 2f)

        drawRoundRect(
            color = trackColor,
            topLeft = Offset(0f, top),
            size = Size(size.width, barHeight),
            cornerRadius = radius
        )

        val filledWidth = (size.width * progress).coerceIn(0f, size.width)
        if (filledWidth > 0f) {
            drawRoundRect(
                color = barColor,
                topLeft = Offset(0f, top),
                size = Size(filledWidth, barHeight),
                cornerRadius = radius
            )
        }

        val thresholdX = (size.width * thresholdProgress).coerceIn(2f, size.width - 2f)
        drawLine(
            color = thresholdColor,
            start = Offset(thresholdX, 0f),
            end = Offset(thresholdX, size.height),
            strokeWidth = 2.5.dp.toPx()
        )
    }
}
