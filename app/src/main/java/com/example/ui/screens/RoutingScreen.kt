package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AdsClick
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.DohProvider
import com.example.data.SplitTunnelMode
import com.example.ui.PulseUiState
import com.example.ui.components.ExpressiveSegmentedControl
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.PulseTheme

@Composable
fun RoutingScreen(
    state: PulseUiState,
    onToggleBypassRu: (Boolean) -> Unit,
    onToggleBlockAds: (Boolean) -> Unit,
    onToggleBlockQuic: (Boolean) -> Unit,
    onToggleSmartDns: (Boolean) -> Unit,
    onSelectDoh: (DohProvider) -> Unit,
    onSelectSplitMode: (SplitTunnelMode) -> Unit,
    onSearchChange: (String) -> Unit,
    onToggleApp: (String) -> Unit,
    onAddCustomPackage: (String) -> Unit,
    onRemoveCustomPackage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = PulseTheme.semantic
    val routing = state.routing
    var customPackageInput by remember { mutableStateOf("") }

    val filteredApps = remember(routing.splitApps, state.splitSearchQuery) {
        val q = state.splitSearchQuery.trim().lowercase()
        if (q.isEmpty()) routing.splitApps
        else routing.splitApps.filter {
            it.name.lowercase().contains(q) ||
                it.packageName.lowercase().contains(q) ||
                it.category.lowercase().contains(q)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column {
            Text(
                text = "Маршруты",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "Правила трафика, DNS и разделение приложений",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // Core Routing Rules Card
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = semantic.surfaceContainer,
            tonalElevation = 1.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, semantic.outlineSubtle, RoundedCornerShape(24.dp))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                RouteToggleRow(
                    icon = Icons.Rounded.Language,
                    title = "Обход сайтов и IP РФ",
                    subtitle = "geoip:ru, geosite:category-ru напрямую",
                    checked = routing.bypassRu,
                    onCheckedChange = onToggleBypassRu,
                    testTag = "toggle_bypass_ru",
                )
                HorizontalDivider(color = semantic.outlineSubtle.copy(alpha = 0.6f))
                RouteToggleRow(
                    icon = Icons.Rounded.AdsClick,
                    title = "Блокировка рекламы",
                    subtitle = "geosite:category-ads-all → block",
                    checked = routing.blockAds,
                    onCheckedChange = onToggleBlockAds,
                    testTag = "toggle_block_ads",
                )
                HorizontalDivider(color = semantic.outlineSubtle.copy(alpha = 0.6f))
                RouteToggleRow(
                    icon = Icons.Rounded.Speed,
                    title = "Блокировка QUIC (UDP 443)",
                    subtitle = "Повышает стабильность Reality и YouTube",
                    checked = routing.blockQuic,
                    onCheckedChange = onToggleBlockQuic,
                    testTag = "toggle_block_quic",
                )
                HorizontalDivider(color = semantic.outlineSubtle.copy(alpha = 0.6f))
                RouteToggleRow(
                    icon = Icons.Rounded.Dns,
                    title = "Умный DNS (DoH)",
                    subtitle = "Шифрование запросов через HTTPS",
                    checked = routing.smartDnsEnabled,
                    onCheckedChange = onToggleSmartDns,
                    testTag = "toggle_smart_dns",
                )

                AnimatedVisibility(
                    visible = routing.smartDnsEnabled,
                    enter = expandVertically(spring(stiffness = 380f, dampingRatio = 0.78f)) + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp, bottom = 10.dp),
                    ) {
                        ExpressiveSegmentedControl(
                            items = DohProvider.entries,
                            selectedItem = routing.dohProvider,
                            labelProvider = { it.labelRu },
                            onSelect = onSelectDoh,
                            testTagPrefix = "doh_provider",
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = routing.dohProvider.url,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.5.sp,
                            ),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 6.dp),
                        )
                    }
                }
            }
        }

        // Split Tunneling Section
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = "Split Tunneling",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Выбрано приложений: ${routing.splitApps.count { it.selected }}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                ExpressiveSegmentedControl(
                    items = SplitTunnelMode.entries,
                    selectedItem = routing.splitTunnelMode,
                    labelProvider = { it.labelRu },
                    onSelect = onSelectSplitMode,
                    testTagPrefix = "split_mode",
                )

                // Search field
                OutlinedTextField(
                    value = state.splitSearchQuery,
                    onValueChange = onSearchChange,
                    placeholder = { Text("Поиск приложения или пакета...") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    trailingIcon = {
                        if (state.splitSearchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchChange("") }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Очистить поиск")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedBorderColor = semantic.outlineSubtle,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("split_search_input"),
                )

                // Custom package name add row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = customPackageInput,
                        onValueChange = { customPackageInput = it },
                        placeholder = {
                            Text(
                                "com.example.app",
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            unfocusedBorderColor = semantic.outlineSubtle,
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("custom_package_input"),
                    )
                    FilledTonalIconButton(
                        onClick = {
                            if (customPackageInput.isNotBlank()) {
                                onAddCustomPackage(customPackageInput)
                                customPackageInput = ""
                            }
                        },
                        modifier = Modifier.testTag("add_custom_package_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Добавить пакет приложения",
                        )
                    }
                }

                // App checklist
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    filteredApps.forEach { entry ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (entry.selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                    else semantic.surfaceContainerHigh
                                )
                                .clickable { onToggleApp(entry.id) }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                                .testTag("split_app_${entry.id}"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = entry.selected,
                                onCheckedChange = { onToggleApp(entry.id) },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = MaterialTheme.colorScheme.primary,
                                ),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.name,
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = if (entry.selected) FontWeight.SemiBold else FontWeight.Medium,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${entry.packageName} • ${entry.category}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.sp,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (entry.isCustom) {
                                IconButton(
                                    onClick = { onRemoveCustomPackage(entry.id) },
                                    modifier = Modifier.testTag("remove_custom_${entry.id}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Удалить пакет",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }

                    if (filteredApps.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 18.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Ничего не найдено по запросу",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun RouteToggleRow(
    icon: ImageVector,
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
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(
                    if (checked) MaterialTheme.colorScheme.primaryContainer
                    else PulseTheme.semantic.surfaceContainerHigh
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (checked) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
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
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
        )
    }
}
