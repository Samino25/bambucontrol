package com.example.bambucontrol.tapo

import android.util.Base64
import com.example.bambucontrol.cloud.CloudHttpClient
import com.example.bambucontrol.core.OperationResult
import org.json.JSONObject

/**
 * Zariadenie TP-Link Tapo spárované v cloud účte.
 */
data class TapoCloudDevice(
    val deviceId: String,
    val alias: String,
    val model: String,
    val appServerUrl: String,
    val isOnline: Boolean
)

/**
 * Namerané energetické údaje zo zásuvky Tapo P110.
 */
data class TapoEnergyData(
    val currentPowerWatts: Double,
    val todayEnergyKwh: Double,
    val monthEnergyKwh: Double
)

/**
 * Klient pre TP-Link Tapo Cloud JSON-RPC API.
 * Používa iba CloudHttpClient z balíka cloud a vstavaný org.json.
 */
class TapoCloudApi(
    private val httpClient: CloudHttpClient
) {
    /** Prihlási používateľa do TP-Link Cloud a vráti token. */
    suspend fun login(
        email: String,
        password: String,
        terminalUuid: String
    ): OperationResult<String> {
        val body = JSONObject().apply {
            put("method", "login")
            put("params", JSONObject().apply {
                put("appType", APP_TYPE)
                put("cloudUserName", email.trim())
                put("cloudPassword", password)
                put("terminalUUID", terminalUuid)
            })
        }.toString()

        val response = httpClient.postJson(url = CLOUD_BASE_URL, jsonBody = body)
        if (!response.isSuccessful) {
            return OperationResult.Error("TP-Link Cloud je nedostupný (HTTP ${response.statusCode}).")
        }

        return try {
            val root = JSONObject(response.body)
            val errCode = root.optInt("error_code", -1)
            if (errCode != 0) {
                val msg = root.optString("msg", "Neplatné prihlasovacie údaje.")
                return OperationResult.Error("Tapo prihlásenie zlyhalo ($errCode): $msg")
            }

            val token = root.optJSONObject("result")?.optString("token", "").orEmpty()
            if (token.isBlank()) {
                return OperationResult.Error("TP-Link Cloud nevrátil platný token.")
            }

            OperationResult.Success(token)
        } catch (e: Exception) {
            OperationResult.Error("Chyba pri spracovaní odpovede z TP-Link Cloud.", e)
        }
    }

    /** Načíta zoznam zariadení v Tapo účte pre automatické nájdenie P110. */
    suspend fun getDeviceList(token: String): OperationResult<List<TapoCloudDevice>> {
        val body = JSONObject().apply {
            put("method", "getDeviceList")
        }.toString()

        val response = httpClient.postJson(url = "$CLOUD_BASE_URL?token=$token", jsonBody = body)
        if (!response.isSuccessful) {
            return OperationResult.Error("Nepodarilo sa načítať Tapo zariadenia (HTTP ${response.statusCode}).")
        }

        return try {
            val root = JSONObject(response.body)
            val errCode = root.optInt("error_code", -1)
            if (errCode != 0) {
                return OperationResult.Error(mapTapoError(errCode, root.optString("msg", "")))
            }

            val list = root.optJSONObject("result")?.optJSONArray("deviceList")
                ?: return OperationResult.Success(emptyList())

            val devices = mutableListOf<TapoCloudDevice>()
            for (i in 0 until list.length()) {
                val obj = list.optJSONObject(i) ?: continue
                val devId = obj.optString("deviceId", "")
                if (devId.isBlank()) continue

                val model = obj.optString("deviceModel", "").ifBlank {
                    obj.optString("deviceName", "Tapo P110")
                }
                val alias = decodeBase64Safe(obj.optString("alias", "")).ifBlank { "Tapo P110" }
                val serverUrl = obj.optString("appServerUrl", "").ifBlank { CLOUD_BASE_URL }
                val online = obj.optInt("status", 0) == 1

                devices.add(
                    TapoCloudDevice(
                        deviceId = devId,
                        alias = alias,
                        model = model,
                        appServerUrl = serverUrl,
                        isOnline = online
                    )
                )
            }
            OperationResult.Success(devices)
        } catch (e: Exception) {
            OperationResult.Error("Chyba pri čítaní zoznamu Tapo zariadení.", e)
        }
    }

    /** Zistí stav zapnutia relé (ON/OFF) zásuvky P110. */
    suspend fun getDevicePowerState(
        appServerUrl: String,
        token: String,
        deviceId: String
    ): OperationResult<Boolean> {
        val cmd = JSONObject().apply { put("method", "get_device_info") }.toString()
        val result = sendPassthrough(appServerUrl, token, deviceId, cmd)
        if (result is OperationResult.Error) return result

        val inner = (result as OperationResult.Success).data.optJSONObject("result")
            ?: return OperationResult.Error("Tapo nevrátilo stav zásuvky.")

        return OperationResult.Success(inner.optBoolean("device_on", false))
    }

    /** Prepne zásuvku P110 do stavu ON alebo OFF. */
    suspend fun setDevicePowerState(
        appServerUrl: String,
        token: String,
        deviceId: String,
        turnOn: Boolean
    ): OperationResult<Unit> {
        val cmd = JSONObject().apply {
            put("method", "set_device_info")
            put("params", JSONObject().apply { put("device_on", turnOn) })
        }.toString()

        return when (val res = sendPassthrough(appServerUrl, token, deviceId, cmd)) {
            is OperationResult.Success -> OperationResult.Success(Unit)
            is OperationResult.Error -> res
        }
    }

    /**
     * Načíta aktuálny príkon (W) a dennú/mesačnú spotrebu (kWh) z Tapo P110.
     * P110 posiela príkon v miliwattoch (mW) a spotrebu vo watthodinách (Wh).
     */
    suspend fun getEnergyUsage(
        appServerUrl: String,
        token: String,
        deviceId: String
    ): OperationResult<TapoEnergyData> {
        val cmd = JSONObject().apply { put("method", "get_energy_usage") }.toString()
        val result = sendPassthrough(appServerUrl, token, deviceId, cmd)
        if (result is OperationResult.Error) return result

        val payload = (result as OperationResult.Success).data.optJSONObject("result")
            ?: return OperationResult.Error("Zásuvka nevrátila energetické dáta.")

        val powerMilliWatts = payload.optDouble("current_power", 0.0)
        val todayWh = payload.optDouble("today_energy", 0.0)
        val monthWh = payload.optDouble("month_energy", 0.0)

        return OperationResult.Success(
            TapoEnergyData(
                currentPowerWatts = powerMilliWatts / 1_000.0,
                todayEnergyKwh = todayWh / 1_000.0,
                monthEnergyKwh = monthWh / 1_000.0
            )
        )
    }

    private suspend fun sendPassthrough(
        appServerUrl: String,
        token: String,
        deviceId: String,
        innerCommand: String
    ): OperationResult<JSONObject> {
        val body = JSONObject().apply {
            put("method", "passthrough")
            put("params", JSONObject().apply {
                put("deviceId", deviceId)
                put("requestData", innerCommand)
            })
        }.toString()

        val response = httpClient.postJson(url = "$appServerUrl?token=$token", jsonBody = body)
        if (!response.isSuccessful) {
            return OperationResult.Error("Chyba komunikácie s Tapo Cloud (HTTP ${response.statusCode}).")
        }

        return try {
            val root = JSONObject(response.body)
            val outerErr = root.optInt("error_code", -1)
            if (outerErr != 0) {
                return OperationResult.Error(mapTapoError(outerErr, root.optString("msg", "")))
            }

            val rawInner = root.optJSONObject("result")?.optString("responseData", "").orEmpty()
            if (rawInner.isBlank()) {
                return OperationResult.Error("Prázdna passthrough odpoveď zo zásuvky.")
            }

            val innerObj = JSONObject(rawInner)
            val innerErr = innerObj.optInt("error_code", 0)
            if (innerErr != 0) {
                return OperationResult.Error("Tapo P110 vrátilo internú chybu: $innerErr")
            }

            OperationResult.Success(innerObj)
        } catch (e: Exception) {
            OperationResult.Error("Nepodarilo sa spracovať odpoveď Tapo P110.", e)
        }
    }

    private fun decodeBase64Safe(raw: String): String {
        if (raw.isBlank()) return ""
        return try {
            String(Base64.decode(raw, Base64.DEFAULT), Charsets.UTF_8)
        } catch (_: Exception) {
            raw
        }
    }

    private fun mapTapoError(code: Int, serverMsg: String): String {
        return when (code) {
            -20651 -> "Platnosť Tapo tokenu vypršala – prihlás sa znova v nastaveniach."
            -20571 -> "Zásuvka Tapo P110 je offline (skontroluj Wi-Fi pripojenie)."
            else -> serverMsg.ifBlank { "Neznáma chyba TP-Link Cloud ($code)." }
        }
    }

    companion object {
        private const val CLOUD_BASE_URL = "https://eu-wap.tplinkcloud.com"
        private const val APP_TYPE = "TP-Link_Tapo_Android"
    }
}
