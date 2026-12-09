package com.example.bambucontrol.bambulab

import android.content.Context
import android.net.Uri
import com.example.bambucontrol.cloud.CloudMqttClient
import com.example.bambucontrol.core.BambuRepository
import com.example.bambucontrol.core.ConnectionState
import com.example.bambucontrol.core.CredentialsStore
import com.example.bambucontrol.core.OperationResult
import com.example.bambucontrol.core.PrintSpeedProfile
import com.example.bambucontrol.core.PrinterError
import com.example.bambucontrol.core.PrinterState
import com.example.bambucontrol.core.PrinterStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

/**
 * Hlavná implementácia BambuRepository pre Bambu Lab P2S + AMS 2 Pro cez Bambu Cloud.
 * Úplne oddelená od zásuvky Tapo – implementuje iba kontrakt z core.
 */
class BambuCloudRepository(
    private val context: Context,
    private val api: BambuCloudApi,
    private val mqttClient: CloudMqttClient,
    private val credentialsStore: CredentialsStore,
    private val hmsResolver: BambuHmsWikiResolver = BambuHmsWikiResolver(api),
    private val parser: BambuTelemetryParser = BambuTelemetryParser()
) : BambuRepository {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sequenceCounter = AtomicInteger(1)

    private val _printerState = MutableStateFlow(PrinterState())
    override val printerState: StateFlow<PrinterState> = _printerState.asStateFlow()

    init {
        mqttClient.connectionState
            .onEach { conn ->
                _printerState.update { state ->
                    state.copy(
                        connectionState = conn,
                        status = if (conn == ConnectionState.DISCONNECTED) PrinterStatus.OFFLINE else state.status
                    )
                }
            }
            .launchIn(scope)

        mqttClient.messages
            .onEach { incoming ->
                val parsed = parser.parseAndMerge(_printerState.value, incoming.payload) ?: return@onEach
                _printerState.value = parsed.updatedState

                val codes = parsed.rawHmsCodes
                if (codes != null) {
                    scope.launch {
                        val resolved = if (codes.isEmpty()) emptyList() else resolveHmsErrors(codes)
                        _printerState.update { it.copy(activeErrors = resolved) }
                    }
                }
            }
            .launchIn(scope)
    }

    override suspend fun login(
        email: String,
        password: String,
        verificationCode: String?
    ): OperationResult<Unit> {
        val loginResult = api.login(email, password, verificationCode)
        if (loginResult is OperationResult.Error) return loginResult

        val data = (loginResult as OperationResult.Success).data
        credentialsStore.saveToken(KEY_ACCESS_TOKEN, data.accessToken)
        credentialsStore.saveToken(KEY_USER_UID, data.uid)
        data.refreshToken?.let { credentialsStore.saveToken(KEY_REFRESH_TOKEN, it) }

        val devicesResult = api.fetchBoundDevices(data.accessToken)
        if (devicesResult is OperationResult.Success) {
            val preferred = devicesResult.data.firstOrNull {
                it.model.contains("P2S", ignoreCase = true)
            } ?: devicesResult.data.firstOrNull()

            if (preferred != null) {
                credentialsStore.saveToken(KEY_DEVICE_ID, preferred.deviceId)
                credentialsStore.saveToken(KEY_DEVICE_NAME, preferred.name)
                _printerState.update {
                    it.copy(deviceId = preferred.deviceId, deviceName = preferred.name)
                }
            }
        }

        return connect()
    }

    override suspend fun isLoggedIn(): Boolean {
        return !credentialsStore.getToken(KEY_ACCESS_TOKEN).isNullOrBlank() &&
                !credentialsStore.getToken(KEY_USER_UID).isNullOrBlank() &&
                !credentialsStore.getToken(KEY_DEVICE_ID).isNullOrBlank()
    }

    override suspend fun logout() {
        disconnect()
        credentialsStore.clearToken(KEY_ACCESS_TOKEN)
        credentialsStore.clearToken(KEY_REFRESH_TOKEN)
        credentialsStore.clearToken(KEY_USER_UID)
        credentialsStore.clearToken(KEY_DEVICE_ID)
        credentialsStore.clearToken(KEY_DEVICE_NAME)
        _printerState.value = PrinterState()
    }

    override suspend fun connect(): OperationResult<Unit> {
        val token = credentialsStore.getToken(KEY_ACCESS_TOKEN)
            ?: return OperationResult.Error("Nie si prihlásený do Bambu Cloud.")
        val uid = credentialsStore.getToken(KEY_USER_UID)
            ?: return OperationResult.Error("Chýba UID účtu.")
        val deviceId = credentialsStore.getToken(KEY_DEVICE_ID)
            ?: return OperationResult.Error("V účte nebola nájdená žiadna Bambu tlačiareň.")
        val deviceName = credentialsStore.getToken(KEY_DEVICE_NAME) ?: "Bambu Lab P2S"

        _printerState.update { it.copy(deviceId = deviceId, deviceName = deviceName) }

        val res = mqttClient.connect(
            brokerUrl = BambuCloudApi.MQTT_BROKER_URL,
            clientId = "bambucontrol_${UUID.randomUUID().toString().take(8)}",
            username = "u_$uid",
            password = token,
            subscribeTopics = listOf("device/$deviceId/report")
        )
        if (res is OperationResult.Success) {
            requestFullStatus()
        }
        return res
    }

    override suspend fun disconnect() {
        mqttClient.disconnect()
    }

    override suspend fun requestFullStatus(): OperationResult<PrinterState> {
        if (!mqttClient.isConnected()) {
            val recon = connect()
            if (recon is OperationResult.Error) return recon
        }

        val command = JSONObject().apply {
            put("pushing", JSONObject().apply {
                put("sequence_id", nextSeqId())
                put("command", "pushall")
                put("version", 1)
                put("push_target", 1)
            })
        }.toString()

        return when (val pub = publishToPrinter(command)) {
            is OperationResult.Success -> OperationResult.Success(_printerState.value)
            is OperationResult.Error -> pub
        }
    }

    override suspend fun setChamberLight(enabled: Boolean): OperationResult<Unit> {
        val command = JSONObject().apply {
            put("system", JSONObject().apply {
                put("sequence_id", nextSeqId())
                put("command", "ledctrl")
                put("led_node", "chamber_light")
                put("led_mode", if (enabled) "on" else "off")
                put("led_on_time", 500)
                put("led_off_time", 500)
                put("loop_times", 0)
                put("interval_time", 0)
            })
        }.toString()

        return publishToPrinter(command).also { res ->
            if (res is OperationResult.Success) {
                _printerState.update { it.copy(isChamberLightOn = enabled) }
            }
        }
    }

    override suspend fun setCameraEnabled(enabled: Boolean): OperationResult<Unit> {
        _printerState.update { it.copy(isCameraEnabled = enabled) }
        return OperationResult.Success(Unit)
    }

    override suspend fun pausePrint(): OperationResult<Unit> = sendPrintCommand("pause")
    override suspend fun resumePrint(): OperationResult<Unit> = sendPrintCommand("resume")
    override suspend fun stopPrint(): OperationResult<Unit> = sendPrintCommand("stop")

    override suspend fun setPrintSpeed(profile: PrintSpeedProfile): OperationResult<Unit> {
        val command = JSONObject().apply {
            put("print", JSONObject().apply {
                put("sequence_id", nextSeqId())
                put("command", "print_speed")
                put("param", profile.apiValue.toString())
            })
        }.toString()
        return publishToPrinter(command)
    }

    override suspend fun setFanSpeed(
        partFan: Int?,
        auxFan: Int?,
        chamberFan: Int?
    ): OperationResult<Unit> {
        val lines = buildList {
            partFan?.let { add("M106 P1 S${percentToPwm(it)}") }
            auxFan?.let { add("M106 P2 S${percentToPwm(it)}") }
            chamberFan?.let { add("M106 P3 S${percentToPwm(it)}") }
        }
        if (lines.isEmpty()) return OperationResult.Success(Unit)
        return sendGcodeLines(lines.joinToString("\n"))
    }

    override suspend fun setTargetTemperatures(
        nozzleTemp: Int?,
        bedTemp: Int?
    ): OperationResult<Unit> {
        val lines = buildList {
            nozzleTemp?.let { add("M104 S${it.coerceIn(0, 300)}") }
            bedTemp?.let { add("M140 S${it.coerceIn(0, 110)}") }
        }
        if (lines.isEmpty()) return OperationResult.Success(Unit)
        return sendGcodeLines(lines.joinToString("\n"))
    }

    override suspend fun startRemotePrint(
        fileUriString: String,
        fileName: String,
        useAms: Boolean
    ): OperationResult<Unit> = withContext(Dispatchers.IO) {
        if (!fileName.endsWith(".3mf", ignoreCase = true)) {
            return@withContext OperationResult.Error("Vyber už naslicovaný súbor s príponou .gcode.3mf.")
        }

        val token = credentialsStore.getToken(KEY_ACCESS_TOKEN)
            ?: return@withContext OperationResult.Error("Nie si prihlásený do Bambu Cloud.")

        val bytes = try {
            context.contentResolver.openInputStream(Uri.parse(fileUriString))?.use { it.readBytes() }
        } catch (e: Exception) {
            return@withContext OperationResult.Error("Nepodarilo sa prečítať súbor z telefónu.", e)
        } ?: return@withContext OperationResult.Error("Vybraný súbor je prázdny.")

        val uploadRes = api.uploadSlicedFile(token, fileName, bytes)
        if (uploadRes is OperationResult.Error) return@withContext uploadRes

        val cloudUrl = (uploadRes as OperationResult.Success).data
        val command = JSONObject().apply {
            put("print", JSONObject().apply {
                put("sequence_id", nextSeqId())
                put("command", "project_file")
                put("param", "Metadata/plate_1.gcode")
                put("subtask_name", fileName.removeSuffix(".gcode.3mf").removeSuffix(".3mf"))
                put("url", cloudUrl)
                put("timelapse", false)
                put("bed_leveling", true)
                put("flow_cali", true)
                put("vibration_cali", false)
                put("layer_inspect", false)
                put("use_ams", useAms)
            })
        }.toString()

        publishToPrinter(command)
    }

    override suspend fun resolveHmsErrors(hmsCodes: List<String>): List<PrinterError> {
        return hmsResolver.resolveAll(hmsCodes)
    }

    private suspend fun sendPrintCommand(cmd: String): OperationResult<Unit> {
        val command = JSONObject().apply {
            put("print", JSONObject().apply {
                put("sequence_id", nextSeqId())
                put("command", cmd)
                put("param", "")
            })
        }.toString()
        return publishToPrinter(command)
    }

    private suspend fun sendGcodeLines(gcode: String): OperationResult<Unit> {
        val command = JSONObject().apply {
            put("print", JSONObject().apply {
                put("sequence_id", nextSeqId())
                put("command", "gcode_line")
                put("param", "$gcode\n")
            })
        }.toString()
        return publishToPrinter(command)
    }

    private suspend fun publishToPrinter(jsonPayload: String): OperationResult<Unit> {
        val deviceId = credentialsStore.getToken(KEY_DEVICE_ID)
            ?: return OperationResult.Error("Nie je nakonfigurovaná žiadna tlačiareň.")
        return mqttClient.publish("device/$deviceId/request", jsonPayload)
    }

    private fun percentToPwm(percent: Int): Int = (percent.coerceIn(0, 100) * 255) / 100
    private fun nextSeqId(): String = sequenceCounter.getAndIncrement().toString()

    companion object {
        private const val KEY_ACCESS_TOKEN = "bambu_access_token"
        private const val KEY_REFRESH_TOKEN = "bambu_refresh_token"
        private const val KEY_USER_UID = "bambu_user_uid"
        private const val KEY_DEVICE_ID = "bambu_device_id"
        private const val KEY_DEVICE_NAME = "bambu_device_name"
    }
}
