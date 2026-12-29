package com.example

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.AltRoute
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.AppTab
import com.example.data.ConnectionStatus
import com.example.ui.PulseViewModel
import com.example.ui.components.AddConfigDialog
import com.example.ui.components.BackupJsonDialog
import com.example.ui.components.LogsSheetDialog
import com.example.ui.components.QrScannerDialog
import com.example.ui.components.ServerPickerSheet
import com.example.ui.components.XrayJsonDialog
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.RoutingScreen
import com.example.ui.screens.ServersScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.PulseTheme
import com.example.ui.theme.PulseXrayTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: PulseViewModel = viewModel()
            val state by viewModel.uiState.collectAsStateWithLifecycle()

            PulseXrayTheme(
                darkTheme = state.settings.darkTheme,
                palette = state.settings.palette,
            ) {
                PulseXrayApp(viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun PulseXrayApp(viewModel: PulseViewModel) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var backupDialogMode by remember { mutableStateOf<String?>(null) } // "export" | "import" | null
    var exportedJson by remember { mutableStateOf("") }
    var logsDialogOpen by remember { mutableStateOf(false) }

    // VPN permission launcher
    val vpnPrepareLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.startRealVpnService()
        } else {
            viewModel.onVpnPermissionDenied()
        }
    }

    val requestVpnStart: () -> Unit = remember(context) {
        {
            val prepareIntent = VpnService.prepare(context)
            if (prepareIntent != null) {
                vpnPrepareLauncher.launch(prepareIntent)
            } else {
                viewModel.startRealVpnService()
            }
        }
    }

    // Android 13+ notification permission launcher (for foreground VPN notification)
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ ->
        requestVpnStart()
    }

    val onToggleConnection: () -> Unit = {
        when (state.connectionStatus) {
            ConnectionStatus.CONNECTED, ConnectionStatus.CONNECTING -> {
                viewModel.stopRealVpnService()
            }
            ConnectionStatus.DISCONNECTED, ConnectionStatus.ERROR -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED
                ) {
                    notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    requestVpnStart()
                }
            }
        }
    }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage ?: return@LaunchedEffect
        val isErrorMsg = msg.startsWith("Ошибка", ignoreCase = true) ||
            msg.startsWith("Некорректный", ignoreCase = true) ||
            state.connectionStatus == ConnectionStatus.ERROR
        snackbarHostState.showSnackbar(
            message = msg,
            duration = if (isErrorMsg) SnackbarDuration.Long else SnackbarDuration.Short,
        )
        viewModel.clearSnackbar()
    }

    if (state.activeTab != AppTab.HOME) {
        BackHandler { viewModel.selectTab(AppTab.HOME) }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState)
        },
        bottomBar = {
            NavigationBar(
                containerColor = PulseTheme.semantic.surfaceContainer,
                tonalElevation = 2.dp,
                windowInsets = WindowInsets.navigationBars,
            ) {
                AppTab.entries.forEach { tab ->
                    val selected = state.activeTab == tab
                    val icon = when (tab) {
                        AppTab.HOME -> if (selected) Icons.Rounded.Home else Icons.Outlined.Home
                        AppTab.SERVERS -> if (selected) Icons.Rounded.Dns else Icons.Outlined.Dns
                        AppTab.ROUTES -> if (selected) Icons.AutoMirrored.Rounded.AltRoute else Icons.AutoMirrored.Outlined.AltRoute
                        AppTab.SETTINGS -> if (selected) Icons.Rounded.Settings else Icons.Outlined.Settings
                    }
                    NavigationBarItem(
                        selected = selected,
                        onClick = { viewModel.selectTab(tab) },
                        icon = {
                            Icon(
                                imageVector = icon,
                                contentDescription = tab.labelRu,
                            )
                        },
                        label = {
                            Text(
                                text = tab.labelRu,
                                maxLines = 1,
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            selectedTextColor = MaterialTheme.colorScheme.onSurface,
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                        modifier = Modifier.testTag("nav_${tab.name.lowercase()}"),
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 520.dp),
            ) {
                AnimatedContent(
                    targetState = state.activeTab,
                    transitionSpec = {
                        (fadeIn(spring(stiffness = 380f, dampingRatio = 0.85f)) +
                            scaleIn(initialScale = 0.98f, animationSpec = spring(stiffness = 380f, dampingRatio = 0.82f)))
                            .togetherWith(fadeOut(spring(stiffness = 450f, dampingRatio = 0.9f)))
                    },
                    label = "tab_content",
                ) { tab ->
                    when (tab) {
                        AppTab.HOME -> DashboardScreen(
                            state = state,
                            onToggleConnection = onToggleConnection,
                            onOpenServerPicker = { viewModel.openServerPicker(true) },
                            onOpenQrScanner = { viewModel.openQrScanner(true) },
                            onToggleTheme = viewModel::toggleTheme,
                            onCyclePalette = viewModel::cyclePalette,
                            onRefreshIp = { viewModel.refreshOutgoingIp(silent = false) },
                            onSelectMode = viewModel::setRoutingMode,
                        )
                        AppTab.SERVERS -> ServersScreen(
                            state = state,
                            onSelectServer = { viewModel.selectServer(it, autoClosePicker = false) },
                            onToggleSubscription = viewModel::toggleSubscriptionExpanded,
                            onPingAll = viewModel::pingAllServers,
                            onOpenAddConfig = { viewModel.openAddConfig(true) },
                            onOpenJsonViewer = { viewModel.openJsonViewer(it) },
                            onDeleteServer = viewModel::deleteServer,
                            onDeleteSubscription = viewModel::deleteSubscription,
                            onClearDemoData = viewModel::clearDemoData,
                        )
                        AppTab.ROUTES -> RoutingScreen(
                            state = state,
                            onToggleBypassRu = viewModel::toggleBypassRu,
                            onToggleBlockAds = viewModel::toggleBlockAds,
                            onToggleBlockQuic = viewModel::toggleBlockQuic,
                            onToggleSmartDns = viewModel::toggleSmartDns,
                            onSelectDoh = viewModel::setDohProvider,
                            onSelectSplitMode = viewModel::setSplitTunnelMode,
                            onSearchChange = viewModel::updateSplitSearchQuery,
                            onToggleApp = viewModel::toggleSplitApp,
                            onAddCustomPackage = viewModel::addCustomSplitPackage,
                            onRemoveCustomPackage = viewModel::removeCustomSplitPackage,
                        )
                        AppTab.SETTINGS -> SettingsScreen(
                            state = state,
                            onUpdateLocalApiUrl = viewModel::updateLocalApiUrl,
                            onTogglePreferLocalApi = viewModel::togglePreferLocalApi,
                            onProbeBridge = { viewModel.probeLocalBridge(silent = false) },
                            onToggleTheme = viewModel::toggleTheme,
                            onSelectPalette = viewModel::selectPalette,
                            onToggleHaptic = viewModel::toggleHapticFeedback,
                            onToggleCompact = viewModel::toggleCompactCards,
                            onSelectUserAgent = viewModel::selectUserAgent,
                            onExportBackup = {
                                exportedJson = viewModel.exportBackupJson()
                                backupDialogMode = "export"
                            },
                            onOpenImportBackup = {
                                exportedJson = ""
                                backupDialogMode = "import"
                            },
                            onOpenLogs = { logsDialogOpen = true },
                        )
                    }
                }
            }
        }
    }

    if (state.serverPickerOpen) {
        ServerPickerSheet(
            servers = state.servers,
            activeServerId = state.activeServerId,
            onSelect = { viewModel.selectServer(it) },
            onDismiss = { viewModel.openServerPicker(false) },
        )
    }

    if (state.qrScannerOpen) {
        QrScannerDialog(
            onDismiss = { viewModel.openQrScanner(false) },
            onPasteConfig = { viewModel.importConfigInput(it) },
            onDemoScan = { viewModel.importDemoQrNode() },
        )
    }

    if (state.addConfigOpen) {
        AddConfigDialog(
            selectedUserAgent = state.settings.userAgentProfile,
            onSelectUserAgent = viewModel::selectUserAgent,
            onDismiss = { viewModel.openAddConfig(false) },
            onImport = { raw, sub -> viewModel.importConfigInput(raw, sub) },
        )
    }

    state.jsonViewerServer?.let { server ->
        XrayJsonDialog(
            server = server,
            routing = state.routing,
            onDismiss = { viewModel.openJsonViewer(null) },
            onCopied = {
                viewModel.triggerHaptic(false)
                viewModel.openJsonViewer(null)
            },
        )
    }

    when (backupDialogMode) {
        "export" -> BackupJsonDialog(
            isExport = true,
            initialJson = exportedJson,
            onDismiss = { backupDialogMode = null },
            onConfirmImport = {},
            onCopied = {
                viewModel.triggerHaptic(false)
                backupDialogMode = null
            },
        )
        "import" -> BackupJsonDialog(
            isExport = false,
            initialJson = "",
            onDismiss = { backupDialogMode = null },
            onConfirmImport = { raw ->
                if (viewModel.importBackupJson(raw)) {
                    backupDialogMode = null
                }
            },
            onCopied = {},
        )
    }

    if (logsDialogOpen) {
        LogsSheetDialog(onDismiss = { logsDialogOpen = false })
    }
}
