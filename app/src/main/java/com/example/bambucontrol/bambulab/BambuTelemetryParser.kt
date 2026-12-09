package com.example.bambucontrol.bambulab

import com.example.bambucontrol.core.Ams2ProState
import com.example.bambucontrol.core.FilamentSlot
import com.example.bambucontrol.core.PrintSpeedProfile
import com.example.bambucontrol.core.PrinterState
import com.example.bambucontrol.core.PrinterStatus
import org.json.JSONObject
import java.util.Locale

/**
 * Výsledok parsovania jednej MQTT správy z tlačiarne P2S.
 */
data class ParsedTelemetryUpdate(
    val updatedState: PrinterState,
    val rawHmsCodes: List<String>?
)

/**
 * Bezpečný parser Bambu Lab MQTT JSON správ (pomocou vstavaného org.json).
 * Spracúva aj čiastkové delty – mení len tie polia, ktoré tlačiareň reálne poslala.
 */
class BambuTelemetryParser {

    fun parseAndMerge(
        current: PrinterState,
        rawPayload: String,
        timestampMillis: Long = System.currentTimeMillis()
    ): ParsedTelemetryUpdate? {
        val root = try {
            JSONObject(rawPayload)
        } catch (_: Exception) {
            return null
        }

        val printObj = root.optJSONObject("print") ?: return null

        val newStatus = printObj.optStringOrNull("gcode_state")?.let { mapGcodeState(it) }
            ?: current.status

        val fileName = printObj.optStringOrNull("subtask_name")
            ?: printObj.optStringOrNull("gcode_file")
            ?: current.currentFileName

        val progress = printObj.optIntOrNull("mc_percent") ?: current.progressPercent
        val remainingMinutes = printObj.optIntOrNull("mc_remaining_time") ?: current.remainingMinutes
        val currentLayer = printObj.optIntOrNull("layer_num") ?: current.currentLayer
        val totalLayers = printObj.optIntOrNull("total_layer_num") ?: current.totalLayers

        val nozzleTemp = printObj.optFloatOrNull("nozzle_temper") ?: current.nozzleTemp
        val nozzleTarget = printObj.optFloatOrNull("nozzle_target_temper") ?: current.nozzleTargetTemp
        val bedTemp = printObj.optFloatOrNull("bed_temper") ?: current.bedTemp
        val bedTarget = printObj.optFloatOrNull("bed_target_temper") ?: current.bedTargetTemp
        val chamberTemp = printObj.optFloatOrNull("chamber_temper") ?: current.chamberTemp

        val partFan = parseFanPercent(printObj, "cooling_fan_speed") ?: current.partFanPercent
        val auxFan = parseFanPercent(printObj, "big_fan1_speed") ?: current.auxFanPercent
        val chamberFan = parseFanPercent(printObj, "big_fan2_speed") ?: current.chamberFanPercent

        val chamberLightOn = parseChamberLight(printObj) ?: current.isChamberLightOn

        val speedProfile = printObj.optIntOrNull("spd_lvl")?.let { lvl ->
            PrintSpeedProfile.entries.firstOrNull { it.apiValue == lvl }
        } ?: current.speedProfile

        val amsState = parseAms2Pro(printObj, current.ams2Pro)
        val externalSpool = parseExternalSpool(printObj) ?: current.externalSpool
        val hmsCodes = parseHmsCodes(printObj)

        val merged = current.copy(
            status = newStatus,
            currentFileName = fileName,
            progressPercent = progress.coerceIn(0, 100),
            remainingMinutes = remainingMinutes.coerceAtLeast(0),
            currentLayer = currentLayer.coerceAtLeast(0),
            totalLayers = totalLayers.coerceAtLeast(0),
            nozzleTemp = nozzleTemp,
            nozzleTargetTemp = nozzleTarget,
            bedTemp = bedTemp,
            bedTargetTemp = bedTarget,
            chamberTemp = chamberTemp,
            partFanPercent = partFan,
            auxFanPercent = auxFan,
            chamberFanPercent = chamberFan,
            isChamberLightOn = chamberLightOn,
            speedProfile = speedProfile,
            ams2Pro = amsState,
            externalSpool = externalSpool,
            lastUpdatedMillis = timestampMillis
        )

        return ParsedTelemetryUpdate(updatedState = merged, rawHmsCodes = hmsCodes)
    }

    private fun mapGcodeState(raw: String): PrinterStatus {
        return when (raw.uppercase(Locale.US)) {
            "RUNNING", "PREPARE", "SLICING" -> PrinterStatus.PRINTING
            "PAUSE" -> PrinterStatus.PAUSED
            "FINISH" -> PrinterStatus.FINISHED
            "FAILED" -> PrinterStatus.FAILED
            else -> PrinterStatus.IDLE
        }
    }

    private fun parseFanPercent(printObj: JSONObject, key: String): Int? {
        val raw = printObj.optStringOrNull(key)?.toIntOrNull()
            ?: printObj.optIntOrNull(key)
            ?: return null
        // Bambu posiela rýchlosť ventilátorov na škále 0 až 15
        return (raw.coerceIn(0, 15) * 100) / 15
    }

