package com.example.bambucontrol.core

/**
 * Aktuálny stav 3D tlačiarne Bambu Lab P2S.
 */
enum class PrinterStatus {
    IDLE,       // Pripravená, netlačí
    PRINTING,   // Aktívne tlačí
    PAUSED,     // Pozastavená
    FINISHED,   // Tlač dokončená
    FAILED,     // Chyba tlače alebo zrušená úloha
    OFFLINE     // Vypnutá alebo nedostupná
}

/**
 * Stav sieťového pripojenia k cloudu.
 */
enum class ConnectionState {
    CONNECTED,
    CONNECTING,
    DISCONNECTED
}

/**
 * Rýchlostný profil tlače Bambu Lab.
 */
enum class PrintSpeedProfile(val apiValue: Int, val labelSk: String) {
    SILENT(1, "Tichý (50 %)"),
    STANDARD(2, "Štandard (100 %)"),
    SPORT(3, "Šport (124 %)"),
    LUDICROUS(4, "Extrém (166 %)")
}

/**
 * Jeden slot filamentu v AMS 2 Pro alebo na externom držiaku.
 */
data class FilamentSlot(
    val slotIndex: Int,             // 0..3 pre AMS 2 Pro, -1 pre externý podávač
    val materialType: String,       // napr. "PLA", "PETG", "ABS"
    val colorHex: String,           // Hex farba filamentu napr. "#FF5722"
    val remainingPercent: Int,      // Odhad zostatku cievky (0..100, -1 ak neznáme)
    val isActive: Boolean = false
)

/**
 * Stav jednotky AMS 2 Pro (vlhkosť, teplota, sušenie, 4 sloty).
 */
data class Ams2ProState(
    val isConnected: Boolean = false,
    val humidityLevel: Int = 0,
    val temperatureCelsius: Float = 0f,
    val isDryingActive: Boolean = false,
    val slots: List<FilamentSlot> = emptyList()
)

/**
 * Chybový záznam HMS preložený z Bambu Wiki.
 */
data class PrinterError(
    val hmsCode: String,
    val severity: String,
    val title: String,
    val description: String,
    val wikiUrl: String
)

/**
 * Kompletný živý stav tlačiarne Bambu Lab P2S.
 */
data class PrinterState(
    val deviceId: String = "",
    val deviceName: String = "Bambu Lab P2S",
    val connectionState: ConnectionState = ConnectionState.DISCONNECTED,
    val status: PrinterStatus = PrinterStatus.OFFLINE,
    val currentFileName: String = "",
    val progressPercent: Int = 0,
    val remainingMinutes: Int = 0,
    val currentLayer: Int = 0,
    val totalLayers: Int = 0,
    val nozzleTemp: Float = 0f,
    val nozzleTargetTemp: Float = 0f,
    val bedTemp: Float = 0f,
    val bedTargetTemp: Float = 0f,
    val chamberTemp: Float = 0f,
    val partFanPercent: Int = 0,
    val auxFanPercent: Int = 0,
    val chamberFanPercent: Int = 0,
    val isChamberLightOn: Boolean = false,
    val isCameraEnabled: Boolean = false,
    val speedProfile: PrintSpeedProfile = PrintSpeedProfile.STANDARD,
    val ams2Pro: Ams2ProState = Ams2ProState(),
    val externalSpool: FilamentSlot? = null,
    val activeErrors: List<PrinterError> = emptyList(),
    val lastUpdatedMillis: Long = 0L
)

/**
 * Živý stav a spotreba inteligentnej zásuvky TP-Link Tapo P110.
 */
data class TapoPlugState(
    val deviceId: String = "",
    val deviceName: String = "Tapo P110",
    val connectionState: ConnectionState = ConnectionState.DISCONNECTED,
    val isOn: Boolean = false,
    val currentPowerWatts: Double = 0.0,
    val todayEnergyKwh: Double = 0.0,
    val monthEnergyKwh: Double = 0.0,
    val totalEnergyKwh: Double = 0.0,
    val currentPrintEnergyKwh: Double = 0.0,
    val lastUpdatedMillis: Long = 0L
) {
    /** Vypočíta cenu elektriny v € pre zadanú spotrebu a tarifu. */
    fun calculateCostEur(energyKwh: Double, pricePerKwhEur: Double): Double {
        return energyKwh * pricePerKwhEur
    }
}

/**
 * Používateľom voliteľné farby grafov (uložené ako Hex reťazce).
 */
data class ChartColorsConfig(
    val powerChartHex: String = "#00E5FF",
    val energyChartHex: String = "#7C4DFF",
    val costChartHex: String = "#00E676",
    val nozzleTempHex: String = "#FF5252",
    val bedTempHex: String = "#FFAB40"
)

/**
 * Prepínače notifikácií.
 */
data class NotificationSettings(
    val notifyOnPrintFinished: Boolean = true,
    val notifyOnPrinterError: Boolean = true,
    val notifyOnPlugAutoOff: Boolean = true,
    val notifyOnConnectionLost: Boolean = true
)

/**
 * Všetky používateľské preferencie aplikácie (exportovateľné do JSON bez tokenov).
 */
data class AppSettings(
    val autoShutoffEnabled: Boolean = true,
    val powerThresholdWatts: Double = 15.0,
    val cooldownDelaySeconds: Int = 300,
    val pollingIntervalSeconds: Int = 10,
    val electricityPriceEurPerKwh: Double = 0.18,
    val chartColors: ChartColorsConfig = ChartColorsConfig(),
    val notifications: NotificationSettings = NotificationSettings()
)

/**
 * Jeden 10-sekundový záznam uložený v SQLite pre grafy spotreby a teplôt.
 */
data class TelemetrySample(
    val id: Long = 0L,
    val timestampMillis: Long,
    val powerWatts: Double,
    val energyDeltaKwh: Double,
    val nozzleTemp: Float,
    val bedTemp: Float,
    val progressPercent: Int,
    val printerStatus: String
)
