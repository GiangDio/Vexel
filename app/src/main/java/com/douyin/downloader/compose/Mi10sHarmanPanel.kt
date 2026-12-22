package com.douyin.downloader.compose

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import com.douyin.downloader.compose.VexelText as Text
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.douyin.downloader.R
import java.util.Locale
import kotlin.math.abs
import kotlin.math.round

@Composable
fun BrandLogoSelectorButton(
    drawableRes: Int,
    contentDescription: String,
    selected: Boolean,
    brandColor: Color,
    brandOnColor: Color,
    palette: VexelPalette,
    logoWidthFraction: Float = 0.72f,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .height(42.dp)
            .clip(shape)
            .background(if (selected) brandColor else palette.secondaryFill)
            .bouncyClick(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = drawableRes),
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            colorFilter = ColorFilter.tint(if (selected) brandOnColor else palette.label),
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(logoWidthFraction)
        )
    }
}

@Composable
fun Mi10sHarmanQuickSection(
    dspState: HarmanDspState,
    palette: VexelPalette,
    onSelectScenario: (Mi10sScenario) -> Unit,
    onOpenAdvancedSheet: () -> Unit
) {
    val effScenario = if (dspState.mi10sScenario == Mi10sScenario.SMART) {
        dspState.mi10sResolvedScenario
    } else {
        dspState.mi10sScenario
    }
    val hasEq7Offset = dspState.mi10sEq7Bands.any { abs(it) >= 0.05f }

    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Hiệu ứng âm thanh",
                color = palette.label,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            if (dspState.mi10sScenario == Mi10sScenario.SMART) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(palette.accent.copy(alpha = 0.14f))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(
                        "Tự động: ${effScenario.label}",
                        color = palette.accent,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Mi10sScenario.entries.forEach { sc ->
                val selected = dspState.mi10sScenario == sc
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) palette.accent else palette.secondaryFill)
                        .bouncyClick { onSelectScenario(sc) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = sc.label,
                        color = if (selected) palette.onAccent else palette.label,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Seamless flat action row (no border) opening Advanced EQ Sheet
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(palette.secondaryFill)
                .bouncyClick { onOpenAdvancedSheet() }
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Chỉnh âm chi tiết",
                    color = palette.label,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold
                )
                val summary = buildList {
                    if (hasEq7Offset) add("Đã tùy chỉnh")
                    if (dspState.mi10sMms0Enabled) add("Tự cân bằng")
                    if (dspState.mi10sMaxBassBoost) add("Trầm tối đa")
                    if (dspState.mi10sEarCompen != Mi10sEarCompen.OFF) add(dspState.mi10sEarCompen.label)
                }.joinToString(" · ").ifEmpty { "Chọn kiểu nhạc và thanh kéo" }
                Text(
                    summary,
                    color = palette.secondaryLabel,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                "Mở ›",
                color = palette.accent,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun Mi10sHarmanAdvancedDialog(
    dspState: HarmanDspState,
    volPct: Int,
    palette: VexelPalette,
    onDismiss: () -> Unit,
    onSelectScenario: (Mi10sScenario) -> Unit,
    onToggleMms0: (Boolean) -> Unit,
    onToggleMaxBass: (Boolean) -> Unit,
    onSelectEarCompen: (Mi10sEarCompen) -> Unit,
    onEq7BandChange: (Int, Float) -> Unit,
    onApplyEq7Preset: (List<Float>) -> Unit,
    onResetEq7: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 680.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(palette.card)
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_harman_kardon_logo),
                    contentDescription = "Harman Kardon",
                    contentScale = ContentScale.Fit,
                    colorFilter = ColorFilter.tint(palette.accent),
                    modifier = Modifier
                        .height(22.dp)
                        .widthIn(max = 150.dp)
                )
                Spacer(Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.secondaryFill)
                        .bouncyClick { onDismiss() }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        "Xong",
                        color = palette.label,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            HorizontalDivider(thickness = 0.6.dp, color = palette.border.copy(alpha = 0.5f))
            Spacer(Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
            ) {
                Mi10sHarmanControlPanel(
                    dspState = dspState,
                    volPct = volPct,
                    palette = palette,
                    onSelectScenario = onSelectScenario,
                    onToggleMms0 = onToggleMms0,
                    onToggleMaxBass = onToggleMaxBass,
                    onSelectEarCompen = onSelectEarCompen,
                    onEq7BandChange = onEq7BandChange,
                    onApplyEq7Preset = onApplyEq7Preset,
                    onResetEq7 = onResetEq7
                )
            }
        }
    }
}

@Composable
fun Mi10sHarmanLogoButton(
    selected: Boolean,
    palette: VexelPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(11.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(shape)
            .background(if (selected) palette.accent else palette.secondaryFill)
            .border(
                width = if (selected) 1.dp else 0.7.dp,
                color = if (selected) palette.accent else palette.border.copy(alpha = 0.65f),
                shape = shape
            )
            .bouncyClick(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_harman_kardon_logo),
            contentDescription = "Harman Kardon",
            contentScale = ContentScale.Fit,
            colorFilter = ColorFilter.tint(if (selected) palette.onAccent else palette.label),
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(0.62f)
        )
    }
}

