package com.example.ui

import android.app.Application
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppRepository
import com.example.data.AppRuleEntry
import com.example.data.AppSettings
import com.example.data.AppTab
import com.example.data.ConnectionStatus
import com.example.data.CoreMode
import com.example.data.DohProvider
import com.example.data.LocalBridgeClient
import com.example.data.PersistedAppState
import com.example.data.RoutingConfig
import com.example.data.RoutingMode
import com.example.data.ServerNode
import com.example.data.SplitTunnelMode
import com.example.data.SubscriptionGroup
import com.example.data.TrafficPoint
import com.example.data.UserAgentProfile
import com.example.data.XrayConfigTools
import com.example.ui.theme.AccentPalette
import com.example.vpn.CoreBinaryType
import com.example.vpn.PulseVpnService
import com.example.vpn.VpnTunnelRequest
import com.example.vpn.XrayConfigGenerator
import com.example.vpn.XrayEngineManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

data class PulseUiState(
    val activeTab: AppTab = AppTab.HOME,
    val subscriptions: List<SubscriptionGroup> = emptyList(),
    val servers: List<ServerNode> = emptyList(),
    val activeServerId: String? = null,
    val routing: RoutingConfig = RoutingConfig(),
    val settings: AppSettings = AppSettings(),
    val connectionStatus: ConnectionStatus = ConnectionStatus.DISCONNECTED,
    val coreMode: CoreMode = CoreMode.TUN_ONLY,
    val coreBinaryType: CoreBinaryType = CoreBinaryType.NONE,
    val vpnStatusDetail: String = "",
    val bridgeStatusMessage: String = "Локальный эндпоинт не подключен",
    val isProbingBridge: Boolean = false,
    val sessionSeconds: Long = 0L,
    val outgoingIp: String = "—",
    val ipCheckedViaProxy: Boolean = false,
    val isRefreshingIp: Boolean = false,
    val trafficHistory: List<TrafficPoint> = List(28) { TrafficPoint(0f, 0f) },
    val currentDownloadKbps: Float = 0f,
    val currentUploadKbps: Float = 0f,
    val sessionDownloadBytes: Long = 0L,
    val sessionUploadBytes: Long = 0L,
    val isPingingAll: Boolean = false,
    val pingProgress: Float = 0f,
    val serverPickerOpen: Boolean = false,
    val qrScannerOpen: Boolean = false,
    val addConfigOpen: Boolean = false,
    val jsonViewerServer: ServerNode? = null,
    val snackbarMessage: String? = null,
    val splitSearchQuery: String = "",
) {
    val activeServer: ServerNode?
        get() = servers.firstOrNull { it.id == activeServerId } ?: servers.firstOrNull()
}

class PulseViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = AppRepository(application)
    private val networkClient = LocalBridgeClient()
    private val engineInspector = XrayEngineManager(application)

    private val _uiState = MutableStateFlow(PulseUiState())
    val uiState: StateFlow<PulseUiState> = _uiState.asStateFlow()

    private var sessionTimerJob: Job? = null
    private var pingJob: Job? = null
    private var previousServiceStatus: ConnectionStatus = ConnectionStatus.DISCONNECTED
    private var previousErrorDetail: String = ""

    init {
        val loaded = repository.loadState()
        val detectedBinary = engineInspector.detectBinary()
        val initialCoreMode = when {
            loaded.settings.preferLocalApi -> CoreMode.LOCAL_API
            detectedBinary != CoreBinaryType.NONE -> CoreMode.EMBEDDED_CORE
            else -> CoreMode.TUN_ONLY
        }
        val detectedVersion = engineInspector.getCoreVersionString()
        val initialBridgeMessage = if (loaded.settings.preferLocalApi) {
            "Проверка локального эндпоинта..."
        } else {
            when (detectedBinary) {
                CoreBinaryType.NONE -> "Встроенное ядро не найдено (режим TUN)"
                else -> "Встроенное ядро активно (${detectedBinary.labelRu})"
            }
        }

        _uiState.update {
            it.copy(
                subscriptions = loaded.subscriptions,
                servers = loaded.servers,
                activeServerId = loaded.activeServerId,
                routing = loaded.routing,
                settings = loaded.settings.copy(xrayVersion = detectedVersion),
                coreBinaryType = detectedBinary,
                coreMode = initialCoreMode,
                bridgeStatusMessage = initialBridgeMessage,
            )
        }

        observeVpnService()
        refreshOutgoingIp(silent = true)

        if (loaded.settings.preferLocalApi) {
            probeLocalBridge(silent = true)
        }
    }

    private fun observeVpnService() {
        viewModelScope.launch {
            PulseVpnService.serviceState.collect { svc ->
                val resolvedCoreMode = when {
                    !_uiState.value.settings.preferLocalApi -> {
                        if (svc.coreBinaryType != CoreBinaryType.NONE || engineInspector.detectBinary() != CoreBinaryType.NONE) {
                            CoreMode.EMBEDDED_CORE
                        } else {
                            CoreMode.TUN_ONLY
                        }
                    }
                    _uiState.value.coreMode == CoreMode.LOCAL_API -> CoreMode.LOCAL_API
                    svc.coreBinaryType != CoreBinaryType.NONE -> CoreMode.EMBEDDED_CORE
                    else -> CoreMode.TUN_ONLY
                }

                _uiState.update { state ->
                    val nextHistory = if (svc.status == ConnectionStatus.CONNECTED) {
                        val last = state.trafficHistory.lastOrNull()
                        if (last?.downloadKbps != svc.rxKbps || last.uploadKbps != svc.txKbps || svc.rxKbps > 0f || svc.txKbps > 0f) {
                            state.trafficHistory.drop(1) + TrafficPoint(svc.rxKbps, svc.txKbps)
                        } else {
                            state.trafficHistory
                        }
                    } else {
                        List(28) { TrafficPoint(0f, 0f) }
                    }

                    state.copy(
                        connectionStatus = svc.status,
                        coreMode = resolvedCoreMode,
                        coreBinaryType = if (svc.coreBinaryType != CoreBinaryType.NONE) svc.coreBinaryType else state.coreBinaryType,
                        vpnStatusDetail = svc.statusDetailRu,
                        currentDownloadKbps = svc.rxKbps,
                        currentUploadKbps = svc.txKbps,
                        sessionDownloadBytes = svc.sessionRxBytes,
                        sessionUploadBytes = svc.sessionTxBytes,
                        trafficHistory = nextHistory,
                    )
                }

                // Manage real elapsed timer synced to connectedSinceElapsedMs
                if (svc.status == ConnectionStatus.CONNECTED && previousServiceStatus != ConnectionStatus.CONNECTED) {
                    previousErrorDetail = ""
                    startRealSessionTimer(svc.connectedSinceElapsedMs)
                    refreshOutgoingIp(silent = true)
                    if (svc.statusDetailRu.isNotBlank()) {
                        showToast(svc.statusDetailRu)
                    }
                } else if (svc.status != ConnectionStatus.CONNECTED && previousServiceStatus == ConnectionStatus.CONNECTED) {
                    sessionTimerJob?.cancel()
                    _uiState.update { it.copy(sessionSeconds = 0L) }
                    refreshOutgoingIp(silent = true)
                }

                if (svc.status == ConnectionStatus.ERROR &&
                    svc.statusDetailRu.isNotBlank() &&
                    (previousServiceStatus != ConnectionStatus.ERROR || svc.statusDetailRu != previousErrorDetail)
                ) {
                    previousErrorDetail = svc.statusDetailRu
                    showToast(svc.statusDetailRu)
                } else if (svc.status == ConnectionStatus.CONNECTING) {
                    previousErrorDetail = ""
                }
                previousServiceStatus = svc.status
            }
        }
    }

    private fun startRealSessionTimer(connectedSinceElapsedMs: Long) {
        sessionTimerJob?.cancel()
        val anchor = if (connectedSinceElapsedMs > 0L) connectedSinceElapsedMs else SystemClock.elapsedRealtime()
        sessionTimerJob = viewModelScope.launch {
            while (_uiState.value.connectionStatus == ConnectionStatus.CONNECTED) {
                val elapsedSec = ((SystemClock.elapsedRealtime() - anchor) / 1000L).coerceAtLeast(0L)
                _uiState.update { it.copy(sessionSeconds = elapsedSec) }
                delay(1000L)
            }
        }
    }

    private fun persist() {
        val s = _uiState.value
        repository.saveState(
            PersistedAppState(
                subscriptions = s.subscriptions,
                servers = s.servers,
                activeServerId = s.activeServerId,
                routing = s.routing,
                settings = s.settings,
            )
        )
    }

    fun triggerHaptic(heavy: Boolean = false) {
        if (!_uiState.value.settings.hapticFeedback) return
        val ctx = getApplication<Application>()
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                ctx.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                ctx.getSystemService(Vibrator::class.java)
            }
            if (vibrator?.hasVibrator() == true) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    vibrator.vibrate(
                        VibrationEffect.createPredefined(
                            if (heavy) VibrationEffect.EFFECT_CLICK else VibrationEffect.EFFECT_TICK
                        )
                    )
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(if (heavy) 24L else 12L)
                }
            }
        }
    }

    fun selectTab(tab: AppTab) {
        triggerHaptic(false)
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    private fun showToast(message: String) {
        _uiState.update { it.copy(snackbarMessage = message) }
    }

    /**
     * Called by Activity after VpnService.prepare(context) permission is granted.
     */
    fun startRealVpnService() {
        val state = _uiState.value
        val active = state.activeServer
        if (active == null) {
            _uiState.update {
                it.copy(
                    connectionStatus = ConnectionStatus.ERROR,
                    vpnStatusDetail = "Добавьте хотя бы один сервер",
                )
            }
            showToast("Добавьте хотя бы один сервер")
            return
        }

        val validationError = XrayConfigGenerator.validateServer(active)
        if (validationError != null) {
            _uiState.update {
                it.copy(
                    connectionStatus = ConnectionStatus.ERROR,
                    vpnStatusDetail = "Некорректный конфиг: $validationError",
                )
            }
            showToast("Некорректный конфиг: $validationError")
            return
        }

        triggerHaptic(heavy = true)
        val hasGeo = engineInspector.hasGeoAssets()
        val configJson = XrayConfigGenerator.generate(
            server = active,
            routing = state.routing,
            includeGeoRules = hasGeo,
        )

        // Never call http://127.0.0.1:9090 unless the Local API toggle is explicitly enabled
        if (state.settings.preferLocalApi) {
            viewModelScope.launch {
                val pushed = networkClient.sendConfig(state.settings.localApiUrl, configJson)
                _uiState.update {
                    it.copy(
                        bridgeStatusMessage = if (pushed) {
                            "Конфиг отправлен в локальный API"
                        } else {
                            "Локальный API недоступен"
                        },
                        coreMode = if (pushed) CoreMode.LOCAL_API else it.coreMode,
                    )
                }
            }
        }

        val request = VpnTunnelRequest(
            serverId = active.id,
            serverName = active.name,
            serverFlag = active.flagEmoji,
            configJson = configJson,
            dnsServerIp = XrayConfigGenerator.dnsBootstrapIp(state.routing.dohProvider),
            splitTunnelMode = state.routing.splitTunnelMode,
            splitPackages = state.routing.splitApps.filter { it.selected }.map { it.packageName },
        )
        PulseVpnService.start(getApplication(), request)
    }

    fun stopRealVpnService() {
        triggerHaptic(heavy = true)
        PulseVpnService.stop(getApplication())
    }

    fun onVpnPermissionDenied() {
        _uiState.update {
            it.copy(
                connectionStatus = ConnectionStatus.DISCONNECTED,
                vpnStatusDetail = "Разрешение на VPN отклонено",
            )
        }
        showToast("Для запуска туннеля нужно разрешение VPN")
    }

    /**
     * Queries real public outgoing IP through local Xray proxy (127.0.0.1:10808) when connected.
     */
    fun refreshOutgoingIp(silent: Boolean = false) {
        if (_uiState.value.isRefreshingIp) return
        if (!silent) triggerHaptic(false)
        val useProxy = _uiState.value.connectionStatus == ConnectionStatus.CONNECTED
        _uiState.update { it.copy(isRefreshingIp = true) }
        viewModelScope.launch {
            val result = networkClient.fetchPublicIp(preferLocalProxy = useProxy)
            result.onSuccess { ipResult ->
                _uiState.update {
                    it.copy(
                        outgoingIp = ipResult.ip,
                        ipCheckedViaProxy = ipResult.viaProxy,
                        isRefreshingIp = false,
                    )
                }
                if (!silent) {
                    val via = if (ipResult.viaProxy) "через Xray :10808" else "напрямую"
                    showToast("IP ($via): ${ipResult.ip}")
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isRefreshingIp = false) }
                if (!silent) showToast("Не удалось определить IP: ${err.message ?: "нет сети"}")
            }
        }
    }

    fun setRoutingMode(mode: RoutingMode) {
        triggerHaptic(false)
        _uiState.update { it.copy(routing = it.routing.copy(mode = mode)) }
        persist()
        if (_uiState.value.connectionStatus == ConnectionStatus.CONNECTED) {
            startRealVpnService()
        }
    }

    fun selectServer(serverId: String, autoClosePicker: Boolean = true) {
        triggerHaptic(true)
        val server = _uiState.value.servers.firstOrNull { it.id == serverId } ?: return
        val wasConnected = _uiState.value.connectionStatus == ConnectionStatus.CONNECTED
        _uiState.update {
            it.copy(
                activeServerId = serverId,
                serverPickerOpen = if (autoClosePicker) false else it.serverPickerOpen,
            )
        }
        persist()
        if (wasConnected) {
            startRealVpnService()
        } else {
            showToast("Выбрано: ${server.name}")
        }
    }

    fun toggleSubscriptionExpanded(subId: String) {
        triggerHaptic(false)
        _uiState.update { state ->
            state.copy(
                subscriptions = state.subscriptions.map {
                    if (it.id == subId) it.copy(isExpanded = !it.isExpanded) else it
                }
            )
        }
        persist()
    }

    fun deleteServer(serverId: String) {
        triggerHaptic(false)
        _uiState.update { state ->
            val updated = state.servers.filterNot { it.id == serverId }
            val nextActive = if (state.activeServerId == serverId) updated.firstOrNull()?.id else state.activeServerId
            state.copy(
                servers = updated,
                activeServerId = nextActive,
            )
        }
        persist()
        if (_uiState.value.servers.isEmpty() && _uiState.value.connectionStatus == ConnectionStatus.CONNECTED) {
            stopRealVpnService()
        }
        showToast("Сервер удален")
    }

    /**
     * Real TCP socket handshake ping to host:port (3000ms timeout) for every server node.
     */
    fun pingAllServers() {
        val snapshot = _uiState.value.servers
        if (_uiState.value.isPingingAll || snapshot.isEmpty()) return
        triggerHaptic(false)
        pingJob?.cancel()
        pingJob = viewModelScope.launch {
            val total = snapshot.size
            val completed = AtomicInteger(0)
            _uiState.update { it.copy(isPingingAll = true, pingProgress = 0f) }

            coroutineScope {
                snapshot.map { node ->
                    async {
                        val res = networkClient.tcpPing(node.address, node.port, timeoutMs = 3000)
                        val done = completed.incrementAndGet()
                        _uiState.update { state ->
                            state.copy(
                                servers = state.servers.map {
                                    if (it.id == node.id) {
                                        it.copy(pingMs = res.pingMs, isTimeout = res.isTimeout)
                                    } else {
                                        it
                                    }
                                },
                                pingProgress = done.toFloat() / total.toFloat(),
                            )
                        }
                    }
                }.awaitAll()
            }

            _uiState.update { it.copy(isPingingAll = false, pingProgress = 1f) }
            persist()
            val aliveCount = _uiState.value.servers.count { !it.isTimeout && it.pingMs != null }
            showToast("TCP-пинг завершен: доступно $aliveCount/$total")
        }
    }

    fun openServerPicker(open: Boolean) {
        triggerHaptic(false)
        _uiState.update { it.copy(serverPickerOpen = open) }
    }

    fun openQrScanner(open: Boolean) {
        triggerHaptic(false)
        _uiState.update { it.copy(qrScannerOpen = open) }
    }

    fun openAddConfig(open: Boolean) {
        triggerHaptic(false)
        _uiState.update { it.copy(addConfigOpen = open) }
    }

    fun openJsonViewer(server: ServerNode?) {
        triggerHaptic(false)
        _uiState.update { it.copy(jsonViewerServer = server) }
    }

    fun importConfigInput(rawInput: String, subscriptionName: String? = null) {
        val input = rawInput.trim()
        if (input.isEmpty()) {
            showToast("Поле ввода пусто")
            return
        }

        if (input.startsWith("http://") || input.startsWith("https://")) {
            fetchAndImportSubscriptionUrl(input, subscriptionName)
            return
        }

        val targetSubId = ensureSubscriptionForImport(subscriptionName)
        val parsed = XrayConfigTools.parseBulkInput(input, targetSubId)
        if (parsed.isEmpty()) {
            showToast("Не найдено корректных ссылок vless:// или Base64")
            return
        }

        _uiState.update { state ->
            state.copy(
                servers = state.servers + parsed,
                activeServerId = state.activeServerId ?: parsed.first().id,
                addConfigOpen = false,
                qrScannerOpen = false,
            )
        }
        persist()
        triggerHaptic(true)
        showToast("Добавлено серверов: ${parsed.size}")
    }

    fun deleteSubscription(subId: String) {
        triggerHaptic(false)
        _uiState.update { state ->
            val updatedSubs = state.subscriptions.filterNot { it.id == subId }
            val updatedServers = state.servers.filterNot { it.subscriptionId == subId }
            val nextActive = if (updatedServers.any { it.id == state.activeServerId }) {
                state.activeServerId
            } else {
                updatedServers.firstOrNull()?.id
            }
            state.copy(
                subscriptions = updatedSubs,
                servers = updatedServers,
                activeServerId = nextActive,
            )
        }
        persist()
        if (_uiState.value.servers.isEmpty() && _uiState.value.connectionStatus == ConnectionStatus.CONNECTED) {
            stopRealVpnService()
        }
        showToast("Подписка удалена")
    }

    fun clearDemoData() {
        triggerHaptic(true)
        _uiState.update { state ->
            val demoIds = state.subscriptions.filter { it.isDemo }.map { it.id }.toSet()
            val updatedSubs = state.subscriptions.filterNot { it.isDemo }
            val updatedServers = state.servers.filterNot { it.subscriptionId in demoIds }
            val nextActive = if (updatedServers.any { it.id == state.activeServerId }) {
                state.activeServerId
            } else {
                updatedServers.firstOrNull()?.id
            }
            state.copy(
                subscriptions = updatedSubs,
                servers = updatedServers,
                activeServerId = nextActive,
            )
        }
        persist()
        if (_uiState.value.servers.isEmpty() && _uiState.value.connectionStatus == ConnectionStatus.CONNECTED) {
            stopRealVpnService()
        }
        showToast("Демо-подписки удалены")
    }

    fun selectUserAgent(profile: UserAgentProfile) {
        triggerHaptic(false)
        _uiState.update { it.copy(settings = it.settings.copy(userAgentProfile = profile)) }
        persist()
        showToast("User-Agent: ${profile.labelRu}")
    }

    private fun fetchAndImportSubscriptionUrl(url: String, customName: String?) {
        viewModelScope.launch {
            val settings = _uiState.value.settings
            showToast("Загрузка (${settings.userAgentProfile.labelRu} + HWID)...")
            val result = networkClient.fetchSubscription(
                url = url,
                userAgentHeader = settings.userAgentProfile.headerValue,
                deviceHwid = settings.deviceHwid,
            )
            val name = customName?.takeIf { it.isNotBlank() }
                ?: url.substringAfter("://").substringBefore("/")
            val subId = "sub_${UUID.randomUUID().toString().take(8)}"

            result.onSuccess { fetched ->
                val nodes = XrayConfigTools.parseBulkInput(fetched.body, subId)
                if (nodes.isNotEmpty()) {
                    val newSub = SubscriptionGroup(
                        id = subId,
                        name = name,
                        url = url,
                        usedTrafficGb = fetched.usedTrafficGb ?: 0.0,
                        totalTrafficGb = fetched.totalTrafficGb ?: 100.0,
                        expiresAtLabel = fetched.expiresAtLabel ?: "Без лимита даты",
                        isExpanded = true,
                        lastUpdatedLabel = "Только что",
                        isDemo = false,
                    )
                    _uiState.update { state ->
                        // Automatically clear untouched demo subscriptions when a real subscription is added
                        val demoIds = state.subscriptions.filter { it.isDemo }.map { it.id }.toSet()
                        val keptSubs = state.subscriptions.filterNot { it.isDemo }
                        val keptServers = state.servers.filterNot { it.subscriptionId in demoIds }
                        state.copy(
                            subscriptions = keptSubs + newSub,
                            servers = keptServers + nodes,
                            activeServerId = nodes.first().id,
                            addConfigOpen = false,
                            qrScannerOpen = false,
                        )
                    }
                    persist()
                    triggerHaptic(true)
                    showToast("Подписка загружена: ${nodes.size} серв. (демо скрыто)")
                } else {
                    showToast("URL загружен, но vless:// не найдены. Проверьте формат Base64.")
                }
            }.onFailure { err ->
                showToast("Ошибка загрузки подписки: ${err.message ?: "нет ответа"}")
            }
        }
    }

    private fun ensureSubscriptionForImport(customName: String?): String {
        val currentSubs = _uiState.value.subscriptions
        if (!customName.isNullOrBlank()) {
            val existing = currentSubs.firstOrNull { it.name.equals(customName, ignoreCase = true) }
            if (existing != null) return existing.id
            val created = SubscriptionGroup(
                id = "sub_${UUID.randomUUID().toString().take(8)}",
                name = customName.trim(),
                usedTrafficGb = 0.0,
                totalTrafficGb = 100.0,
                expiresAtLabel = "Вручную",
                isExpanded = true,
                lastUpdatedLabel = "Только что",
            )
            _uiState.update { it.copy(subscriptions = it.subscriptions + created) }
            return created.id
        }
        return currentSubs.firstOrNull()?.id ?: run {
            val created = SubscriptionGroup(id = "sub_main", name = "Основная подписка")
            _uiState.update { it.copy(subscriptions = listOf(created)) }
            created.id
        }
    }

    fun importDemoQrNode() {
        val demoUri = "vless://99f1c2d3-4e5f-4a6b-8c9d-0e1f2a3b4c5d@zurich-qr.pulse-edge.net:443?encryption=none&security=reality&sni=www.cloudflare.com&fp=chrome&pbk=Qr9wE3rT7yU1iO5pA8sD2fG6hJ0kL4zX9cV3bN7mQ2w&sid=8a2b4c&type=xhttp&path=%2Fqr-stream&mode=auto#Швейцария%20—%20Zurich%20QR"
        importConfigInput(demoUri, subscriptionName = null)
    }

    fun toggleBypassRu(enabled: Boolean) {
        triggerHaptic(false)
        _uiState.update { it.copy(routing = it.routing.copy(bypassRu = enabled)) }
        persist()
    }

    fun toggleBlockAds(enabled: Boolean) {
        triggerHaptic(false)
        _uiState.update { it.copy(routing = it.routing.copy(blockAds = enabled)) }
        persist()
    }

    fun toggleBlockQuic(enabled: Boolean) {
        triggerHaptic(false)
        _uiState.update { it.copy(routing = it.routing.copy(blockQuic = enabled)) }
        persist()
    }

    fun toggleSmartDns(enabled: Boolean) {
        triggerHaptic(false)
        _uiState.update { it.copy(routing = it.routing.copy(smartDnsEnabled = enabled)) }
        persist()
    }

    fun setDohProvider(provider: DohProvider) {
        triggerHaptic(false)
        _uiState.update { it.copy(routing = it.routing.copy(dohProvider = provider)) }
        persist()
    }

    fun setSplitTunnelMode(mode: SplitTunnelMode) {
        triggerHaptic(false)
        _uiState.update { it.copy(routing = it.routing.copy(splitTunnelMode = mode)) }
        persist()
    }

    fun updateSplitSearchQuery(query: String) {
        _uiState.update { it.copy(splitSearchQuery = query) }
    }

    fun toggleSplitApp(appId: String) {
        triggerHaptic(false)
        _uiState.update { state ->
            val updated = state.routing.splitApps.map {
                if (it.id == appId) it.copy(selected = !it.selected) else it
            }
            state.copy(routing = state.routing.copy(splitApps = updated))
        }
        persist()
    }

    fun addCustomSplitPackage(packageName: String) {
        val clean = packageName.trim().lowercase()
        if (!clean.contains('.') || clean.length < 5) {
            showToast("Введите корректное имя пакета (например, com.example.app)")
            return
        }
        if (_uiState.value.routing.splitApps.any { it.packageName.equals(clean, ignoreCase = true) }) {
            showToast("Пакет уже в списке")
            return
        }
        val entry = AppRuleEntry(
            id = "custom_${UUID.randomUUID().toString().take(8)}",
            name = clean.substringAfterLast('.').replaceFirstChar { it.uppercase() },
            packageName = clean,
            category = "Пользовательское",
            selected = true,
            isCustom = true,
        )
        _uiState.update { state ->
            state.copy(routing = state.routing.copy(splitApps = listOf(entry) + state.routing.splitApps))
        }
        persist()
        triggerHaptic(true)
        showToast("Добавлен пакет: $clean")
    }

    fun removeCustomSplitPackage(appId: String) {
        triggerHaptic(false)
        _uiState.update { state ->
            state.copy(routing = state.routing.copy(splitApps = state.routing.splitApps.filterNot { it.id == appId }))
        }
        persist()
    }

    fun toggleTheme() {
        triggerHaptic(false)
        _uiState.update { it.copy(settings = it.settings.copy(darkTheme = !it.settings.darkTheme)) }
        persist()
    }

    fun selectPalette(palette: AccentPalette) {
        triggerHaptic(false)
        _uiState.update { it.copy(settings = it.settings.copy(palette = palette)) }
        persist()
    }

    fun cyclePalette() {
        val all = AccentPalette.entries
        val next = all[(all.indexOf(_uiState.value.settings.palette) + 1) % all.size]
        selectPalette(next)
        showToast("Палитра: ${next.labelRu}")
    }

    fun toggleHapticFeedback(enabled: Boolean) {
        _uiState.update { it.copy(settings = it.settings.copy(hapticFeedback = enabled)) }
        if (enabled) triggerHaptic(false)
        persist()
    }

    fun toggleCompactCards(enabled: Boolean) {
        triggerHaptic(false)
        _uiState.update { it.copy(settings = it.settings.copy(compactCards = enabled)) }
        persist()
    }

    fun updateLocalApiUrl(url: String) {
        _uiState.update { it.copy(settings = it.settings.copy(localApiUrl = url)) }
        persist()
    }

    fun togglePreferLocalApi(enabled: Boolean) {
        triggerHaptic(false)
        val fallbackMode = if (engineInspector.detectBinary() != CoreBinaryType.NONE) {
            CoreMode.EMBEDDED_CORE
        } else {
            CoreMode.TUN_ONLY
        }
        _uiState.update {
            it.copy(
                settings = it.settings.copy(preferLocalApi = enabled),
                coreMode = if (enabled) it.coreMode else fallbackMode,
            )
        }
        persist()
        if (enabled) {
            probeLocalBridge(silent = false)
        } else {
            _uiState.update { it.copy(bridgeStatusMessage = "Используется встроенный режим ${fallbackMode.labelRu}") }
        }
    }

    fun probeLocalBridge(silent: Boolean = false) {
        if (!_uiState.value.settings.preferLocalApi) {
            val detected = engineInspector.detectBinary()
            val fallbackMode = if (detected != CoreBinaryType.NONE) CoreMode.EMBEDDED_CORE else CoreMode.TUN_ONLY
            val msg = if (detected != CoreBinaryType.NONE) {
                "Встроенное ядро активно (${detected.labelRu})"
            } else {
                "Включите тумблер для проверки внешнего API"
            }
            _uiState.update {
                it.copy(
                    coreMode = fallbackMode,
                    coreBinaryType = detected,
                    bridgeStatusMessage = msg,
                )
            }
            if (!silent) showToast(msg)
            return
        }
        if (_uiState.value.isProbingBridge) return
        viewModelScope.launch {
            _uiState.update { it.copy(isProbingBridge = true) }
            val status = networkClient.probeEndpoint(_uiState.value.settings.localApiUrl)
            val fallbackMode = if (engineInspector.detectBinary() != CoreBinaryType.NONE) {
                CoreMode.EMBEDDED_CORE
            } else {
                CoreMode.TUN_ONLY
            }
            _uiState.update { state ->
                state.copy(
                    isProbingBridge = false,
                    coreMode = if (status.reachable) CoreMode.LOCAL_API else fallbackMode,
                    bridgeStatusMessage = status.messageRu,
                    settings = if (status.version != null) {
                        state.settings.copy(xrayVersion = status.version)
                    } else {
                        state.settings
                    },
                )
            }
            if (!silent) showToast(status.messageRu)
        }
    }

    fun exportBackupJson(): String {
        val s = _uiState.value
        return repository.exportBackupJson(
            PersistedAppState(
                subscriptions = s.subscriptions,
                servers = s.servers,
                activeServerId = s.activeServerId,
                routing = s.routing,
                settings = s.settings,
            )
        )
    }

    fun importBackupJson(rawJson: String): Boolean {
        val result = repository.importBackupJson(rawJson)
        return result.fold(
            onSuccess = { loaded ->
                _uiState.update {
                    it.copy(
                        subscriptions = loaded.subscriptions,
                        servers = loaded.servers,
                        activeServerId = loaded.activeServerId,
                        routing = loaded.routing,
                        settings = loaded.settings,
                    )
                }
                triggerHaptic(true)
                showToast("Бэкап успешно импортирован")
                true
            },
            onFailure = {
                showToast("Ошибка чтения JSON бэкапа")
                false
            }
        )
    }
}
