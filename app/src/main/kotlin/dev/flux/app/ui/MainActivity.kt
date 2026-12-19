package dev.flux.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.flux.app.ui.screens.DiagnosticsScreen
import dev.flux.app.ui.screens.DownloadsScreen
import dev.flux.app.ui.screens.SettingsScreen
import dev.flux.app.ui.theme.FluxColors
import dev.flux.app.ui.theme.FluxTheme

class MainActivity : ComponentActivity() {
    private val viewModel: FluxViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleShareIntent(intent)

        setContent {
            FluxTheme {
                FluxRootScaffold(
                    viewModel = viewModel,
                    onOpenUri = { uriString ->
                        runCatching {
                            val openIntent = Intent(Intent.ACTION_VIEW, Uri.parse(uriString))
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            startActivity(openIntent)
                        }
                    },
                    onShareUri = { uriString, mime ->
                        runCatching {
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = mime ?: "*/*"
                                putExtra(Intent.EXTRA_STREAM, Uri.parse(uriString))
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            startActivity(Intent.createChooser(shareIntent, "Share downloaded file"))
                        }
                    },
                    onShareText = { label, text ->
                        runCatching {
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "application/json"
                                putExtra(Intent.EXTRA_SUBJECT, label)
                                putExtra(Intent.EXTRA_TEXT, text)
                            }
                            startActivity(Intent.createChooser(shareIntent, label))
                        }
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShareIntent(intent)
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val shared = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
            val urlMatch = Regex("""https?://\S+""").find(shared)?.value ?: return
            viewModel.enqueueUrl(urlMatch)
        }
    }
}

@Composable
private fun FluxRootScaffold(
    viewModel: FluxViewModel,
    onOpenUri: (String) -> Unit,
    onShareUri: (String, String?) -> Unit,
    onShareText: (String, String) -> Unit
) {
    val context = LocalContext.current
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val benchmarks by viewModel.benchmarks.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            viewModel.updateCustomDestination(uri.toString())
        }
    }

    Scaffold(
        containerColor = FluxColors.Background,
        bottomBar = {
            NavigationBar(containerColor = FluxColors.Card) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Outlined.Download, contentDescription = "Downloads") },
                    label = { Text("Downloads") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Outlined.Settings, contentDescription = "Settings") },
                    label = { Text("Settings") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Outlined.Speed, contentDescription = "Diagnostics") },
                    label = { Text("Diagnostics") }
                )
            }
        }
    ) { padding ->
        when (selectedTab) {
            0 -> DownloadsScreen(
                modifier = Modifier.padding(padding),
                tasks = tasks,
                statusBanner = statusBanner,
                onEnqueue = viewModel::enqueueUrl,
                onEnqueueBatch = viewModel::enqueueBatch,
                onPause = viewModel::pause,
                onResume = viewModel::resume,
                onRetry = viewModel::retry,
                onCancel = viewModel::cancel,
                onRemove = viewModel::removeRecord,
                onOpen = onOpenUri,
                onShare = onShareUri,
                onDismissBanner = viewModel::clearBanner
            )
            1 -> SettingsScreen(
                modifier = Modifier.padding(padding),
                settings = settings,
                onAdaptiveMode = viewModel::updateAdaptiveMode,
                onMaxSimultaneous = viewModel::updateMaxSimultaneous,
                onPickFolder = { folderPickerLauncher.launch(null) },
                onClearFolder = { viewModel.updateCustomDestination(null) },
                onWifiOnly = viewModel::updateWifiOnly,
                onSpeedLimitKbps = viewModel::updateSpeedLimitKbps,
                onAutoRetry = viewModel::updateAutoRetry,
                onNotifications = viewModel::updateNotifications,
                onLearning = viewModel::updateLearning,
                onResetProfiles = viewModel::resetLearnedProfiles
            )
            2 -> DiagnosticsScreen(
                modifier = Modifier.padding(padding),
                tasks = tasks,
                benchmarks = benchmarks,
                onExportReport = {
                    onShareText("Flux Engine Diagnostic Report", viewModel.buildRedactedDiagnosticReport())
                }
            )
        }
    }
}
