package com.example.bambucontrol.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Systémové akcie delegované z balíka app (Intent, výber súboru, batéria, Foreground Service),
 * aby balík ui ostal úplne oddelený od Android infraštruktúry.
 */
data class PlatformActions(
    val onOpenExternalApp: (packageName: String, fallbackUrl: String) -> Unit,
    val onOpenUrl: (url: String) -> Unit,
    val onPickPrintFile: () -> Unit,
    val onExportBackup: () -> Unit,
    val onImportBackup: () -> Unit,
    val onRequestBatteryExemption: () -> Unit,
    val onMonitoringServiceToggle: (shouldRun: Boolean) -> Unit
)

private enum class MainTab(val label: String, val icon: ImageVector) {
    BAMBU("Bambu", Icons.Rounded.Print),
    MENU("Menu", Icons.Rounded.Dashboard),
    TAPO("Tapo", Icons.Rounded.Bolt)
}

@Composable
fun PrintControlRoot(
    viewModel: PrintControlViewModel,
    actions: PlatformActions
) {
    PrintControlTheme {
        val uiState by viewModel.uiState.collectAsState()
        val snackbarHostState = remember { SnackbarHostState() }
        var selectedTab by rememberSaveable { mutableStateOf(MainTab.MENU) }
        var showSettings by rememberSaveable { mutableStateOf(false) }

        LaunchedEffect(Unit) {
            viewModel.snackbarMessages.collect { message ->
                snackbarHostState.showSnackbar(message)
            }
        }

        if (showSettings) {
            SettingsScreen(
                state = uiState,
                onBack = { showSettings = false },
                onLoginBambu = viewModel::loginBambu,
                onLogoutBambu = viewModel::logoutBambu,
                onLoginTapo = viewModel::loginTapo,
                onLogoutTapo = viewModel::logoutTapo,
                onUpdateSettings = viewModel::updateSettings,
                onExportBackup = actions.onExportBackup,
                onImportBackup = actions.onImportBackup,
                onRequestBatteryExemption = actions.onRequestBatteryExemption
            )
        } else {
            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    // Spodná navigácia podľa náčrtu: Bambu | Menu | Tapo
                    NavigationBar {
                        MainTab.entries.forEach { tab ->
                            NavigationBarItem(
                                selected = selectedTab == tab,
                                onClick = { selectedTab = tab },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label) }
                            )
                        }
                    }
                }
            ) { innerPadding ->
                Box(modifier = Modifier.padding(innerPadding)) {
                    when (selectedTab) {
                        MainTab.BAMBU -> BambuScreen(
                            state = uiState,
                            onPickLocalOrDriveFile = actions.onPickPrintFile,
                            onOpenMakerWorld = { actions.onOpenUrl("https://makerworld.com") },
                            onOpenWikiUrl = actions.onOpenUrl,
                            onPause = viewModel::pausePrint,
                            onResume = viewModel::resumePrint,
                            onStop = viewModel::stopPrint,
                            onSpeedSelected = viewModel::setSpeedProfile,
                            onFanChanged = viewModel::setFans,
                            onTargetTempChanged = viewModel::setTargetTemps
                        )

                        MainTab.MENU -> MenuDashboardScreen(
                            state = uiState,
                            onOpenSettings = { showSettings = true },
                            onToggleCamera = viewModel::toggleCamera,
                            onToggleLight = viewModel::toggleChamberLight,
                            onTogglePlug = { turnOn ->
                                viewModel.togglePlugPower(turnOn, actions.onMonitoringServiceToggle)
                            },
                            onOpenBambuHandy = {
                                actions.onOpenExternalApp(
                                    "bbl.intl.bambulab.com",
                                    "https://play.google.com/store/apps/details?id=bbl.intl.bambulab.com"
                                )
                            },
                            onOpenTapoApp = {
                                actions.onOpenExternalApp(
                                    "com.tplink.iot",
                                    "https://play.google.com/store/apps/details?id=com.tplink.iot"
                                )
                            }
                        )

                        MainTab.TAPO -> TapoScreen(
                            state = uiState,
                            onTogglePlug = { turnOn ->
                                viewModel.togglePlugPower(turnOn, actions.onMonitoringServiceToggle)
                            },
                            onUpdateSettings = viewModel::updateSettings
                        )
                    }
                }
            }
        }
    }
}
