package com.douyin.downloader.compose

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import com.douyin.downloader.compose.VexelText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.abs

@Composable
fun HarmanEqCurveChart(
    gains: FloatArray,
    activeBandIndex: Int?,
    isOff: Boolean,
    palette: VexelPalette,
    modifier: Modifier = Modifier,
    visualizerFrame: VisualizerFrame = VisualizerFrame()
) {
    val count = HarmanEqSpec.BAND_COUNT
    val animatedGains = FloatArray(count) { i ->
        val target = gains.getOrElse(i) { 0f }.coerceIn(-8f, 16f)
        animateFloatAsState(
            targetValue = target,
            animationSpec = tween(durationMillis = 120),
            label = "curveGain$i"
        ).value
    }

    val curveColor = if (isOff) palette.secondaryLabel.copy(alpha = 0.45f) else palette.accent
    val gridColor = palette.border.copy(alpha = 0.55f)
    val zeroLineColor = palette.secondaryLabel.copy(alpha = 0.45f)
    val dbLevels = listOf(12f, 6f, 0f, -6f)

    Column(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val leftPad = 28.dp.toPx()
                val rightPad = 8.dp.toPx()
                val topPad = 8.dp.toPx()
                val bottomPad = 8.dp.toPx()
                val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

                val minDb = -8f
                val maxDb = 16f
                fun yForDb(db: Float): Float {
                    val norm = ((db - minDb) / (maxDb - minDb)).coerceIn(0f, 1f)
                    return topPad + plotH * (1f - norm)
                }

                // Grid lines (+12, +6, 0, -6 dB)
                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                for (db in dbLevels) {
                    val y = yForDb(db)
                    drawLine(
                        color = if (db == 0f) zeroLineColor else gridColor,
                        start = Offset(leftPad, y),
                        end = Offset(size.width - rightPad, y),
                        strokeWidth = if (db == 0f) 1.2.dp.toPx() else 0.7.dp.toPx(),
                        pathEffect = if (db == 0f) null else dashEffect
                    )
                }

                // Real-time 24-bar logarithmic RTA spectrum behind the Bezier curve
                if (visualizerFrame.active && visualizerFrame.bars.isNotEmpty()) {
                    val barCount = visualizerFrame.bars.size
                    val gap = 2.5.dp.toPx()
                    val bw = ((plotW - gap * (barCount - 1)) / barCount).coerceAtLeast(2.dp.toPx())
                    val barRadius = CornerRadius(bw / 2f, bw / 2f)
                    val baseY = topPad + plotH
                    val specColor = if (isOff) palette.secondaryLabel.copy(alpha = 0.24f) else palette.accent.copy(alpha = 0.24f)
                    val peakColor = if (isOff) palette.secondaryLabel.copy(alpha = 0.48f) else palette.accent.copy(alpha = 0.62f)

                    for (b in 0 until barCount) {
                        val lv = visualizerFrame.bars[b].coerceIn(0f, 1f)
                        val pk = visualizerFrame.peaks.getOrElse(b) { lv }.coerceIn(0f, 1f)
                        val bx = leftPad + b * (bw + gap)
                        if (lv > 0.02f) {
                            val bh = (plotH * 0.92f * lv).coerceAtLeast(bw)
                            drawRoundRect(
                                color = specColor,
                                topLeft = Offset(bx, baseY - bh),
                                size = Size(bw, bh),
                                cornerRadius = barRadius
                            )
                        }
                        if (pk > 0.05f) {
                            val py = baseY - (plotH * 0.92f * pk)
                            drawRoundRect(
                                color = peakColor,
                                topLeft = Offset(bx, (py - 2.dp.toPx()).coerceAtLeast(topPad)),
                                size = Size(bw, 2.dp.toPx()),
                                cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
                            )
                        }
                    }
                }

                // Points for all 10 bands
                val stepX = if (count > 1) plotW / (count - 1) else plotW
                val pts = List(count) { i ->
                    Offset(leftPad + i * stepX, yForDb(animatedGains[i]))
                }

                // Smooth Catmull-Rom -> cubic Bezier path
                val strokePath = Path().apply {
                    moveTo(pts.first().x, pts.first().y)
                    for (i in 0 until pts.size - 1) {
                        val p0 = pts[(i - 1).coerceAtLeast(0)]
                        val p1 = pts[i]
                        val p2 = pts[i + 1]
                        val p3 = pts[(i + 2).coerceAtMost(pts.lastIndex)]
                        val c1x = p1.x + (p2.x - p0.x) / 6f
                        val c1y = (p1.y + (p2.y - p0.y) / 6f).coerceIn(topPad, topPad + plotH)
                        val c2x = p2.x - (p3.x - p1.x) / 6f
                        val c2y = (p2.y - (p3.y - p1.y) / 6f).coerceIn(topPad, topPad + plotH)
                        cubicTo(c1x, c1y, c2x, c2y, p2.x, p2.y)
                    }
                }

                val fillPath = Path().apply {
                    addPath(strokePath)
                    lineTo(pts.last().x, topPad + plotH)
                    lineTo(pts.first().x, topPad + plotH)
                    close()
                }

                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            curveColor.copy(alpha = if (isOff) 0.12f else 0.28f),
                            curveColor.copy(alpha = 0.01f)
                        ),
                        startY = topPad,
                        endY = topPad + plotH
                    )
                )

                drawPath(
                    path = strokePath,
                    color = curveColor,
                    style = Stroke(
                        width = 2.4.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )

                // Nodes
                pts.forEachIndexed { i, pt ->
                    val isActive = activeBandIndex == i
                    if (isActive) {
                        drawCircle(
                            color = curveColor.copy(alpha = 0.24f),
                            radius = 9.dp.toPx(),
                            center = pt
                        )
                    }
                    drawCircle(
                        color = palette.card,
                        radius = if (isActive) 4.5.dp.toPx() else 2.8.dp.toPx(),
                        center = pt
                    )
                    drawCircle(
                        color = curveColor,
                        radius = if (isActive) 3.4.dp.toPx() else 2.0.dp.toPx(),
                        center = pt
                    )
                }
            }

            // Left dB axis labels
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(26.dp)
                    .padding(vertical = 2.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                listOf("+12", "+6", "0", "-6").forEach { lbl ->
                    Text(
                        text = lbl,
                        color = palette.secondaryLabel.copy(alpha = 0.8f),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.End,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 26.dp, end = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            HarmanEqSpec.BAND_LABELS.forEachIndexed { idx, lbl ->
                val active = activeBandIndex == idx
                Text(
                    text = lbl,
                    color = if (active) palette.accent else palette.secondaryLabel,
                    fontSize = 9.5.sp,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                )
            }
        }
    }
}

