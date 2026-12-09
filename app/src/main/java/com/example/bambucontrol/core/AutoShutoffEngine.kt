package com.example.bambucontrol.core

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Udalosti posielané do notifikačnej vrstvy aplikácie.
 */
sealed class AutomationEvent {
    data class PrintFinished(val fileName: String) : AutomationEvent()
    data class PrinterErrorDetected(val errors: List<PrinterError>) : AutomationEvent()
    data class PlugAutoTurnedOff(val lastWatts: Double, val printCostEur: Double) : AutomationEvent()
    data class ConnectionLost(val deviceLabel: String) : AutomationEvent()
}

/**
 * Aktuálny stav sledovania dochladnutia a signál pre ukončenie služby na pozadí.
 */
data class ShutoffWatchState(
    val isWaitingForCooldown: Boolean = false,
    val cooldownSecondsRemaining: Int? = null,
    val shouldStopBackgroundService: Boolean = false
)

/**
 * Jadro aplikácie – iba volá kontrakty BambuRepository a TapoRepository,
 * ukladá 10s vzorky do SQLite a vyhodnocuje bezpečné vypnutie zásuvky po dochladnutí.
 */
class AutoShutoffEngine(
    private val bambuRepository: BambuRepository,
    private val tapoRepository: TapoRepository,
    private val telemetryRepository: TelemetryRepository,
    private val settingsStore: SettingsStore
) {
    private val _events = MutableSharedFlow<AutomationEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<AutomationEvent> = _events.asSharedFlow()

    private val _watchState = MutableStateFlow(ShutoffWatchState())
    val watchState: StateFlow<ShutoffWatchState> = _watchState.asStateFlow()

    private var previousPrinterStatus: PrinterStatus = PrinterStatus.OFFLINE
    private var reportedErrorCodes: Set<String> = emptySet()
    private var lowPowerStartedAtMillis: Long? = null
    private var hadBambuConnection = false
    private var hadTapoConnection = false
    private var lastSampleTimestampMillis: Long? = null

    /**
     * Jeden 10-sekundový cyklus kontroly bez vytvárania UI.
     */
    suspend fun executeMonitoringTick() {
        val currentSettings = settingsStore.settings.value
        val now = System.currentTimeMillis()

        // 1. Získanie čerstvých dát z oboch nezávislých repozitárov
        val tapoResult = tapoRepository.refreshStatus()
        val bambuResult = bambuRepository.requestFullStatus()

        val tapoState = tapoRepository.plugState.value
        val printerState = bambuRepository.printerState.value

        // 2. Kontrola straty pripojenia
        val tapoOk = tapoResult is OperationResult.Success && tapoState.connectionState == ConnectionState.CONNECTED
        val bambuOk = bambuResult is OperationResult.Success && printerState.connectionState == ConnectionState.CONNECTED
        if (hadTapoConnection && !tapoOk) _events.tryEmit(AutomationEvent.ConnectionLost("Tapo P110"))
        if (hadBambuConnection && !bambuOk) _events.tryEmit(AutomationEvent.ConnectionLost("Bambu Lab P2S"))
        hadTapoConnection = tapoOk
        hadBambuConnection = bambuOk

        // 3. Zápis 10s vzorky do SQLite (pre grafy spotreby a teplôt)
        if (tapoState.isOn) {
            val elapsedHours = lastSampleTimestampMillis?.let { prev ->
                ((now - prev).coerceAtLeast(1_000L)) / 3_600_000.0
            } ?: (currentSettings.pollingIntervalSeconds / 3_600.0)

            val deltaKwh = (tapoState.currentPowerWatts / 1_000.0) * elapsedHours
            telemetryRepository.recordSample(
                TelemetrySample(
                    timestampMillis = now,
                    powerWatts = tapoState.currentPowerWatts,
                    energyDeltaKwh = deltaKwh,
                    nozzleTemp = printerState.nozzleTemp,
                    bedTemp = printerState.bedTemp,
                    progressPercent = printerState.progressPercent,
                    printerStatus = printerState.status.name
                )
            )
            lastSampleTimestampMillis = now
        }

        // 4. Notifikácia po dokončení tlače
        if (printerState.status == PrinterStatus.FINISHED && previousPrinterStatus == PrinterStatus.PRINTING) {
            _events.tryEmit(AutomationEvent.PrintFinished(printerState.currentFileName))
        }

        // 5. Chyba tlače (FAILED) alebo nové HMS kódy -> tlačiareň NEVYPÍNAŤ, poslať popis z Bambu Wiki
        val currentErrorCodes = printerState.activeErrors.map { it.hmsCode }.toSet()
        val newErrorCodes = currentErrorCodes - reportedErrorCodes
        if (newErrorCodes.isNotEmpty() ||
            (printerState.status == PrinterStatus.FAILED && previousPrinterStatus != PrinterStatus.FAILED)
        ) {
            val resolved = if (newErrorCodes.isNotEmpty()) {
                bambuRepository.resolveHmsErrors(newErrorCodes.toList())
            } else {
                printerState.activeErrors
            }
            if (resolved.isNotEmpty()) {
                _events.tryEmit(AutomationEvent.PrinterErrorDetected(resolved))
            }
            reportedErrorCodes = currentErrorCodes
            lowPowerStartedAtMillis = null
            _watchState.value = ShutoffWatchState(isWaitingForCooldown = false)
            previousPrinterStatus = printerState.status
            return
        }

        // 6. Automatické vypnutie: tlač dokončená + príkon pod limitom + uplynul nastavený čas
        if (currentSettings.autoShutoffEnabled &&
            printerState.status == PrinterStatus.FINISHED &&
            tapoState.isOn
        ) {
            if (tapoState.currentPowerWatts <= currentSettings.powerThresholdWatts) {
                val startedAt = lowPowerStartedAtMillis ?: now.also { lowPowerStartedAtMillis = it }
                val elapsedSec = ((now - startedAt) / 1_000L).toInt()
                val remainingSec = (currentSettings.cooldownDelaySeconds - elapsedSec).coerceAtLeast(0)

                if (remainingSec == 0) {
                    val res = tapoRepository.setPlugPower(turnOn = false)
                    if (res is OperationResult.Success) {
                        val costEur = tapoState.calculateCostEur(
                            energyKwh = tapoState.currentPrintEnergyKwh,
                            pricePerKwhEur = currentSettings.electricityPriceEurPerKwh
                        )
                        _events.tryEmit(AutomationEvent.PlugAutoTurnedOff(tapoState.currentPowerWatts, costEur))
                        resetTracking()
                        _watchState.value = ShutoffWatchState(
                            isWaitingForCooldown = false,
                            cooldownSecondsRemaining = null,
                            shouldStopBackgroundService = true
                        )
                    }
                } else {
                    _watchState.value = ShutoffWatchState(
                        isWaitingForCooldown = true,
                        cooldownSecondsRemaining = remainingSec,
                        shouldStopBackgroundService = false
                    )
                }
            } else {
                // Príkon stúpol (napr. ďalšia tlač) -> reset časovača
                lowPowerStartedAtMillis = null
                _watchState.value = ShutoffWatchState(isWaitingForCooldown = true, cooldownSecondsRemaining = null)
            }
        } else {
            lowPowerStartedAtMillis = null
            _watchState.value = ShutoffWatchState(
                isWaitingForCooldown = false,
                cooldownSecondsRemaining = null,
                shouldStopBackgroundService = !tapoState.isOn
            )
        }

        previousPrinterStatus = printerState.status
    }

    fun resetTracking() {
        lowPowerStartedAtMillis = null
        reportedErrorCodes = emptySet()
        lastSampleTimestampMillis = null
    }
}
