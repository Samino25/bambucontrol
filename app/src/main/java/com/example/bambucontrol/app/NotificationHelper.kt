package com.example.bambucontrol.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.bambucontrol.core.PrinterError
import java.util.Locale

/**
 * Správca notifikačných kanálov a slovenských upozornení pre udalosti tlače aj vypnutia zásuvky.
 */
class NotificationHelper(
    private val context: Context
) {
    fun createChannels() {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val monitorChannel = NotificationChannel(
            CHANNEL_MONITOR,
            "Sledovanie tlače na pozadí",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Tichá notifikácia počas aktívnej tlače (10-sekundový zber dát)."
        }

        val alertsChannel = NotificationChannel(
            CHANNEL_ALERTS,
            "Udalosti tlače a vypnutia",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Dokončenie tlače, vypnutie zásuvky Tapo P110 a chyby z Bambu Wiki."
        }

        manager.createNotificationChannel(monitorChannel)
        manager.createNotificationChannel(alertsChannel)
    }

    fun buildForegroundNotification(contentText: String): Notification {
        val openAppIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(context, CHANNEL_MONITOR)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("PrintControl – sledovanie aktívne")
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent)
            .build()
    }

    fun updateForegroundNotification(contentText: String) {
        if (!hasNotificationPermission()) return
        NotificationManagerCompat.from(context).notify(
            FOREGROUND_NOTIFICATION_ID,
            buildForegroundNotification(contentText)
        )
    }

    fun notifyPrintFinished(fileName: String) {
        sendAlert(
            id = 2001,
            title = "Tlač dokončená",
            body = "Úloha ${fileName.ifBlank { "na P2S" }} skončila. Sledujem pokles príkonu pre vypnutie zásuvky."
        )
    }

    fun notifyPlugAutoOff(lastWatts: Double, printCostEur: Double) {
        val body = String.format(
            Locale.US,
            "Zásuvka Tapo P110 bola automaticky vypnutá (%.1f W). Odhadovaná cena tlače: %.2f €.",
            lastWatts,
            printCostEur
        )
        sendAlert(id = 2002, title = "Tlačiareň bezpečne vypnutá", body = body)
    }

    fun notifyPrinterErrors(errors: List<PrinterError>) {
        val primary = errors.firstOrNull() ?: return
        val wikiIntent = PendingIntent.getActivity(
            context,
            2003,
            Intent(Intent.ACTION_VIEW, Uri.parse(primary.wikiUrl)),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        sendAlert(
            id = 2003,
            title = "Chyba P2S: ${primary.title}",
            body = "${primary.hmsCode} – ${primary.description}",
            contentIntent = wikiIntent
        )
    }

    fun notifyConnectionLost(deviceLabel: String) {
        sendAlert(
            id = 2004,
            title = "Strata spojenia",
            body = "Nepodarilo sa spojiť so zariadením $deviceLabel cez Cloud API."
        )
    }

    private fun sendAlert(
        id: Int,
        title: String,
        body: String,
        contentIntent: PendingIntent? = null
    ) {
        if (!hasNotificationPermission()) return

        val defaultIntent = contentIntent ?: PendingIntent.getActivity(
            context,
            id,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(defaultIntent)
            .build()

        NotificationManagerCompat.from(context).notify(id, notification)
    }

    private fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    companion object {
        const val FOREGROUND_NOTIFICATION_ID = 1001
        private const val CHANNEL_MONITOR = "bambucontrol_monitor_channel"
        private const val CHANNEL_ALERTS = "bambucontrol_alerts_channel"
    }
}