@Composable
fun Harman10BandFaderDeck(
    bandOffsets: List<Float>,
    palette: VexelPalette,
    activeBandIndex: Int?,
    onActiveBandChange: (Int?) -> Unit,
    onBandChange: (Int, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val currentOffsets by rememberUpdatedState(bandOffsets)
    val currentOnBandChange by rememberUpdatedState(onBandChange)
    val currentOnActiveChange by rememberUpdatedState(onActiveBandChange)
    var lastHapticBand by remember { mutableIntStateOf(-1) }
    var lastHapticVal by remember { mutableFloatStateOf(Float.NaN) }

    Column(modifier = modifier.fillMaxWidth()) {
        // Floating active readout pill
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp),
            contentAlignment = Alignment.Center
        ) {
            val activeIdx = activeBandIndex
            androidx.compose.animation.AnimatedVisibility(
                visible = activeIdx != null && activeIdx in 0 until HarmanEqSpec.BAND_COUNT,
                enter = fadeIn(tween(100)),
                exit = fadeOut(tween(150))
            ) {
                if (activeIdx != null && activeIdx in 0 until HarmanEqSpec.BAND_COUNT) {
                    val valDb = currentOffsets.getOrElse(activeIdx) { 0f }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(palette.accent.copy(alpha = 0.14f))
                            .padding(horizontal = 10.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "${HarmanEqSpec.BAND_FULL_LABELS[activeIdx]}   ${HarmanEqSpec.formatDb(valDb)}",
                            color = palette.accent,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            if (activeIdx == null) {
                Text(
                    text = "Kéo lên xuống từng cột để tinh chỉnh chính xác",
                    color = palette.secondaryLabel,
                    fontSize = 11.sp
                )
            }
        }

        Spacer(Modifier.height(4.dp))

        // Unified 10-column studio fader surface
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(palette.secondaryFill.copy(alpha = 0.45f))
                .pointerInput(Unit) {
                    fun updateAt(pos: Offset) {
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        val padV = 14.dp.toPx()
                        val trackH = (h - padV * 2f).coerceAtLeast(1f)
                        val band = ((pos.x / w) * HarmanEqSpec.BAND_COUNT)
                            .toInt()
                            .coerceIn(0, HarmanEqSpec.BAND_COUNT - 1)
                        val normY = 1f - ((pos.y - padV) / trackH).coerceIn(0f, 1f)
                        val rawDb = HarmanEqSpec.MIN_BAND_OFFSET +
                            normY * (HarmanEqSpec.MAX_BAND_OFFSET - HarmanEqSpec.MIN_BAND_OFFSET)
                        val snapped = HarmanEqSpec.clampBand(rawDb)

                        currentOnActiveChange(band)
                        val prev = currentOffsets.getOrElse(band) { 0f }
                        if (abs(prev - snapped) >= 0.05f || lastHapticBand != band) {
                            currentOnBandChange(band, snapped)
                            if (snapped != lastHapticVal || lastHapticBand != band) {
                                if (snapped == 0f || lastHapticBand != band) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                lastHapticVal = snapped
                                lastHapticBand = band
                            }
                        }
                    }

                    detectTapGestures { pos ->
                        updateAt(pos)
                        currentOnActiveChange(null)
                    }
                }
                .pointerInput(Unit) {
                    var lockedBand = -1

                    fun updateLockedBand(band: Int, posY: Float) {
                        if (band !in 0 until HarmanEqSpec.BAND_COUNT) return
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        val padV = 14.dp.toPx()
                        val trackH = (h - padV * 2f).coerceAtLeast(1f)
                        val normY = 1f - ((posY - padV) / trackH).coerceIn(0f, 1f)
                        val rawDb = HarmanEqSpec.MIN_BAND_OFFSET +
                            normY * (HarmanEqSpec.MAX_BAND_OFFSET - HarmanEqSpec.MIN_BAND_OFFSET)
                        val snapped = HarmanEqSpec.clampBand(rawDb)

                        currentOnActiveChange(band)
                        val prev = currentOffsets.getOrElse(band) { 0f }
                        if (abs(prev - snapped) >= 0.05f) {
                            currentOnBandChange(band, snapped)
                            if (snapped == 0f || lastHapticBand != band) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            lastHapticVal = snapped
                            lastHapticBand = band
                        }
                    }

                    detectDragGestures(
                        onDragStart = { start ->
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            lockedBand = ((start.x / w) * HarmanEqSpec.BAND_COUNT)
                                .toInt()
                                .coerceIn(0, HarmanEqSpec.BAND_COUNT - 1)
                            updateLockedBand(lockedBand, start.y)
                        },
                        onDragEnd = {
                            lockedBand = -1
                            lastHapticBand = -1
                            lastHapticVal = Float.NaN
                            currentOnActiveChange(null)
                        },
                        onDragCancel = {
                            lockedBand = -1
                            lastHapticBand = -1
                            lastHapticVal = Float.NaN
                            currentOnActiveChange(null)
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            updateLockedBand(lockedBand, change.position.y)
                        }
                    )
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val padV = 14.dp.toPx()
                val trackH = (h - padV * 2f).coerceAtLeast(1f)
                val centerY = padV + trackH / 2f
                val colW = w / HarmanEqSpec.BAND_COUNT
                val trackW = 4.dp.toPx()
                val trackRadius = CornerRadius(trackW / 2f, trackW / 2f)

                // Subtle 0 dB center guide across all columns
                drawLine(
                    color = palette.border.copy(alpha = 0.7f),
                    start = Offset(10.dp.toPx(), centerY),
                    end = Offset(w - 10.dp.toPx(), centerY),
                    strokeWidth = 0.8.dp.toPx()
                )

                for (i in 0 until HarmanEqSpec.BAND_COUNT) {
                    val cx = colW * i + colW / 2f
                    val v = currentOffsets.getOrElse(i) { 0f }.coerceIn(
                        HarmanEqSpec.MIN_BAND_OFFSET,
                        HarmanEqSpec.MAX_BAND_OFFSET
                    )
                    val norm = (v - HarmanEqSpec.MIN_BAND_OFFSET) /
                        (HarmanEqSpec.MAX_BAND_OFFSET - HarmanEqSpec.MIN_BAND_OFFSET)
                    val thumbY = padV + trackH * (1f - norm)
                    val isActive = activeBandIndex == i

                    // Background track
                    drawRoundRect(
                        color = palette.card.copy(alpha = 0.9f),
                        topLeft = Offset(cx - trackW / 2f, padV),
                        size = Size(trackW, trackH),
                        cornerRadius = trackRadius
                    )

                    // Bidirectional active fill from 0 dB center
                    val fillTop = minOf(thumbY, centerY)
                    val fillH = abs(thumbY - centerY)
                    if (fillH > 0.5f) {
                        drawRoundRect(
                            color = palette.accent,
                            topLeft = Offset(cx - trackW / 2f, fillTop),
                            size = Size(trackW, fillH),
                            cornerRadius = trackRadius
                        )
                    }

                    // Active glow halo
                    if (isActive) {
                        drawCircle(
                            color = palette.accent.copy(alpha = 0.22f),
                            radius = 12.dp.toPx(),
                            center = Offset(cx, thumbY)
                        )
                    }

                    // Knob thumb
                    val knobR = if (isActive) 7.5.dp.toPx() else 6.dp.toPx()
                    drawCircle(
                        color = palette.accent,
                        radius = knobR,
                        center = Offset(cx, thumbY)
                    )
                    drawCircle(
                        color = palette.onAccent,
                        radius = knobR * 0.42f,
                        center = Offset(cx, thumbY)
                    )
                }
            }
        }

        Spacer(Modifier.height(4.dp))

        // Value + Frequency labels aligned under 10 columns
        Row(modifier = Modifier.fillMaxWidth()) {
            for (i in 0 until HarmanEqSpec.BAND_COUNT) {
                val valDb = bandOffsets.getOrElse(i) { 0f }
                val isActive = activeBandIndex == i
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = HarmanEqSpec.formatDbShort(valDb),
                        color = when {
                            isActive || valDb != 0f -> palette.accent
                            else -> palette.secondaryLabel
                        },
                        fontSize = 9.5.sp,
                        fontWeight = if (valDb != 0f || isActive) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1
                    )
                    Text(
                        text = HarmanEqSpec.BAND_LABELS[i],
                        color = if (isActive) palette.label else palette.secondaryLabel,
                        fontSize = 9.sp,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun HarmanPresetStrip(
    bandOffsets: List<Float>,
    preampOffset: Float,
    userPresets: List<HarmanEqPreset>,
    palette: VexelPalette,
    onSelectPreset: (HarmanEqPreset) -> Unit,
    onRequestSavePreset: () -> Unit,
    onRequestDeletePreset: (HarmanEqPreset) -> Unit
) {
    val allPresets = remember(userPresets) {
        HarmanEqSpec.BUILT_IN_PRESETS + userPresets
    }
    val matchedId = remember(bandOffsets, preampOffset, allPresets) {
        HarmanEqSpec.findMatchingPresetId(bandOffsets, preampOffset, allPresets)
    }

    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items(allPresets, key = { it.id }) { preset ->
            val selected = matchedId == preset.id
            Row(
                modifier = Modifier
                    .height(30.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (selected) palette.accent else palette.secondaryFill)
                    .bouncyClick { onSelectPreset(preset) }
                    .padding(start = 10.dp, end = if (preset.isBuiltIn) 10.dp else 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = preset.name,
                    color = if (selected) palette.onAccent else palette.label,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
                if (!preset.isBuiltIn) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .bouncyClick { onRequestDeletePreset(preset) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Xóa preset",
                            tint = if (selected) palette.onAccent.copy(alpha = 0.85f) else palette.secondaryLabel,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }
        }

        if (userPresets.size < HarmanEqSpec.MAX_USER_PRESETS) {
            item(key = "add_preset_chip") {
                Row(
                    modifier = Modifier
                        .height(30.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .border(1.dp, palette.accent.copy(alpha = 0.45f), RoundedCornerShape(9.dp))
                        .bouncyClick { onRequestSavePreset() }
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Lưu",
                        color = palette.accent,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun HarmanQuickSliders(
    bass: Float,
    vocal: Float,
    treble: Float,
    palette: VexelPalette,
    onUpdate: (Float, Float, Float) -> Unit,
    onReset: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        QuickBandSliderRow(
            label = "Âm trầm (Bass)",
            value = bass,
            palette = palette,
            onValueChange = { next ->
                if (next == 0f && bass != 0f) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onUpdate(next, vocal, treble)
            }
        )
        QuickBandSliderRow(
            label = "Giọng hát (Vocal)",
            value = vocal,
            palette = palette,
            onValueChange = { next ->
                if (next == 0f && vocal != 0f) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onUpdate(bass, next, treble)
            }
        )
        QuickBandSliderRow(
            label = "Âm sáng (Treble)",
            value = treble,
            palette = palette,
            onValueChange = { next ->
                if (next == 0f && treble != 0f) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onUpdate(bass, vocal, next)
            }
        )
        if (bass != 0f || vocal != 0f || treble != 0f) {
            Text(
                text = "Đặt lại 0 dB",
                color = palette.secondaryLabel,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .align(Alignment.End)
                    .bouncyClick { onReset() }
                    .padding(top = 2.dp)
            )
        }
    }
}

@Composable
private fun QuickBandSliderRow(
    label: String,
    value: Float,
    palette: VexelPalette,
    onValueChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                color = palette.label,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = HarmanEqSpec.formatDb(value),
                color = palette.accent,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Slider(
            value = value,
            onValueChange = { onValueChange(HarmanEqSpec.clampBand(it)) },
            valueRange = HarmanEqSpec.MIN_BAND_OFFSET..HarmanEqSpec.MAX_BAND_OFFSET,
            colors = SliderDefaults.colors(
                thumbColor = palette.accent,
                activeTrackColor = palette.accent,
                inactiveTrackColor = palette.secondaryFill
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
        )
    }
}

@Composable
fun HarmanPreampSlider(
    preamp: Float,
    palette: VexelPalette,
    onChange: (Float) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Khuếch đại tổng (Preamp)",
                color = palette.label,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = HarmanEqSpec.formatDb(preamp),
                color = if (preamp != 0f) palette.accent else palette.secondaryLabel,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.bouncyClick {
                    if (preamp != 0f) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onChange(0f)
                    }
                }
            )
        }
        Slider(
            value = preamp,
            onValueChange = { raw ->
                val snapped = HarmanEqSpec.clampPreamp(raw)
                if (snapped == 0f && preamp != 0f) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                onChange(snapped)
            },
            valueRange = HarmanEqSpec.MIN_PREAMP_OFFSET..HarmanEqSpec.MAX_PREAMP_OFFSET,
            colors = SliderDefaults.colors(
                thumbColor = palette.accent,
                activeTrackColor = palette.accent,
                inactiveTrackColor = palette.secondaryFill
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
        )
    }
}

@Composable
fun HarmanBalanceSlider(
    balanceDb: Float,
    palette: VexelPalette,
    onChange: (Float) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Cân bằng loa Trái / Phải",
                color = palette.label,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = HarmanEqSpec.formatBalance(balanceDb),
                color = if (balanceDb != 0f) palette.accent else palette.secondaryLabel,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.bouncyClick {
                    if (balanceDb != 0f) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onChange(0f)
                    }
                }
            )
        }
        Slider(
            value = balanceDb,
            onValueChange = { raw ->
                val snapped = HarmanEqSpec.clampBalance(raw)
                if (snapped == 0f && balanceDb != 0f) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                onChange(snapped)
            },
            valueRange = HarmanEqSpec.MIN_BALANCE_DB..HarmanEqSpec.MAX_BALANCE_DB,
            colors = SliderDefaults.colors(
                thumbColor = palette.accent,
                activeTrackColor = palette.accent,
                inactiveTrackColor = palette.secondaryFill
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
        )
    }
}

@Composable
fun ImportEqCodeDialog(
    palette: VexelPalette,
    onDismiss: () -> Unit,
    onImport: (String) -> Unit
) {
    var codeText by remember { mutableStateOf("") }
    val decoded = remember(codeText) { HarmanEqSpec.decodeShareCode(codeText) }
    val valid = decoded != null

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnClickOutside = false, dismissOnBackPress = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(palette.card)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Nhập mã cấu hình EQ",
                color = palette.label,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Dán mã cấu hình bắt đầu bằng VXEQ1- để áp dụng ngay 10 dải tần, Preamp và cân bằng loa.",
                color = palette.secondaryLabel,
                fontSize = 12.5.sp,
                lineHeight = 17.sp
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.inputFill)
                    .padding(horizontal = 12.dp, vertical = 11.dp)
            ) {
                if (codeText.isEmpty()) {
                    Text(
                        text = "VXEQ1-...",
                        color = palette.secondaryLabel,
                        fontSize = 13.sp
                    )
                }
                BasicTextField(
                    value = codeText,
                    onValueChange = { codeText = it.take(64) },
                    singleLine = true,
                    textStyle = TextStyle(
                        color = palette.label,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    cursorBrush = SolidColor(palette.accent),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (codeText.isNotBlank()) {
                Text(
                    text = if (valid) {
                        "Mã hợp lệ: Preamp ${HarmanEqSpec.formatDb(decoded!!.preamp)}, ${HarmanEqSpec.formatBalance(decoded.balance)}"
                    } else {
                        "Mã chưa hợp lệ, hãy kiểm tra lại chuỗi VXEQ1-..."
                    },
                    color = if (valid) Color(0xFF22C55E) else Color(0xFFEF4444),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.secondaryFill)
                        .bouncyClick { onDismiss() },
                    contentAlignment = Alignment.Center
                ) {
                    Text("Quay lại", color = palette.label, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (valid) palette.accent else palette.secondaryFill)
                        .bouncyClick {
                            if (valid) onImport(codeText.trim())
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "Áp dụng",
                        color = if (valid) palette.onAccent else palette.secondaryLabel,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun HarmanMoodXyPad(
    xyX: Float,
    xyY: Float,
    palette: VexelPalette,
    onMoodChange: (Float, Float) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val currentOnChange by rememberUpdatedState(onMoodChange)
    var isDragging by remember { mutableStateOf(false) }
    var wasCentered by remember { mutableStateOf(abs(xyX - 0.5f) < 0.05f && abs(xyY - 0.5f) < 0.05f) }
    val moodLabel = remember(xyX, xyY) { HarmanEqSpec.describeXyMood(xyX, xyY) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Pha âm 1 chạm:",
                color = palette.secondaryLabel,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = moodLabel,
                color = palette.accent,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            if (abs(xyX - 0.5f) > 0.02f || abs(xyY - 0.5f) > 0.02f) {
                Text(
                    text = "Về tâm",
                    color = palette.secondaryLabel,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.bouncyClick {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onReset()
                    }
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(176.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(palette.secondaryFill.copy(alpha = 0.55f))
                .border(0.8.dp, palette.border.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                .pointerInput(Unit) {
                    fun updatePoint(pos: Offset) {
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        val pad = 16.dp.toPx()
                        val rawX = ((pos.x - pad) / (w - pad * 2f)).coerceIn(0f, 1f)
                        val rawY = ((pos.y - pad) / (h - pad * 2f)).coerceIn(0f, 1f)
                        val nearCenter = kotlin.math.hypot((rawX - 0.5f).toDouble(), (rawY - 0.5f).toDouble()) < 0.055
                        val finalX = if (nearCenter) 0.5f else rawX
                        val finalY = if (nearCenter) 0.5f else rawY
                        if (nearCenter && !wasCentered) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        wasCentered = nearCenter
                        currentOnChange(finalX, finalY)
                    }

                    detectTapGestures { pos -> updatePoint(pos) }
                }
                .pointerInput(Unit) {
                    fun updatePoint(pos: Offset) {
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        val pad = 16.dp.toPx()
                        val rawX = ((pos.x - pad) / (w - pad * 2f)).coerceIn(0f, 1f)
                        val rawY = ((pos.y - pad) / (h - pad * 2f)).coerceIn(0f, 1f)
                        val nearCenter = kotlin.math.hypot((rawX - 0.5f).toDouble(), (rawY - 0.5f).toDouble()) < 0.055
                        val finalX = if (nearCenter) 0.5f else rawX
                        val finalY = if (nearCenter) 0.5f else rawY
                        if (nearCenter && !wasCentered) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        wasCentered = nearCenter
                        currentOnChange(finalX, finalY)
                    }

                    detectDragGestures(
                        onDragStart = { start ->
                            isDragging = true
                            updatePoint(start)
                        },
                        onDragEnd = { isDragging = false },
                        onDragCancel = { isDragging = false },
                        onDrag = { change, _ ->
                            change.consume()
                            updatePoint(change.position)
                        }
                    )
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val pad = 16.dp.toPx()
                val cx = w / 2f
                val cy = h / 2f
                val glowR = (minOf(w, h) * 0.72f)
                val alphaTint = if (palette.isDark) 0.22f else 0.14f

                // Subtle 4-corner mood tint mesh
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Color(0xFFFF5E57).copy(alpha = alphaTint), Color.Transparent),
                        center = Offset(0f, 0f),
                        radius = glowR
                    ),
                    radius = glowR,
                    center = Offset(0f, 0f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Color(0xFF38BDF8).copy(alpha = alphaTint), Color.Transparent),
                        center = Offset(w, 0f),
                        radius = glowR
                    ),
                    radius = glowR,
                    center = Offset(w, 0f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Color(0xFFF59E0B).copy(alpha = alphaTint), Color.Transparent),
                        center = Offset(0f, h),
                        radius = glowR
                    ),
                    radius = glowR,
                    center = Offset(0f, h)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Color(0xFFA855F7).copy(alpha = alphaTint), Color.Transparent),
                        center = Offset(w, h),
                        radius = glowR
                    ),
                    radius = glowR,
                    center = Offset(w, h)
                )

                // Subtle crosshair & concentric guide rings
                val gridLine = palette.border.copy(alpha = 0.65f)
                val dash = PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f)
                drawLine(gridLine, Offset(cx, pad), Offset(cx, h - pad), 0.9.dp.toPx(), pathEffect = dash)
                drawLine(gridLine, Offset(pad, cy), Offset(w - pad, cy), 0.9.dp.toPx(), pathEffect = dash)
                drawCircle(
                    color = gridLine.copy(alpha = 0.45f),
                    radius = minOf(w, h) * 0.24f,
                    center = Offset(cx, cy),
                    style = Stroke(0.8.dp.toPx())
                )
                drawCircle(
                    color = palette.secondaryLabel.copy(alpha = 0.45f),
                    radius = 3.dp.toPx(),
                    center = Offset(cx, cy)
                )

                // Active puck position + connecting vector from center
                val px = pad + xyX.coerceIn(0f, 1f) * (w - pad * 2f)
                val py = pad + xyY.coerceIn(0f, 1f) * (h - pad * 2f)
                drawLine(
                    color = palette.accent.copy(alpha = 0.35f),
                    start = Offset(cx, cy),
                    end = Offset(px, py),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawCircle(
                    color = palette.accent.copy(alpha = if (isDragging) 0.28f else 0.16f),
                    radius = if (isDragging) 20.dp.toPx() else 14.dp.toPx(),
                    center = Offset(px, py)
                )
                drawCircle(
                    color = palette.accent,
                    radius = if (isDragging) 10.5.dp.toPx() else 9.dp.toPx(),
                    center = Offset(px, py)
                )
                drawCircle(
                    color = palette.onAccent,
                    radius = 4.dp.toPx(),
                    center = Offset(px, py)
                )
            }

            // Crisp corner labels
            Text(
                "Sôi động",
                color = palette.label.copy(alpha = 0.75f),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.TopStart).padding(10.dp)
            )
            Text(
                "Sáng rõ",
                color = palette.label.copy(alpha = 0.75f),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.TopEnd).padding(10.dp)
            )
            Text(
                "Trầm ấm",
                color = palette.label.copy(alpha = 0.75f),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.BottomStart).padding(10.dp)
            )
            Text(
                "Giọng hát",
                color = palette.label.copy(alpha = 0.75f),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp)
            )
        }
    }
}

@Composable
fun SaveEqPresetDialog(
    palette: VexelPalette,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnClickOutside = false, dismissOnBackPress = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(palette.card)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Lưu cấu hình EQ",
                color = palette.label,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Đặt tên ngắn cho cấu hình 10 dải tần và Preamp hiện tại để chọn nhanh về sau.",
                color = palette.secondaryLabel,
                fontSize = 12.5.sp,
                lineHeight = 17.sp
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.inputFill)
                    .padding(horizontal = 12.dp, vertical = 11.dp)
            ) {
                if (name.isEmpty()) {
                    Text(
                        text = "Ví dụ: Nhạc chill đêm",
                        color = palette.secondaryLabel,
                        fontSize = 13.5.sp
                    )
                }
                BasicTextField(
                    value = name,
                    onValueChange = { name = it.take(24) },
                    singleLine = true,
                    textStyle = TextStyle(
                        color = palette.label,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    cursorBrush = SolidColor(palette.accent),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.secondaryFill)
                        .bouncyClick { onDismiss() },
                    contentAlignment = Alignment.Center
                ) {
                    Text("Quay lại", color = palette.label, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (name.trim().isNotEmpty()) palette.accent else palette.secondaryFill)
                        .bouncyClick {
                            val clean = name.trim()
                            if (clean.isNotEmpty()) onConfirm(clean)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "Lưu ngay",
                        color = if (name.trim().isNotEmpty()) palette.onAccent else palette.secondaryLabel,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
