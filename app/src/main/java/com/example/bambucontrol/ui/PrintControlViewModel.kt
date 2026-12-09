package com.example.bambucontrol.ui

import androidx.lifecycle.ViewModel
import com.example.bambucontrol.core.AppSettings
import com.example.bambucontrol.core.AutoShutoffEngine
import com.example.bambucontrol.core.BambuRepository
import com.example.bambucontrol.core.OperationResult
import com.example.bambucontrol.core.PrintSpeedProfile
import com.example.bambucontrol.core.PrinterState
import com.example.bambucontrol.core.SettingsBackupManager
import com.example.bambucontrol.core.SettingsStore
import com.example.bambucontrol.core.ShutoffWatchState
import com.example.bambucontrol.core.TapoPlugState
import com.example.bambucontrol.core.TapoRepository
import com.example.bambucontrol.core.TelemetryRepository
import com.example.bambucontrol.core.TelemetrySample
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Zjednotený stav pre všetky obrazovky v balíku ui.
 * Používa SharingStarted.WhileSubscribed(5_000), takže pri zhasnutej obrazovke UI nič nepočíta.
 */
data class PrintControlUiState(
    val printer: PrinterState = PrinterState(),
    val plug: TapoPlugState = TapoPlugState(),
    val settings: AppSettings = AppSettings(),
    val watchState: ShutoffWatchState = ShutoffWatchState(),
    val samples: List<TelemetrySample> = emptyList(),
    val totalRecordedKwh: Double = 0.0,
    val isBambuLoggedIn: Boolean = false,
    val isTapoLoggedIn: Boolean = false,
    val isBusy: Boolean = false
)

/**
 * ViewModel pre celé UI – pozná výhradne kontrakty z balíka core.
 */
