package com.example.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.TrafficStats
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.MainActivity
import com.example.R
import com.example.data.ConnectionStatus
import com.example.data.SplitTunnelMode
import com.example.data.XrayConfigTools
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class VpnTunnelRequest(
    val serverId: String,
    val serverName: String,
    val serverFlag: String,
    val configJson: String,
    val dnsServerIp: String,
    val splitTunnelMode: SplitTunnelMode,
    val splitPackages: List<String>,
)

data class VpnServiceState(
    val status: ConnectionStatus = ConnectionStatus.DISCONNECTED,
    val activeServerId: String? = null,
    val activeServerName: String = "",
    val tunEstablished: Boolean = false,
    val tunFd: Int = -1,
    val coreBinaryType: CoreBinaryType = CoreBinaryType.NONE,
    val coreEngineActive: Boolean = false,
    val statusDetailRu: String = "",
    val connectedSinceElapsedMs: Long = 0L,
    val rxKbps: Float = 0f,
    val txKbps: Float = 0f,
    val sessionRxBytes: Long = 0L,
    val sessionTxBytes: Long = 0L,
)

/**
 * Runtime handoff avoids Android Binder transaction size limits when passing full Xray JSON configs.
 */
object VpnRuntimeConfigHolder {
    @Volatile
    var pendingRequest: VpnTunnelRequest? = null
}

