package com.example.ui.screens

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
import androidx.compose.material.icons.rounded.Api
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.vpn.LogManager
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.CoreMode
import com.example.data.UserAgentProfile
import com.example.ui.PulseUiState
import com.example.ui.components.ExpressiveSegmentedControl
import com.example.ui.components.springBounce
import com.example.ui.theme.AccentPalette
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.PulseTheme

@Composable
fun SettingsScreen(
    state: PulseUiState,
    onUpdateLocalApiUrl: (String) -> Unit,
    onTogglePreferLocalApi: (Boolean) -> Unit,
    onProbeBridge: () -> Unit,
    onToggleTheme: () -> Unit,
    onSelectPalette: (AccentPalette) -> Unit,
    onToggleHaptic: (Boolean) -> Unit,
    onToggleCompact: (Boolean) -> Unit,
    onSelectUserAgent: (UserAgentProfile) -> Unit,
    onExportBackup: () -> Unit,
    onOpenImportBackup: () -> Unit,
    onOpenLogs: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = PulseTheme.semantic
    val context = androidx.compose.ui.platform.LocalContext.current
    val logs by LogManager.logs.collectAsStateWithLifecycle()
    val errorCount = logs.count { LogManager.isErrorLine(it) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column {
            Text(
                text = "Настройки",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "Мост Xray-core, палитры Material You и бэкапы",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // Local Xray / Sing-box API Bridge
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = semantic.surfaceContainer,
            tonalElevation = 1.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, semantic.outlineSubtle, RoundedCornerShape(24.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (state.coreMode == CoreMode.LOCAL_API) semantic.connectedContainer
                                else MaterialTheme.colorScheme.primaryContainer
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Api,
                            contentDescription = null,
                            tint = if (state.coreMode == CoreMode.LOCAL_API) semantic.connected
                            else MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Локальное ядро Xray / Sing-box",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Ядро: ${state.coreBinaryType.labelRu} • ${state.coreMode.labelRu}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.coreMode == CoreMode.EMBEDDED_CORE || state.coreMode == CoreMode.LOCAL_API) {
                                semantic.connected
                            } else {
                                semantic.warning
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Switch(
                        checked = state.settings.preferLocalApi,
                        onCheckedChange = onTogglePreferLocalApi,
                        modifier = Modifier.testTag("toggle_local_api"),
                    )
                }

                OutlinedTextField(
                    value = state.settings.localApiUrl,
                    onValueChange = onUpdateLocalApiUrl,
                    enabled = state.settings.preferLocalApi,
                    label = { Text("Адрес локального API") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedBorderColor = semantic.outlineSubtle,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("local_api_url_input"),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = state.bridgeStatusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 10.dp),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    FilledTonalButton(
                        onClick = onProbeBridge,
                        enabled = state.settings.preferLocalApi && !state.isProbingBridge,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.testTag("probe_bridge_button"),
                    ) {
                        if (state.isProbingBridge) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Text("Проверить")
                        }
                    }
                }
            }
        }

        // Subscription User-Agent & Persistent Device HWID
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = semantic.surfaceContainer,
            tonalElevation = 1.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, semantic.outlineSubtle, RoundedCornerShape(24.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Клиент подписок (User-Agent и HWID)",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Передается при загрузке URL для обхода проверки поддерживаемого приложения.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                ExpressiveSegmentedControl(
                    items = UserAgentProfile.entries,
                    selectedItem = state.settings.userAgentProfile,
                    labelProvider = { it.labelRu },
                    onSelect = onSelectUserAgent,
                    testTagPrefix = "ua_profile",
                )

                Text(
                    text = "User-Agent: ${state.settings.userAgentProfile.headerValue}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                    ),
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                HorizontalDivider(color = semantic.outlineSubtle.copy(alpha = 0.6f))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Fingerprint,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "X-HWID устройства",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = state.settings.deviceHwid.ifBlank { "—" },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.5.sp,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(
                        onClick = {
                            val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                            cm?.setPrimaryClip(android.content.ClipData.newPlainText("X-HWID", state.settings.deviceHwid))
                            android.widget.Toast.makeText(context, "HWID скопирован", android.widget.Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.testTag("copy_hwid_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "Скопировать HWID",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        // Dynamic Accent Palettes + Theme
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = semantic.surfaceContainer,
            tonalElevation = 1.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, semantic.outlineSubtle, RoundedCornerShape(24.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Акцентная палитра (Material You)",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    AccentPalette.entries.forEach { palette ->
                        val selected = palette == state.settings.palette
                        val interaction = remember { MutableInteractionSource() }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .weight(1f)
                                .springBounce(interaction, 0.90f)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(
                                    interactionSource = interaction,
                                    indication = null,
                                    onClick = { onSelectPalette(palette) },
                                )
                                .padding(vertical = 6.dp)
                                .testTag("palette_${palette.id}"),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(palette.swatchHex)
                                    .border(
                                        width = if (selected) 3.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.onSurface
                                        else Color.Transparent,
                                        shape = CircleShape,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "Выбрано",
                                        tint = Color(0xFF0E1015),
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(5.dp))
                            Text(
                                text = palette.labelRu,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 10.5.sp,
                                ),
                                color = if (selected) MaterialTheme.colorScheme.onSurface
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }

                HorizontalDivider(color = semantic.outlineSubtle.copy(alpha = 0.6f))

                SettingSwitchRow(
                    icon = if (state.settings.darkTheme) Icons.Rounded.DarkMode else Icons.Rounded.LightMode,
                    title = "Темная тема",
                    subtitle = if (state.settings.darkTheme) "Глубокий темный фон #0E1015" else "Светлая поверхность Material 3",
                    checked = state.settings.darkTheme,
                    onCheckedChange = { onToggleTheme() },
                    testTag = "settings_dark_theme",
                )

                HorizontalDivider(color = semantic.outlineSubtle.copy(alpha = 0.6f))

                SettingSwitchRow(
                    icon = Icons.Rounded.Vibration,
                    title = "Haptic Feedback",
                    subtitle = "Тактильный отклик при нажатиях",
                    checked = state.settings.hapticFeedback,
                    onCheckedChange = onToggleHaptic,
                    testTag = "settings_haptic",
                )

                HorizontalDivider(color = semantic.outlineSubtle.copy(alpha = 0.6f))

                SettingSwitchRow(
                    icon = Icons.Rounded.ViewAgenda,
                    title = "Компактные карточки",
                    subtitle = "Больше серверов на одном экране",
                    checked = state.settings.compactCards,
                    onCheckedChange = onToggleCompact,
                    testTag = "settings_compact",
                )
            }
        }

        // Real-time Diagnostics Log Console entry
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = semantic.surfaceContainer,
            tonalElevation = 1.dp,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .clickable(onClick = onOpenLogs)
                .testTag("open_logs_button"),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 1.dp,
                        color = if (errorCount > 0) MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                        else semantic.outlineSubtle,
                        shape = RoundedCornerShape(24.dp),
                    )
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (errorCount > 0) MaterialTheme.colorScheme.errorContainer
                            else MaterialTheme.colorScheme.primaryContainer
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Terminal,
                        contentDescription = null,
                        tint = if (errorCount > 0) MaterialTheme.colorScheme.onErrorContainer
                        else MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Журнал логов",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = if (logs.isEmpty()) {
                            "Этапы VPN, TUN FD, protect() и вывод ядра"
                        } else if (errorCount > 0) {
                            "Строк: ${logs.size} • Ошибок: $errorCount"
                        } else {
                            "Строк: ${logs.size} • Без ошибок"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (errorCount > 0) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = "Открыть журнал логов",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Backup Export & Import
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = semantic.surfaceContainer,
            tonalElevation = 1.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, semantic.outlineSubtle, RoundedCornerShape(24.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Резервная копия настроек (JSON)",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Сохраняет подписки, серверы, правила маршрутизации, Split Tunneling и оформление.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = onExportBackup,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("export_backup_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Upload,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Экспорт")
                    }
                    OutlinedButton(
                        onClick = onOpenImportBackup,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("import_backup_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Импорт")
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun SettingSwitchRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
        )
    }
}
