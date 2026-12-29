package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.TrafficPoint
import com.example.data.XrayConfigTools
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.PulseTheme
import kotlin.math.max

fun Modifier.springBounce(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.95f,
): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(stiffness = 380f, dampingRatio = 0.65f),
        label = "spring_scale",
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

@Composable
fun ProtocolChip(
    text: String,
    accent: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val bg = if (accent) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        PulseTheme.semantic.surfaceContainerHigh
    }
    val fg = if (accent) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .padding(horizontal = 7.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 10.sp,
            ),
            color = fg,
            maxLines = 1,
        )
    }
}

@Composable
fun PingBadge(
    pingMs: Int?,
    isTimeout: Boolean,
    modifier: Modifier = Modifier,
) {
    val semantic = PulseTheme.semantic
    val (label, dotColor, bgColor) = when {
        isTimeout -> Triple("Таймаут", semantic.danger, semantic.dangerContainer)
        pingMs == null -> Triple("— мс", MaterialTheme.colorScheme.onSurfaceVariant, semantic.surfaceContainerHigh)
        pingMs < 80 -> Triple("${pingMs} мс", semantic.connected, semantic.connectedContainer)
        pingMs <= 180 -> Triple("${pingMs} мс", semantic.warning, semantic.warningContainer)
        else -> Triple("${pingMs} мс", semantic.danger, semantic.dangerContainer)
    }

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
            ),
            color = dotColor,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