class PulseVpnService : VpnService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var engineManager: XrayEngineManager

    private var tunInterface: ParcelFileDescriptor? = null
    private var telemetryJob: Job? = null
    private var activeServerName: String = "Pulse Xray"
    private var startRxBytes: Long = 0L
    private var startTxBytes: Long = 0L
    private var lastRxBytes: Long = 0L
    private var lastTxBytes: Long = 0L

    override fun onCreate() {
        super.onCreate()
        engineManager = XrayEngineManager(this)
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                LogManager.info(TAG, "ACTION_STOP received")
                stopTunnel()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val request = VpnRuntimeConfigHolder.pendingRequest
                if (request == null) {
                    LogManager.warn(TAG, "ACTION_START received without pending VpnTunnelRequest")
                    _serviceState.update {
                        it.copy(
                            status = ConnectionStatus.ERROR,
                            statusDetailRu = "Отсутствует конфигурация сервера",
                        )
                    }
                    stopSelf()
                    return START_NOT_STICKY
                }
                startTunnel(request)
                return START_STICKY
            }
            else -> return START_NOT_STICKY
        }
    }

    private fun startTunnel(request: VpnTunnelRequest) {
        activeServerName = "${request.serverFlag} ${request.serverName}".trim()
        promoteToForeground(contentText = "Подключение к $activeServerName...")
        LogManager.startLogcatCapture(serviceScope)
        LogManager.info(TAG, "=== CONNECT: $activeServerName ===")

        _serviceState.update {
            it.copy(
                status = ConnectionStatus.CONNECTING,
                activeServerId = request.serverId,
                activeServerName = request.serverName,
                tunEstablished = false,
                tunFd = -1,
                coreEngineActive = false,
                coreBinaryType = engineManager.detectBinary(),
                statusDetailRu = "Создание TUN-интерфейса...",
                rxKbps = 0f,
                txKbps = 0f,
                sessionRxBytes = 0L,
                sessionTxBytes = 0L,
            )
        }

        serviceScope.launch {
            try {
                // Stop Xray BEFORE closing previous TUN FD so Go never reads a closed descriptor
                engineManager.stopCore()
                closeTunQuietly()

                val dnsIp = request.dnsServerIp.trim().ifBlank { "1.1.1.1" }
                val builder = Builder()
                    .setSession(request.serverName.take(32))
                    .setMtu(XrayConfigGenerator.DEFAULT_MTU)
                    .addAddress(TUN_ADDRESS, TUN_PREFIX)
                    .addRoute("0.0.0.0", 0)
                    .addDnsServer(dnsIp)

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    builder.setMetered(false)
                }

                applySplitTunneling(builder, request)
                LogManager.info(
                    TAG,
                    "TUN Builder: addr=$TUN_ADDRESS/$TUN_PREFIX, route=0.0.0.0/0, dns=$dnsIp, mtu=${XrayConfigGenerator.DEFAULT_MTU}"
                )

                val pfd = builder.establish()
                if (pfd == null) {
                    LogManager.error(TAG, "VpnService.Builder.establish() returned null")
                    _serviceState.update {
                        it.copy(
                            status = ConnectionStatus.ERROR,
                            tunEstablished = false,
                            tunFd = -1,
                            coreEngineActive = false,
                            statusDetailRu = "Система отклонила создание VPN-интерфейса",
                        )
                    }
                    stopForegroundAndSelf()
                    return@launch
                }

                tunInterface = pfd
                val tunFd = pfd.fd
                LogManager.info(TAG, "TUN established: fd=$tunFd (passed to libv2ray as xray.tun.fd)")

                val coreResult = engineManager.startCore(
                    configJson = request.configJson,
                    tunFd = tunFd,
                    onProtectFd = { fd ->
                        val protected = protect(fd)
                        LogManager.info(TAG, "VpnService.protect(fd=$fd) -> $protected")
                        protected
                    },
                )
                val nowElapsed = SystemClock.elapsedRealtime()

                val (coreActive, coreType, detail) = when (coreResult) {
                    is CoreStartResult.Running -> Triple(true, coreResult.engine, coreResult.messageRu)
                    is CoreStartResult.TunOnly -> Triple(false, CoreBinaryType.NONE, coreResult.messageRu)
                    is CoreStartResult.Failed -> {
                        LogManager.error(TAG, "Xray engine start failed: ${coreResult.errorRu}")
                        closeTunQuietly()
                        _serviceState.update {
                            it.copy(
                                status = ConnectionStatus.ERROR,
                                tunEstablished = false,
                                tunFd = -1,
                                coreEngineActive = false,
                                statusDetailRu = coreResult.errorRu,
                            )
                        }
                        stopForegroundAndSelf()
                        return@launch
                    }
                }

                _serviceState.update {
                    it.copy(
                        status = ConnectionStatus.CONNECTED,
                        activeServerId = request.serverId,
                        activeServerName = request.serverName,
                        tunEstablished = true,
                        tunFd = tunFd,
                        coreBinaryType = coreType,
                        coreEngineActive = coreActive,
                        statusDetailRu = detail,
                        connectedSinceElapsedMs = nowElapsed,
                    )
                }

                startTrafficStatsLoop()
            } catch (ex: Throwable) {
                val detail = XrayEngineManager.formatThrowable(ex)
                LogManager.error(TAG, "Failed to start VPN tunnel", ex)
                engineManager.stopCore()
                closeTunQuietly()
                _serviceState.update {
                    it.copy(
                        status = ConnectionStatus.ERROR,
                        tunEstablished = false,
                        tunFd = -1,
                        coreEngineActive = false,
                        statusDetailRu = "Ошибка VPN: $detail",
                    )
                }
                stopForegroundAndSelf()
            }
        }
    }

    private fun applySplitTunneling(builder: Builder, request: VpnTunnelRequest) {
        val validPackages = request.splitPackages
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != packageName }
            .distinct()

        when (request.splitTunnelMode) {
            SplitTunnelMode.BYPASS -> {
                // Always exclude ourselves to prevent infinite VPN routing loop
                val excludedSelf = runCatching {
                    builder.addDisallowedApplication(packageName)
                    true
                }.getOrDefault(false)
                var excludedCount = 0
                validPackages.forEach { pkg ->
                    try {
                        builder.addDisallowedApplication(pkg)
                        excludedCount++
                    } catch (_: PackageManager.NameNotFoundException) {
                        // Skip uninstalled package
                    }
                }
                LogManager.info(
                    TAG,
                    "Split mode=BYPASS: selfExcluded=$excludedSelf ($packageName), bypassedApps=$excludedCount"
                )
            }
            SplitTunnelMode.ONLY_VPN -> {
                var addedCount = 0
                validPackages.forEach { pkg ->
                    try {
                        builder.addAllowedApplication(pkg)
                        addedCount++
                    } catch (_: PackageManager.NameNotFoundException) {
                        // Skip uninstalled package
                    }
                }
                if (addedCount == 0) {
                    val excludedSelf = runCatching {
                        builder.addDisallowedApplication(packageName)
                        true
                    }.getOrDefault(false)
                    LogManager.warn(
                        TAG,
                        "Split mode=ONLY_VPN: no installed packages matched; fallback to full tunnel (selfExcluded=$excludedSelf)"
                    )
                } else {
                    LogManager.info(TAG, "Split mode=ONLY_VPN: allowedApps=$addedCount (self implicitly excluded)")
                }
            }
        }
    }

    private fun readCumulativeBytes(): Pair<Long, Long> {
        // 1. Prefer real counters directly from embedded Xray-core (libv2ray.aar)
        engineManager.queryStats("proxy")?.let { (dl, ul) ->
            return dl to ul
        }

        // 2. Otherwise read per-UID bytes for this process (avoids TUN + physical double counting)
        val uid = android.os.Process.myUid()
        val uidRx = TrafficStats.getUidRxBytes(uid)
        val uidTx = TrafficStats.getUidTxBytes(uid)
        if (uidRx != TrafficStats.UNSUPPORTED.toLong() && uidTx != TrafficStats.UNSUPPORTED.toLong()) {
            return uidRx.coerceAtLeast(0L) to uidTx.coerceAtLeast(0L)
        }

        // 3. Final fallback for devices where per-UID stats are unsupported
        val totalRx = TrafficStats.getTotalRxBytes().takeIf { it != TrafficStats.UNSUPPORTED.toLong() } ?: 0L
        val totalTx = TrafficStats.getTotalTxBytes().takeIf { it != TrafficStats.UNSUPPORTED.toLong() } ?: 0L
        return totalRx.coerceAtLeast(0L) to totalTx.coerceAtLeast(0L)
    }

    private fun startTrafficStatsLoop() {
        telemetryJob?.cancel()

        val (initialRx, initialTx) = readCumulativeBytes()
        startRxBytes = initialRx
        startTxBytes = initialTx
        lastRxBytes = initialRx
        lastTxBytes = initialTx
        var lastTimestampMs = SystemClock.elapsedRealtime()
        var loggedFirstFlow = false

        telemetryJob = serviceScope.launch {
            while (isActive && _serviceState.value.status == ConnectionStatus.CONNECTED) {
                delay(1000L)

                val nowMs = SystemClock.elapsedRealtime()
                val elapsedSec = ((nowMs - lastTimestampMs).coerceAtLeast(250L)) / 1000f
                lastTimestampMs = nowMs

                val (currRx, currTx) = readCumulativeBytes()
                val deltaRx = (currRx - lastRxBytes).coerceAtLeast(0L)
                val deltaTx = (currTx - lastTxBytes).coerceAtLeast(0L)

                lastRxBytes = currRx
                lastTxBytes = currTx

                val rxKbps = (deltaRx / 1024f) / elapsedSec
                val txKbps = (deltaTx / 1024f) / elapsedSec
                val totalRx = (currRx - startRxBytes).coerceAtLeast(0L)
                val totalTx = (currTx - startTxBytes).coerceAtLeast(0L)

                if (!loggedFirstFlow && (totalRx > 0L || totalTx > 0L)) {
                    loggedFirstFlow = true
                    LogManager.info(
                        TAG,
                        "First tunnel traffic detected: RX=$totalRx B, TX=$totalTx B"
                    )
                }

                _serviceState.update {
                    it.copy(
                        rxKbps = rxKbps,
                        txKbps = txKbps,
                        sessionRxBytes = totalRx,
                        sessionTxBytes = totalTx,
                    )
                }

                updateNotification(
                    "↓ ${XrayConfigTools.formatSpeedKbps(rxKbps)}  •  ↑ ${XrayConfigTools.formatSpeedKbps(txKbps)}"
                )
            }
        }
    }

    private fun stopTunnel() {
        LogManager.info(TAG, "=== DISCONNECT ===")
        telemetryJob?.cancel()
        telemetryJob = null
        engineManager.stopCore()
        closeTunQuietly()
        LogManager.stopLogcatCapture()
        _serviceState.update {
            VpnServiceState(
                status = ConnectionStatus.DISCONNECTED,
                coreBinaryType = engineManager.detectBinary(),
                statusDetailRu = "Отключено",
            )
        }
        stopForegroundAndSelf()
    }

    private fun closeTunQuietly() {
        val existing = tunInterface
        if (existing != null) {
            runCatching { existing.close() }
                .onFailure { LogManager.warn(TAG, "Error closing TUN FD: ${it.message}") }
            LogManager.info(TAG, "TUN interface closed")
        }
        tunInterface = null
    }

    private fun stopForegroundAndSelf() {
        runCatching {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
        stopSelf()
    }

    private fun promoteToForeground(contentText: String) {
        val notification = buildNotification(contentText)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(contentText: String) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(NOTIFICATION_ID, buildNotification(contentText))
    }

    private fun buildNotification(contentText: String): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            100,
            openAppIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val stopIntent = Intent(this, PulseVpnService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            101,
            stopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Pulse Xray • $activeServerName")
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(contentPendingIntent)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Отключить",
                stopPendingIntent,
            )
            .build()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Pulse Xray VPN-туннель",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Постоянное уведомление активного VPN-подключения и скорости трафика"
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    override fun onRevoke() {
        LogManager.warn(TAG, "VPN permission revoked by system (onRevoke)")
        stopTunnel()
        super.onRevoke()
    }

    override fun onDestroy() {
        telemetryJob?.cancel()
        engineManager.stopCore()
        closeTunQuietly()
        LogManager.stopLogcatCapture()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "PulseVpnService"
        const val ACTION_START = "com.example.vpn.ACTION_START"
        const val ACTION_STOP = "com.example.vpn.ACTION_STOP"
        private const val CHANNEL_ID = "pulse_vpn_channel"
        private const val NOTIFICATION_ID = 4401
        private const val TUN_ADDRESS = "10.8.0.2"
        private const val TUN_PREFIX = 24

        private val _serviceState = MutableStateFlow(VpnServiceState())
        val serviceState: StateFlow<VpnServiceState> = _serviceState.asStateFlow()

        fun start(context: Context, request: VpnTunnelRequest) {
            VpnRuntimeConfigHolder.pendingRequest = request
            val intent = Intent(context, PulseVpnService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, PulseVpnService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
