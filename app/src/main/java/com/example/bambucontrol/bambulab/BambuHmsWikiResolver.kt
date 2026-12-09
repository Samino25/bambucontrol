package com.example.bambucontrol.bambulab

import com.example.bambucontrol.core.PrinterError
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Prekladá HMS kódy chýb z P2S a AMS 2 Pro na zrozumiteľný popis z Bambu Wiki.
 * Kombinuje vstavané slovenské popisy najčastejších chýb s online databázou Bambu Lab.
 */
class BambuHmsWikiResolver(
    private val api: BambuCloudApi
) {
    private val mutex = Mutex()
    private var onlineCatalogCache: Map<String, String>? = null

    suspend fun resolveAll(hmsCodes: List<String>): List<PrinterError> {
        if (hmsCodes.isEmpty()) return emptyList()

        val remoteCatalog = getOrFetchCatalog()

        return hmsCodes.distinct().map { rawCode ->
            val code = BambuCloudApi.normalizeHmsCode(rawCode)
            val wikiUrl = "https://wiki.bambulab.com/en/x1/troubleshooting/hmscode/${code.replace("_", "")}"
            val severity = inferSeverity(code)

            val localMatch = COMMON_SK_ERRORS[code]
            if (localMatch != null) {
                PrinterError(
                    hmsCode = code,
                    severity = severity,
                    title = localMatch.first,
                    description = localMatch.second,
                    wikiUrl = wikiUrl
                )
            } else {
                val officialIntro = remoteCatalog[code]
                PrinterError(
                    hmsCode = code,
                    severity = severity,
                    title = "HMS chyba $code",
                    description = officialIntro
                        ?: "Neznámy kód chyby. Otvor odkaz na Bambu Wiki pre presný návod na opravu.",
                    wikiUrl = wikiUrl
                )
            }
        }
    }

    private suspend fun getOrFetchCatalog(): Map<String, String> = mutex.withLock {
        onlineCatalogCache ?: api.fetchOfficialHmsCatalog().also { fetched ->
            if (fetched.isNotEmpty()) onlineCatalogCache = fetched
        }
    }

    private fun inferSeverity(code: String): String {
        return when {
            code.startsWith("0300") || code.startsWith("0500") -> "Kritická"
            code.startsWith("0700") || code.startsWith("1200") -> "AMS / Filament"
            else -> "Upozornenie"
        }
    }

    companion object {
        private val COMMON_SK_ERRORS: Map<String, Pair<String, String>> = mapOf(
            "0700_2000_0002_0001" to (
                    "AMS: Filament sa minul alebo zlomil" to
                            "V aktívnom slote AMS 2 Pro chýba filament. Vlož novú cievku alebo vyber zlomený kus z PTFE hadičky."
                    ),
            "0700_2000_0002_0003" to (
                    "AMS: Nepodarilo sa zaviesť filament do extrudéra" to
                            "Struna narazila na odpor cestou do hlavy. Skontroluj ohyb PTFE trubičky a koniec filamentu."
                    ),
            "0700_2000_0002_0004" to (
                    "AMS: Nepodarilo sa vytiahnuť filament" to
                            "Motor AMS 2 Pro nedokázal navinúť filament späť na cievku. Skontroluj, či nie je cievka zamotaná."
                    ),
            "07FF_2000_0002_0002" to (
                    "AMS: Preťaženie motora cievky" to
                            "Cievka sa neotáča voľne na valčekoch AMS 2 Pro alebo je filament zakliesnený."
                    ),
            "0300_0100_0001_0001" to (
                    "Abnormálna teplota podložky" to
                            "Senzor vyhrievanej podložky hlási chybu ohrevu. Skontroluj konektor podložky."
                    ),
            "0300_0200_0001_0001" to (
                    "Abnormálna teplota trysky (Hotend)" to
                            "Hotend sa nezohrieva podľa plánu alebo je prerušený termistor. Skontroluj zapojenie hotendu."
                    ),
            "0300_0D00_0001_000B" to (
                    "Predný kryt hlavy spadol" to
                            "Magnetický predný kryt tlačovej hlavy nie je nasadený. Nasaď ho späť a obnov tlač."
                    ),
            "0300_4000_0002_0001" to (
                    "Zaseknutá rezačka filamentu" to
                            "Páčka rezačky na boku tlačovej hlavy sa nevrátila do východiskovej polohy."
                    )
        )
    }
}
