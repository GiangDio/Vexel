package com.douyin.downloader.compose

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.widget.Toast
import com.douyin.downloader.R
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import rikka.shizuku.Shizuku

@Composable
fun HarmanKardonScreen(
    palette: VexelPalette,
    cardRadius: Dp,
    onOpenSettings: () -> Unit,
    onOpenSupport: () -> Unit = {}
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val dspState by HarmanKardonEngine.state.collectAsState()
    val embState by VexelEmbeddedShizuku.state.collectAsState()
    var volPct by remember { mutableIntStateOf(HarmanKardonEngine.getMusicVolumePercent(ctx)) }
    var busyShizuku by remember { mutableStateOf(false) }
    var showManualPair by remember { mutableStateOf(false) }
    var manualPort by remember { mutableStateOf("") }
    var manualCode by remember { mutableStateOf("") }
    var testPlaying by remember { mutableStateOf(false) }
    var testPosMs by remember { mutableIntStateOf(0) }
    var testDurMs by remember { mutableIntStateOf(43_000) }
    var lastActiveMode by remember {
        mutableStateOf(if (dspState.mode != HarmanMode.OFF) dspState.mode else HarmanMode.STRONG_BASS)
    }
    var previewPlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    LaunchedEffect(dspState.mode) {
        if (dspState.mode != HarmanMode.OFF) {
            lastActiveMode = dspState.mode
        }
    }

    LaunchedEffect(testPlaying, previewPlayer) {
        while (testPlaying) {
            val mp = previewPlayer
            if (mp != null) {
                try {
                    if (mp.isPlaying) {
                        testPosMs = mp.currentPosition.coerceAtLeast(0)
                        val d = mp.duration
                        if (d > 0) testDurMs = d
                    } else {
                        testPlaying = false
                    }
                } catch (_: Throwable) {
                    testPlaying = false
                }
            }
            kotlinx.coroutines.delay(250L)
        }
    }

    LaunchedEffect(embState.detectedPairingPort) {
        val p = embState.detectedPairingPort
        if (p != null && p > 0 && manualPort.isBlank()) {
            manualPort = p.toString()
        }
    }

    DisposableEffect(Unit) {
        HarmanKardonEngine.refreshShizukuStatusAsync(ctx)
        val listener = Shizuku.OnRequestPermissionResultListener { reqCode, _ ->
            if (reqCode == HarmanKardonEngine.SHIZUKU_REQ_CODE) {
                HarmanKardonEngine.refreshShizukuStatusAsync(ctx)
                val cur = HarmanKardonEngine.state.value.mode
                if (cur != HarmanMode.OFF) {
                    HarmanKardonEngine.applyMode(ctx, cur)
                }
            }
        }
        try { Shizuku.addRequestPermissionResultListener(listener) } catch (_: Throwable) {}
        onDispose {
            try { Shizuku.removeRequestPermissionResultListener(listener) } catch (_: Throwable) {}
            try {
                previewPlayer?.let { mp ->
                    if (mp.isPlaying) mp.stop()
                    mp.release()
                }
            } catch (_: Throwable) {}
            previewPlayer = null
            testPlaying = false
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.canvas)
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Chỉnh âm Harman Kardon",
                    color = palette.label,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(palette.secondaryFill)
                        .bouncyClick { onOpenSettings() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Settings, contentDescription = "Cài đặt", tint = palette.label, modifier = Modifier.size(20.dp))
                }
            }
        }

        // Built-in Shizuku Status Card (clean, no decorative icons, Vexel palette colors)
        item {
            val isReady = dspState.shizukuGranted || embState.isConnected
            val dotColor = if (isReady) palette.accent else palette.secondaryLabel.copy(alpha = 0.55f)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(cardRadius))
                    .background(palette.card)
                    .border(1.dp, palette.border, RoundedCornerShape(cardRadius))
                    .padding(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            when {
                                isReady -> "Hỗ trợ nâng cao đang bật"
                                embState.isPairingServiceRunning -> "Đang chờ nhập mã 6 số..."
                                embState.isPaired -> "Đã ghép nối · Bấm Bắt đầu"
                                else -> "Kích hoạt hỗ trợ nâng cao"
                            },
                            color = palette.label,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (!isReady) {
                            Text(
                                when {
                                    embState.isPairingServiceRunning -> "Mở Gỡ lỗi không dây -> chọn Ghép nối bằng mã."
                                    embState.isPaired -> "Bật Gỡ lỗi không dây rồi bấm Bắt đầu ngay."
                                    else -> "Giúp chỉnh âm hoạt động mạnh hơn trên mọi ứng dụng."
                                },
                                color = palette.secondaryLabel,
                                fontSize = 12.sp
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(palette.secondaryFill)
                            .bouncyClick {
                                HarmanKardonEngine.refreshShizukuStatusAsync(ctx)
                                volPct = HarmanKardonEngine.getMusicVolumePercent(ctx)
                                Toast.makeText(ctx, "Đã kiểm tra lại", Toast.LENGTH_SHORT).show()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Làm mới", tint = palette.label, modifier = Modifier.size(16.dp))
                    }
                }

                if (!isReady) {
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.secondaryFill)
                                .bouncyClick {
                                    if (busyShizuku) return@bouncyClick
                                    VexelEmbeddedShizuku.startPairingService(ctx)
                                    Toast.makeText(
                                        ctx,
                                        "Vào Gỡ lỗi không dây -> Ghép nối bằng mã, rồi nhập mã trên thông báo!",
                                        Toast.LENGTH_LONG
                                    ).show()
                                    VexelEmbeddedShizuku.openDeveloperSettings(ctx)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Ghép nối", color = palette.label, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.accent)
                                .bouncyClick {
                                    if (busyShizuku) return@bouncyClick
                                    busyShizuku = true
                                    scope.launch {
                                        val (ok, msg) = VexelEmbeddedShizuku.connectAuto(ctx)
                                        busyShizuku = false
                                        HarmanKardonEngine.refreshShizukuStatusAsync(ctx)
                                        if (ok) {
                                            val curMode = HarmanKardonEngine.state.value.mode
                                            if (curMode != HarmanMode.OFF) {
                                                HarmanKardonEngine.applyMode(ctx, curMode)
                                            }
                                        }
                                        Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (busyShizuku) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), color = palette.onAccent, strokeWidth = 2.dp)
                            } else {
                                Text("Bắt đầu ngay", color = palette.onAccent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (showManualPair) "Ẩn nhập mã thủ công" else "Nhập cổng & mã 6 số thủ công",
                        color = palette.accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.bouncyClick { showManualPair = !showManualPair }
                    )

                    if (showManualPair) {
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(palette.inputFill)
                                    .padding(horizontal = 10.dp, vertical = 10.dp)
                            ) {
                                if (manualPort.isEmpty()) Text("Cổng", color = palette.secondaryLabel, fontSize = 12.5.sp)
                                BasicTextField(
                                    value = manualPort,
                                    onValueChange = { manualPort = it.filter { c -> c.isDigit() }.take(5) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    textStyle = TextStyle(color = palette.label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                                    cursorBrush = SolidColor(palette.accent),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(palette.inputFill)
                                    .padding(horizontal = 10.dp, vertical = 10.dp)
                            ) {
                                if (manualCode.isEmpty()) Text("Mã 6 số", color = palette.secondaryLabel, fontSize = 12.5.sp)
                                BasicTextField(
                                    value = manualCode,
                                    onValueChange = { manualCode = it.filter { c -> c.isDigit() }.take(6) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    textStyle = TextStyle(color = palette.label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                                    cursorBrush = SolidColor(palette.accent),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .height(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(palette.accent)
                                    .bouncyClick {
                                        if (busyShizuku) return@bouncyClick
                                        val p = manualPort.toIntOrNull() ?: -1
                                        busyShizuku = true
                                        scope.launch {
                                            val (ok, msg) = VexelEmbeddedShizuku.pairAndConnect(ctx, "127.0.0.1", p, manualCode)
                                            busyShizuku = false
                                            HarmanKardonEngine.refreshShizukuStatusAsync(ctx)
                                            if (ok) {
                                                showManualPair = false
                                                val curMode = HarmanKardonEngine.state.value.mode
                                                if (curMode != HarmanMode.OFF) {
                                                    HarmanKardonEngine.applyMode(ctx, curMode)
                                                }
                                            }
                                            Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                    .padding(horizontal = 14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Ghép", color = palette.onAccent, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                Text(
                    "Ghi chú: Ghép nối Shizuku để giữ cho điều chỉnh không bị mất hiệu lực khi đóng app.",
                    color = palette.secondaryLabel,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp
                )
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.secondaryFill)
                        .border(1.dp, palette.border, RoundedCornerShape(10.dp))
                        .padding(horizontal = 11.dp, vertical = 8.dp)
                ) {
                    Text(
                        "Lưu ý khi khởi động lại máy: Nếu đã ghép nối Shizuku trước đó, chỉ cần bật Wi-Fi và bật lại Gỡ lỗi không dây trong Cài đặt nhà phát triển. Sau đó quay lại app nhấn Bắt đầu ngay là có thể điều chỉnh, không cần ghép nối lại.",
                        color = palette.secondaryLabel,
                        fontSize = 11.5.sp,
                        lineHeight = 16.5.sp
                    )
                }
            }
        }

        // Minimalist Bar Chart Card
        item {
            val activeGains = HarmanKardonEngine.getEffectiveGains(
                mode = dspState.mode,
                isCustom = dspState.isCustomTuning,
                bassOffset = dspState.bassOffset,
                vocalOffset = dspState.vocalOffset,
                isGlobal = true
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(cardRadius))
                    .background(palette.card)
                    .border(1.dp, palette.border, RoundedCornerShape(cardRadius))
                    .padding(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Biểu đồ âm thanh",
                        color = palette.label,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "Âm lượng: $volPct%",
                        color = if ((dspState.mode == HarmanMode.STRONG_BASS || dspState.mode == HarmanMode.STRONG_BASS_BETA) && volPct >= 70) {
                            palette.accent
                        } else {
                            palette.secondaryLabel
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(Modifier.height(14.dp))
                HarmanEqBarChart(
                    gains = activeGains,
                    barColor = if (dspState.mode == HarmanMode.OFF) palette.secondaryLabel.copy(alpha = 0.35f) else palette.accent,
                    trackColor = palette.secondaryFill,
                    modifier = Modifier.fillMaxWidth().height(84.dp)
                )
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    listOf("Trầm sâu", "Âm trầm", "Giọng hát", "Âm sáng", "Tí tách").forEach { f ->
                        Text(f, color = palette.secondaryLabel, fontSize = 10.5.sp)
                    }
                }
            }
        }

        // Built-in Before / After Audio Preview Card
        item {
            fun fmtTime(ms: Int): String {
                val totalSec = (ms / 1000).coerceAtLeast(0)
                val m = totalSec / 60
                val s = totalSec % 60
                return String.format(java.util.Locale.US, "%d:%02d", m, s)
            }
            val progress = if (testDurMs > 0) (testPosMs.toFloat() / testDurMs.toFloat()).coerceIn(0f, 1f) else 0f
            val isAfter = dspState.mode != HarmanMode.OFF

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(cardRadius))
                    .background(palette.card)
                    .border(1.dp, palette.border, RoundedCornerShape(cardRadius))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(palette.accent)
                            .bouncyClick {
                                try {
                                    val cur = previewPlayer
                                    if (cur != null && testPlaying) {
                                        cur.pause()
                                        testPlaying = false
                                    } else {
                                        val mp = cur ?: MediaPlayer().apply {
                                            setAudioAttributes(
                                                AudioAttributes.Builder()
                                                    .setUsage(AudioAttributes.USAGE_MEDIA)
                                                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                                    .build()
                                            )
                                            val afd = ctx.resources.openRawResourceFd(R.raw.harman_test_track)
                                            setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                                            afd.close()
                                            isLooping = true
                                            prepare()
                                            testDurMs = duration.coerceAtLeast(1000)
                                        }.also { previewPlayer = it }
                                        mp.start()
                                        testPlaying = true
                                    }
                                } catch (e: Throwable) {
                                    testPlaying = false
                                    Toast.makeText(ctx, "Không phát được nhạc thử: ${e.message}", Toast.LENGTH_SHORT).show()
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (testPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (testPlaying) "Tạm dừng" else "Phát nhạc thử",
                            tint = palette.onAccent,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Nghe thử Trước / Sau chỉnh âm",
                            color = palette.label,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            if (testPlaying) "Đang phát · ${fmtTime(testPosMs)} / ${fmtTime(testDurMs)}" else "Bấm phát rồi chuyển Trước / Sau để so sánh trực tiếp",
                            color = palette.secondaryLabel,
                            fontSize = 11.5.sp
                        )
                    }
                }

                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = palette.accent,
                    trackColor = palette.secondaryFill
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (!isAfter) palette.accent else palette.secondaryFill)
                            .border(1.dp, if (!isAfter) palette.accent else palette.border, RoundedCornerShape(10.dp))
                            .bouncyClick {
                                HarmanKardonEngine.applyMode(ctx, HarmanMode.OFF)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "Trước (Âm gốc)",
                            color = if (!isAfter) palette.onAccent else palette.label,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isAfter) palette.accent else palette.secondaryFill)
                            .border(1.dp, if (isAfter) palette.accent else palette.border, RoundedCornerShape(10.dp))
                            .bouncyClick {
                                val target = if (dspState.mode != HarmanMode.OFF) dspState.mode else lastActiveMode
                                HarmanKardonEngine.applyMode(ctx, target)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (isAfter) "Sau (${dspState.mode.title})" else "Sau (${lastActiveMode.title})",
                            color = if (isAfter) palette.onAccent else palette.label,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // 1-Row 4 Mode Selector + Animated Expanding Detail Note
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(cardRadius))
                    .background(palette.card)
                    .border(1.dp, palette.border, RoundedCornerShape(cardRadius))
                    .animateContentSize(animationSpec = tween(260))
                    .padding(14.dp)
            ) {
                Text(
                    "Chọn chế độ âm thanh",
                    color = palette.secondaryLabel,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val modes = listOf(
                        HarmanMode.STRONG_BASS to "Bass mạnh",
                        HarmanMode.STRONG_BASS_BETA to "Bass Beta",
                        HarmanMode.SMOOTH to "Cân bằng",
                        HarmanMode.OFF to "Tắt"
                    )
                    modes.forEach { (mode, shortLabel) ->
                        val selected = dspState.mode == mode
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) palette.accent else palette.secondaryFill)
                                .bouncyClick {
                                    volPct = HarmanKardonEngine.getMusicVolumePercent(ctx)
                                    HarmanKardonEngine.applyMode(ctx, mode)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                shortLabel,
                                color = if (selected) palette.onAccent else palette.label,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                AnimatedContent(
                    targetState = dspState.mode,
                    transitionSpec = {
                        (fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 5 }) togetherWith fadeOut(tween(140))
                    },
                    label = "harmanModeNote"
                ) { mode ->
                    when (mode) {
                        HarmanMode.STRONG_BASS -> {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    "Tăng mạnh âm trầm cho tiếng trống lực và dày hơn, bản ổn định để nghe nhạc sôi động.",
                                    color = palette.label,
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp
                                )
                                HarmanModeTuningSection(
                                    mode = mode,
                                    dspState = dspState,
                                    palette = palette,
                                    onUpdate = { isCustom, b, v ->
                                        HarmanKardonEngine.updateCustomTuning(ctx, mode, isCustom, b, v)
                                    }
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(palette.secondaryFill)
                                        .border(1.dp, palette.border, RoundedCornerShape(10.dp))
                                        .padding(horizontal = 12.dp, vertical = 9.dp)
                                ) {
                                    Text(
                                        if (volPct >= 70) {
                                            "Âm lượng đang ở $volPct%: bass mạnh sẽ dễ gây rè loa, hãy hạ mức loa thấp hơn 70%."
                                        } else {
                                            "Khuyến cáo: Bass mạnh có thể gây rè loa khi mở to, nên để mức loa thấp hơn 70%."
                                        },
                                        color = if (volPct >= 70) palette.accent else palette.secondaryLabel,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        lineHeight = 17.sp
                                    )
                                }
                            }
                        }

                        HarmanMode.STRONG_BASS_BETA -> {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    "Chế độ thử nghiệm riêng: đẩy sâu dải trầm và tăng độ vang không gian kiểu Mi 10S.",
                                    color = palette.label,
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp
                                )
                                HarmanModeTuningSection(
                                    mode = mode,
                                    dspState = dspState,
                                    palette = palette,
                                    onUpdate = { isCustom, b, v ->
                                        HarmanKardonEngine.updateCustomTuning(ctx, mode, isCustom, b, v)
                                    }
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(palette.secondaryFill)
                                        .border(1.dp, palette.border, RoundedCornerShape(10.dp))
                                        .padding(horizontal = 12.dp, vertical = 9.dp)
                                ) {
                                    Text(
                                        if (volPct >= 70) {
                                            "Âm lượng đang ở $volPct%: hãy hạ mức loa thấp hơn 70% để tránh rè loa."
                                        } else {
                                            "Đang thử nghiệm (Beta): khuyến cáo để mức loa thấp hơn 70%."
                                        },
                                        color = if (volPct >= 70) palette.accent else palette.secondaryLabel,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        lineHeight = 17.sp
                                    )
                                }
                            }
                        }

                        HarmanMode.SMOOTH -> {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(palette.secondaryFill)
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        "Âm trầm êm vừa phải, giọng hát sáng rõ, mở loa lớn ít bị rè và dễ nghe lâu.",
                                        color = palette.label,
                                        fontSize = 13.sp,
                                        lineHeight = 18.sp
                                    )
                                }
                                HarmanModeTuningSection(
                                    mode = mode,
                                    dspState = dspState,
                                    palette = palette,
                                    onUpdate = { isCustom, b, v ->
                                        HarmanKardonEngine.updateCustomTuning(ctx, mode, isCustom, b, v)
                                    }
                                )
                            }
                        }

                        HarmanMode.OFF -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(palette.secondaryFill)
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    "Tắt toàn bộ hiệu ứng chỉnh âm, trả loa về âm thanh mặc định của máy.",
                                    color = palette.secondaryLabel,
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        // Auto-start on boot toggle (clean, no decorative icon, Vexel accent colors)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(cardRadius))
                    .background(palette.card)
                    .border(1.dp, palette.border, RoundedCornerShape(cardRadius))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Tự bật khi khởi động lại máy", color = palette.label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "Tự bật lại chế độ nền sau khi khởi động (cần bật quyền Tự khởi chạy cho Vexel; Shizuku sẽ tự ngắt khi tắt Nhà phát triển hoặc khởi động lại).",
                        color = palette.secondaryLabel,
                        fontSize = 11.5.sp,
                        lineHeight = 15.5.sp
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(
                    checked = dspState.autoBoot,
                    onCheckedChange = {
                        HarmanPrefs.setAutoBoot(ctx, it)
                        HarmanKardonEngine.refreshShizukuStatusAsync(ctx)
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = palette.onAccent,
                        checkedTrackColor = palette.accent,
                        uncheckedThumbColor = palette.secondaryLabel,
                        uncheckedTrackColor = palette.secondaryFill,
                        uncheckedBorderColor = palette.border
                    )
                )
            }
        }

        // Support Yiang Coffee Card
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(cardRadius))
                    .background(palette.card)
                    .border(1.dp, palette.border, RoundedCornerShape(cardRadius))
                    .bouncyClick { onOpenSupport() }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Mời Yiang một ly cà phê",
                        color = palette.label,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "Quét mã QR hoặc xem quảng cáo ngắn ủng hộ",
                        color = palette.secondaryLabel,
                        fontSize = 12.sp
                    )
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    "Ủng hộ",
                    color = palette.accent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Fixed Bottom Hardware Limitation Disclaimer (clean, no icon)
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(cardRadius))
                    .background(palette.secondaryFill.copy(alpha = 0.65f))
                    .border(1.dp, palette.border, RoundedCornerShape(cardRadius))
                    .padding(14.dp)
            ) {
                Text(
                    "Lưu ý: Chất lượng âm thanh bị giới hạn và phụ thuộc vào phần cứng của loa, âm thanh sẽ không được như kỳ vọng.",
                    color = palette.secondaryLabel,
                    fontSize = 12.sp,
                    lineHeight = 17.5.sp
                )
            }
        }
    }
}

