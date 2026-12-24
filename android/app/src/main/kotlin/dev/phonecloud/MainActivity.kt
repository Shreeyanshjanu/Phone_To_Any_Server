package dev.phonecloud

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import dagger.hilt.android.AndroidEntryPoint
import dev.phonecloud.ui.MainViewModel
import dev.phonecloud.ui.PhoneCloudApp
import dev.phonecloud.ui.PhoneCloudTheme

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Worker service works either way; notification shows if granted. */ }

    private val importProjectLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importProject(uri)
        }
    }

    private val importCsvLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importCsv(uri)
        }
    }

    private val exportCsvLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            viewModel.exportCsv(uri)
        }
    }

    private val exportAllLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) {
            viewModel.exportAllData(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PhoneCloudTheme {
                PhoneCloudApp(
                    viewModel = viewModel,
                    onPickProjectFile = {
                        importProjectLauncher.launch(
                            arrayOf(
                                "application/zip",
                                "application/x-zip-compressed",
                                "text/x-python",
                                "text/html",
                                "text/plain",
                                "application/octet-stream"
                            )
                        )
                    },
                    onPickCsvImport = {
                        importCsvLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain"))
                    },
                    onPickCsvExport = {
                        exportCsvLauncher.launch("result.csv")
                    },
                    onPickExportAll = {
                        val name = viewModel.state.value.selectedProject?.title
                            ?.replace(Regex("[^A-Za-z0-9_-]+"), "_")?.trim('_')?.ifEmpty { null } ?: "project"
                        exportAllLauncher.launch("${name}_database_export.zip")
                    },
                    onRequestNotificationsIfNeeded = ::requestNotificationPermissionIfNeeded
                )
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
