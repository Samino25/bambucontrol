package com.example.bambucontrol.app

import android.content.Context
import com.example.bambucontrol.bambulab.BambuCloudApi
import com.example.bambucontrol.bambulab.BambuCloudRepository
import com.example.bambucontrol.cloud.CloudHttpClient
import com.example.bambucontrol.cloud.CloudMqttClient
import com.example.bambucontrol.cloud.EncryptedCredentialsStore
import com.example.bambucontrol.core.AutoShutoffEngine
import com.example.bambucontrol.core.BambuRepository
import com.example.bambucontrol.core.CredentialsStore
import com.example.bambucontrol.core.SettingsBackupManager
import com.example.bambucontrol.core.SettingsStore
import com.example.bambucontrol.core.SqliteTelemetryRepository
import com.example.bambucontrol.core.TapoRepository
import com.example.bambucontrol.core.TelemetryRepository
import com.example.bambucontrol.tapo.TapoCloudApi
import com.example.bambucontrol.tapo.TapoCloudRepository
import com.example.bambucontrol.ui.PrintControlViewModel

/**
 * Čistý manuálny DI kontajner – jediné miesto, kde sa spájajú všetky oddelené balíky.
 * Žiadny Koin ani Hilt, nulová réžia pri builde.
 */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    // 1. Balík cloud
    val httpClient = CloudHttpClient()
    val mqttClient = CloudMqttClient()
    val credentialsStore: CredentialsStore = EncryptedCredentialsStore(appContext)

    // 2. Balík core (SQLite, nastavenia, záloha)
    val telemetryRepository: TelemetryRepository = SqliteTelemetryRepository(appContext)
    val settingsStore: SettingsStore = SharedPrefsSettingsStore(appContext)
    val backupManager = SettingsBackupManager(settingsStore)

    // 3. Balík bambulab (úplne nezávislý od tapo)
    private val bambuApi = BambuCloudApi(httpClient)
    val bambuRepository: BambuRepository = BambuCloudRepository(
        context = appContext,
        api = bambuApi,
        mqttClient = mqttClient,
        credentialsStore = credentialsStore
    )

    // 4. Balík tapo (úplne nezávislý od bambulab)
    private val tapoApi = TapoCloudApi(httpClient)
    val tapoRepository: TapoRepository = TapoCloudRepository(
        api = tapoApi,
        credentialsStore = credentialsStore
    )

    // 5. Automatizačné jadro a notifikácie
    val autoShutoffEngine = AutoShutoffEngine(
        bambuRepository = bambuRepository,
        tapoRepository = tapoRepository,
        telemetryRepository = telemetryRepository,
        settingsStore = settingsStore
    )
    val notificationHelper = NotificationHelper(appContext)

    fun createViewModel(): PrintControlViewModel {
        return PrintControlViewModel(
            bambuRepository = bambuRepository,
            tapoRepository = tapoRepository,
            telemetryRepository = telemetryRepository,
            settingsStore = settingsStore,
            autoShutoffEngine = autoShutoffEngine,
            backupManager = backupManager
        )
    }
}
