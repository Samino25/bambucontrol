package com.example.bambucontrol.app

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.bambucontrol.core.AutomationEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Ľahká služba na pozadí bez vytvárania UI.
 * Beží IBA počas zapnutej zásuvky, každých 10 sekúnd ukladá dáta do SQLite
 * a po automatickom vypnutí Tapo P110 sa sama ukončí (0 % spotreba batérie v pokoji).
 */
class PrintMonitorService : Service() {

    private val container: AppContainer
        get() = (application as BambuControlApplication).container

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pollingJob: Job? = null
    private var eventsJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelfCleanly()
            return START_NOT_STICKY
        }

        val notification = container.notificationHelper.buildForegroundNotification(
            "Pripájam Bambu P2S a Tapo P110..."
        )
        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(
            this,
            NotificationHelper.FOREGROUND_NOTIFICATION_ID,
            notification,
            serviceType
        )

        startEventCollector()
        startPollingLoop()
        return START_STICKY
    }

    private fun startEventCollector() {
        if (eventsJob != null) return
        eventsJob = serviceScope.launch {
            container.autoShutoffEngine.events.collect { event ->
                val cfg = container.settingsStore.settings.value.notifications
                when (event) {
                    is AutomationEvent.PrintFinished -> {
                        if (cfg.notifyOnPrintFinished) {
                            container.notificationHelper.notifyPrintFinished(event.fileName)
                        }
                    }
                    is AutomationEvent.PrinterErrorDetected -> {
                        if (cfg.notifyOnPrinterError) {
                            container.notificationHelper.notifyPrinterErrors(event.errors)
                        }
                    }
                    is AutomationEvent.PlugAutoTurnedOff -> {
                        if (cfg.notifyOnPlugAutoOff) {
                            container.notificationHelper.notifyPlugAutoOff(event.lastWatts, event.printCostEur)
                        }
                    }
                    is AutomationEvent.ConnectionLost -> {
                        if (cfg.notifyOnConnectionLost) {
                            container.notificationHelper.notifyConnectionLost(event.deviceLabel)
                        }
                    }
                }
            }
        }
    }

    private fun startPollingLoop() {
        if (pollingJob?.isActive == true) return
        pollingJob = serviceScope.launch {
            // Premazanie záznamov starších než 30 dní
            val thirtyDaysAgo = System.currentTimeMillis() - (30L * 24L * 60L * 60L * 1000L)
            container.telemetryRepository.pruneOlderThan(thirtyDaysAgo)

            while (isActive) {
                container.autoShutoffEngine.executeMonitoringTick()

                val printer = container.bambuRepository.printerState.value
                val plug = container.tapoRepository.plugState.value
                val watch = container.autoShutoffEngine.watchState.value

                val summary = String.format(
                    Locale.US,
                    "P2S: %d%% • %.1f W • Tryska %d°C",
                    printer.progressPercent,
                    plug.currentPowerWatts,
                    printer.nozzleTemp.toInt()
                )
                container.notificationHelper.updateForegroundNotification(summary)

                if (watch.shouldStopBackgroundService) {
                    stopSelfCleanly()
                    break
                }

                val intervalMs = container.settingsStore.settings.value.pollingIntervalSeconds
                    .coerceAtLeast(5) * 1000L
                delay(intervalMs)
            }
        }
    }

    private fun stopSelfCleanly() {
        pollingJob?.cancel()
        eventsJob?.cancel()
        serviceScope.launch { container.bambuRepository.disconnect() }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    companion object {
        private const val ACTION_START = "com.example.bambucontrol.action.START_MONITOR"
        private const val ACTION_STOP = "com.example.bambucontrol.action.STOP_MONITOR"

        fun start(context: Context) {
            val intent = Intent(context, PrintMonitorService::class.java).setAction(ACTION_START)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, PrintMonitorService::class.java).setAction(ACTION_STOP)
            context.startService(intent)
        }
    }
}
