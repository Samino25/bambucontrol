package com.example.bambucontrol.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.bambucontrol.core.AppSettings
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Pravá obrazovka "Tapo" podľa poznámok:
 * základné nastavenia + status, Kedy vypnúť (W + časový limit),
 * hlavné farebné grafy spotreby (W, kWh, €) a celková spotreba (+ Tot).
 */
@Composable
fun TapoScreen(
    state: PrintControlUiState,
    onTogglePlug: (Boolean) -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit
) {
    val plug = state.plug
    val settings = state.settings
    val tariff = settings.electricityPriceEurPerKwh

    val powerColor = parseHexColor(settings.chartColors.powerChartHex, Color(0xFF00E5FF))
    val energyColor = parseHexColor(settings.chartColors.energyChartHex, Color(0xFF7C4DFF))
    val costColor = parseHexColor(settings.chartColors.costChartHex, Color(0xFF00E676))

    var wattsThreshold by remember(settings.powerThresholdWatts) {
        mutableFloatStateOf(settings.powerThresholdWatts.toFloat())
    }
    var delayMinutes by remember(settings.cooldownDelaySeconds) {
        mutableFloatStateOf((settings.cooldownDelaySeconds / 60f).coerceAtLeast(1f))
    }

    val cumulativeKwhSeries = remember(state.samples) {
        var acc = 0.0
        state.samples.map { sample ->
            acc += sample.energyDeltaKwh
            acc
        }
    }
    val cumulativeEurSeries = remember(cumulativeKwhSeries, tariff) {
        cumulativeKwhSeries.map { it * tariff }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Tapo základné nastavenia + status
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Bolt, contentDescription = null, tint = powerColor)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = plug.deviceName,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = String.format(Locale.US, "Aktuálny príkon: %.1f W", plug.currentPowerWatts),
                            style = MaterialTheme.typography.bodyLarge,
                            color = powerColor,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Button(
                        onClick = { onTogglePlug(!plug.isOn) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (plug.isOn) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = if (plug.isOn) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onSurface
                        )
                    ) {
                        Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (plug.isOn) "ON" else "OFF")
                    }
                }
            }
        }

        // 2. Kedy vypnúť
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Kedy vypnúť po dotlačení",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Keď tlačiareň dokončí úlohu a príkon klesne pod limit, po časovom limite sa vypne.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.autoShutoffEnabled,
                            onCheckedChange = { enabled ->
                                onUpdateSettings { it.copy(autoShutoffEnabled = enabled) }
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Hranica príkonu (chladnutie)")
                        Text("${wattsThreshold.roundToInt()} W", fontWeight = FontWeight.Bold, color = powerColor)
                    }
                    Slider(
                        value = wattsThreshold.coerceIn(5f, 60f),
                        onValueChange = { wattsThreshold = it },
                        onValueChangeFinished = {
                            onUpdateSettings { it.copy(powerThresholdWatts = wattsThreshold.roundToInt().toDouble()) }
                        },
                        valueRange = 5f..60f
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Časový limit pred vypnutím")
                        Text("${delayMinutes.roundToInt()} min", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.secondary)
                    }
                    Slider(
                        value = delayMinutes.coerceIn(1f, 30f),
                        onValueChange = { delayMinutes = it },
                        onValueChangeFinished = {
                            onUpdateSettings { it.copy(cooldownDelaySeconds = delayMinutes.roundToInt() * 60) }
                        },
                        valueRange = 1f..30f
                    )
                }
            }
        }

        // 3. Hlavné farebné grafy spotreby
        item {
            MetricLineChartCard(
                title = "Aktuálny príkon (W)",
                currentValueText = String.format(Locale.US, "%.1f W", plug.currentPowerWatts),
                values = state.samples.map { it.powerWatts },
                unitSuffix = "W",
                accentColor = powerColor
            )
        }

        item {
            MetricLineChartCard(
                title = "Priebeh spotreby (kWh)",
                currentValueText = String.format(Locale.US, "%.3f kWh", plug.currentPrintEnergyKwh),
                values = cumulativeKwhSeries,
                unitSuffix = "kWh",
                accentColor = energyColor
            )
        }

        item {
            MetricLineChartCard(
                title = "Odhadovaná cena tlače (€)",
                currentValueText = String.format(Locale.US, "%.2f €", plug.calculateCostEur(plug.currentPrintEnergyKwh, tariff)),
                values = cumulativeEurSeries,
                unitSuffix = "€",
                accentColor = costColor
            )
        }

        // 4. Súhrn spotreby (+ Tot)
        item {
            val totalKwh = maxOf(plug.totalEnergyKwh, state.totalRecordedKwh)
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Súhrn spotreby (+ Tot)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    EnergySummaryRow("Dnes", plug.todayEnergyKwh, tariff)
                    Spacer(modifier = Modifier.height(8.dp))
                    EnergySummaryRow("Tento mesiac", plug.monthEnergyKwh, tariff)
                    Spacer(modifier = Modifier.height(8.dp))
                    EnergySummaryRow("Celkom (Tot)", totalKwh, tariff, highlight = true)
                }
            }
        }
    }
}

@Composable
private fun EnergySummaryRow(
    label: String,
    kwh: Double,
    tariffEur: Double,
    highlight: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (highlight) FontWeight.Bold else FontWeight.Normal
        )
        Text(
            text = String.format(Locale.US, "%.3f kWh  •  %.2f €", kwh, kwh * tariffEur),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = if (highlight) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface
        )
    }
}
