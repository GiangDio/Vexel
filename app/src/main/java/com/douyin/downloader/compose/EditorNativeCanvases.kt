package com.douyin.downloader.compose

import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import java.io.File
import kotlin.math.roundToInt

data class ExportConfig(
    val liveFormat: Int = 0, // 0=Vivo v2200, 1=Xiaomi MVIMG
    val useHevc: Boolean = false,
    val originalQuality: Boolean = true,
    val resolution: String = "1080P",
    val fps: Int = 60
)

@Composable
fun OriginOsSwitch(
    checked: Boolean,
    isDark: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val trackColor by animateColorAsState(
        targetValue = if (checked) Color(0xFF30D158) else if (isDark) Color(0xFF3A3A3C) else Color(0xFFD1D1D6),
        label = "originSwitchTrack"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 20.dp else 2.dp,
        label = "originSwitchThumb"
    )
    Box(
        modifier = modifier
            .width(46.dp)
            .height(28.dp)
            .clip(CircleShape)
            .background(trackColor)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onCheckedChange(!checked) },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(24.dp)
                .clip(CircleShape)
                .background(Color.White)
        )
    }
}

@Composable
fun OriginOsSlider(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    isDark: Boolean,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val min = valueRange.start
    val max = valueRange.endInclusive
    val span = (max - min).coerceAtLeast(1e-5f)
    val frac = ((value - min) / span).coerceIn(0f, 1f)
    val trackBg = if (isDark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.12f)
    val activeCol = if (isDark) Color(0xFF0A84FF) else Color(0xFF007AFF)

    Box(
        modifier = modifier
            .height(28.dp)
            .pointerInput(min, max) {
                detectTapGestures { off ->
                    val f = (off.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    onValueChange(min + f * span)
                }
            }
            .pointerInput(min, max) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    val f = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    onValueChange(min + f * span)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(20.dp)) {
            val cy = size.height / 2f
            val h = 4.dp.toPx()
            drawRoundRect(
                color = trackBg,
                topLeft = Offset(0f, cy - h / 2f),
                size = Size(size.width, h),
                cornerRadius = CornerRadius(h / 2f, h / 2f)
            )
            val fillW = size.width * frac
            drawRoundRect(
                color = activeCol,
                topLeft = Offset(0f, cy - h / 2f),
                size = Size(fillW, h),
                cornerRadius = CornerRadius(h / 2f, h / 2f)
            )
            drawCircle(
                color = Color.White,
                radius = 8.dp.toPx(),
                center = Offset(fillW.coerceIn(8.dp.toPx(), (size.width - 8.dp.toPx()).coerceAtLeast(8.dp.toPx())), cy)
            )
        }
    }
}

@Composable
fun OriginRainbowColorBar(
    selectedArgb: Int,
    onColorSelected: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val hsv = remember(selectedArgb) {
        FloatArray(3).also { android.graphics.Color.colorToHSV(selectedArgb, it) }
    }
    val hueFrac = (hsv[0] / 360f).coerceIn(0f, 1f)
    val rainbow = remember {
        listOf(
            Color(0xFFFF0000), Color(0xFFFFFF00), Color(0xFF00FF00),
            Color(0xFF00FFFF), Color(0xFF0000FF), Color(0xFFFF00FF), Color(0xFFFF0000)
        )
    }

    fun pickAt(x: Float, width: Float) {
        val f = (x / width.coerceAtLeast(1f)).coerceIn(0f, 1f)
        val col = android.graphics.Color.HSVToColor(floatArrayOf(f * 360f, 0.92f, 0.98f))
        onColorSelected(col)
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
            .clip(RoundedCornerShape(999.dp))
            .pointerInput(Unit) {
                detectTapGestures { off -> pickAt(off.x, size.width.toFloat()) }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    pickAt(change.position.x, size.width.toFloat())
                }
            }
    ) {
        drawRoundRect(
            brush = Brush.horizontalGradient(rainbow),
            cornerRadius = CornerRadius(size.height / 2f, size.height / 2f)
        )
        val cx = (hueFrac * size.width).coerceIn(10.dp.toPx(), (size.width - 10.dp.toPx()).coerceAtLeast(10.dp.toPx()))
        drawCircle(Color.White, radius = 10.dp.toPx(), center = Offset(cx, size.height / 2f))
        drawCircle(Color(selectedArgb or 0xFF000000.toInt()), radius = 7.dp.toPx(), center = Offset(cx, size.height / 2f))
    }
}

