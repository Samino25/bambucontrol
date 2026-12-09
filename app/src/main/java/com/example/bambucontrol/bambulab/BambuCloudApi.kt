package com.example.bambucontrol.bambulab

import com.example.bambucontrol.cloud.CloudHttpClient
import com.example.bambucontrol.core.OperationResult
import org.json.JSONObject
import java.net.URLEncoder

/**
 * Výsledok prihlásenia do Bambu Cloud účtu.
 */
data class BambuLoginResult(
    val accessToken: String,
    val refreshToken: String?,
    val uid: String
)

/**
 * Spárovaná tlačiareň v používateľskom Bambu účte.
 */
data class BambuBoundDevice(
    val deviceId: String,
    val name: String,
    val model: String
)

/**
 * REST klient pre Bambu Lab Cloud (prihlásenie s 2FA, zoznam tlačiarní, HMS Wiki a upload .3mf).
 */
class BambuCloudApi(
    private val httpClient: CloudHttpClient
) {
    /**
     * Jednorazové prihlásenie do Bambu Cloud.
     * Ak server vyžaduje e-mailový 2FA kód, vráti jasnú výzvu na jeho zadanie.
     */
    suspend fun login(
        email: String,
        password: String,
        verificationCode: String? = null
    ): OperationResult<BambuLoginResult> {
        val payload = JSONObject().apply {
            put("account", email.trim())
            put("password", password)
            if (!verificationCode.isNullOrBlank()) {
                put("code", verificationCode.trim())
            }
        }.toString()

        val response = httpClient.postJson(
            url = "$BASE_API_URL/v1/user-service/user/login",
            jsonBody = payload,
            headers = defaultHeaders()
        )

        if (!response.isSuccessful) {
            return OperationResult.Error("Prihlásenie do Bambu Cloud zlyhalo (HTTP ${response.statusCode}).")
        }

        return try {
            val root = JSONObject(response.body)
            val loginType = root.optStringSafe("loginType")

            if (loginType == "verifyCode" || (root.has("tfaKey") && !root.isNull("tfaKey"))) {
                return OperationResult.Error(
                    "Bambu Lab poslal 6-miestny overovací kód na e-mail. Zadaj ho do poľa pre 2FA kód a potvrď znova."
                )
            }

            val accessToken = root.optStringSafe("accessToken")
                ?: return OperationResult.Error("Server nevrátil platný token. Skontroluj e-mail a heslo.")
            val refreshToken = root.optStringSafe("refreshToken")

            val uid = fetchUserUid(accessToken)
                ?: return OperationResult.Error("Prihlásenie prebehlo, ale nepodarilo sa načítať UID účtu.")

            OperationResult.Success(
                BambuLoginResult(
                    accessToken = accessToken,
                    refreshToken = refreshToken,
                    uid = uid
                )
            )
        } catch (e: Exception) {
            OperationResult.Error("Chyba pri spracovaní odpovede z Bambu Cloud.", e)
        }
    }

    /** Načíta spárované tlačiarne v účte (pre automatické nájdenie P2S). */
    suspend fun fetchBoundDevices(accessToken: String): OperationResult<List<BambuBoundDevice>> {
        val response = httpClient.get(
            url = "$BASE_API_URL/v1/iot-service/api/user/bind",
            headers = authHeaders(accessToken)
        )

        if (!response.isSuccessful) {
            return OperationResult.Error("Nepodarilo sa načítať zoznam tlačiarní (HTTP ${response.statusCode}).")
        }

        return try {
            val root = JSONObject(response.body)
            val devicesArray = root.optJSONArray("devices") ?: return OperationResult.Success(emptyList())
            val result = mutableListOf<BambuBoundDevice>()

            for (i in 0 until devicesArray.length()) {
                val obj = devicesArray.optJSONObject(i) ?: continue
                val devId = obj.optStringSafe("dev_id") ?: continue
                val name = obj.optStringSafe("name") ?: "Bambu Lab P2S"
                val model = obj.optStringSafe("dev_product_name")
                    ?: obj.optStringSafe("dev_model_name")
                    ?: "P2S"
                result.add(BambuBoundDevice(deviceId = devId, name = name, model = model))
            }

            OperationResult.Success(result)
        } catch (e: Exception) {
            OperationResult.Error("Nepodarilo sa spracovať zoznam tlačiarní.", e)
        }
    }

    /** Stiahne oficiálny online katalóg HMS chýb Bambu Lab (rovnaké dáta ako Bambu Wiki). */
    suspend fun fetchOfficialHmsCatalog(): Map<String, String> {
        val response = httpClient.get(
            url = HMS_CATALOG_URL,
            headers = defaultHeaders()
        )
        if (!response.isSuccessful) return emptyMap()

        return try {
            val root = JSONObject(response.body)
            val data = root.optJSONObject("data") ?: return emptyMap()
            val catalog = mutableMapOf<String, String>()

            listOf("device_hms", "device_error").forEach { section ->
                val enArray = data.optJSONObject(section)?.optJSONArray("en") ?: return@forEach
                for (i in 0 until enArray.length()) {
                    val item = enArray.optJSONObject(i) ?: continue
                    val rawCode = item.optStringSafe("ecode")
                    val intro = item.optStringSafe("intro")
                    if (!rawCode.isNullOrBlank() && !intro.isNullOrBlank()) {
                        catalog[normalizeHmsCode(rawCode)] = intro
                    }
                }
            }
            catalog
        } catch (_: Exception) {
            emptyMap()
        }
    }

    /** Nahrá už naslicovaný .gcode.3mf súbor na Bambu Cloud a vráti jeho URL na spustenie. */
    suspend fun uploadSlicedFile(
        accessToken: String,
        fileName: String,
        fileBytes: ByteArray
    ): OperationResult<String> {
        val encodedName = URLEncoder.encode(fileName, "UTF-8")
        val metaResponse = httpClient.get(
            url = "$BASE_API_URL/v1/iot-service/api/user/upload?filename=$encodedName",
            headers = authHeaders(accessToken)
        )

        if (!metaResponse.isSuccessful) {
            return OperationResult.Error(
                "Cloud nevrátil cieľovú adresu pre nahratie súboru (HTTP ${metaResponse.statusCode})."
            )
        }

        return try {
            val root = JSONObject(metaResponse.body)
            val uploadUrl = root.optStringSafe("upload_url")
                ?: return OperationResult.Error("Chýba upload_url v odpovedi Bambu Cloud.")
            val downloadUrl = root.optStringSafe("download_url") ?: uploadUrl

            val uploadResp = httpClient.putBytes(url = uploadUrl, data = fileBytes)
            if (!uploadResp.isSuccessful) {
                return OperationResult.Error("Nahratie .3mf súboru zlyhalo (HTTP ${uploadResp.statusCode}).")
            }

            OperationResult.Success(downloadUrl)
        } catch (e: Exception) {
            OperationResult.Error("Chyba pri nahrávaní súboru na Bambu Cloud.", e)
        }
    }

    private suspend fun fetchUserUid(accessToken: String): String? {
        val response = httpClient.get(
            url = "$BASE_API_URL/v1/design-user-service/my/preference",
            headers = authHeaders(accessToken)
        )
        if (!response.isSuccessful) return null

        return try {
            val root = JSONObject(response.body)
            root.optStringSafe("uid")
        } catch (_: Exception) {
            null
        }
    }

    private fun JSONObject.optStringSafe(key: String): String? {
        if (!has(key) || isNull(key)) return null
        val value = optString(key, "")
        return value.ifBlank { null }
    }

    private fun defaultHeaders(): Map<String, String> = mapOf(
        "User-Agent" to "BambuControl-Android/1.0",
        "Accept" to "application/json"
    )

    private fun authHeaders(accessToken: String): Map<String, String> = defaultHeaders() + mapOf(
        "Authorization" to "Bearer $accessToken"
    )

    companion object {
        const val BASE_API_URL = "https://api.bambulab.com"
        const val MQTT_BROKER_URL = "ssl://us.mqtt.bambulab.com:8883"
        private const val HMS_CATALOG_URL = "https://e.bambulab.com/query.php?lang=en"

        /** Zjednotí formát HMS kódu na XXXX_XXXX_XXXX_XXXX. */
        fun normalizeHmsCode(raw: String): String {
            val clean = raw.replace("_", "").replace("-", "").uppercase()
            return if (clean.length == 16) clean.chunked(4).joinToString("_") else raw.uppercase()
        }
    }
}