class PrintControlViewModel(
    private val bambuRepository: BambuRepository,
    private val tapoRepository: TapoRepository,
    private val telemetryRepository: TelemetryRepository,
    private val settingsStore: SettingsStore,
    private val autoShutoffEngine: AutoShutoffEngine,
    private val backupManager: SettingsBackupManager
) : ViewModel() {

    // Vlastný CoroutineScope naviazaný na životný cyklus ViewModelu
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _authFlags = MutableStateFlow(AuthFlags())
    private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

    // Načítanie posledných 6 hodín 10-sekundovej histórie pre grafy
    private val recentSamplesFlow = telemetryRepository.observeSamplesSince(
        sinceMillis = System.currentTimeMillis() - SIX_HOURS_MILLIS
    )

    private val devicesFlow = combine(
        bambuRepository.printerState,
        tapoRepository.plugState,
        autoShutoffEngine.watchState
    ) { printer, plug, watch -> Triple(printer, plug, watch) }

    private val historyAndConfigFlow = combine(
        settingsStore.settings,
        recentSamplesFlow,
        telemetryRepository.observeTotalEnergyKwh(),
        _authFlags
    ) { settings, samples, totalKwh, auth ->
        HistoryBundle(settings, samples, totalKwh, auth)
    }

    val uiState: StateFlow<PrintControlUiState> = combine(
        devicesFlow,
        historyAndConfigFlow
    ) { (printer, plug, watch), bundle ->
        PrintControlUiState(
            printer = printer,
            plug = plug,
            settings = bundle.settings,
            watchState = watch,
            samples = bundle.samples,
            totalRecordedKwh = bundle.totalKwh,
            isBambuLoggedIn = bundle.auth.bambuLoggedIn,
            isTapoLoggedIn = bundle.auth.tapoLoggedIn,
            isBusy = bundle.auth.isBusy
        )
    }.stateIn(
        scope = scope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PrintControlUiState()
    )

    init {
        refreshAuthAndConnect()
    }

    fun refreshAuthAndConnect() {
        scope.launch {
            val bambuOk = bambuRepository.isLoggedIn()
            val tapoOk = tapoRepository.isLoggedIn()
            _authFlags.value = _authFlags.value.copy(
                bambuLoggedIn = bambuOk,
                tapoLoggedIn = tapoOk
            )
            if (bambuOk) bambuRepository.connect()
            if (tapoOk) tapoRepository.refreshStatus()
        }
    }

    // --- Zásuvka Tapo P110 ---

    fun togglePlugPower(turnOn: Boolean, onMonitoringChanged: (Boolean) -> Unit) = runAction {
        when (val res = tapoRepository.setPlugPower(turnOn)) {
            is OperationResult.Success -> {
                onMonitoringChanged(turnOn)
                showMessage(
                    if (turnOn) "Zásuvka zapnutá – 10s sledovanie spustené."
                    else "Zásuvka vypnutá – sledovanie zastavené."
                )
            }
            is OperationResult.Error -> showMessage(res.message)
        }
    }

    // --- Tlačiareň Bambu Lab P2S ---

    fun toggleChamberLight(enabled: Boolean) = runAction {
        handleResult(bambuRepository.setChamberLight(enabled))
    }

    fun toggleCamera(enabled: Boolean) = runAction {
        handleResult(bambuRepository.setCameraEnabled(enabled))
    }

    fun pausePrint() = runAction { handleResult(bambuRepository.pausePrint(), "Tlač pozastavená.") }
    fun resumePrint() = runAction { handleResult(bambuRepository.resumePrint(), "Tlač obnovená.") }
    fun stopPrint() = runAction { handleResult(bambuRepository.stopPrint(), "Tlač zastavená.") }

    fun setSpeedProfile(profile: PrintSpeedProfile) = runAction {
        handleResult(bambuRepository.setPrintSpeed(profile), "Profil rýchlosti: ${profile.labelSk}")
    }

    fun setFans(part: Int? = null, aux: Int? = null, chamber: Int? = null) = runAction {
        handleResult(bambuRepository.setFanSpeed(part, aux, chamber))
    }

    fun setTargetTemps(nozzle: Int? = null, bed: Int? = null) = runAction {
        handleResult(bambuRepository.setTargetTemperatures(nozzle, bed), "Cieľová teplota odoslaná.")
    }

    fun startRemotePrintFile(uriString: String, fileName: String, useAms: Boolean) = runAction {
        handleResult(
            result = bambuRepository.startRemotePrint(uriString, fileName, useAms),
            successMsg = "Súbor $fileName odoslaný na P2S."
        )
    }

    // --- Prihlásenie / odhlásenie Cloud účtov ---

    fun loginBambu(email: String, password: String, code2Fa: String?) = runAction {
        when (val res = bambuRepository.login(email, password, code2Fa)) {
            is OperationResult.Success -> {
                _authFlags.value = _authFlags.value.copy(bambuLoggedIn = true)
                showMessage("Bambu Cloud pripojený.")
            }
            is OperationResult.Error -> showMessage(res.message)
        }
    }

    fun logoutBambu() = runAction {
        bambuRepository.logout()
        _authFlags.value = _authFlags.value.copy(bambuLoggedIn = false)
        showMessage("Odhlásené z Bambu Cloud.")
    }

    fun loginTapo(email: String, password: String) = runAction {
        when (val res = tapoRepository.login(email, password)) {
            is OperationResult.Success -> {
                _authFlags.value = _authFlags.value.copy(tapoLoggedIn = true)
                showMessage("Tapo Cloud pripojený.")
            }
            is OperationResult.Error -> showMessage(res.message)
        }
    }

    fun logoutTapo() = runAction {
        tapoRepository.logout()
        _authFlags.value = _authFlags.value.copy(tapoLoggedIn = false)
        showMessage("Odhlásené z Tapo Cloud.")
    }

    // --- Nastavenia a JSON záloha ---

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        scope.launch { settingsStore.updateSettings(transform) }
    }

    fun generateBackupJson(): String = backupManager.exportToJson()

    fun importBackupJson(rawJson: String) = runAction {
        when (val res = backupManager.importFromJson(rawJson)) {
            is OperationResult.Success -> showMessage("Preferencie boli obnovené zo zálohy.")
            is OperationResult.Error -> showMessage(res.message)
        }
    }

    override fun onCleared() {
        super.onCleared()
        scope.cancel()
    }

    private fun runAction(block: suspend () -> Unit) {
        scope.launch {
            _authFlags.value = _authFlags.value.copy(isBusy = true)
            try {
                block()
            } finally {
                _authFlags.value = _authFlags.value.copy(isBusy = false)
            }
        }
    }

    private fun handleResult(result: OperationResult<Unit>, successMsg: String? = null) {
        when (result) {
            is OperationResult.Success -> successMsg?.let { showMessage(it) }
            is OperationResult.Error -> showMessage(result.message)
        }
    }

    private fun showMessage(text: String) {
        _snackbarMessages.tryEmit(text)
    }

    private data class AuthFlags(
        val bambuLoggedIn: Boolean = false,
        val tapoLoggedIn: Boolean = false,
        val isBusy: Boolean = false
    )

    private data class HistoryBundle(
        val settings: AppSettings,
        val samples: List<TelemetrySample>,
        val totalKwh: Double,
        val auth: AuthFlags
    )

    companion object {
        private const val SIX_HOURS_MILLIS = 6L * 60L * 60L * 1000L
    }
}
