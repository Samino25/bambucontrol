package com.example.bambucontrol.ui

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.bambucontrol.core.ConnectionState
import com.example.bambucontrol.core.PrinterStatus
import java.util.Locale

/**
 * Stredná obrazovka "Menu" (Dashboard) podľa náčrtu:
 * status + pripojenie + settings, zapínateľná kamera + svetlo, percentá + čas + progress bar,
 * rýchle Stats a priame prekliky do Bambu Handy a Tapo (+ link to app).
 */
@Composable
fun MenuDashboardScreen(
    state: PrintControlUiState,
    onOpenSettings: () -> Unit,
    onToggleCamera: (Boolean) -> Unit,
    onToggleLight: (Boolean) -> Unit,
    onTogglePlug: (Boolean) -> Unit,
    onOpenBambuHandy: () -> Unit,
    onOpenTapoApp: () -> Unit
) {
    val printer = state.printer
    val plug = state.plug
    val printCostEur = plug.calculateCostEur(
        energyKwh = plug.currentPrintEnergyKwh,
        pricePerKwhEur = state.settings.electricityPriceEurPerKwh
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Horná lišta: Status pilulka | Pripojenie | Nastavenia
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusPill(status = printer.status)

                Row(verticalAlignment = Alignment.CenterVertically) {
                    ConnectionBadge(
                        bambuConn = printer.connectionState,
                        tapoConn = plug.connectionState
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Rounded.Settings, contentDescription = "Nastavenia")
                    }
                }
            }
        }

        // 2. Kamera (on/off tlačidlom) + prepínač svetla komory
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
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (printer.isCameraEnabled) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Kamera P2S",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            FilledTonalButton(
                                onClick = { onToggleLight(!printer.isChamberLightOn) },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Lightbulb,
                                    contentDescription = "Svetlo",
                                    tint = if (printer.isChamberLightOn) Color(0xFFFFD54F) else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (printer.isChamberLightOn) "Svetlo ON" else "Svetlo OFF")
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Switch(
                                checked = printer.isCameraEnabled,
                                onCheckedChange = onToggleCamera
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(150.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        if (printer.isCameraEnabled) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(16.dp)
                            ) {
                                Text(
                                    text = "Cloud kamera (P2S)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Bambu Cloud používa šifrovaný P2P stream – pre živé video ťukni nižšie.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Button(onClick = onOpenBambuHandy) {
                                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Otvoriť živý obraz v Bambu Handy")
                                }
                            }
                        } else {
                            Text(
                                text = "Kamera je vypnutá (šetrí dáta aj batériu)",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // 3. Progres tlače: x% | time to end | Progress bar
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = printer.currentFileName.ifBlank { "Žiadna aktívna tlač" },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Text(
                            text = "${printer.progressPercent} %",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "Zostáva: ${formatRemainingTime(printer.remainingMinutes)}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Vrstva ${printer.currentLayer} / ${printer.totalLayers}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { printer.progressPercent / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(99.dp))
                    )

                    if (state.watchState.isWaitingForCooldown) {
                        Spacer(modifier = Modifier.height(10.dp))
                        val remaining = state.watchState.cooldownSecondsRemaining
                        Text(
                            text = if (remaining != null) {
                                "Dochladnutie pod ${state.settings.powerThresholdWatts.toInt()} W: vypínam zásuvku za ${remaining} s"
                            } else {
                                "Tlač dokončená – čakám na pokles príkonu pod ${state.settings.powerThresholdWatts.toInt()} W"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }
        }

        // 4. Stats + manuálny vypínač zásuvky Tapo P110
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
                            text = "Stats & Napájanie",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Button(
                            onClick = { onTogglePlug(!plug.isOn) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (plug.isOn) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = if (plug.isOn) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onSurface
                            )
                        ) {
                            Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (plug.isOn) "Zásuvka ON" else "Zapnúť P2S")
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        StatChip("Tryska", "${printer.nozzleTemp.toInt()}° / ${printer.nozzleTargetTemp.toInt()}°")
                        StatChip("Podložka", "${printer.bedTemp.toInt()}° / ${printer.bedTargetTemp.toInt()}°")
                        StatChip("Komora", "${printer.chamberTemp.toInt()} °C")
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        StatChip("Príkon", String.format(Locale.US, "%.1f W", plug.currentPowerWatts))
                        StatChip("Aktuálna tlač", String.format(Locale.US, "%.3f kWh", plug.currentPrintEnergyKwh))
                        StatChip("Cena tlače", String.format(Locale.US, "%.2f €", printCostEur))
                    }
                }
            }
        }

        // 5. Priame prekliky (+ link to app)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenBambuHandy,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Bambu Handy")
                }
                OutlinedButton(
                    onClick = onOpenTapoApp,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Tapo App")
                }
            }
        }
    }
}

@Composable
private fun StatusPill(status: PrinterStatus) {
    val (label, color) = when (status) {
        PrinterStatus.PRINTING -> "TLAČÍ" to Color(0xFF00E676)
        PrinterStatus.PAUSED -> "POZASTAVENÉ" to Color(0xFFFFAB40)
        PrinterStatus.FINISHED -> "DOKONČENÉ" to Color(0xFF00E5FF)
        PrinterStatus.FAILED -> "CHYBA TLAČE" to Color(0xFFFF5252)
        PrinterStatus.IDLE -> "PRIPRAVENÁ" to Color(0xFF90CAF9)
        PrinterStatus.OFFLINE -> "OFFLINE" to Color(0xFF9DA7B3)
    }

    Surface(
        shape = RoundedCornerShape(99.dp),
        color = color.copy(alpha = 0.16f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = color
            )
        }
    }
}

@Composable
private fun ConnectionBadge(bambuConn: ConnectionState, tapoConn: ConnectionState) {
    val text = when {
        bambuConn == ConnectionState.CONNECTED && tapoConn == ConnectionState.CONNECTED -> "Cloud OK"
        bambuConn == ConnectionState.CONNECTED -> "Len Bambu"
        tapoConn == ConnectionState.CONNECTED -> "Len Tapo"
        else -> "Odpojené"
    }
    AssistChip(onClick = {}, label = { Text(text, style = MaterialTheme.typography.labelMedium) })
}

@Composable
private fun StatChip(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold
        )
    }
}

private fun formatRemainingTime(minutes: Int): String {
    if (minutes <= 0) return "--"
    val h = minutes / 60
    val m = minutes % 60
    return if (h > 0) "${h}h ${m}m" else "${m} min"
}
