package com.example.bambucontrol.tapo

import com.example.bambucontrol.core.ConnectionState
import com.example.bambucontrol.core.CredentialsStore
import com.example.bambucontrol.core.OperationResult
import com.example.bambucontrol.core.TapoPlugState
import com.example.bambucontrol.core.TapoRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

/**
 * Implementácia TapoRepository cez TP-Link Cloud API.
 * Úplne nezávislá od tlačiarne Bambu Lab – komunikuje iba s TapoCloudApi a CredentialsStore.
 */
class TapoCloudRepository(
    private val api: TapoCloudApi,
    private val credentialsStore: CredentialsStore
) : TapoRepository {

    private val _plugState = MutableStateFlow(TapoPlugState())
    override val plugState: StateFlow<TapoPlugState> = _plugState.asStateFlow()

    private var lastEnergyCheckMillis: Long? = null

    override suspend fun login(email: String, password: String): OperationResult<Unit> {
        val terminalUuid = credentialsStore.getToken(KEY_TERMINAL_UUID)
            ?: UUID.randomUUID().toString().also { credentialsStore.saveToken(KEY_TERMINAL_UUID, it) }

        val loginRes = api.login(email, password, terminalUuid)
        if (loginRes is OperationResult.Error) return loginRes

        val token = (loginRes as OperationResult.Success).data
        credentialsStore.saveToken(KEY_TOKEN, token)

        val devicesRes = api.getDeviceList(token)
        if (devicesRes is OperationResult.Error) return devicesRes

        val devices = (devicesRes as OperationResult.Success).data
        val preferred = devices.firstOrNull {
            it.model.contains("P110", ignoreCase = true)
        } ?: devices.firstOrNull()
        ?: return OperationResult.Error("V TP-Link účte nebola nájdená žiadna Tapo zásuvka.")

        credentialsStore.saveToken(KEY_DEVICE_ID, preferred.deviceId)
        credentialsStore.saveToken(KEY_SERVER_URL, preferred.appServerUrl)
        credentialsStore.saveToken(KEY_DEVICE_NAME, preferred.alias)

        _plugState.update {
            it.copy(deviceId = preferred.deviceId, deviceName = preferred.alias)
        }

        return when (val statusRes = refreshStatus()) {
            is OperationResult.Success -> OperationResult.Success(Unit)
            is OperationResult.Error -> statusRes
        }
    }

    override suspend fun isLoggedIn(): Boolean {
        return !credentialsStore.getToken(KEY_TOKEN).isNullOrBlank() &&
                !credentialsStore.getToken(KEY_DEVICE_ID).isNullOrBlank()
    }

    override suspend fun logout() {
        credentialsStore.clearToken(KEY_TOKEN)
        credentialsStore.clearToken(KEY_DEVICE_ID)
        credentialsStore.clearToken(KEY_SERVER_URL)
        credentialsStore.clearToken(KEY_DEVICE_NAME)
        lastEnergyCheckMillis = null
        _plugState.value = TapoPlugState()
    }

    /** Volané každých 10 sekúnd z AutoShutoffEngine – aktualizuje ON/OFF, W a kWh. */
    override suspend fun refreshStatus(): OperationResult<TapoPlugState> {
        val token = credentialsStore.getToken(KEY_TOKEN)
            ?: return OperationResult.Error("Nie si prihlásený do Tapo Cloud.")
        val deviceId = credentialsStore.getToken(KEY_DEVICE_ID)
            ?: return OperationResult.Error("Chýba ID zásuvky Tapo P110.")
        val serverUrl = credentialsStore.getToken(KEY_SERVER_URL)
            ?: return OperationResult.Error("Chýba adresa Tapo servera.")
        val deviceName = credentialsStore.getToken(KEY_DEVICE_NAME) ?: "Tapo P110"

        val powerRes = api.getDevicePowerState(serverUrl, token, deviceId)
        if (powerRes is OperationResult.Error) {
            _plugState.update { it.copy(connectionState = ConnectionState.DISCONNECTED) }
            return powerRes
        }

        val isOn = (powerRes as OperationResult.Success).data
        val energyData = (api.getEnergyUsage(serverUrl, token, deviceId) as? OperationResult.Success)?.data
        val now = System.currentTimeMillis()

        val currentWatts = if (isOn) {
            energyData?.currentPowerWatts ?: _plugState.value.currentPowerWatts
        } else {
            0.0
        }

        val deltaKwh = if (isOn) {
            val elapsedHours = lastEnergyCheckMillis?.let { prev ->
                ((now - prev).coerceAtLeast(1_000L)) / 3_600_000.0
            } ?: 0.0
            (currentWatts / 1_000.0) * elapsedHours
        } else {
            0.0
        }
        lastEnergyCheckMillis = if (isOn) now else null

        val updated = _plugState.value.copy(
            deviceId = deviceId,
            deviceName = deviceName,
            connectionState = ConnectionState.CONNECTED,
            isOn = isOn,
            currentPowerWatts = currentWatts,
            todayEnergyKwh = energyData?.todayEnergyKwh ?: _plugState.value.todayEnergyKwh,
            monthEnergyKwh = energyData?.monthEnergyKwh ?: _plugState.value.monthEnergyKwh,
            totalEnergyKwh = _plugState.value.totalEnergyKwh + deltaKwh,
            currentPrintEnergyKwh = if (isOn) (_plugState.value.currentPrintEnergyKwh + deltaKwh) else 0.0,
            lastUpdatedMillis = now
        )

        _plugState.value = updated
        return OperationResult.Success(updated)
    }

    override suspend fun setPlugPower(turnOn: Boolean): OperationResult<Unit> {
        val token = credentialsStore.getToken(KEY_TOKEN)
            ?: return OperationResult.Error("Nie si prihlásený do Tapo Cloud.")
        val deviceId = credentialsStore.getToken(KEY_DEVICE_ID)
            ?: return OperationResult.Error("Chýba ID zásuvky Tapo P110.")
        val serverUrl = credentialsStore.getToken(KEY_SERVER_URL)
            ?: return OperationResult.Error("Chýba adresa Tapo servera.")

        val res = api.setDevicePowerState(serverUrl, token, deviceId, turnOn)
        if (res is OperationResult.Success) {
            if (turnOn) {
                lastEnergyCheckMillis = System.currentTimeMillis()
                _plugState.update { it.copy(isOn = true, currentPrintEnergyKwh = 0.0) }
            } else {
                lastEnergyCheckMillis = null
                _plugState.update { it.copy(isOn = false, currentPowerWatts = 0.0) }
            }
            refreshStatus()
        }
        return res
    }

    companion object {
        private const val KEY_TOKEN = "tapo_cloud_token"
        private const val KEY_TERMINAL_UUID = "tapo_terminal_uuid"
        private const val KEY_DEVICE_ID = "tapo_device_id"
        private const val KEY_SERVER_URL = "tapo_app_server_url"
        private const val KEY_DEVICE_NAME = "tapo_device_name"
    }
}
