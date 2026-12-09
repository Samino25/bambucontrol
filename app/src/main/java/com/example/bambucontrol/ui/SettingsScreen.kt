package com.example.bambucontrol.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.bambucontrol.core.AppSettings

/**
 * Nastavenia: jednorazové prihlásenie Bambu + Tapo, tarifa v €/kWh,
 * výber farieb grafov, notifikácie, Samsung batéria a záloha preferencií do JSON.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: PrintControlUiState,
    onBack: () -> Unit,
    onLoginBambu: (email: String, password: String, code2Fa: String?) -> Unit,
    onLogoutBambu: () -> Unit,
    onLoginTapo: (email: String, password: String) -> Unit,
    onLogoutTapo: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onRequestBatteryExemption: () -> Unit
) {
    val settings = state.settings

    var bambuEmail by remember { mutableStateOf("") }
    var bambuPass by remember { mutableStateOf("") }
    var bambu2Fa by remember { mutableStateOf("") }

    var tapoEmail by remember { mutableStateOf("") }
    var tapoPass by remember { mutableStateOf("") }

    var tariffText by remember(settings.electricityPriceEurPerKwh) {
        mutableStateOf(settings.electricityPriceEurPerKwh.toString())
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Nastavenia") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Späť")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Bambu Cloud účet
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Bambu Lab Cloud (P2S)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        if (state.isBambuLoggedIn) {
                            Text("Prihlásený (${state.printer.deviceName}) – token uložený šifrovane.", color = MaterialTheme.colorScheme.secondary)
                            OutlinedButton(onClick = onLogoutBambu) { Text("Odhlásiť Bambu účet") }
                        } else {
                            OutlinedTextField(
                                value = bambuEmail,
                                onValueChange = { bambuEmail = it },
                                label = { Text("Bambu e-mail") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = bambuPass,
                                onValueChange = { bambuPass = it },
                                label = { Text("Heslo") },
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = bambu2Fa,
                                onValueChange = { bambu2Fa = it },
                                label = { Text("2FA kód z e-mailu (ak ho vyžiada)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = { onLoginBambu(bambuEmail, bambuPass, bambu2Fa.ifBlank { null }) },
                                enabled = !state.isBusy && bambuEmail.isNotBlank() && bambuPass.isNotBlank(),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Prihlásiť raz do Bambu Cloud")
                            }
                        }
                    }
                }
            }

            // 2. TP-Link Tapo Cloud účet
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("TP-Link Tapo Cloud (P110)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        if (state.isTapoLoggedIn) {
                            Text("Prihlásený (${state.plug.deviceName}) – token uložený šifrovane.", color = MaterialTheme.colorScheme.secondary)
                            OutlinedButton(onClick = onLogoutTapo) { Text("Odhlásiť Tapo účet") }
                        } else {
                            OutlinedTextField(
                                value = tapoEmail,
                                onValueChange = { tapoEmail = it },
                                label = { Text("TP-Link e-mail") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = tapoPass,
                                onValueChange = { tapoPass = it },
                                label = { Text("Heslo") },
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = { onLoginTapo(tapoEmail, tapoPass) },
                                enabled = !state.isBusy && tapoEmail.isNotBlank() && tapoPass.isNotBlank(),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Prihlásiť raz do Tapo Cloud")
                            }
                        }
                    }
                }
            }

            // 3. Cena elektriny v €
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Tarifa elektriny (€)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        OutlinedTextField(
                            value = tariffText,
                            onValueChange = { input ->
                                tariffText = input
                                input.replace(",", ".").toDoubleOrNull()?.let { parsed ->
                                    if (parsed >= 0.0) {
                                        onUpdateSettings { it.copy(electricityPriceEurPerKwh = parsed) }
                                    }
                                }
                            },
                            label = { Text("Cena za 1 kWh (€)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // 4. Nastavovanie farieb grafov
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Farby grafov", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                        ColorPalettePickerRow(
                            label = "Graf príkonu (W)",
                            selectedHex = settings.chartColors.powerChartHex,
                            onSelect = { hex ->
                                onUpdateSettings { it.copy(chartColors = it.chartColors.copy(powerChartHex = hex)) }
                            }
                        )
                        ColorPalettePickerRow(
                            label = "Graf spotreby (kWh)",
                            selectedHex = settings.chartColors.energyChartHex,
                            onSelect = { hex ->
                                onUpdateSettings { it.copy(chartColors = it.chartColors.copy(energyChartHex = hex)) }
                            }
                        )
                        ColorPalettePickerRow(
                            label = "Graf ceny (€)",
                            selectedHex = settings.chartColors.costChartHex,
                            onSelect = { hex ->
                                onUpdateSettings { it.copy(chartColors = it.chartColors.copy(costChartHex = hex)) }
                            }
                        )
                        ColorPalettePickerRow(
                            label = "Graf teploty trysky",
                            selectedHex = settings.chartColors.nozzleTempHex,
                            onSelect = { hex ->
                                onUpdateSettings { it.copy(chartColors = it.chartColors.copy(nozzleTempHex = hex)) }
                            }
                        )
                        ColorPalettePickerRow(
                            label = "Graf teploty podložky",
                            selectedHex = settings.chartColors.bedTempHex,
                            onSelect = { hex ->
                                onUpdateSettings { it.copy(chartColors = it.chartColors.copy(bedTempHex = hex)) }
                            }
                        )
                    }
                }
            }

            // 5. Notifikácie
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Notifikácie", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        NotificationToggleRow(
                            label = "Dokončenie tlače",
                            checked = settings.notifications.notifyOnPrintFinished,
                            onToggle = { v -> onUpdateSettings { it.copy(notifications = it.notifications.copy(notifyOnPrintFinished = v)) } }
                        )
                        NotificationToggleRow(
                            label = "Chyby tlačiarne (HMS Wiki)",
                            checked = settings.notifications.notifyOnPrinterError,
                            onToggle = { v -> onUpdateSettings { it.copy(notifications = it.notifications.copy(notifyOnPrinterError = v)) } }
                        )
                        NotificationToggleRow(
                            label = "Automatické vypnutie zásuvky",
                            checked = settings.notifications.notifyOnPlugAutoOff,
                            onToggle = { v -> onUpdateSettings { it.copy(notifications = it.notifications.copy(notifyOnPlugAutoOff = v)) } }
                        )
                        NotificationToggleRow(
                            label = "Strata spojenia s cloudom",
                            checked = settings.notifications.notifyOnConnectionLost,
                            onToggle = { v -> onUpdateSettings { it.copy(notifications = it.notifications.copy(notifyOnConnectionLost = v)) } }
                        )
                    }
                }
            }

            // 6. Samsung batéria & JSON záloha preferencií
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Batéria (Samsung) a záloha", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        OutlinedButton(
                            onClick = onRequestBatteryExemption,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Povoliť neobmedzený 10s zber počas tlače")
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(onClick = onExportBackup, modifier = Modifier.weight(1f)) {
                                Text("Export JSON")
                            }
                            OutlinedButton(onClick = onImportBackup, modifier = Modifier.weight(1f)) {
                                Text("Import JSON")
                            }
                        }
                    }
                }
            }
        }
    }
}

private val PRESET_CHART_COLORS = listOf(
    "#00E5FF", "#00E676", "#7C4DFF", "#FF5252", "#FFAB40", "#FF4081", "#FFD740"
)

@Composable
private fun ColorPalettePickerRow(
    label: String,
    selectedHex: String,
    onSelect: (String) -> Unit
) {
    Column {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Spacer(modifier = Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PRESET_CHART_COLORS.forEach { hex ->
                val color = parseHexColor(hex)
                val isSelected = selectedHex.equals(hex, ignoreCase = true)
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(color)
                        .then(
                            if (isSelected) Modifier.border(3.dp, Color.White, CircleShape)
                            else Modifier
                        )
                        .clickable { onSelect(hex) }
                )
            }
        }
    }
}

@Composable
private fun NotificationToggleRow(
    label: String,
    checked: Boolean,
    onToggle: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onToggle)
    }
}
