package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ServerNode
import com.example.data.SubscriptionGroup
import com.example.ui.PulseUiState
import com.example.ui.components.PingBadge
import com.example.ui.components.ProtocolChip
import com.example.ui.components.springBounce
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.PulseTheme
import kotlin.math.max

@Composable
fun ServersScreen(
    state: PulseUiState,
    onSelectServer: (String) -> Unit,
    onToggleSubscription: (String) -> Unit,
    onPingAll: () -> Unit,
    onOpenAddConfig: () -> Unit,
    onOpenJsonViewer: (ServerNode) -> Unit,
    onDeleteServer: (String) -> Unit,
    onDeleteSubscription: (String) -> Unit,
    onClearDemoData: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = PulseTheme.semantic
    val hasDemoSubs = state.subscriptions.any { it.isDemo }
    val animatedPingProgress by animateFloatAsState(
        targetValue = state.pingProgress,
        animationSpec = spring(stiffness = 280f, dampingRatio = 0.85f),
        label = "ping_progress",
    )

    Column(modifier = modifier.fillMaxSize()) {
        // Header + Single-line Actions (zero wrapping even on compact screens)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = "Серверы",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false,
                    )
                    Text(
                        text = "${state.servers.size} нод • ${state.subscriptions.size} подписки",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilledTonalIconButton(
                        onClick = onPingAll,
                        enabled = !state.isPingingAll && state.servers.isNotEmpty(),
                        modifier = Modifier.testTag("ping_all_button"),
                    ) {
                        if (state.isPingingAll) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Speed,
                                contentDescription = "TCP-пинг всех серверов",
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }

                    Button(
                        onClick = onOpenAddConfig,
                        shape = RoundedCornerShape(16.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        modifier = Modifier.testTag("add_config_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Добавить сервер или подписку",
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Добавить",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }

            AnimatedVisibility(visible = state.isPingingAll) {
                Column(modifier = Modifier.padding(top = 10.dp)) {
                    LinearProgressIndicator(
                        progress = { animatedPingProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = semantic.surfaceContainerHigh,
                        strokeCap = StrokeCap.Round,
                    )
                }
            }
            AnimatedVisibility(visible = hasDemoSubs) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = semantic.surfaceContainerHigh,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, semantic.outlineSubtle, RoundedCornerShape(14.dp))
                            .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Показаны демо-подписки",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        androidx.compose.material3.TextButton(
                            onClick = onClearDemoData,
                            modifier = Modifier.testTag("clear_demo_data_button"),
                        ) {
                            Text(
                                text = "Удалить демо-данные",
                                style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp),
                                color = semantic.danger,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
        }

        // Scrollable Subscription Groups & Server Cards (or Empty State)
        if (state.subscriptions.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 28.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(32.dp),
                        )
                    }
                    Text(
                        text = "Нет добавленных подписок",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Вставьте URL подписки (с передачей HWID и User-Agent Happ), Base64 или ссылки vless://",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    Button(
                        onClick = onOpenAddConfig,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.testTag("empty_add_subscription_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Добавить подписку", maxLines = 1, softWrap = false)
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(state.subscriptions, key = { it.id }) { sub ->
                    val nodes = state.servers.filter { it.subscriptionId == sub.id }
                    SubscriptionAccordionCard(
                        subscription = sub,
                        nodes = nodes,
                        activeServerId = state.activeServerId,
                        compact = state.settings.compactCards,
                        onToggleExpand = { onToggleSubscription(sub.id) },
                        onSelectServer = onSelectServer,
                        onOpenJson = onOpenJsonViewer,
                        onDeleteServer = onDeleteServer,
                        onDeleteSubscription = { onDeleteSubscription(sub.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SubscriptionAccordionCard(
    subscription: SubscriptionGroup,
    nodes: List<ServerNode>,
    activeServerId: String?,
    compact: Boolean,
    onToggleExpand: () -> Unit,
    onSelectServer: (String) -> Unit,
    onOpenJson: (ServerNode) -> Unit,
    onDeleteServer: (String) -> Unit,
    onDeleteSubscription: () -> Unit,
) {
    val semantic = PulseTheme.semantic
    val chevronRotation by animateFloatAsState(
        targetValue = if (subscription.isExpanded) 180f else 0f,
        animationSpec = spring(stiffness = 380f, dampingRatio = 0.72f),
        label = "sub_chevron",
    )
    val usedFraction = (subscription.usedTrafficGb / max(1.0, subscription.totalTrafficGb))
        .toFloat()
        .coerceIn(0f, 1f)
    val remainingGb = (subscription.totalTrafficGb - subscription.usedTrafficGb).coerceAtLeast(0.0)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = semantic.surfaceContainer,
        tonalElevation = 1.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, semantic.outlineSubtle, RoundedCornerShape(24.dp)),
        ) {
            // Accordion header
            val headerInteraction = remember { MutableInteractionSource() }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .springBounce(headerInteraction, 0.985f)
                    .clickable(
                        interactionSource = headerInteraction,
                        indication = null,
                        onClick = onToggleExpand,
                    )
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .testTag("subscription_header_${subscription.id}"),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = subscription.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(semantic.surfaceContainerHigh)
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = "${nodes.size}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                    ),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = "Осталось ${String.format("%.1f", remainingGb)} ГБ • ${subscription.expiresAtLabel}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    IconButton(
                        onClick = onDeleteSubscription,
                        modifier = Modifier.testTag("delete_sub_${subscription.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Удалить подписку",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    Icon(
                        imageVector = Icons.Rounded.ExpandMore,
                        contentDescription = if (subscription.isExpanded) "Свернуть" else "Развернуть",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(24.dp)
                            .graphicsLayer { rotationZ = chevronRotation },
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                LinearProgressIndicator(
                    progress = { usedFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = if (usedFraction > 0.85f) semantic.warning else MaterialTheme.colorScheme.primary,
                    trackColor = semantic.surfaceContainerHigh,
                    strokeCap = StrokeCap.Round,
                )
            }

            AnimatedVisibility(
                visible = subscription.isExpanded,
                enter = expandVertically(spring(stiffness = 380f, dampingRatio = 0.78f)) + fadeIn(),
                exit = shrinkVertically(spring(stiffness = 380f, dampingRatio = 0.82f)) + fadeOut(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 10.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (nodes.isEmpty()) {
                        Text(
                            text = "Нет серверов в этой подписке",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                        )
                    } else {
                        nodes.forEach { node ->
                            ServerNodeRow(
                                node = node,
                                isActive = node.id == activeServerId,
                                compact = compact,
                                onSelect = { onSelectServer(node.id) },
                                onViewJson = { onOpenJson(node) },
                                onDelete = { onDeleteServer(node.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ServerNodeRow(
    node: ServerNode,
    isActive: Boolean,
    compact: Boolean,
    onSelect: () -> Unit,
    onViewJson: () -> Unit,
    onDelete: () -> Unit,
) {
    val semantic = PulseTheme.semantic
    val interaction = remember { MutableInteractionSource() }
    val bgColor = if (isActive) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
    } else {
        semantic.surfaceContainerHigh
    }
    val borderColor = if (isActive) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.75f)
    } else {
        semantic.outlineSubtle.copy(alpha = 0.6f)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .springBounce(interaction, 0.97f)
            .clip(RoundedCornerShape(18.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(18.dp))
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onSelect,
            )
            .testTag("server_item_${node.id}"),
    ) {
        // Top row: flag + full-width node name + protocol chips (never crowded by action buttons)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = 12.dp,
                    end = 12.dp,
                    top = if (compact) 8.dp else 11.dp,
                    bottom = if (compact) 4.dp else 8.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(if (compact) 34.dp else 40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(semantic.surfaceContainer),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = node.flagEmoji, fontSize = if (compact) 18.sp else 20.sp)
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = node.name,
                        style = if (compact) {
                            MaterialTheme.typography.titleSmall
                        } else {
                            MaterialTheme.typography.titleMedium.copy(fontSize = 14.5.sp)
                        },
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (isActive) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Активный сервер",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ProtocolChip(text = node.protocol, accent = true)
                    ProtocolChip(text = node.security)
                    ProtocolChip(text = node.transport)
                }
            }
        }

        HorizontalDivider(
            color = semantic.outlineSubtle.copy(alpha = 0.45f),
            modifier = Modifier.padding(horizontal = 12.dp),
        )

        // Bottom compact action row: host:port + ping badge + JSON + delete
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${node.address}:${node.port}",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
            )

            PingBadge(pingMs = node.pingMs, isTimeout = node.isTimeout)

            IconButton(
                onClick = onViewJson,
                modifier = Modifier.testTag("view_json_${node.id}"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Code,
                    contentDescription = "Посмотреть Xray JSON",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }

            IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("delete_server_${node.id}"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Удалить сервер",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(19.dp),
                )
            }
        }
    }
}
