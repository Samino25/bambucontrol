package com.example.bambucontrol.core

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Jednotný výsledkový typ pre bezpečné vracanie chýb bez pádov aplikácie.
 */
sealed class OperationResult<out T> {
    data class Success<T>(val data: T) : OperationResult<T>()
    data class Error(val message: String, val cause: Throwable? = null) : OperationResult<Nothing>()
}

/**
 * Kontrakt pre balík bambulab – core a ui volajú iba tieto metódy.
 */
interface BambuRepository {
    val printerState: StateFlow<PrinterState>

    suspend fun login(email: String, password: String, verificationCode: String? = null): OperationResult<Unit>
    suspend fun isLoggedIn(): Boolean
    suspend fun logout()

    suspend fun connect(): OperationResult<Unit>
    suspend fun disconnect()
    suspend fun requestFullStatus(): OperationResult<PrinterState>

    suspend fun setChamberLight(enabled: Boolean): OperationResult<Unit>
    suspend fun setCameraEnabled(enabled: Boolean): OperationResult<Unit>
    suspend fun pausePrint(): OperationResult<Unit>
    suspend fun resumePrint(): OperationResult<Unit>
    suspend fun stopPrint(): OperationResult<Unit>
    suspend fun setPrintSpeed(profile: PrintSpeedProfile): OperationResult<Unit>
    suspend fun setFanSpeed(partFan: Int?, auxFan: Int?, chamberFan: Int?): OperationResult<Unit>
    suspend fun setTargetTemperatures(nozzleTemp: Int?, bedTemp: Int?): OperationResult<Unit>
    suspend fun startRemotePrint(fileUriString: String, fileName: String, useAms: Boolean): OperationResult<Unit>
    suspend fun resolveHmsErrors(hmsCodes: List<String>): List<PrinterError>
}

/**
 * Kontrakt pre balík tapo – úplne oddelený od tlačiarne.
 */
interface TapoRepository {
    val plugState: StateFlow<TapoPlugState>

    suspend fun login(email: String, password: String): OperationResult<Unit>
    suspend fun isLoggedIn(): Boolean
    suspend fun logout()

    suspend fun refreshStatus(): OperationResult<TapoPlugState>
    suspend fun setPlugPower(turnOn: Boolean): OperationResult<Unit>
}

/**
 * Šifrované úložisko tokenov (implementované v balíku cloud).
 */
interface CredentialsStore {
    suspend fun saveToken(key: String, value: String)
    suspend fun getToken(key: String): String?
    suspend fun clearToken(key: String)
    suspend fun clearAll()
}

/**
 * Ukladanie používateľských nastavení.
 */
interface SettingsStore {
    val settings: StateFlow<AppSettings>
    suspend fun updateSettings(transform: (AppSettings) -> AppSettings)
    suspend fun replaceSettings(newSettings: AppSettings)
}

/**
 * Úložisko 10-sekundovej histórie pre grafy.
 */
interface TelemetryRepository {
    suspend fun recordSample(sample: TelemetrySample)
    fun observeSamplesSince(sinceMillis: Long): Flow<List<TelemetrySample>>
    fun observeTotalEnergyKwh(): Flow<Double>
    suspend fun pruneOlderThan(cutoffMillis: Long)
}