fun <T> ExpressiveSegmentedControl(
    items: List<T>,
    selectedItem: T,
    labelProvider: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    testTagPrefix: String = "segment",
) {
    val selectedIndex = items.indexOf(selectedItem).coerceAtLeast(0)
    val trackColor = PulseTheme.semantic.surfaceContainer
    val pillColor = MaterialTheme.colorScheme.primaryContainer

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(50.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(trackColor)
            .border(1.dp, PulseTheme.semantic.outlineSubtle, RoundedCornerShape(26.dp))
            .padding(4.dp),
    ) {
        val segmentWidth = maxWidth / items.size.coerceAtLeast(1)
        val indicatorOffset by animateDpAsState(
            targetValue = segmentWidth * selectedIndex,
            animationSpec = spring(stiffness = 380f, dampingRatio = 0.68f),
            label = "segment_indicator",
        )

        Box(
            modifier = Modifier
                .offset(x = indicatorOffset)
                .width(segmentWidth)
                .fillMaxHeight()
                .clip(RoundedCornerShape(22.dp))
                .background(pillColor),
        )

        Row(modifier = Modifier.fillMaxSize()) {
            items.forEachIndexed { index, item ->
                val isSelected = index == selectedIndex
                val interaction = remember { MutableInteractionSource() }
                val textColor by animateColorAsState(
                    targetValue = if (isSelected) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    animationSpec = spring(stiffness = 380f, dampingRatio = 0.8f),
                    label = "segment_text_color",
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .springBounce(interaction, 0.96f)
                        .clip(RoundedCornerShape(22.dp))
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            onClick = { onSelect(item) },
                        )
                        .testTag("${testTagPrefix}_$index"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = labelProvider(item),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 12.sp,
                        ),
                        color = textColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
fun TrafficMonitorCanvas(
    history: List<TrafficPoint>,
    isConnected: Boolean,
    downloadKbps: Float,
    uploadKbps: Float,
    totalDownloadBytes: Long,
    totalUploadBytes: Long,
    modifier: Modifier = Modifier,
) {
    val semantic = PulseTheme.semantic
    val dlColor = if (isConnected) semantic.connected else MaterialTheme.colorScheme.primary
    val ulColor = MaterialTheme.colorScheme.secondary
    val gridColor = semantic.outlineSubtle.copy(alpha = 0.55f)

    // Smooth per-frame interpolation buffers (60–120 FPS rendering from 2 Hz data feed)
    val smoothDl = remember { mutableStateListOf<Float>().apply { repeat(28) { add(0f) } } }
    val smoothUl = remember { mutableStateListOf<Float>().apply { repeat(28) { add(0f) } } }

    LaunchedEffect(history) {
        val targetSize = history.size
        while (smoothDl.size < targetSize) smoothDl.add(0f)
        while (smoothUl.size < targetSize) smoothUl.add(0f)
        val start = System.nanoTime()
        while ((System.nanoTime() - start) < 900_000_000L) {
            withFrameNanos {
                val factor = 0.14f
                for (i in 0 until targetSize) {
                    val targetD = history[i].downloadKbps
                    val targetU = history[i].uploadKbps
                    smoothDl[i] = smoothDl[i] + (targetD - smoothDl[i]) * factor
                    smoothUl[i] = smoothUl[i] + (targetU - smoothUl[i]) * factor
                }
            }
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = semantic.surfaceContainer,
        tonalElevation = 1.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, semantic.outlineSubtle, RoundedCornerShape(24.dp))
                .padding(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Монитор трафика",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (isConnected) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(semantic.connectedContainer)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = "LIVE",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = semantic.connected,
                            )
                        }
                    }
                }
                Text(
                    text = "Σ ${XrayConfigTools.formatTrafficBytes(totalDownloadBytes + totalUploadBytes)}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                SpeedStatItem(
                    label = "Загрузка",
                    speed = XrayConfigTools.formatSpeedKbps(downloadKbps),
                    total = XrayConfigTools.formatTrafficBytes(totalDownloadBytes),
                    color = dlColor,
                    dashed = false,
                    modifier = Modifier.weight(1f),
                )
                SpeedStatItem(
                    label = "Отдача",
                    speed = XrayConfigTools.formatSpeedKbps(uploadKbps),
                    total = XrayConfigTools.formatTrafficBytes(totalUploadBytes),
                    color = ulColor,
                    dashed = true,
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(84.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(semantic.surfaceContainerHigh.copy(alpha = 0.5f)),
            ) {
                val w = size.width
                val h = size.height
                val topPad = 10f
                val bottomPad = 10f
                val usableH = (h - topPad - bottomPad).coerceAtLeast(1f)

                // Horizontal reference grid lines
                for (i in 1..3) {
                    val y = topPad + (usableH / 4f) * i
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1.2f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 10f)),
                    )
                }

                val count = smoothDl.size.coerceAtLeast(2)
                var maxVal = 640f
                for (i in 0 until count) {
                    maxVal = max(maxVal, smoothDl[i])
                    maxVal = max(maxVal, smoothUl[i])
                }
                maxVal *= 1.18f

                val stepX = w / (count - 1).toFloat()

                fun buildSmoothPath(values: List<Float>, baselineOffset: Float = 0f): Path {
                    val path = Path()
                    val firstNorm = (values[0] / maxVal).coerceIn(0f, 1f)
                    val firstY = topPad + usableH * (1f - firstNorm) - baselineOffset
                    path.moveTo(0f, firstY.coerceIn(topPad, h - 2f))
                    for (i in 1 until count) {
                        val prevX = (i - 1) * stepX
                        val prevY = (topPad + usableH * (1f - (values[i - 1] / maxVal).coerceIn(0f, 1f)) - baselineOffset)
                            .coerceIn(topPad, h - 2f)
                        val currX = i * stepX
                        val currY = (topPad + usableH * (1f - (values[i] / maxVal).coerceIn(0f, 1f)) - baselineOffset)
                            .coerceIn(topPad, h - 2f)
                        val midX = (prevX + currX) * 0.5f
                        path.cubicTo(midX, prevY, midX, currY, currX, currY)
                    }
                    return path
                }

                val dlPath = buildSmoothPath(smoothDl, baselineOffset = 4f)
                val fillPath = Path().apply {
                    addPath(dlPath)
                    lineTo(w, h)
                    lineTo(0f, h)
                    close()
                }
                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            dlColor.copy(alpha = if (isConnected) 0.34f else 0.16f),
                            dlColor.copy(alpha = 0.02f),
                        ),
                        startY = topPad,
                        endY = h,
                    ),
                )

                // Upload dashed line (slightly lifted above bottom edge when idle)
                val ulPath = buildSmoothPath(smoothUl, baselineOffset = 0f)
                drawPath(
                    path = ulPath,
                    color = ulColor.copy(alpha = if (isConnected) 0.92f else 0.65f),
                    style = Stroke(
                        width = 3.2f,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 9f)),
                    ),
                )

                // Download solid line
                drawPath(
                    path = dlPath,
                    color = dlColor.copy(alpha = if (isConnected) 1f else 0.78f),
                    style = Stroke(
                        width = 4.2f,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )

                // Live endpoint dot
                val lastY = (topPad + usableH * (1f - (smoothDl[count - 1] / maxVal).coerceIn(0f, 1f)) - 4f)
                    .coerceIn(topPad, h - 2f)
                drawCircle(
                    color = dlColor.copy(alpha = if (isConnected) 0.30f else 0.20f),
                    radius = if (isConnected) 11f else 8f,
                    center = Offset(w - 5f, lastY),
                )
                drawCircle(
                    color = dlColor,
                    radius = 4.8f,
                    center = Offset(w - 5f, lastY),
                )
            }
        }
    }
}

@Composable
private fun SpeedStatItem(
    label: String,
    speed: String,
    total: String,
    color: Color,
    dashed: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(if (dashed) 12.dp else 10.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(color),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = speed,
            style = MaterialTheme.typography.titleMedium.copy(
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold,
            ),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
        Text(
            text = "Всего: $total",
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 10.sp,
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
