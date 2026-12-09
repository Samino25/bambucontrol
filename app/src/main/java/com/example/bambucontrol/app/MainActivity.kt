package com.example.bambucontrol.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.bambucontrol.ui.PlatformActions
import com.example.bambucontrol.ui.PrintControlRoot
import com.example.bambucontrol.ui.PrintControlViewModel

/**
 * Hlavná aktivita – prepája balík ui so systémovými službami Androidu
 * (výber .gcode.3mf z mobilu/Drive, JSON export/import, Samsung batéria a 10s služba).
 */
class MainActivity : ComponentActivity() {

    private lateinit var viewModel: PrintControlViewModel

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Používateľ povolil alebo zamietol notifikácie */ }

    private val pickPrintFileLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val fileName = resolveDisplayName(uri) ?: "model.gcode.3mf"
            viewModel.startRemotePrintFile(
                uriString = uri.toString(),
                fileName = fileName,
                useAms = true
            )
        }
    }

    private val exportBackupLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            val jsonText = viewModel.generateBackupJson()
            contentResolver.openOutputStream(uri)?.use { out ->
                out.write(jsonText.toByteArray(Charsets.UTF_8))
            }
        }
    }

    private val importBackupLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val raw = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            if (!raw.isNullOrBlank()) {
                viewModel.importBackupJson(raw)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val container = (application as BambuControlApplication).container
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return container.createViewModel() as T
            }
        }
        viewModel = ViewModelProvider(this, factory)[PrintControlViewModel::class.java]

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        val platformActions = PlatformActions(
            onOpenExternalApp = ::openExternalApp,
            onOpenUrl = ::openUrl,
            onPickPrintFile = { pickPrintFileLauncher.launch(arrayOf("*/*")) },
            onExportBackup = { exportBackupLauncher.launch("printcontrol_zaloha.json") },
            onImportBackup = { importBackupLauncher.launch(arrayOf("application/json", "*/*")) },
            onRequestBatteryExemption = ::requestSamsungBatteryExemption,
            onMonitoringServiceToggle = { shouldRun ->
                if (shouldRun) PrintMonitorService.start(this) else PrintMonitorService.stop(this)
            }
        )

        setContent {
            PrintControlRoot(
                viewModel = viewModel,
                actions = platformActions
            )
        }
    }

    private fun openExternalApp(packageName: String, fallbackUrl: String) {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        if (launchIntent != null) {
            startActivity(launchIntent)
        } else {
            openUrl(fallbackUrl)
        }
    }

    private fun openUrl(url: String) {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }

    @SuppressLint("BatteryLife")
    private fun requestSamsungBatteryExemption() {
        val pm = getSystemService(PowerManager::class.java) ?: return
        if (!pm.isIgnoringBatteryOptimizations(packageName)) {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:$packageName")
            }
            startActivity(intent)
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }
}
