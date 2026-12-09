package com.example.bambucontrol.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.bambucontrol.core.FilamentSlot
import com.example.bambucontrol.core.PrintSpeedProfile
import kotlin.math.roundToInt

/**
 * Ľavá obrazovka "Bambu" podľa náčrtu:
 * AMS 2 Pro hore so stavmi a zásobami, externý podávač, diaľková tlač (Mobil / Drive / MakerWorld),
 * HMS chyby z Bambu Wiki, ovládanie tlače, teploty, ventilátory a grafy teplôt.
 */
@Composable
fun BambuScreen(
    state: PrintControlUiState,
    onPickLocalOrDriveFile: () -> Unit,
    onOpenMakerWorld: () -> Unit,
    onOpenWikiUrl: (String) -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onSpeedSelected: (PrintSpeedProfile) -> Unit,
    onFanChanged: (part: Int?, aux: Int?, chamber: Int?) -> Unit,
    onTargetTempChanged: (nozzle: Int?, bed: Int?) -> Unit
) {
    val printer = state.printer
    val ams = printer.ams2Pro
    val nozzleColor = parseHexColor(state.settings.chartColors.nozzleTempHex, Color(0xFFFF5252))
    val bedColor = parseHexColor(state.settings.chartColors.bedTempHex, Color(0xFFFFAB40))

    var partFan by remember(printer.partFanPercent) { mutableFloatStateOf(printer.partFanPercent.toFloat()) }
    var auxFan by remember(printer.auxFanPercent) { mutableFloatStateOf(printer.auxFanPercent.toFloat()) }
    var chamberFan by remember(printer.chamberFanPercent) { mutableFloatStateOf(printer.chamberFanPercent.toFloat()) }
    var nozzleTarget by remember(printer.nozzleTargetTemp) { mutableFloatStateOf(printer.nozzleTargetTemp) }
    var bedTarget by remember(printer.bedTargetTemp) { mutableFloatStateOf(printer.bedTargetTemp) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Jednotka AMS 2 Pro hore + externý podávač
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
                        Text(
                            text = "AMS 2 Pro",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (ams.isConnected) {
                                val drying = if (ams.isDryingActive) " • Sušenie" else ""
                                "Vlhkosť ${ams.humidityLevel}/5 • ${ams.temperatureCelsius.toInt()} °C$drying"
                            } else {
                                "Nepripojené"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    val displaySlots = if (ams.slots.isNotEmpty()) {
                        ams.slots
                    } else {
                        List(4) { idx -> FilamentSlot(idx, "Prázdny", "#455A64", -1, false) }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        displaySlots.take(4).forEach { slot ->
                            AmsSlotCard(slot = slot, modifier = Modifier.weight(1f))
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    val ext = printer.externalSpool
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Externý podávač",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = ext?.materialType ?: "Nenastavený",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // 2. Spustenie tlače na diaľku (MakerWorld / Google Drive / mobil)
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Spustenie tlače na diaľku",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Vyber hotový .gcode.3mf z mobilu alebo Google Drive, prípadne otvor MakerWorld.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(onClick = onPickLocalOrDriveFile, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Mobil / Drive")
                        }
                        OutlinedButton(onClick = onOpenMakerWorld, modifier = Modifier.weight(1f)) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("MakerWorld")
                        }
                    }
                }
            }
        }

        // 3. Errors z Bambu Wiki
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (printer.activeErrors.isNotEmpty()) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.surface
                    }
                )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = if (printer.activeErrors.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (printer.activeErrors.isEmpty()) "Žiadne HMS chyby" else "Aktívne HMS chyby (${printer.activeErrors.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    if (printer.activeErrors.isEmpty()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "P2S aj AMS 2 Pro hlásia normálny stav.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        printer.activeErrors.forEach { err ->
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "[${err.severity}] ${err.title} (${err.hmsCode})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(text = err.description, style = MaterialTheme.typography.bodySmall)
                            Spacer(modifier = Modifier.height(6.dp))
                            OutlinedButton(onClick = { onOpenWikiUrl(err.wikiUrl) }) {
                                Text("Otvoriť riešenie na Bambu Wiki")
                            }
                        }
                    }
                }
            }
        }

        // 4. Ovládanie tlače, profily rýchlosti a cieľové teploty
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Všetky nastavenia tlače",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(onClick = onPause, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Pauza")
                        }
                        Button(onClick = onResume, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Štart")
                        }
                        Button(
                            onClick = onStop,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Stop")
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Rýchlostný profil",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PrintSpeedProfile.entries.forEach { profile ->
                            FilterChip(
                                selected = printer.speedProfile == profile,
                                onClick = { onSpeedSelected(profile) },
                                label = { Text(profile.labelSk.substringBefore(" ")) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    SliderControlRow(
                        label = "Cieľová teplota trysky",
                        valueText = "${nozzleTarget.roundToInt()} °C",
                        value = nozzleTarget,
                        valueRange = 0f..300f,
                        onValueChange = { nozzleTarget = it },
                        onFinished = { onTargetTempChanged(nozzleTarget.roundToInt(), null) }
                    )
                    SliderControlRow(
                        label = "Cieľová teplota podložky",
                        valueText = "${bedTarget.roundToInt()} °C",
                        value = bedTarget,
                        valueRange = 0f..110f,
                        onValueChange = { bedTarget = it },
                        onFinished = { onTargetTempChanged(null, bedTarget.roundToInt()) }
                    )
                }
            }
        }

        // 5. Ventilátory
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Ventilátory",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    SliderControlRow(
                        label = "Ofuk výtlačku (Part)",
                        valueText = "${partFan.roundToInt()} %",
                        value = partFan,
                        valueRange = 0f..100f,
                        onValueChange = { partFan = it },
                        onFinished = { onFanChanged(partFan.roundToInt(), null, null) }
                    )
                    SliderControlRow(
                        label = "Prídavný ventilátor (Aux)",
                        valueText = "${auxFan.roundToInt()} %",
                        value = auxFan,
                        valueRange = 0f..100f,
                        onValueChange = { auxFan = it },
                        onFinished = { onFanChanged(null, auxFan.roundToInt(), null) }
                    )
                    SliderControlRow(
                        label = "Komorový ventilátor (Chamber)",
                        valueText = "${chamberFan.roundToInt()} %",
                        value = chamberFan,
                        valueRange = 0f..100f,
                        onValueChange = { chamberFan = it },
                        onFinished = { onFanChanged(null, null, chamberFan.roundToInt()) }
                    )
                }
            }
        }

        // 6. Grafy teplôt (tryska + podložka)
        item {
            MetricLineChartCard(
                title = "Teplota trysky",
                currentValueText = "${printer.nozzleTemp.toInt()} °C",
                values = state.samples.map { it.nozzleTemp.toDouble() },
                unitSuffix = "°C",
                accentColor = nozzleColor
            )
        }

        item {
            MetricLineChartCard(
                title = "Teplota podložky",
                currentValueText = "${printer.bedTemp.toInt()} °C",
                values = state.samples.map { it.bedTemp.toDouble() },
                unitSuffix = "°C",
                accentColor = bedColor
            )
        }
    }
}

@Composable
private fun AmsSlotCard(slot: FilamentSlot, modifier: Modifier = Modifier) {
    val spoolColor = parseHexColor(slot.colorHex, Color(0xFF607D8B))
    val borderColor = if (slot.isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(width = if (slot.isActive) 2.dp else 1.dp, color = borderColor, shape = RoundedCornerShape(14.dp))
            .padding(vertical = 10.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "A${slot.slotIndex + 1}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(spoolColor)
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = slot.materialType,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
        Text(
            text = if (slot.remainingPercent >= 0) "${slot.remainingPercent} %" else "--",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SliderControlRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onFinished: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(valueText, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            onValueChangeFinished = onFinished,
            valueRange = valueRange
        )
    }
}