    private fun parseChamberLight(printObj: JSONObject): Boolean? {
        val lights = printObj.optJSONArray("lights_report") ?: return null
        for (i in 0 until lights.length()) {
            val obj = lights.optJSONObject(i) ?: continue
            if (obj.optStringOrNull("node") == "chamber_light") {
                return obj.optStringOrNull("mode").equals("on", ignoreCase = true)
            }
        }
        return null
    }

    private fun parseAms2Pro(printObj: JSONObject, fallback: Ams2ProState): Ams2ProState {
        val amsWrapper = printObj.optJSONObject("ams") ?: return fallback
        val amsList = amsWrapper.optJSONArray("ams") ?: return fallback
        val firstUnit = amsList.optJSONObject(0) ?: return fallback

        val activeTrayId = amsWrapper.optStringOrNull("tray_now")?.toIntOrNull()
            ?: amsWrapper.optIntOrNull("tray_now")

        val humidity = firstUnit.optStringOrNull("humidity")?.toIntOrNull()
            ?: firstUnit.optIntOrNull("humidity")
            ?: fallback.humidityLevel

        val temp = firstUnit.optStringOrNull("temp")?.toFloatOrNull()
            ?: firstUnit.optFloatOrNull("temp")
            ?: fallback.temperatureCelsius

        val dryTime = firstUnit.optIntOrNull("dry_time") ?: 0
        val heaterState = firstUnit.optBooleanOrNull("heater_state") == true
        val isDrying = dryTime > 0 || heaterState

        val traysArray = firstUnit.optJSONArray("tray")
        val slots = if (traysArray != null) {
            val list = mutableListOf<FilamentSlot>()
            for (i in 0 until traysArray.length()) {
                val tray = traysArray.optJSONObject(i) ?: continue
                val slotId = tray.optStringOrNull("id")?.toIntOrNull() ?: i
                val material = tray.optStringOrNull("tray_type") ?: "Prázdny"
                val colorHex = formatBambuColor(tray.optStringOrNull("tray_color"))
                val remain = tray.optIntOrNull("remain") ?: -1
                list.add(
                    FilamentSlot(
                        slotIndex = slotId,
                        materialType = material,
                        colorHex = colorHex,
                        remainingPercent = remain,
                        isActive = activeTrayId == slotId
                    )
                )
            }
            list
        } else {
            fallback.slots
        }

        return Ams2ProState(
            isConnected = true,
            humidityLevel = humidity,
            temperatureCelsius = temp,
            isDryingActive = isDrying,
            slots = slots
        )
    }

    private fun parseExternalSpool(printObj: JSONObject): FilamentSlot? {
        val vtTray = printObj.optJSONObject("vt_tray") ?: return null
        val material = vtTray.optStringOrNull("tray_type") ?: "Nenastavený"
        val colorHex = formatBambuColor(vtTray.optStringOrNull("tray_color"))
        val remain = vtTray.optIntOrNull("remain") ?: -1

        return FilamentSlot(
            slotIndex = -1,
            materialType = material,
            colorHex = colorHex,
            remainingPercent = remain,
            isActive = false
        )
    }

    private fun parseHmsCodes(printObj: JSONObject): List<String>? {
        val hmsArray = printObj.optJSONArray("hms") ?: return null
        val codes = mutableListOf<String>()
        for (i in 0 until hmsArray.length()) {
            val obj = hmsArray.optJSONObject(i) ?: continue
            val attr = obj.optLongOrNull("attr") ?: continue
            val code = obj.optLongOrNull("code") ?: continue
            val p1 = (attr ushr 16) and 0xFFFF
            val p2 = attr and 0xFFFF
            val p3 = (code ushr 16) and 0xFFFF
            val p4 = code and 0xFFFF
            codes.add(String.format(Locale.US, "%04X_%04X_%04X_%04X", p1, p2, p3, p4))
        }
        return codes
    }

    /** Bambu posiela farby ako RRGGBBAA (napr. 00AE42FF) -> prevedieme na #00AE42. */
    private fun formatBambuColor(rawColor: String?): String {
        if (rawColor.isNullOrBlank()) return "#607D8B"
        val clean = rawColor.removePrefix("#")
        return if (clean.length >= 6) "#${clean.substring(0, 6)}" else "#607D8B"
    }

    // Bezpečné pomocné metódy pre org.json, aby chýbajúce polia neprepisovali stav nulami
    private fun JSONObject.optStringOrNull(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return optString(key, "").ifBlank { null }
    }

    private fun JSONObject.optIntOrNull(key: String): Int? {
        if (!has(key) || isNull(key)) return null
        return try {
            getInt(key)
        } catch (_: Exception) {
            optString(key, "").toIntOrNull()
        }
    }

    private fun JSONObject.optLongOrNull(key: String): Long? {
        if (!has(key) || isNull(key)) return null
        return try {
            getLong(key)
        } catch (_: Exception) {
            optString(key, "").toLongOrNull()
        }
    }

    private fun JSONObject.optFloatOrNull(key: String): Float? {
        if (!has(key) || isNull(key)) return null
        return try {
            getDouble(key).toFloat()
        } catch (_: Exception) {
            optString(key, "").toFloatOrNull()
        }
    }

    private fun JSONObject.optBooleanOrNull(key: String): Boolean? {
        if (!has(key) || isNull(key)) return null
        return try {
            getBoolean(key)
        } catch (_: Exception) {
            null
        }
    }
}
