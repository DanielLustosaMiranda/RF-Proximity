package com.rfproximity.wifianalyzer.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rfproximity.wifianalyzer.domain.model.ProximityTier
import com.rfproximity.wifianalyzer.domain.model.TrackingTarget
import com.rfproximity.wifianalyzer.domain.model.WifiApInfo
import com.rfproximity.wifianalyzer.domain.model.WifiBand
import com.rfproximity.wifianalyzer.ui.theme.SignalCritical
import com.rfproximity.wifianalyzer.ui.theme.SignalGood
import com.rfproximity.wifianalyzer.ui.theme.SignalMedium
import com.rfproximity.wifianalyzer.ui.theme.SignalStrong
import com.rfproximity.wifianalyzer.ui.theme.SignalWeak

@Composable
fun BandFilterRow(
    selectedBand: WifiBand?,
    totalCount: Int,
    onSelectBand: (WifiBand?) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FilterChip(
            selected = selectedBand == null,
            onClick = { onSelectBand(null) },
            label = { Text("Todas ($totalCount)") }
        )
        listOf(
            WifiBand.BAND_2_4_GHZ,
            WifiBand.BAND_5_GHZ,
            WifiBand.BAND_6_GHZ
        ).forEach { band ->
            FilterChip(
                selected = selectedBand == band,
                onClick = { onSelectBand(if (selectedBand == band) null else band) },
                label = { Text(band.label) }
            )
        }
    }
}

@Composable
fun NearbyApCard(
    ap: WifiApInfo,
    target: TrackingTarget,
    onSelectAp: (WifiApInfo) -> Unit,
    modifier: Modifier = Modifier
) {
    val isSelectedTarget = target is TrackingTarget.SpecificAp &&
        target.bssid.equals(ap.bssid, ignoreCase = true)

    val signalColor = when (ap.proximityTier) {
        ProximityTier.IMMEDIATE -> SignalStrong
        ProximityTier.VERY_CLOSE, ProximityTier.CLOSE -> SignalGood
        ProximityTier.MEDIUM -> SignalMedium
        ProximityTier.FAR -> SignalWeak
        ProximityTier.WEAK -> SignalCritical
    }

    Card(
        onClick = { onSelectAp(ap) },
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelectedTarget) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = if (isSelectedTarget) {
            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        } else {
            null
        }
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = ap.ssid,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (ap.isConnected) {
                            BadgePill(
                                text = "Conectada",
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        if (isSelectedTarget) {
                            BadgePill(
                                text = "Alvo",
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    val channelLabel = if (ap.channel > 0) "Ch ${ap.channel}" else "Ch --"
                    Text(
                        text = "${ap.band.label} • $channelLabel (${ap.frequencyMhz} MHz) • ${ap.channelWidthMhz} MHz • ${ap.securityLabel}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = ap.bssid,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "${ap.rssiDbm} dBm",
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = signalColor
                    )
                    Text(
                        text = "${ap.proximityPercent}% • ${ap.proximityTier.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            LinearProgressIndicator(
                progress = { (ap.proximityPercent / 100f).coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp),
                color = signalColor,
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )
        }
    }
}

@Composable
private fun BadgePill(
    text: String,
    color: androidx.compose.ui.graphics.Color
) {
    Surface(
        color = color.copy(alpha = 0.16f),
        shape = MaterialTheme.shapes.extraSmall
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}