@Composable
private fun HarmanModeTuningSection(
    mode: HarmanMode,
    dspState: HarmanDspState,
    palette: VexelPalette,
    onUpdate: (isCustom: Boolean, bass: Float, vocal: Float) -> Unit
) {
    val isCustom = dspState.isCustomTuning
    val bass = dspState.bassOffset
    val vocal = dspState.vocalOffset

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(palette.secondaryFill.copy(alpha = 0.65f))
            .border(1.dp, palette.border, RoundedCornerShape(12.dp))
            .animateContentSize(animationSpec = tween(220))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (!isCustom) palette.accent else palette.card)
                    .bouncyClick { onUpdate(false, bass, vocal) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "Mặc định",
                    color = if (!isCustom) palette.onAccent else palette.label,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (isCustom) palette.accent else palette.card)
                    .bouncyClick { onUpdate(true, bass, vocal) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "Tùy chỉnh",
                    color = if (isCustom) palette.onAccent else palette.label,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (isCustom) {
            fun fmtDb(v: Float): String {
                val r = kotlin.math.round(v * 2f) / 2f
                return if (r > 0f) "+${String.format(java.util.Locale.US, "%.1f", r)} dB"
                else "${String.format(java.util.Locale.US, "%.1f", r)} dB"
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Bass", color = palette.label, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text(fmtDb(bass), color = palette.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Slider(
                    value = bass,
                    onValueChange = { onUpdate(true, kotlin.math.round(it * 2f) / 2f, vocal) },
                    valueRange = -6f..6f,
                    colors = SliderDefaults.colors(
                        thumbColor = palette.accent,
                        activeTrackColor = palette.accent,
                        inactiveTrackColor = palette.card
                    ),
                    modifier = Modifier.fillMaxWidth().height(28.dp)
                )

                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Vocal", color = palette.label, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text(fmtDb(vocal), color = palette.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Slider(
                    value = vocal,
                    onValueChange = { onUpdate(true, bass, kotlin.math.round(it * 2f) / 2f) },
                    valueRange = -6f..6f,
                    colors = SliderDefaults.colors(
                        thumbColor = palette.accent,
                        activeTrackColor = palette.accent,
                        inactiveTrackColor = palette.card
                    ),
                    modifier = Modifier.fillMaxWidth().height(28.dp)
                )

                if (bass != 0f || vocal != 0f) {
                    Text(
                        "Đặt lại 0 dB",
                        color = palette.secondaryLabel,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .align(Alignment.End)
                            .bouncyClick { onUpdate(true, 0f, 0f) }
                            .padding(top = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun HarmanEqBarChart(
    gains: FloatArray,
    barColor: Color,
    trackColor: Color,
    modifier: Modifier = Modifier
) {
    val count = gains.size.coerceAtLeast(1)
    val animatedHeights = List(count) { i ->
        val raw = gains.getOrElse(i) { 0f }
        // Map [-4f .. +12f] dB cleanly into [0.14f .. 1.0f] bar height ratio
        val target = ((raw + 4f) / 16f).coerceIn(0.14f, 1.0f)
        animateFloatAsState(
            targetValue = target,
            animationSpec = tween(durationMillis = 260),
            label = "eqBar$i"
        ).value
    }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val gap = 8.dp.toPx()
        val barWidth = ((w - gap * (count - 1)) / count).coerceAtLeast(4.dp.toPx())
        val radius = CornerRadius(barWidth / 2f, barWidth / 2f)

        for (i in 0 until count) {
            val x = i * (barWidth + gap)
            // Subtle vertical track
            drawRoundRect(
                color = trackColor,
                topLeft = Offset(x, 0f),
                size = Size(barWidth, h),
                cornerRadius = radius
            )
            // Active minimal bar
            val bh = (h * animatedHeights[i]).coerceAtLeast(barWidth)
            drawRoundRect(
                color = barColor,
                topLeft = Offset(x, h - bh),
                size = Size(barWidth, bh),
                cornerRadius = radius
            )
        }
    }
}
