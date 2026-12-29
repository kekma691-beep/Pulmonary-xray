package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ConnectionStatus
import com.example.data.CoreMode
import com.example.data.RoutingMode
import com.example.data.XrayConfigTools
import com.example.ui.PulseUiState
import com.example.ui.components.ExpressiveSegmentedControl
import com.example.ui.components.PingBadge
import com.example.ui.components.ProtocolChip
import com.example.ui.components.TrafficMonitorCanvas
import com.example.ui.components.springBounce
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.PulseTheme
import com.example.vpn.CoreBinaryType

@Composable
fun DashboardScreen(
    state: PulseUiState,
    onToggleConnection: () -> Unit,
    onOpenServerPicker: () -> Unit,
    onOpenQrScanner: () -> Unit,
    onToggleTheme: () -> Unit,
    onCyclePalette: () -> Unit,
    onRefreshIp: () -> Unit,
    onSelectMode: (RoutingMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = PulseTheme.semantic
    val isConnected = state.connectionStatus == ConnectionStatus.CONNECTED
    val isConnecting = state.connectionStatus == ConnectionStatus.CONNECTING
    val isError = state.connectionStatus == ConnectionStatus.ERROR

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Top Status Bar (concise core subtitle prevents truncation)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 4.dp)) {
                Text(
                    text = "Pulse Xray",
                    style = MaterialTheme.typography.headlineMedium.copy(fontSize = 22.sp),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(
                                when (state.coreMode) {
                                    CoreMode.EMBEDDED_CORE -> semantic.connected
                                    CoreMode.LOCAL_API -> MaterialTheme.colorScheme.primary
                                    CoreMode.TUN_ONLY -> semantic.warning
                                }
                            )
                    )
                    Text(
                        text = "${state.settings.xrayVersion} • ${state.coreMode.shortRu}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onCyclePalette,
                    modifier = Modifier.testTag("palette_cycle_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Palette,
                        contentDescription = "Сменить акцентную палитру",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
                IconButton(
                    onClick = onToggleTheme,
                    modifier = Modifier.testTag("theme_toggle_button"),
                ) {
                    Icon(
                        imageVector = if (state.settings.darkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                        contentDescription = "Переключить тему",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                }
                IconButton(
                    onClick = onOpenQrScanner,
                    modifier = Modifier.testTag("qr_scanner_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.QrCodeScanner,
                        contentDescription = "Сканировать QR-код",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Central Morphing Connection Controller
        MorphingConnectionButton(
            status = state.connectionStatus,
            sessionSeconds = state.sessionSeconds,
            outgoingIp = state.outgoingIp,
            ipCheckedViaProxy = state.ipCheckedViaProxy,
            isRefreshingIp = state.isRefreshingIp,
            onToggle = onToggleConnection,
            onRefreshIp = onRefreshIp,
        )

        // Unwrapped core / VPN error detail banner
        AnimatedVisibility(visible = isError && state.vpnStatusDetail.isNotBlank()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
                    .testTag("vpn_error_banner"),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.errorContainer,
            ) {
                Row(
                    modifier = Modifier
                        .border(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .padding(top = 1.dp)
                            .size(18.dp),
                    )
                    Text(
                        text = state.vpnStatusDetail,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                        ),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
        }

        // Truthful status banner when connected in TUN-only mode without .aar binary
        AnimatedVisibility(visible = isConnected && state.coreBinaryType == CoreBinaryType.NONE) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                shape = RoundedCornerShape(16.dp),
                color = semantic.warningContainer,
            ) {
                Row(
                    modifier = Modifier
                        .border(1.dp, semantic.warning.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = semantic.warning,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "TUN поднят. Для полной маршрутизации добавьте libv2ray.aar или libxray.aar в app/libs/.",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Active Server Card (full-width title + chips/ping row prevents truncation)
        val activeServer = state.activeServer
        val serverInteraction = remember { MutableInteractionSource() }
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .springBounce(serverInteraction, 0.97f)
                .clip(RoundedCornerShape(24.dp))
                .clickable(
                    interactionSource = serverInteraction,
                    indication = null,
                    onClick = onOpenServerPicker,
                )
                .testTag("active_server_card"),
            shape = RoundedCornerShape(24.dp),
            color = semantic.surfaceContainer,
            tonalElevation = 1.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 1.dp,
                        color = if (isConnected) semantic.connected.copy(alpha = 0.45f) else semantic.outlineSubtle,
                        shape = RoundedCornerShape(24.dp),
                    )
                    .padding(horizontal = 14.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(semantic.surfaceContainerHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = activeServer?.flagEmoji ?: "🌐",
                        fontSize = 22.sp,
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = activeServer?.name ?: "Нет выбранного сервера",
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.5.sp),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    if (activeServer != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ProtocolChip(text = activeServer.protocol, accent = true)
                                ProtocolChip(text = activeServer.security)
                                ProtocolChip(text = activeServer.transport)
                            }
                            PingBadge(
                                pingMs = activeServer.pingMs,
                                isTimeout = activeServer.isTimeout,
                            )
                        }
                    } else {
                        Text(
                            text = "Нажмите, чтобы выбрать ноду",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = "Открыть список серверов",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Springy Segmented Mode Picker
        ExpressiveSegmentedControl(
            items = RoutingMode.entries,
            selectedItem = state.routing.mode,
            labelProvider = { it.shortRu },
            onSelect = onSelectMode,
            testTagPrefix = "routing_mode",
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Live Traffic Monitor Canvas (real TrafficStats RX/TX)
        TrafficMonitorCanvas(
            history = state.trafficHistory,
            isConnected = isConnected,
            downloadKbps = state.currentDownloadKbps,
            uploadKbps = state.currentUploadKbps,
            totalDownloadBytes = state.sessionDownloadBytes,
            totalUploadBytes = state.sessionUploadBytes,
        )

        if (isConnecting || isError) {
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = if (isError) Icons.Rounded.WarningAmber else Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = if (isError) semantic.danger else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = state.vpnStatusDetail.ifBlank {
                        if (isError) "Ошибка запуска VPN-туннеля" else "Создание системного TUN-интерфейса..."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isError) semantic.danger else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun MorphingConnectionButton(
    status: ConnectionStatus,
    sessionSeconds: Long,
    outgoingIp: String,
    ipCheckedViaProxy: Boolean,
    isRefreshingIp: Boolean,
    onToggle: () -> Unit,
    onRefreshIp: () -> Unit,
) {
    val semantic = PulseTheme.semantic
    val isConnected = status == ConnectionStatus.CONNECTED
    val isConnecting = status == ConnectionStatus.CONNECTING

    val targetCorner = when (status) {
        ConnectionStatus.DISCONNECTED -> 42.dp
        ConnectionStatus.CONNECTING -> 62.dp
        ConnectionStatus.CONNECTED -> 104.dp
        ConnectionStatus.ERROR -> 38.dp
    }
    val cornerRadius by animateDpAsState(
        targetValue = targetCorner,
        animationSpec = spring(stiffness = 380f, dampingRatio = 0.65f),
        label = "morph_corner",
    )

    val targetScale = if (isConnecting) 0.92f else 1f
    val buttonScale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = spring(stiffness = 380f, dampingRatio = 0.62f),
        label = "morph_scale",
    )

    val buttonColor by animateColorAsState(
        targetValue = when (status) {
            ConnectionStatus.DISCONNECTED -> semantic.surfaceContainerHigh
            ConnectionStatus.CONNECTING -> MaterialTheme.colorScheme.primaryContainer
            ConnectionStatus.CONNECTED -> semantic.connected
            ConnectionStatus.ERROR -> semantic.dangerContainer
        },
        animationSpec = spring(stiffness = 320f, dampingRatio = 0.8f),
        label = "morph_color",
    )

    val contentColor by animateColorAsState(
        targetValue = when (status) {
            ConnectionStatus.DISCONNECTED -> MaterialTheme.colorScheme.primary
            ConnectionStatus.CONNECTING -> MaterialTheme.colorScheme.onPrimaryContainer
            ConnectionStatus.CONNECTED -> semantic.onConnected
            ConnectionStatus.ERROR -> semantic.danger
        },
        animationSpec = spring(stiffness = 320f, dampingRatio = 0.8f),
        label = "morph_fg",
    )

    val infinite = rememberInfiniteTransition(label = "pulse_ring")
    val pulsePhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isConnecting) 1200 else 2600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulse_phase",
    )

    val glowColor = when (status) {
        ConnectionStatus.CONNECTED -> semantic.connected
        ConnectionStatus.CONNECTING -> MaterialTheme.colorScheme.primary
        ConnectionStatus.ERROR -> semantic.danger
        ConnectionStatus.DISCONNECTED -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
    }

    val interaction = remember { MutableInteractionSource() }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            modifier = Modifier.size(198.dp),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val maxR = size.minDimension / 2f

                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            glowColor.copy(alpha = if (isConnected) 0.30f else if (isConnecting) 0.25f else 0.14f),
                            glowColor.copy(alpha = 0.0f),
                        ),
                        center = center,
                        radius = maxR,
                    ),
                    radius = maxR,
                    center = center,
                )

                if (isConnected || isConnecting) {
                    val ringRadius = (maxR * 0.62f) + (maxR * 0.36f * pulsePhase)
                    val ringAlpha = (1f - pulsePhase) * if (isConnecting) 0.55f else 0.35f
                    drawCircle(
                        color = glowColor.copy(alpha = ringAlpha),
                        radius = ringRadius,
                        center = center,
                        style = Stroke(width = if (isConnecting) 4f else 2.5f),
                    )
                    val ring2 = (pulsePhase + 0.5f) % 1f
                    drawCircle(
                        color = glowColor.copy(alpha = (1f - ring2) * 0.22f),
                        radius = (maxR * 0.62f) + (maxR * 0.36f * ring2),
                        center = center,
                        style = Stroke(width = 2f),
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(154.dp)
                    .graphicsLayer {
                        scaleX = buttonScale
                        scaleY = buttonScale
                    }
                    .springBounce(interaction, 0.94f)
                    .clip(RoundedCornerShape(cornerRadius))
                    .background(buttonColor)
                    .border(
                        width = if (isConnected) 2.dp else 1.5.dp,
                        color = if (isConnected) Color.White.copy(alpha = 0.28f)
                        else MaterialTheme.colorScheme.outlineVariant,
                        shape = RoundedCornerShape(cornerRadius),
                    )
                    .clickable(
                        interactionSource = interaction,
                        indication = null,
                        onClick = onToggle,
                    )
                    .testTag("connection_toggle_button"),
                contentAlignment = Alignment.Center,
            ) {
                AnimatedContent(
                    targetState = status,
                    transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) },
                    label = "btn_inner",
                ) { s ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(12.dp),
                    ) {
                        when (s) {
                            ConnectionStatus.CONNECTING -> {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(44.dp),
                                    color = contentColor,
                                    strokeWidth = 3.5.dp,
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = "Подключение",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = contentColor,
                                )
                            }
                            ConnectionStatus.CONNECTED -> {
                                Icon(
                                    imageVector = Icons.Rounded.PowerSettingsNew,
                                    contentDescription = "Отключить VPN",
                                    tint = contentColor,
                                    modifier = Modifier.size(34.dp),
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = XrayConfigTools.formatDuration(sessionSeconds),
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 21.sp,
                                    ),
                                    color = contentColor,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "Защищено",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = contentColor.copy(alpha = 0.85f),
                                )
                            }
                            ConnectionStatus.ERROR -> {
                                Icon(
                                    imageVector = Icons.Rounded.WarningAmber,
                                    contentDescription = "Ошибка подключения",
                                    tint = contentColor,
                                    modifier = Modifier.size(46.dp),
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "Повторить",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = contentColor,
                                )
                            }
                            ConnectionStatus.DISCONNECTED -> {
                                Icon(
                                    imageVector = Icons.Rounded.PowerSettingsNew,
                                    contentDescription = "Подключить VPN",
                                    tint = contentColor,
                                    modifier = Modifier.size(54.dp),
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "Подключить",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Real Outgoing IP Pill (queried from api.ipify.org)
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = semantic.surfaceContainer,
            modifier = Modifier
                .border(1.dp, semantic.outlineSubtle, RoundedCornerShape(18.dp)),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Public,
                    contentDescription = null,
                    tint = if (isConnected) semantic.connected else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "IP: $outgoingIp",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (ipCheckedViaProxy) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(semantic.connectedContainer)
                            .padding(horizontal = 5.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = ":10808",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = semantic.connected,
                        )
                    }
                }
                IconButton(
                    onClick = onRefreshIp,
                    modifier = Modifier.testTag("refresh_ip_button"),
                ) {
                    if (isRefreshingIp) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Обновить исходящий IP",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}