@Composable
fun DegreeRulerCanvas(
    degrees: Float,
    palette: VexelPalette,
    onDegreesChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            "${degrees.roundToInt()}°",
            color = palette.label,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold
        )
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(32.dp)
                .pointerInput(degrees) {
                    detectHorizontalDragGestures { change, dragAmount ->
                        change.consume()
                        val next = (degrees - dragAmount * 0.25f).coerceIn(-45f, 45f)
                        onDegreesChange(next)
                    }
                }
        ) {
            val cx = size.width / 2f
            val stepPx = size.width / 30f
            for (d in -45..45 step 3) {
                val x = cx + (d - degrees) * (stepPx / 3f)
                if (x in 0f..size.width) {
                    val isMajor = d % 15 == 0
                    val top = if (isMajor) 4.dp.toPx() else 10.dp.toPx()
                    drawLine(
                        color = if (d == 0) palette.accent else palette.secondaryLabel.copy(alpha = if (isMajor) 0.8f else 0.4f),
                        start = Offset(x, top),
                        end = Offset(x, size.height - 4.dp.toPx()),
                        strokeWidth = if (isMajor) 2.dp.toPx() else 1.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
            }
            drawLine(
                color = palette.accent,
                start = Offset(cx, 0f),
                end = Offset(cx, size.height),
                strokeWidth = 2.5.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
fun ColorTonePadCanvas(
    warmth: Float,
    tint: Float,
    onChange: (Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(110.dp)
            .pointerInput(Unit) {
                detectTapGestures { off ->
                    val w = ((off.x / size.width.coerceAtLeast(1)) * 2f - 1f).coerceIn(-1f, 1f)
                    val t = ((off.y / size.height.coerceAtLeast(1)) * 2f - 1f).coerceIn(-1f, 1f)
                    onChange(w, t)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    val w = ((change.position.x / size.width.coerceAtLeast(1)) * 2f - 1f).coerceIn(-1f, 1f)
                    val t = ((change.position.y / size.height.coerceAtLeast(1)) * 2f - 1f).coerceIn(-1f, 1f)
                    onChange(w, t)
                }
            }
    ) {
        drawRoundRect(
            brush = Brush.horizontalGradient(listOf(Color(0xFF38BDF8), Color(0xFFFFFFFF), Color(0xFFFF9F0A))),
            cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx())
        )
        val px = ((warmth + 1f) / 2f).coerceIn(0f, 1f) * size.width
        val py = ((tint + 1f) / 2f).coerceIn(0f, 1f) * size.height
        drawCircle(Color.White, radius = 9.dp.toPx(), center = Offset(px, py))
        drawCircle(Color(0xFF0A84FF), radius = 6.dp.toPx(), center = Offset(px, py))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportSettingsSheet(
    palette: VexelPalette,
    config: ExportConfig,
    onUpdate: (ExportConfig) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = palette.settingsCard) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Cài đặt xuất Ảnh động", color = palette.label, fontSize = 18.sp, fontWeight = FontWeight.Bold)

            Text("Định dạng hệ thống", color = palette.secondaryLabel, fontSize = 12.5.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                listOf(0 to "Vivo (v2200)", 1 to "Xiaomi (MVIMG)").forEach { (fmt, lbl) ->
                    val sel = config.liveFormat == fmt
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (sel) palette.accent else palette.secondaryFill)
                            .bouncyClick { onUpdate(config.copy(liveFormat = fmt)) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(lbl, color = if (sel) palette.onAccent else palette.label, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("Giữ nguyên chất lượng gốc (Lossless)", color = palette.label, fontSize = 14.sp, modifier = Modifier.weight(1f))
                OriginOsSwitch(
                    checked = config.originalQuality,
                    isDark = palette.isDark,
                    onCheckedChange = { onUpdate(config.copy(originalQuality = it)) }
                )
            }

            if (!config.originalQuality) {
                Text("Độ phân giải xuất", color = palette.secondaryLabel, fontSize = 12.5.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf("720P", "1080P", "4K").forEach { res ->
                        val sel = config.resolution == res
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (sel) palette.accent else palette.secondaryFill)
                                .bouncyClick { onUpdate(config.copy(resolution = res)) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(res, color = if (sel) palette.onAccent else palette.label, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun VexelExoPlayer(
    mediaPath: String,
    modifier: Modifier = Modifier
) {
    val ctx = LocalContext.current
    val uri = remember(mediaPath) {
        if (mediaPath.startsWith("content://") || mediaPath.startsWith("http")) Uri.parse(mediaPath)
        else Uri.fromFile(File(mediaPath))
    }
    val exoPlayer = remember(uri) {
        ExoPlayer.Builder(ctx).build().apply {
            setMediaItem(MediaItem.fromUri(uri))
            repeatMode = Player.REPEAT_MODE_ONE
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(exoPlayer) {
        onDispose { exoPlayer.release() }
    }
    AndroidView(
        factory = { c ->
            PlayerView(c).apply {
                player = exoPlayer
                useController = true
            }
        },
        update = { view ->
            if (view.player !== exoPlayer) view.player = exoPlayer
        },
        modifier = modifier
    )
}