@Composable
fun Mi10sHarmanControlPanel(
    dspState: HarmanDspState,
    volPct: Int,
    palette: VexelPalette,
    onSelectScenario: (Mi10sScenario) -> Unit,
    onToggleMms0: (Boolean) -> Unit,
    onToggleMaxBass: (Boolean) -> Unit,
    onSelectEarCompen: (Mi10sEarCompen) -> Unit,
    onEq7BandChange: (Int, Float) -> Unit,
    onApplyEq7Preset: (List<Float>) -> Unit,
    onResetEq7: () -> Unit
) {
    var showSpecs by remember { mutableStateOf(false) }
    var activeSliderIdx by remember { mutableStateOf<Int?>(null) }

    val effScenario = if (dspState.mi10sScenario == Mi10sScenario.SMART) {
        dspState.mi10sResolvedScenario
    } else {
        dspState.mi10sScenario
    }
    val matchingPresetId = remember(dspState.mi10sEq7Bands) {
        Mi10sHarmanSpec.findMatchingPresetId(dspState.mi10sEq7Bands)
    }
    val switchColors = SwitchDefaults.colors(
        checkedThumbColor = palette.onAccent,
        checkedTrackColor = palette.accent,
        uncheckedThumbColor = palette.secondaryLabel,
        uncheckedTrackColor = palette.secondaryFill,
        uncheckedBorderColor = palette.border
    )
    val dividerColor = palette.border.copy(alpha = 0.45f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = tween(200)),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1. 4 Scenario Modes (Thông minh | Nhạc | Video | Giọng nói)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Hiệu ứng âm thanh",
                    color = palette.label,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                if (dspState.mi10sScenario == Mi10sScenario.SMART) {
                    val badgeText = "Đang áp dụng: ${effScenario.label}"
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(palette.accent.copy(alpha = 0.14f))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            badgeText,
                            color = palette.accent,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Mi10sScenario.entries.forEach { sc ->
                    val selected = dspState.mi10sScenario == sc
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (selected) palette.accent else palette.secondaryFill)
                            .bouncyClick { onSelectScenario(sc) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = sc.label,
                            color = if (selected) palette.onAccent else palette.label,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        HorizontalDivider(thickness = 0.5.dp, color = dividerColor)

        // 2. 7-band EQ + Built-in Presets
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Tùy chỉnh âm thanh",
                    color = palette.label,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                val activeLabel = activeSliderIdx?.let { idx ->
                    val v = dspState.mi10sEq7Bands.getOrElse(idx) { 0f }
                    val sign = if (v > 0f) "+" else ""
                    "${Mi10sHarmanSpec.EQ7_FULL_LABELS[idx]}: $sign${String.format(Locale.US, "%.1f", v)} dB"
                }
                if (activeLabel != null) {
                    Text(
                        activeLabel,
                        color = palette.accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.width(8.dp))
                }
                val hasOffset = dspState.mi10sEq7Bands.any { abs(it) >= 0.05f }
                if (hasOffset) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(palette.secondaryFill)
                            .bouncyClick { onResetEq7() }
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            "Đặt lại",
                            color = palette.label,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            // 11 MIUI built-in presets strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Mi10sHarmanSpec.BUILT_IN_EQ7_PRESETS.forEach { preset ->
                    val isMatch = matchingPresetId == preset.id
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isMatch) palette.accent else palette.secondaryFill)
                            .bouncyClick { onApplyEq7Preset(preset.bands7) }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = preset.name,
                            color = if (isMatch) palette.onAccent else palette.label,
                            fontSize = 11.sp,
                            fontWeight = if (isMatch) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }

            // 7 Vertical Sliders (independent per-column pointer capture -> zero bleed to neighbors)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.secondaryFill.copy(alpha = 0.45f))
                    .padding(horizontal = 6.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                for (i in 0 until Mi10sHarmanSpec.EQ7_COUNT) {
                    val value = dspState.mi10sEq7Bands.getOrElse(i) { 0f }
                    Mi10sVerticalBandSlider(
                        label = Mi10sHarmanSpec.EQ7_LABELS[i],
                        value = value,
                        isActive = activeSliderIdx == i,
                        palette = palette,
                        onActiveChange = { active ->
                            activeSliderIdx = if (active) i else if (activeSliderIdx == i) null else activeSliderIdx
                        },
                        onValueChange = { next -> onEq7BandChange(i, next) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        HorizontalDivider(thickness = 0.5.dp, color = dividerColor)

        // 3. Dynamic Volume & Max Bass toggles (plain everyday Vietnamese)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Tự cân bằng theo âm lượng",
                    color = palette.label,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(10.dp))
                Switch(
                    checked = dspState.mi10sMms0Enabled,
                    onCheckedChange = onToggleMms0,
                    colors = switchColors
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Tăng trầm tối đa",
                        color = palette.label,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (dspState.mi10sMaxBassBoost && volPct >= 70) {
                        Text(
                            "Âm lượng $volPct%: nên hạ dưới 70% để tránh rè loa.",
                            color = Color(0xFFEF4444),
                            fontSize = 11.sp,
                            lineHeight = 15.sp
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Switch(
                    checked = dspState.mi10sMaxBassBoost,
                    onCheckedChange = onToggleMaxBass,
                    colors = switchColors
                )
            }
        }

        HorizontalDivider(thickness = 0.5.dp, color = dividerColor)

        // 4. Age-based sound optimization (plain labels, no frequency jargon)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "Tối ưu theo độ tuổi",
                color = palette.label,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val shortLabels = mapOf(
                    Mi10sEarCompen.OFF to "Tắt",
                    Mi10sEarCompen.UNDER_30 to "< 30 tuổi",
                    Mi10sEarCompen.AGE_30_60 to "30–60",
                    Mi10sEarCompen.OVER_60 to "> 60 tuổi"
                )
                Mi10sEarCompen.entries.forEach { ear ->
                    val selected = dspState.mi10sEarCompen == ear
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(31.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) palette.accent else palette.secondaryFill)
                            .bouncyClick { onSelectEarCompen(ear) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = shortLabels[ear] ?: ear.label,
                            color = if (selected) palette.onAccent else palette.label,
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Mi10sVerticalBandSlider(
    label: String,
    value: Float,
    isActive: Boolean,
    palette: VexelPalette,
    onActiveChange: (Boolean) -> Unit,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var heightPx by remember { mutableFloatStateOf(1f) }
    val currentVal by rememberUpdatedState(value)
    val onValChangeState by rememberUpdatedState(onValueChange)
    val onActiveState by rememberUpdatedState(onActiveChange)

    val formattedVal = remember(value) {
        val v = Mi10sHarmanSpec.clampEq7(value)
        val sign = if (v > 0f) "+" else ""
        if (abs(v - round(v)) < 0.01f) "$sign${round(v).toInt()}" else "$sign${String.format(Locale.US, "%.1f", v)}"
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = formattedVal,
            color = if (isActive || abs(value) >= 0.05f) palette.accent else palette.secondaryLabel,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(108.dp)
                .onSizeChanged { heightPx = it.height.toFloat().coerceAtLeast(1f) }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        onActiveState(true)
                        fun yToDb(y: Float): Float {
                            val pad = 10f
                            val usable = (heightPx - pad * 2f).coerceAtLeast(1f)
                            val frac = 1f - ((y - pad) / usable).coerceIn(0f, 1f)
                            val raw = Mi10sHarmanSpec.MIN_EQ7_DB + frac * (Mi10sHarmanSpec.MAX_EQ7_DB - Mi10sHarmanSpec.MIN_EQ7_DB)
                            return Mi10sHarmanSpec.clampEq7(raw)
                        }
                        var lastEmitted = currentVal
                        val firstDb = yToDb(down.position.y)
                        if (firstDb != lastEmitted) {
                            lastEmitted = firstDb
                            onValChangeState(firstDb)
                        }
                        down.consume()
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                            val nextDb = yToDb(change.position.y)
                            if (nextDb != lastEmitted) {
                                lastEmitted = nextDb
                                onValChangeState(nextDb)
                            }
                            change.consume()
                        }
                        onActiveState(false)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val pad = 10f
                val trackW = 4.dp.toPx()
                val usable = (size.height - pad * 2f).coerceAtLeast(1f)
                val zeroY = pad + usable * 0.5f
                val frac = ((value - Mi10sHarmanSpec.MIN_EQ7_DB) / (Mi10sHarmanSpec.MAX_EQ7_DB - Mi10sHarmanSpec.MIN_EQ7_DB)).coerceIn(0f, 1f)
                val thumbY = pad + usable * (1f - frac)

                // Track background
                drawRoundRect(
                    color = palette.border.copy(alpha = 0.55f),
                    topLeft = Offset(cx - trackW / 2f, pad),
                    size = Size(trackW, usable),
                    cornerRadius = CornerRadius(trackW / 2f, trackW / 2f)
                )
                // Zero-dB center tick
                drawLine(
                    color = palette.secondaryLabel.copy(alpha = 0.5f),
                    start = Offset(cx - 6.dp.toPx(), zeroY),
                    end = Offset(cx + 6.dp.toPx(), zeroY),
                    strokeWidth = 1.dp.toPx()
                )
                // Active fill from zeroY to thumbY
                val fillTop = minOf(zeroY, thumbY)
                val fillH = abs(thumbY - zeroY)
                if (fillH > 0.5f) {
                    drawRoundRect(
                        color = palette.accent,
                        topLeft = Offset(cx - trackW / 2f, fillTop),
                        size = Size(trackW, fillH),
                        cornerRadius = CornerRadius(trackW / 2f, trackW / 2f)
                    )
                }
                // Thumb dot
                val r = if (isActive) 7.5.dp.toPx() else 6.dp.toPx()
                drawCircle(
                    color = palette.accent,
                    radius = r,
                    center = Offset(cx, thumbY)
                )
                drawCircle(
                    color = palette.card,
                    radius = r * 0.42f,
                    center = Offset(cx, thumbY)
                )
            }
        }

        Text(
            text = label,
            color = palette.secondaryLabel,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
    }
}
