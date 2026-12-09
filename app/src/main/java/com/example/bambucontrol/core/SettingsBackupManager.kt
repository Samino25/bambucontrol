package com.example.bambucontrol.core

import org.json.JSONObject

/**
 * Záloha a obnova používateľských preferencií do čitateľného JSON (bez hesiel a tokenov).
 * Používa vstavaný Android org.json – nepotrebuje žiadny externý Gradle plugin.
 */
class SettingsBackupManager(
    private val settingsStore: SettingsStore
) {
    fun exportToJson(): String {
        return toJsonString(settingsStore.settings.value)
    }

    suspend fun importFromJson(rawJson: String): OperationResult<AppSettings> {
        return try {
            val parsed = fromJsonString(rawJson)
            settingsStore.replaceSettings(parsed)
            OperationResult.Success(parsed)
        } catch (e: Exception) {
            OperationResult.Error("Súbor zálohy má neplatný formát JSON.", e)
        }
    }

    companion object {
        fun toJsonString(settings: AppSettings): String {
            val colors = JSONObject().apply {
                put("powerChartHex", settings.chartColors.powerChartHex)
                put("energyChartHex", settings.chartColors.energyChartHex)
                put("costChartHex", settings.chartColors.costChartHex)
                put("nozzleTempHex", settings.chartColors.nozzleTempHex)
                put("bedTempHex", settings.chartColors.bedTempHex)
            }
            val notifs = JSONObject().apply {
                put("notifyOnPrintFinished", settings.notifications.notifyOnPrintFinished)
                put("notifyOnPrinterError", settings.notifications.notifyOnPrinterError)
                put("notifyOnPlugAutoOff", settings.notifications.notifyOnPlugAutoOff)
                put("notifyOnConnectionLost", settings.notifications.notifyOnConnectionLost)
            }
            val root = JSONObject().apply {
                put("autoShutoffEnabled", settings.autoShutoffEnabled)
                put("powerThresholdWatts", settings.powerThresholdWatts)
                put("cooldownDelaySeconds", settings.cooldownDelaySeconds)
                put("pollingIntervalSeconds", settings.pollingIntervalSeconds)
                put("electricityPriceEurPerKwh", settings.electricityPriceEurPerKwh)
                put("chartColors", colors)
                put("notifications", notifs)
            }
            return root.toString(2)
        }

        fun fromJsonString(rawJson: String): AppSettings {
            val root = JSONObject(rawJson)
            val defaults = AppSettings()
            val colorsObj = root.optJSONObject("chartColors")
            val notifsObj = root.optJSONObject("notifications")

            return AppSettings(
                autoShutoffEnabled = root.optBoolean("autoShutoffEnabled", defaults.autoShutoffEnabled),
                powerThresholdWatts = root.optDouble("powerThresholdWatts", defaults.powerThresholdWatts),
                cooldownDelaySeconds = root.optInt("cooldownDelaySeconds", defaults.cooldownDelaySeconds),
                pollingIntervalSeconds = root.optInt("pollingIntervalSeconds", defaults.pollingIntervalSeconds),
                electricityPriceEurPerKwh = root.optDouble("electricityPriceEurPerKwh", defaults.electricityPriceEurPerKwh),
                chartColors = ChartColorsConfig(
                    powerChartHex = colorsObj?.optString("powerChartHex", defaults.chartColors.powerChartHex)
                        ?: defaults.chartColors.powerChartHex,
                    energyChartHex = colorsObj?.optString("energyChartHex", defaults.chartColors.energyChartHex)
                        ?: defaults.chartColors.energyChartHex,
                    costChartHex = colorsObj?.optString("costChartHex", defaults.chartColors.costChartHex)
                        ?: defaults.chartColors.costChartHex,
                    nozzleTempHex = colorsObj?.optString("nozzleTempHex", defaults.chartColors.nozzleTempHex)
                        ?: defaults.chartColors.nozzleTempHex,
                    bedTempHex = colorsObj?.optString("bedTempHex", defaults.chartColors.bedTempHex)
                        ?: defaults.chartColors.bedTempHex
                ),
                notifications = NotificationSettings(
                    notifyOnPrintFinished = notifsObj?.optBoolean("notifyOnPrintFinished", true) ?: true,
                    notifyOnPrinterError = notifsObj?.optBoolean("notifyOnPrinterError", true) ?: true,
                    notifyOnPlugAutoOff = notifsObj?.optBoolean("notifyOnPlugAutoOff", true) ?: true,
                    notifyOnConnectionLost = notifsObj?.optBoolean("notifyOnConnectionLost", true) ?: true
                )
            )
        }
    }
}
