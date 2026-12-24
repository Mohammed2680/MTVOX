package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.drawable.Drawable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.common.ByteFormatter
import com.example.core.common.tr
import com.example.data.network.InstalledAppsProvider
import com.example.domain.model.NetworkType
import com.example.domain.model.UsagePoint
import com.example.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun MtvoxCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val ext = MtvoxThemeTokens.colors
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = RoundedCornerShape(20.dp),
        color = containerColor,
        tonalElevation = if (ext.isDark) 2.dp else 0.dp,
        shadowElevation = 0.dp,
        border = androidx.compose.foundation.BorderStroke(
            width = 1.dp,
            color = ext.cardBorder
        )
    ) {
        Column(modifier = Modifier.padding(16.dp), content = content)
    }
}

@Composable
fun TelemetryNumber(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
    fontSize: Int = 24,
    fontWeight: FontWeight = FontWeight.Bold
) {
    Text(
        text = text,
        modifier = modifier,
        color = color,
        fontFamily = JetBrainsMono,
        fontSize = fontSize.sp,
        fontWeight = fontWeight,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
fun AppIconImage(
    packageName: String,
    appName: String,
    appsProvider: InstalledAppsProvider,
    size: Dp = 42.dp
) {
    var bitmap by remember(packageName) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(packageName) {
        bitmap = withContext(Dispatchers.IO) {
            appsProvider.getAppIcon(packageName)?.toSafeBitmap()
        }
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap!!.asImageBitmap(),
            contentDescription = appName,
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(12.dp))
        )
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = appName.take(1).uppercase(),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

private fun Drawable.toSafeBitmap(): Bitmap {
    val w = intrinsicWidth.coerceIn(48, 128)
    val h = intrinsicHeight.coerceIn(48, 128)
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bmp)
    setBounds(0, 0, canvas.width, canvas.height)
    draw(canvas)
    return bmp
}

@Composable
fun PermissionBanner(
    title: String,
    subtitle: String,
    buttonLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = MtvoxThemeTokens.colors
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = ext.warningContainer,
        border = androidx.compose.foundation.BorderStroke(1.dp, ext.warningBorder)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(ext.warning.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.PrivacyTip,
                    contentDescription = null,
                    tint = ext.warning
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = ext.onWarningContainer
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.onWarningContainer.copy(alpha = 0.86f)
                )
                Spacer(Modifier.height(6.dp))
                TextButton(
                    onClick = onAction,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(
                        buttonLabel,
                        color = if (ext.isDark) ext.warning else NavyPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun UsageStackedBarChart(
    points: List<UsagePoint>,
    filter: NetworkType,
    modifier: Modifier = Modifier
) {
    var selectedIdx by remember(points, filter) { mutableStateOf<Int?>(null) }

    val values = points.map { pt ->
        when (filter) {
            NetworkType.WIFI -> pt.wifiBytes to 0L
            NetworkType.MOBILE -> 0L to pt.mobileBytes
            else -> pt.wifiBytes to pt.mobileBytes
        }
    }
    val maxTotal = values.maxOfOrNull { it.first + it.second }?.coerceAtLeast(1L) ?: 1L
    val hasAny = points.any { it.totalBytes > 0L }

    Column(modifier = modifier.fillMaxWidth()) {
        if (!hasAny) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Rounded.BarChart,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(32.dp)
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = tr(
                            "لا توجد بيانات مسجّلة لهذه الفترة بعد",
                            "No recorded usage data for this period yet"
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            return
        }

        // Selected point readout
        val activePoint = selectedIdx?.let { points.getOrNull(it) }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (activePoint != null) {
                Text(
                    text = "${activePoint.label}: ${ByteFormatter.format(activePoint.totalBytes, 1)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            } else {
                Text(
                    text = tr("الذروة: ${ByteFormatter.format(maxTotal, 1)}", "Peak: ${ByteFormatter.format(maxTotal, 1)}"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                LegendDot(MtvoxThemeTokens.colors.wifi, "Wi-Fi")
                LegendDot(MtvoxThemeTokens.colors.mobile, tr("بيانات", "Mobile"))
            }
        }

        val wifiColor = MtvoxThemeTokens.colors.wifi
        val mobileColor = MtvoxThemeTokens.colors.mobile
        val gridColor = MtvoxThemeTokens.colors.chartGrid
        val trackColor = MtvoxThemeTokens.colors.chartTrack

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(152.dp)
        ) {
            val count = points.size.coerceAtLeast(1)
            val slotW = size.width / count
            val barW = (slotW * 0.54f).coerceIn(10f, 44f)
            val bottomY = size.height - 6f

            // Subtle guide lines
            for (i in 0..2) {
                val y = bottomY - (bottomY * (i / 2f) * 0.9f)
                drawLine(
                    color = gridColor,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1f
                )
            }

            values.forEachIndexed { idx, (wifi, mob) ->
                val x = idx * slotW + (slotW - barW) / 2f
                val totalH = ((wifi + mob).toFloat() / maxTotal.toFloat()) * (bottomY - 10f)
                val wifiH = if (wifi + mob > 0L) (wifi.toFloat() / (wifi + mob).toFloat()) * totalH else 0f
                val mobH = totalH - wifiH

                // Background rail
                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset(x, 6f),
                    size = Size(barW, bottomY - 6f),
                    cornerRadius = CornerRadius(10f, 10f)
                )

                if (mobH > 0f) {
                    drawRoundRect(
                        color = mobileColor,
                        topLeft = Offset(x, bottomY - mobH),
                        size = Size(barW, mobH),
                        cornerRadius = CornerRadius(10f, 10f)
                    )
                }
                if (wifiH > 0f) {
                    drawRoundRect(
                        color = wifiColor,
                        topLeft = Offset(x, bottomY - mobH - wifiH),
                        size = Size(barW, wifiH.coerceAtLeast(4f)),
                        cornerRadius = CornerRadius(10f, 10f)
                    )
                }
            }
        }

        // Interactive labels row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            points.forEachIndexed { idx, pt ->
                Text(
                    text = pt.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selectedIdx == idx) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clickable { selectedIdx = if (selectedIdx == idx) null else idx }
                        .padding(horizontal = 2.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun SpeedGaugeCanvas(
    currentMbps: Double,
    maxScaleMbps: Double = 100.0,
    label: String,
    modifier: Modifier = Modifier
) {
    val targetFraction = (currentMbps / maxScaleMbps).toFloat().coerceIn(0f, 1f)
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 200f),
        label = "speed_gauge"
    )
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val primary = MaterialTheme.colorScheme.primary
    val gaugeStart = MtvoxThemeTokens.colors.gaugeStart

    Box(
        modifier = modifier.size(196.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 20.dp.toPx()
            val inset = stroke / 2f + 8f
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            drawArc(
                color = trackColor,
                startAngle = 140f,
                sweepAngle = 260f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            drawArc(
                brush = Brush.sweepGradient(listOf(gaugeStart, MintVibrant, MintAccent)),
                startAngle = 140f,
                sweepAngle = 260f * animatedFraction,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            TelemetryNumber(
                text = String.format(java.util.Locale.US, "%.1f", currentMbps),
                fontSize = 34,
                color = primary
            )
            Text("Mbps", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
        }
    }
}

@Composable
fun SpeedSparklineCanvas(
    samples: List<Long>,
    modifier: Modifier = Modifier,
    lineColor: Color = MintAccent
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(34.dp)
    ) {
        val points = if (samples.size >= 2) samples else listOf(0L, 0L)
        val maxVal = points.maxOrNull()?.coerceAtLeast(1024L) ?: 1024L
        val stepX = size.width / (points.size - 1).coerceAtLeast(1)
        val padY = 4f
        val usableH = (size.height - padY * 2f).coerceAtLeast(1f)

        val linePath = androidx.compose.ui.graphics.Path()
        val fillPath = androidx.compose.ui.graphics.Path()

        points.forEachIndexed { idx, value ->
            val x = idx * stepX
            val normalized = (value.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
            val y = size.height - padY - normalized * usableH
            if (idx == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, size.height)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(size.width, size.height)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(lineColor.copy(alpha = 0.28f), lineColor.copy(alpha = 0.02f))
            )
        )
        drawPath(
            path = linePath,
            color = lineColor,
            style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
        )
        val lastValue = points.last()
        val lastNorm = (lastValue.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
        drawCircle(
            color = lineColor,
            radius = 3.5.dp.toPx(),
            center = Offset(size.width, size.height - padY - lastNorm * usableH)
        )
    }
}

@Composable
fun WifiMobileSplitBar(
    wifiBytes: Long,
    mobileBytes: Long,
    modifier: Modifier = Modifier
) {
    val total = (wifiBytes + mobileBytes).coerceAtLeast(0L)
    val wifiFraction = if (total > 0L) (wifiBytes.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
    val wifiPercent = if (total > 0L) (wifiFraction * 100f).toInt() else 0
    val mobilePercent = if (total > 0L) 100 - wifiPercent else 0

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(Color.White.copy(alpha = 0.16f))
        ) {
            if (total > 0L) {
                if (wifiFraction > 0f) {
                    Box(
                        modifier = Modifier
                            .weight(wifiFraction.coerceAtLeast(0.01f))
                            .fillMaxHeight()
                            .background(Color(0xFF60A5FA))
                    )
                }
                val mobFraction = 1f - wifiFraction
                if (mobFraction > 0f) {
                    Box(
                        modifier = Modifier
                            .weight(mobFraction.coerceAtLeast(0.01f))
                            .fillMaxHeight()
                            .background(MintAccent)
                    )
                }
            }
        }
        if (total > 0L) {
            Spacer(Modifier.height(5.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Wi-Fi $wifiPercent%",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.78f)
                )
                Text(
                    text = tr("البيانات $mobilePercent%", "Mobile $mobilePercent%"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MintAccent.copy(alpha = 0.9f)
                )
            }
        }
    }
}

