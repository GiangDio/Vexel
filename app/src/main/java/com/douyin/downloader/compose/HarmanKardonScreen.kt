package com.douyin.downloader.compose

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import com.douyin.downloader.compose.VexelText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.douyin.downloader.R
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
    val visualizerFrame by HarmanLiveVisualizer.frame.collectAsState()
    val sleepTimerState by HarmanSleepTimer.state.collectAsState()
    var volPct by remember { mutableIntStateOf(HarmanKardonEngine.getMusicVolumePercent(ctx)) }
    var busyShizuku by remember { mutableStateOf(false) }

    val notifOk = dspState.keepAliveNotifEnabled
    val battOk = dspState.batteryUnrestricted
    val mode1Ready = notifOk && battOk
    val rootReady = dspState.runningAsRoot || embState.uidLabel.startsWith("0")
    val shizukuReady = dspState.shizukuGranted || embState.isConnected || rootReady

    var setupTab by remember {
        mutableIntStateOf(if (shizukuReady && !notifOk) 1 else 0)
    }
    var harmanSubTab by remember { mutableIntStateOf(0) } // 0 = Chỉnh âm, 1 = Cộng đồng, 2 = Tiện ích
    val currentSubTab by rememberUpdatedState(harmanSubTab)
    var showBgSetupDialog by remember { mutableStateOf(false) }
    var showCompareDialog by remember { mutableStateOf(false) }
    var guideModalType by remember { mutableStateOf<String?>(null) }
    var showBgNoteDetail by remember { mutableStateOf(false) }
    var activeEqBand by remember { mutableStateOf<Int?>(null) }
    var showSavePresetDialog by remember { mutableStateOf(false) }
    var showImportCodeDialog by remember { mutableStateOf(false) }
    var showSpeakerLabDialog by remember { mutableStateOf(false) }
    var showSleepTimerDialog by remember { mutableStateOf(false) }
    var showQuickSurfacesDialog by remember { mutableStateOf(false) }
    var showBlindTestDialog by remember { mutableStateOf(false) }
    var showAudioBoosterDialog by remember { mutableStateOf(false) }
    var showMi10sAdvancedDialog by remember { mutableStateOf(false) }
    var showEqStudioDialog by remember { mutableStateOf(false) }
    var showAdminUnlockDialog by remember { mutableStateOf(false) }
    var adminRevision by remember { mutableIntStateOf(0) }
    var headerTapCount by remember { mutableIntStateOf(0) }
    var lastHeaderTapMs by remember { mutableLongStateOf(0L) }
    var pendingDeletePreset by remember { mutableStateOf<HarmanEqPreset?>(null) }

    // Dynamic brand-reactive accent colors synced across the entire Harman tab
    val isDarkCanvas = palette.canvas.red < 0.2f
    val jblBrandColor = Color(0xFFFF5500)
    val boseBrandColor = if (isDarkCanvas) Color(0xFFE4E4E7) else Color(0xFF18181B)
    val boseOnBrandColor = if (isDarkCanvas) Color(0xFF111114) else Color.White
    val hkBrandColor = Color(0xFF2B8CEE)
    val smoothBrandColor = Color(0xFF0D9488)

    val targetStudioAccent = when (dspState.mode) {
        HarmanMode.STRONG_BASS -> jblBrandColor
        HarmanMode.STRONG_BASS_BETA -> boseBrandColor
        HarmanMode.MI10S_HARMAN -> hkBrandColor
        HarmanMode.SMOOTH -> smoothBrandColor
        HarmanMode.OFF -> palette.accent
    }
    val targetStudioOnAccent = when (dspState.mode) {
        HarmanMode.STRONG_BASS -> Color.White
        HarmanMode.STRONG_BASS_BETA -> boseOnBrandColor
        HarmanMode.MI10S_HARMAN -> Color.White
        HarmanMode.SMOOTH -> Color.White
        HarmanMode.OFF -> palette.onAccent
    }
    val animatedBrandAccent by animateColorAsState(
        targetValue = targetStudioAccent,
        animationSpec = tween(220),
        label = "studioBrandAccent"
    )
    val animatedBrandOnAccent by animateColorAsState(
        targetValue = targetStudioOnAccent,
        animationSpec = tween(220),
        label = "studioBrandOnAccent"
    )
    val studioPalette = remember(palette, animatedBrandAccent, animatedBrandOnAccent) {
        palette.copy(accent = animatedBrandAccent, onAccent = animatedBrandOnAccent)
    }

    val visualizerPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            HarmanKardonEngine.setVisualizerEnabled(ctx, true)
            val started = HarmanLiveVisualizer.start(ctx)
            if (!started) {
                HarmanKardonEngine.setVisualizerEnabled(ctx, false)
                Toast.makeText(ctx, "Thiết bị này hạn chế đọc phổ âm thanh hệ thống", Toast.LENGTH_SHORT).show()
            }
        } else {
            HarmanKardonEngine.setVisualizerEnabled(ctx, false)
            Toast.makeText(ctx, "Cần cấp quyền ghi âm để hiển thị sóng nhạc trực tiếp", Toast.LENGTH_SHORT).show()
        }
    }

    var showManualPair by remember { mutableStateOf(false) }
    var manualPort by remember { mutableStateOf("") }
    var manualCode by remember { mutableStateOf("") }
    var directConnectPort by remember { mutableStateOf("") }

    var previewTrackIdx by remember { mutableIntStateOf(0) }
    var showTrackList by remember { mutableStateOf(false) }
    var testPlaying by remember { mutableStateOf(false) }
    var testPosMs by remember { mutableIntStateOf(0) }
    var testDurMs by remember { mutableIntStateOf(55_000) }
    var isSeeking by remember { mutableStateOf(false) }
    var seekPreviewFraction by remember { mutableFloatStateOf(0f) }
    var lastActiveMode by remember {
        mutableStateOf(if (dspState.mode != HarmanMode.OFF) dspState.mode else HarmanMode.STRONG_BASS)
    }
    var previewPlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    val dividerColor = palette.border.copy(alpha = 0.45f)
    val guideGreen = Color(0xFF22C55E)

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
                        if (!isSeeking) {
                            testPosMs = mp.currentPosition.coerceAtLeast(0)
                        }
                        val d = mp.duration
                        if (d > 0) testDurMs = d
                    } else {
                        testPlaying = false
                    }
                } catch (_: Throwable) {
                    testPlaying = false
                }
            }
            kotlinx.coroutines.delay(200L)
        }
    }

    LaunchedEffect(embState.detectedPairingPort) {
        val p = embState.detectedPairingPort
        if (p != null && p > 0 && manualPort.isBlank()) {
            manualPort = p.toString()
        }
    }

    LaunchedEffect(dspState.visualizerEnabled, harmanSubTab) {
        if (dspState.visualizerEnabled && harmanSubTab == 0) {
            if (HarmanLiveVisualizer.hasRecordAudioPermission(ctx)) {
                val ok = HarmanLiveVisualizer.start(ctx)
                if (!ok) {
                    HarmanKardonEngine.setVisualizerEnabled(ctx, false)
                }
            } else {
                HarmanLiveVisualizer.stop()
            }
        } else {
            HarmanLiveVisualizer.stop()
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        HarmanKardonEngine.refreshShizukuStatusAsync(ctx)
        HarmanKardonEngine.refreshAudioEnvironment(ctx)
        val lifeObs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                HarmanKardonEngine.refreshShizukuStatusAsync(ctx)
                HarmanKardonEngine.refreshAudioEnvironment(ctx)
                volPct = HarmanKardonEngine.getMusicVolumePercent(ctx)
                if (currentSubTab == 0 && HarmanKardonEngine.state.value.visualizerEnabled && HarmanLiveVisualizer.hasRecordAudioPermission(ctx)) {
                    HarmanLiveVisualizer.start(ctx)
                }
            } else if (event == Lifecycle.Event.ON_PAUSE) {
                HarmanLiveVisualizer.stop()
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifeObs)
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
            lifecycleOwner.lifecycle.removeObserver(lifeObs)
            HarmanLiveVisualizer.stop()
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

    val switchColors = SwitchDefaults.colors(
        checkedThumbColor = studioPalette.onAccent,
        checkedTrackColor = studioPalette.accent,
        uncheckedThumbColor = palette.secondaryLabel,
        uncheckedTrackColor = palette.secondaryFill,
        uncheckedBorderColor = palette.border
    )

    fun loadPreviewTrack(index: Int, autoPlay: Boolean) {
        val safeIdx = index.mod(BUILTIN_PREVIEW_TRACKS.size)
        val track = BUILTIN_PREVIEW_TRACKS[safeIdx]
        try {
            previewPlayer?.let { old ->
                try { HarmanKardonEngine.unregisterPreviewAudioSession(old.audioSessionId) } catch (_: Throwable) {}
                try { if (old.isPlaying) old.stop() } catch (_: Throwable) {}
                try { old.release() } catch (_: Throwable) {}
            }
            previewPlayer = null
            previewTrackIdx = safeIdx
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                val afd = ctx.resources.openRawResourceFd(track.resId)
                setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                afd.close()
                isLooping = false
                setOnCompletionListener {
                    loadPreviewTrack((safeIdx + 1) % BUILTIN_PREVIEW_TRACKS.size, autoPlay = true)
                }
                prepare()
            }
            previewPlayer = mp
            try { HarmanKardonEngine.registerPreviewAudioSession(mp.audioSessionId) } catch (_: Throwable) {}
            testDurMs = mp.duration.coerceAtLeast(1000)
            testPosMs = 0
            if (autoPlay) {
                mp.start()
                testPlaying = true
            } else {
                testPlaying = false
            }
        } catch (e: Throwable) {
            testPlaying = false
            Toast.makeText(ctx, "Không phát được nhạc thử: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    fun togglePreviewPlay() {
        try {
            val cur = previewPlayer
            if (cur != null && testPlaying) {
                cur.pause()
                testPlaying = false
            } else if (cur != null) {
                cur.start()
                testPlaying = true
            } else {
                loadPreviewTrack(previewTrackIdx, autoPlay = true)
            }
        } catch (e: Throwable) {
            testPlaying = false
            Toast.makeText(ctx, "Không phát được nhạc thử: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    fun stepPreviewTrack(delta: Int) {
        loadPreviewTrack(previewTrackIdx + delta, autoPlay = true)
    }

    fun seekPreviewToFraction(frac: Float) {
        val clamped = frac.coerceIn(0f, 1f)
        try {
            if (previewPlayer == null) {
                loadPreviewTrack(previewTrackIdx, autoPlay = false)
            }
            val mp = previewPlayer ?: return
            val targetMs = (testDurMs * clamped).toInt().coerceIn(0, testDurMs)
            mp.seekTo(targetMs)
            testPosMs = targetMs
        } catch (_: Throwable) {}
    }

    fun exportCurrentEqCode() {
        val bandsToEncode = if (dspState.mode == HarmanMode.MI10S_HARMAN) {
            Mi10sHarmanSpec.project7BandsTo10Bands(dspState.mi10sEq7Bands).toList()
        } else {
            dspState.bandOffsets
        }
        val code = HarmanEqSpec.encodeShareCode(
            bandsToEncode,
            dspState.preampOffset,
            dspState.balanceDb
        )
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("Vexel EQ Code", code))
        Toast.makeText(ctx, "Đã sao chép mã: $code", Toast.LENGTH_LONG).show()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.canvas)
            .statusBarsPadding()
    ) {
        // Pinned Header: "Chỉnh âm" + Hi-Res Audio & Dolby Atmos logos
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Chỉnh âm",
                    color = palette.label,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier.bouncyClick {
                        val now = System.currentTimeMillis()
                        if (now - lastHeaderTapMs > 1800L) {
                            headerTapCount = 1
                        } else {
                            headerTapCount += 1
                        }
                        lastHeaderTapMs = now
                        if (headerTapCount >= 5) {
                            headerTapCount = 0
                            showAdminUnlockDialog = true
                        }
                    }
                )
                Image(
                    painter = painterResource(id = R.drawable.ic_hires_audio_logo),
                    contentDescription = "Hi-Res Audio",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .height(22.dp)
                        .clip(RoundedCornerShape(3.dp))
                )
                Image(
                    painter = painterResource(id = R.drawable.ic_dolby_atmos_logo),
                    contentDescription = "Dolby Atmos",
                    contentScale = ContentScale.Fit,
                    colorFilter = ColorFilter.tint(palette.label),
                    modifier = Modifier
                        .height(17.dp)
                        .widthIn(max = 84.dp)
                )
            }
            if (sleepTimerState.active) {
                Box(
                    modifier = Modifier
                        .height(32.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(studioPalette.accent.copy(alpha = 0.14f))
                        .bouncyClick { showSleepTimerDialog = true }
                        .padding(horizontal = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = HarmanSleepTimer.formatCountdown(sleepTimerState.remainingSec),
                        color = studioPalette.accent,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.width(8.dp))
            }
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

        // Pinned 3-Subpage Navigation Bar: Chỉnh âm | Cộng đồng | Tiện ích (seamless, synced with active mode color)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 2.dp)
                .height(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(palette.secondaryFill)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            listOf("Chỉnh âm", "Cộng đồng", "Tiện ích").forEachIndexed { idx, label ->
                val selected = harmanSubTab == idx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (selected) studioPalette.accent else Color.Transparent)
                        .bouncyClick { harmanSubTab = idx },
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = label,
                            color = if (selected) studioPalette.onAccent else palette.secondaryLabel,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                        if (idx == 2 && sleepTimerState.active && !selected) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(studioPalette.accent)
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        // Animated 3-Page Content Area
        AnimatedContent(
            targetState = harmanSubTab,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            transitionSpec = {
                val forward = targetState > initialState
                (fadeIn(tween(180)) + slideInHorizontally(tween(180)) { if (forward) it / 14 else -it / 14 }) togetherWith
                    (fadeOut(tween(120)) + slideOutHorizontally(tween(120)) { if (forward) -it / 14 else it / 14 })
            },
            label = "harmanSubPage"
        ) { page ->
            when (page) {
                0 -> {
                    // PAGE 0: STUDIO CHỈNH ÂM (Seamless, borderless, golden-ratio compact spacing on app canvas)
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 104.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Seamless Background Setup Strip + Collapsible Red Note (blends into canvas, no box)
                        item {
                            val dotColor = if (mode1Ready || shizukuReady) guideGreen else palette.secondaryLabel.copy(alpha = 0.55f)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .animateContentSize(animationSpec = tween(200))
                                    .padding(vertical = 2.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(dotColor)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        when {
                                            rootReady -> "Đang chạy quyền Root"
                                            shizukuReady -> "Chạy nền nâng cao (Shizuku)"
                                            mode1Ready -> "Chạy nền cơ bản"
                                            else -> "Chưa cài đặt chạy nền"
                                        },
                                        color = palette.label,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Box(
                                        modifier = Modifier
                                            .height(28.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (mode1Ready || shizukuReady) palette.secondaryFill else studioPalette.accent)
                                            .bouncyClick { showBgSetupDialog = true }
                                            .padding(horizontal = 10.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            "Cài đặt chạy nền",
                                            color = if (mode1Ready || shizukuReady) palette.label else studioPalette.onAccent,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }

                                if (!shizukuReady) {
                                    Spacer(Modifier.height(4.dp))
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .bouncyClick { showBgNoteDetail = !showBgNoteDetail },
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "Giữ app trong đa nhiệm để tránh mất tiếng",
                                            color = Color(0xFFEF4444),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            if (showBgNoteDetail) "Thu gọn" else "Chi tiết",
                                            color = Color(0xFFEF4444),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    if (showBgNoteDetail) {
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            "Nếu đóng ứng dụng bị mất chỉnh âm, hãy giữ Vexel trong đa nhiệm (không vuốt xóa) khi nghe nhạc hoặc xem phim. Lúc không dùng có thể đóng đi, khi cần chỉ mở lại Vexel rồi bấm phím Home ra ngoài. Nếu muốn vuốt xóa hẳn Vexel khỏi đa nhiệm mà vẫn giữ tiếng, hãy chuyển sang chế độ Nâng cao (Shizuku).",
                                            color = Color(0xFFEF4444),
                                            fontSize = 11.sp,
                                            lineHeight = 16.sp
                                        )
                                    }
                                }
                            }
                        }

                        if (VexelDiagLogger.ENABLED) {
                            item {
                                var sendingDiag by remember { mutableStateOf(false) }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(cardRadius))
                                        .background(palette.card)
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text("Bản test chẩn đoán âm thanh", color = palette.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                    Text(
                                        "Tự động ghi lại hoạt động âm thanh khi bạn chuyển bài. Ngay sau khi chuyển bài bị mất chỉnh âm, hãy bấm nút bên dưới để gửi toàn bộ nhật ký về cho nhà phát triển.",
                                        color = palette.secondaryLabel,
                                        fontSize = 12.sp,
                                        lineHeight = 17.sp
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(40.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(palette.accent)
                                            .bouncyClick {
                                                if (sendingDiag) return@bouncyClick
                                                sendingDiag = true
                                                scope.launch {
                                                    val (_, msg) = VexelDiagLogger.sendFullReportNow(ctx)
                                                    sendingDiag = false
                                                    Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                                                }
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (sendingDiag) {
                                            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = palette.onAccent, strokeWidth = 2.dp)
                                        } else {
                                            Text("Gửi nhật ký chẩn đoán ngay", color = palette.onAccent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }

                        // Unified Studio Audio Card
                        item {
                            val liveVolPct = dspState.volumePct
                            val activeGains = HarmanKardonEngine.getEffectiveGains(
                                mode = dspState.mode,
                                isCustom = dspState.isCustomTuning,
                                bandOffsets = dspState.bandOffsets,
                                isGlobal = true,
                                dynamicLoudness = dspState.dynamicLoudness,
                                volumePct = liveVolPct
                            )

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
                                    .animateContentSize(animationSpec = tween(200))
                            ) {
                                HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
                                Spacer(Modifier.height(8.dp))

                                // 1. Modes on top: Row 1 (JBL | BOSE | harman/kardon) + Row 2 (Cân bằng | Tắt)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    BrandLogoSelectorButton(
                                        drawableRes = R.drawable.ic_jbl_logo,
                                        contentDescription = "JBL",
                                        selected = dspState.mode == HarmanMode.STRONG_BASS,
                                        brandColor = jblBrandColor,
                                        brandOnColor = Color.White,
                                        palette = palette,
                                        logoWidthFraction = 0.56f,
                                        onClick = {
                                            activeEqBand = null
                                            volPct = HarmanKardonEngine.getMusicVolumePercent(ctx)
                                            HarmanKardonEngine.applyMode(ctx, HarmanMode.STRONG_BASS)
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                    BrandLogoSelectorButton(
                                        drawableRes = R.drawable.ic_bose_logo,
                                        contentDescription = "BOSE",
                                        selected = dspState.mode == HarmanMode.STRONG_BASS_BETA,
                                        brandColor = boseBrandColor,
                                        brandOnColor = boseOnBrandColor,
                                        palette = palette,
                                        logoWidthFraction = 0.84f,
                                        onClick = {
                                            activeEqBand = null
                                            volPct = HarmanKardonEngine.getMusicVolumePercent(ctx)
                                            HarmanKardonEngine.applyMode(ctx, HarmanMode.STRONG_BASS_BETA)
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                    BrandLogoSelectorButton(
                                        drawableRes = R.drawable.ic_harman_kardon_logo,
                                        contentDescription = "Harman Kardon",
                                        selected = dspState.mode == HarmanMode.MI10S_HARMAN,
                                        brandColor = hkBrandColor,
                                        brandOnColor = Color.White,
                                        palette = palette,
                                        logoWidthFraction = 0.90f,
                                        onClick = {
                                            activeEqBand = null
                                            volPct = HarmanKardonEngine.getMusicVolumePercent(ctx)
                                            HarmanKardonEngine.applyMode(ctx, HarmanMode.MI10S_HARMAN)
                                        },
                                        modifier = Modifier.weight(1.16f)
                                    )
                                }

                                Spacer(Modifier.height(6.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    val utilModes = listOf(
                                        HarmanMode.SMOOTH to "Cân bằng",
                                        HarmanMode.OFF to "Tắt"
                                    )
                                    utilModes.forEach { (mode, shortLabel) ->
                                        val selected = dspState.mode == mode
                                        val fillColor = when {
                                            !selected -> palette.secondaryFill
                                            mode == HarmanMode.SMOOTH -> smoothBrandColor
                                            else -> palette.label
                                        }
                                        val txtColor = when {
                                            !selected -> palette.label
                                            mode == HarmanMode.SMOOTH -> Color.White
                                            else -> palette.canvas
                                        }
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(34.dp)
                                                .clip(RoundedCornerShape(9.dp))
                                                .background(fillColor)
                                                .bouncyClick {
                                                    activeEqBand = null
                                                    volPct = HarmanKardonEngine.getMusicVolumePercent(ctx)
                                                    HarmanKardonEngine.applyMode(ctx, mode)
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                shortLabel,
                                                color = txtColor,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }

                                Spacer(Modifier.height(8.dp))

                                // 2. Preview Music Player
                                val currentTrack = BUILTIN_PREVIEW_TRACKS[previewTrackIdx.coerceIn(0, BUILTIN_PREVIEW_TRACKS.lastIndex)]
                                val displayProgress = if (isSeeking) seekPreviewFraction else progress
                                val displayPosMs = if (isSeeking) (testDurMs * seekPreviewFraction).toInt() else testPosMs

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(palette.secondaryFill)
                                        .animateContentSize(animationSpec = tween(180))
                                        .padding(horizontal = 9.dp, vertical = 7.dp),
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(6.dp))
                                                .bouncyClick { showTrackList = !showTrackList }
                                                .padding(vertical = 2.dp, horizontal = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.QueueMusic,
                                                contentDescription = "Danh sách nhạc",
                                                tint = studioPalette.accent,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = currentTrack.title,
                                                color = palette.label,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            Icon(
                                                if (showTrackList) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                                contentDescription = "Mở danh sách",
                                                tint = palette.secondaryLabel,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }

                                        Spacer(Modifier.width(6.dp))

                                        Row(
                                            modifier = Modifier
                                                .height(26.dp)
                                                .clip(RoundedCornerShape(7.dp))
                                                .background(palette.canvas)
                                                .padding(2.dp),
                                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxHeight()
                                                    .clip(RoundedCornerShape(5.dp))
                                                    .background(if (!isAfter) studioPalette.accent else Color.Transparent)
                                                    .bouncyClick { HarmanKardonEngine.applyMode(ctx, HarmanMode.OFF) }
                                                    .padding(horizontal = 8.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    "Trước",
                                                    color = if (!isAfter) studioPalette.onAccent else palette.secondaryLabel,
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxHeight()
                                                    .clip(RoundedCornerShape(5.dp))
                                                    .background(if (isAfter) studioPalette.accent else Color.Transparent)
                                                    .bouncyClick {
                                                        val target = if (dspState.mode != HarmanMode.OFF) dspState.mode else lastActiveMode
                                                        HarmanKardonEngine.applyMode(ctx, target)
                                                    }
                                                    .padding(horizontal = 8.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    "Sau",
                                                    color = if (isAfter) studioPalette.onAccent else palette.secondaryLabel,
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(26.dp)
                                                .clip(CircleShape)
                                                .background(palette.canvas)
                                                .bouncyClick { stepPreviewTrack(-1) },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                Icons.Rounded.SkipPrevious,
                                                contentDescription = "Bài trước",
                                                tint = palette.label,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }

                                        Box(
                                            modifier = Modifier
                                                .size(30.dp)
                                                .clip(CircleShape)
                                                .background(studioPalette.accent)
                                                .bouncyClick { togglePreviewPlay() },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                if (testPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                                contentDescription = if (testPlaying) "Tạm dừng" else "Phát nhạc thử",
                                                tint = studioPalette.onAccent,
                                                modifier = Modifier.size(17.dp)
                                            )
                                        }

                                        Box(
                                            modifier = Modifier
                                                .size(26.dp)
                                                .clip(CircleShape)
                                                .background(palette.canvas)
                                                .bouncyClick { stepPreviewTrack(1) },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                Icons.Rounded.SkipNext,
                                                contentDescription = "Bài tiếp theo",
                                                tint = palette.label,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }

                                        var barWidthPx by remember { mutableFloatStateOf(1f) }
                                        val activeTrackColor = studioPalette.accent
                                        val inactiveTrackColor = palette.canvas
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(22.dp)
                                                .onSizeChanged { barWidthPx = it.width.coerceAtLeast(1).toFloat() }
                                                .pointerInput(Unit) {
                                                    awaitEachGesture {
                                                        val down = awaitFirstDown(requireUnconsumed = false)
                                                        down.consume()
                                                        isSeeking = true
                                                        seekPreviewFraction = (down.position.x / barWidthPx).coerceIn(0f, 1f)
                                                        while (true) {
                                                            val event = awaitPointerEvent()
                                                            val change = event.changes.firstOrNull() ?: break
                                                            if (!change.pressed) {
                                                                val finalFrac = (change.position.x / barWidthPx).coerceIn(0f, 1f)
                                                                seekPreviewToFraction(finalFrac)
                                                                isSeeking = false
                                                                break
                                                            }
                                                            change.consume()
                                                            seekPreviewFraction = (change.position.x / barWidthPx).coerceIn(0f, 1f)
                                                        }
                                                    }
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Canvas(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(14.dp)
                                            ) {
                                                val trackH = 4.dp.toPx()
                                                val cy = size.height / 2f
                                                val r = CornerRadius(trackH / 2f, trackH / 2f)
                                                drawRoundRect(
                                                    color = inactiveTrackColor,
                                                    topLeft = Offset(0f, cy - trackH / 2f),
                                                    size = Size(size.width, trackH),
                                                    cornerRadius = r
                                                )
                                                val fillW = (size.width * displayProgress).coerceIn(0f, size.width)
                                                if (fillW > 0f) {
                                                    drawRoundRect(
                                                        color = activeTrackColor,
                                                        topLeft = Offset(0f, cy - trackH / 2f),
                                                        size = Size(fillW, trackH),
                                                        cornerRadius = r
                                                    )
                                                }
                                                drawCircle(
                                                    color = activeTrackColor,
                                                    radius = if (isSeeking) 6.dp.toPx() else 4.5.dp.toPx(),
                                                    center = Offset(fillW.coerceIn(4.5.dp.toPx(), (size.width - 4.5.dp.toPx()).coerceAtLeast(4.5.dp.toPx())), cy)
                                                )
                                            }
                                        }

                                        Text(
                                            text = "${fmtTime(displayPosMs)} / ${fmtTime(testDurMs)}",
                                            color = palette.secondaryLabel,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1
                                        )
                                    }

                                    if (showTrackList) {
                                        HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            BUILTIN_PREVIEW_TRACKS.forEachIndexed { idx, item ->
                                                val selected = idx == previewTrackIdx
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(7.dp))
                                                        .background(if (selected) studioPalette.accent.copy(alpha = 0.14f) else Color.Transparent)
                                                        .bouncyClick {
                                                            loadPreviewTrack(idx, autoPlay = true)
                                                            showTrackList = false
                                                        }
                                                        .padding(horizontal = 7.dp, vertical = 6.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Rounded.MusicNote,
                                                        contentDescription = null,
                                                        tint = if (selected) studioPalette.accent else palette.secondaryLabel,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                    Text(
                                                        text = item.title,
                                                        color = if (selected) studioPalette.accent else palette.label,
                                                        fontSize = 11.5.sp,
                                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    Text(
                                                        text = item.subtitle,
                                                        color = palette.secondaryLabel,
                                                        fontSize = 10.sp,
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                Spacer(Modifier.height(10.dp))

                                // 3. EQ Chart below Preview Player
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        if (dspState.mode == HarmanMode.OFF) "Biểu đồ âm thanh" else "Biểu đồ · ${dspState.mode.title}",
                                        color = palette.label,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    val visActive = dspState.visualizerEnabled && visualizerFrame.active
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(7.dp))
                                            .background(if (visActive) studioPalette.accent else palette.secondaryFill)
                                            .bouncyClick {
                                                if (dspState.visualizerEnabled) {
                                                    HarmanKardonEngine.setVisualizerEnabled(ctx, false)
                                                    HarmanLiveVisualizer.stop()
                                                } else if (HarmanLiveVisualizer.hasRecordAudioPermission(ctx)) {
                                                    HarmanKardonEngine.setVisualizerEnabled(ctx, true)
                                                    val started = HarmanLiveVisualizer.start(ctx)
                                                    if (!started) {
                                                        HarmanKardonEngine.setVisualizerEnabled(ctx, false)
                                                        Toast.makeText(ctx, "Thiết bị này hạn chế đọc phổ âm thanh hệ thống", Toast.LENGTH_SHORT).show()
                                                    }
                                                } else {
                                                    visualizerPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                                }
                                            }
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    ) {
                                        Text(
                                            if (visActive) "Sóng nhạc: Bật" else "Sóng nhạc",
                                            color = if (visActive) studioPalette.onAccent else palette.secondaryLabel,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Spacer(Modifier.weight(1f))
                                    Text(
                                        "${dspState.activeDeviceLabel} · $liveVolPct%",
                                        color = if ((dspState.mode == HarmanMode.STRONG_BASS || dspState.mode == HarmanMode.STRONG_BASS_BETA) && liveVolPct >= 70 && !dspState.dynamicLoudness) {
                                            studioPalette.accent
                                        } else {
                                            palette.secondaryLabel
                                        },
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }

                                Spacer(Modifier.height(6.dp))

                                HarmanEqCurveChart(
                                    gains = activeGains,
                                    activeBandIndex = activeEqBand,
                                    isOff = dspState.mode == HarmanMode.OFF,
                                    palette = studioPalette,
                                    visualizerFrame = visualizerFrame,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(118.dp)
                                )

                                Spacer(Modifier.height(9.dp))

                                AnimatedContent(
                                    targetState = dspState.mode,
                                    transitionSpec = {
                                        (fadeIn(tween(180)) + slideInVertically(tween(180)) { it / 8 }) togetherWith fadeOut(tween(100))
                                    },
                                    label = "harmanModeNote"
                                ) { mode ->
                                    if (mode == HarmanMode.OFF) {
                                        Spacer(Modifier.height(0.dp))
                                    } else if (mode == HarmanMode.MI10S_HARMAN) {
                                        Mi10sHarmanQuickSection(
                                            dspState = dspState,
                                            palette = studioPalette,
                                            onSelectScenario = { sc -> HarmanKardonEngine.setMi10sScenario(ctx, sc) },
                                            onOpenAdvancedSheet = { showMi10sAdvancedDialog = true }
                                        )
                                    } else {
                                        val volWarn = if ((mode == HarmanMode.STRONG_BASS || mode == HarmanMode.STRONG_BASS_BETA) && volPct >= 70) {
                                            "Âm lượng $volPct%: nên hạ dưới 70% để tránh rè loa."
                                        } else null

                                        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                            // Seamless borderless EQ action row -> opens dedicated EQ Studio Sheet
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(palette.secondaryFill)
                                                    .bouncyClick { showEqStudioDialog = true }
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
                                                    val eqSummary = if (dspState.isCustomTuning) {
                                                        val tabName = when (dspState.tuningTab) {
                                                            1 -> "2 chiều"
                                                            2 -> "10 thanh kéo"
                                                            else -> "3 thanh cơ bản"
                                                        }
                                                        "Đang tùy chỉnh ($tabName)"
                                                    } else {
                                                        "Cấu hình chuẩn ${mode.title}"
                                                    }
                                                    Text(
                                                        eqSummary,
                                                        color = palette.secondaryLabel,
                                                        fontSize = 11.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Text(
                                                    "Mở ›",
                                                    color = studioPalette.accent,
                                                    fontSize = 12.5.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }

                                            if (volWarn != null) {
                                                Text(
                                                    volWarn,
                                                    color = Color(0xFFEF4444),
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    lineHeight = 15.sp
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    // PAGE 1: KHO EQ CỘNG ĐỒNG (Dedicated full-screen feed, synced with active mode accent)
                    HarmanCommunityPage(
                        palette = studioPalette,
                        cardRadius = cardRadius,
                        dspState = dspState,
                        testPlaying = testPlaying,
                        adminRevision = adminRevision,
                        onTogglePreviewPlay = { togglePreviewPlay() },
                        onExportCode = { exportCurrentEqCode() },
                        onRequestImportCode = { showImportCodeDialog = true },
                        onApplyEntry = { baseMode, decoded, presetName ->
                            if (HarmanKardonEngine.state.value.mode != baseMode) {
                                HarmanKardonEngine.applyMode(ctx, baseMode)
                            }
                            if (baseMode == HarmanMode.MI10S_HARMAN) {
                                // Map 10-band [32,64,125,250,500,1k,2k,4k,8k,16k] -> 7-band [130,175,400,1k,2.4k,5.65k,8.4k]
                                val b = decoded.bands
                                val bands7 = listOf(
                                    b.getOrElse(2) { 0f },
                                    (b.getOrElse(2) { 0f } * 0.5f + b.getOrElse(3) { 0f } * 0.5f),
                                    (b.getOrElse(3) { 0f } * 0.35f + b.getOrElse(4) { 0f } * 0.65f),
                                    b.getOrElse(5) { 0f },
                                    (b.getOrElse(6) { 0f } * 0.75f + b.getOrElse(7) { 0f } * 0.25f),
                                    (b.getOrElse(7) { 0f } * 0.5f + b.getOrElse(8) { 0f } * 0.5f),
                                    b.getOrElse(8) { 0f }
                                ).map { Mi10sHarmanSpec.clampEq7(it) }
                                HarmanKardonEngine.applyMi10sEq7Preset(ctx, bands7)
                            } else {
                                HarmanKardonEngine.updateDetailedAll(
                                    ctx = ctx,
                                    mode = baseMode,
                                    bands = decoded.bands,
                                    preamp = decoded.preamp,
                                    balance = decoded.balance
                                )
                            }
                            Toast.makeText(ctx, "Đã áp dụng \"$presetName\" (${baseMode.title})", Toast.LENGTH_SHORT).show()
                        }
                    )
                }

                else -> {
                    // PAGE 2: TIỆN ÍCH & TỰ ĐỘNG (2x2 Audio Lab Tile Grid + Compact System Card, synced with active mode accent)
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 112.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    "Phòng thí nghiệm âm thanh",
                                    color = palette.secondaryLabel,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    HarmanLabTile(
                                        icon = Icons.Rounded.GraphicEq,
                                        title = "Tìm gu âm thanh",
                                        subtitle = "Trắc nghiệm 5 vòng A/B tạo EQ hợp tai",
                                        palette = studioPalette,
                                        cardRadius = cardRadius,
                                        modifier = Modifier.weight(1f),
                                        onClick = { showBlindTestDialog = true }
                                    )
                                    HarmanLabTile(
                                        icon = Icons.Rounded.WaterDrop,
                                        title = "Vệ sinh & test loa",
                                        subtitle = "Đẩy nước 165 Hz, test Trái/Phải, quét rè",
                                        palette = studioPalette,
                                        cardRadius = cardRadius,
                                        modifier = Modifier.weight(1f),
                                        onClick = { showSpeakerLabDialog = true }
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    HarmanLabTile(
                                        icon = Icons.Rounded.AutoFixHigh,
                                        title = "Lọc ồn ghi âm",
                                        subtitle = "Khử tạp âm, kích tiếng file nhạc & thu âm",
                                        palette = studioPalette,
                                        cardRadius = cardRadius,
                                        modifier = Modifier.weight(1f),
                                        onClick = { showAudioBoosterDialog = true }
                                    )
                                    HarmanLabTile(
                                        icon = Icons.Rounded.Bedtime,
                                        title = "Hẹn giờ tắt nhạc",
                                        subtitle = if (sleepTimerState.active) {
                                            "Còn ${HarmanSleepTimer.formatCountdown(sleepTimerState.remainingSec)}"
                                        } else {
                                            "Giảm dần 30s cuối rồi tự tạm dừng"
                                        },
                                        highlight = sleepTimerState.active,
                                        palette = studioPalette,
                                        cardRadius = cardRadius,
                                        modifier = Modifier.weight(1f),
                                        onClick = { showSleepTimerDialog = true }
                                    )
                                }
                            }
                        }

                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    "Tự động và hệ thống",
                                    color = palette.secondaryLabel,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(cardRadius))
                                        .background(palette.card)
                                        .padding(horizontal = 16.dp, vertical = 4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("Bass thông minh theo âm lượng", color = palette.label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                "Nghe nhỏ tự bù ấm, mở lớn trên 72% tự hạ trầm chống rè.",
                                                color = palette.secondaryLabel,
                                                fontSize = 11.5.sp,
                                                lineHeight = 15.5.sp
                                            )
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        Switch(
                                            checked = dspState.dynamicLoudness,
                                            onCheckedChange = { HarmanKardonEngine.setDynamicLoudness(ctx, it) },
                                            colors = switchColors
                                        )
                                    }

                                    HorizontalDivider(thickness = 0.5.dp, color = dividerColor)

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("Tự đổi cấu hình theo thiết bị", color = palette.label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                "Nhớ riêng chế độ cho loa ngoài, tai nghe và Bluetooth (đang dùng: ${dspState.activeDeviceLabel}).",
                                                color = palette.secondaryLabel,
                                                fontSize = 11.5.sp,
                                                lineHeight = 15.5.sp
                                            )
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        Switch(
                                            checked = dspState.autoDeviceProfile,
                                            onCheckedChange = { HarmanKardonEngine.setAutoDeviceProfile(ctx, it) },
                                            colors = switchColors
                                        )
                                    }

                                    HorizontalDivider(thickness = 0.5.dp, color = dividerColor)

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("Tự bật khi khởi động lại máy", color = palette.label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                "Tự kích lại chỉnh âm sau khi mở máy khi đã bật Quyền thông báo và Tự khởi chạy.",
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
                                            colors = switchColors
                                        )
                                    }

                                    HorizontalDivider(thickness = 0.5.dp, color = dividerColor)

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .bouncyClick { showQuickSurfacesDialog = true }
                                            .padding(vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                "Thanh thông báo và Widget",
                                                color = palette.label,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                "Bật tắt nhanh trên thanh thông báo hoặc Widget màn hình chính",
                                                color = palette.secondaryLabel,
                                                fontSize = 11.5.sp,
                                                lineHeight = 15.5.sp
                                            )
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        Text(
                                            "Thêm",
                                            color = studioPalette.accent,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }

                                    HorizontalDivider(thickness = 0.5.dp, color = dividerColor)

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .bouncyClick { onOpenSupport() }
                                            .padding(vertical = 12.dp),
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
                                                fontSize = 11.5.sp
                                            )
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        Text(
                                            "Ủng hộ",
                                            color = studioPalette.accent,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Popup 1: Cài đặt chạy nền (non-outside-dismissable, 14dp corners)
    if (showBgSetupDialog) {
        Dialog(
            onDismissRequest = { showBgSetupDialog = false },
            properties = DialogProperties(dismissOnClickOutside = false, dismissOnBackPress = true)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.card)
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Cài đặt chạy nền",
                        color = palette.label,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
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

                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.secondaryFill)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf("Cơ bản", "Nâng cao").forEachIndexed { idx, label ->
                        val active = setupTab == idx
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) palette.accent else Color.Transparent)
                                .bouncyClick { setupTab = idx },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                label,
                                color = if (active) palette.onAccent else palette.secondaryLabel,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .bouncyClick { showCompareDialog = true }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "So sánh nhanh Cơ bản và Nâng cao",
                        color = palette.secondaryLabel,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "Xem",
                        color = palette.accent,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(Modifier.height(8.dp))
                HorizontalDivider(thickness = 0.5.dp, color = dividerColor)

                if (setupTab == 0) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .bouncyClick {
                                if (!notifOk) {
                                    guideModalType = "notif"
                                } else {
                                    VexelKeepAliveHelper.openNotificationListenerSettings(ctx)
                                }
                            }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Quyền truy cập thông báo", color = palette.label, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Giữ hiệu ứng khi đóng ứng dụng và sau khi mở lại máy",
                                color = palette.secondaryLabel,
                                fontSize = 12.sp,
                                lineHeight = 17.sp
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(
                            checked = notifOk,
                            onCheckedChange = {
                                if (!notifOk) {
                                    guideModalType = "notif"
                                } else {
                                    VexelKeepAliveHelper.openNotificationListenerSettings(ctx)
                                }
                            },
                            colors = switchColors
                        )
                    }

                    HorizontalDivider(thickness = 0.5.dp, color = dividerColor)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .bouncyClick { VexelKeepAliveHelper.requestIgnoreBatteryOptimization(ctx) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Không hạn chế pin", color = palette.label, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Tránh hệ thống tự tắt chỉnh âm khi khóa màn hình",
                                color = palette.secondaryLabel,
                                fontSize = 12.sp,
                                lineHeight = 17.sp
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(
                            checked = battOk,
                            onCheckedChange = { VexelKeepAliveHelper.requestIgnoreBatteryOptimization(ctx) },
                            colors = switchColors
                        )
                    }

                    HorizontalDivider(thickness = 0.5.dp, color = dividerColor)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .bouncyClick { guideModalType = "autostart" }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Tự khởi chạy (Xiaomi, Vivo, OPPO)", color = palette.label, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Nên bật để tự kích lại sau khi khởi động lại máy",
                                color = palette.secondaryLabel,
                                fontSize = 12.sp,
                                lineHeight = 17.sp
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(
                            "Mở",
                            color = palette.accent,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else {
                    var showOtherStartMethods by remember { mutableStateOf(!shizukuReady && !embState.isPaired) }
                    val runShizukuAction: (suspend () -> Pair<Boolean, String>) -> Unit = { action ->
                        if (!busyShizuku) {
                            busyShizuku = true
                            scope.launch {
                                val (ok, msg) = action()
                                busyShizuku = false
                                HarmanKardonEngine.refreshShizukuStatusAsync(ctx)
                                if (ok) {
                                    val curMode = HarmanKardonEngine.state.value.mode
                                    if (curMode != HarmanMode.OFF) {
                                        HarmanKardonEngine.applyMode(ctx, curMode)
                                    }
                                }
                                Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    // 1. Shizuku-Next Status Banner
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (shizukuReady) studioPalette.accent.copy(alpha = 0.14f) else palette.secondaryFill)
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(if (shizukuReady) studioPalette.accent else palette.canvas),
                            contentAlignment = Alignment.Center
                        ) {
                            if (busyShizuku) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = if (shizukuReady) studioPalette.onAccent else studioPalette.accent,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = if (shizukuReady) Icons.Rounded.Check else Icons.Rounded.PowerSettingsNew,
                                    contentDescription = null,
                                    tint = if (shizukuReady) studioPalette.onAccent else palette.secondaryLabel,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (shizukuReady) "Đang chạy" else "Đã dừng",
                                color = palette.label,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (shizukuReady) "Dịch vụ Shizuku đang hoạt động" else embState.statusText,
                                color = palette.secondaryLabel,
                                fontSize = 11.5.sp,
                                lineHeight = 15.5.sp
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    // 2. Shizuku-Next 4-Column Status Strip (Đang dùng | Mặc định | Kết nối | UID)
                    val activeMethodLabel = if (shizukuReady) embState.activeMethod.ifBlank { "Gỡ lỗi không dây" } else "Chưa bật"
                    val connLabel = if (shizukuReady) embState.connectionType.ifBlank { "adb" } else "—"
                    val uidLabel = if (shizukuReady) embState.uidLabel.ifBlank { "2000 (shell)" } else "—"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.secondaryFill.copy(alpha = 0.65f))
                            .padding(horizontal = 8.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(
                            "Đang dùng" to activeMethodLabel,
                            "Mặc định" to "Gỡ lỗi không dây",
                            "Kết nối" to connLabel,
                            "UID" to uidLabel
                        ).forEach { (k, v) ->
                            Column(
                                modifier = Modifier.weight(1f),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(k, color = palette.secondaryLabel, fontSize = 9.5.sp, maxLines = 1)
                                Text(
                                    v,
                                    color = palette.label,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center,
                                    lineHeight = 13.sp,
                                    maxLines = 2
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    // 3. Row 1: Primary Pills (Bắt đầu | Dừng | Chạy lại)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp)
                                .clip(RoundedCornerShape(19.dp))
                                .background(if (!shizukuReady) studioPalette.accent else palette.secondaryFill.copy(alpha = 0.6f))
                                .bouncyClick {
                                    if (!shizukuReady) runShizukuAction { VexelEmbeddedShizuku.connectAuto(ctx) }
                                },
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = if (!shizukuReady) studioPalette.onAccent else palette.secondaryLabel,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(3.dp))
                            Text(
                                "Bắt đầu",
                                color = if (!shizukuReady) studioPalette.onAccent else palette.secondaryLabel,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp)
                                .clip(RoundedCornerShape(19.dp))
                                .background(if (shizukuReady) Color(0xFFEF4444).copy(alpha = 0.16f) else palette.secondaryFill.copy(alpha = 0.6f))
                                .bouncyClick {
                                    if (shizukuReady) runShizukuAction { VexelEmbeddedShizuku.disconnect(ctx) }
                                },
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.Stop,
                                contentDescription = null,
                                tint = if (shizukuReady) Color(0xFFEF4444) else palette.secondaryLabel,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(3.dp))
                            Text(
                                "Dừng",
                                color = if (shizukuReady) Color(0xFFEF4444) else palette.secondaryLabel,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp)
                                .clip(RoundedCornerShape(19.dp))
                                .background(if (shizukuReady) studioPalette.accent else palette.secondaryFill)
                                .bouncyClick { runShizukuAction { VexelEmbeddedShizuku.restart(ctx) } },
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = if (shizukuReady) studioPalette.onAccent else palette.label,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(3.dp))
                            Text(
                                "Chạy lại",
                                color = if (shizukuReady) studioPalette.onAccent else palette.label,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Spacer(Modifier.height(7.dp))

                    // 4. Row 2: Shizuku-Next Direct System Switches (toggle ON/OFF in-place via WRITE_SECURE_SETTINGS, no Settings jump needed!)
                    var devOptionsOn by remember { mutableStateOf(VexelEmbeddedShizuku.readDebugSwitch(ctx, "development_settings_enabled")) }
                    var usbDebugOn by remember { mutableStateOf(VexelEmbeddedShizuku.readDebugSwitch(ctx, android.provider.Settings.Global.ADB_ENABLED)) }
                    var wifiDebugOn by remember { mutableStateOf(VexelEmbeddedShizuku.readDebugSwitch(ctx, "adb_wifi_enabled")) }

                    LaunchedEffect(shizukuReady, showBgSetupDialog) {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            val d = VexelEmbeddedShizuku.readDebugSwitch(ctx, "development_settings_enabled")
                            val u = VexelEmbeddedShizuku.readDebugSwitch(ctx, android.provider.Settings.Global.ADB_ENABLED)
                            val w = VexelEmbeddedShizuku.readDebugSwitch(ctx, "adb_wifi_enabled")
                            devOptionsOn = d
                            usbDebugOn = u
                            wifiDebugOn = w
                        }
                    }

                    fun flipPlatformSwitch(
                        settingKey: String,
                        label: String,
                        current: Boolean,
                        updateUi: (Boolean) -> Unit,
                        fallbackOpen: () -> Unit
                    ) {
                        val target = !current
                        scope.launch {
                            val (ok, finalState, needsFallback) = VexelEmbeddedShizuku.toggleDebugSwitch(ctx, settingKey, target)
                            updateUi(finalState)
                            if (ok) {
                                Toast.makeText(
                                    ctx,
                                    if (finalState) "Đã bật $label" else "Đã tắt $label",
                                    Toast.LENGTH_SHORT
                                ).show()
                            } else if (needsFallback) {
                                if (!shizukuReady) {
                                    VexelEmbeddedShizuku.startPairingService(ctx)
                                }
                                Toast.makeText(
                                    ctx,
                                    "Đã bật thông báo ghép nối. Bật Gỡ lỗi không dây rồi chọn Ghép nối bằng mã và nhập 6 số lên thông báo.",
                                    Toast.LENGTH_LONG
                                ).show()
                                fallbackOpen()
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (devOptionsOn) studioPalette.accent.copy(alpha = 0.20f) else palette.secondaryFill)
                                .bouncyClick {
                                    flipPlatformSwitch(
                                        settingKey = "development_settings_enabled",
                                        label = "Tùy chọn nhà phát triển",
                                        current = devOptionsOn,
                                        updateUi = { devOptionsOn = it },
                                        fallbackOpen = { VexelEmbeddedShizuku.openDeveloperSettings(ctx) }
                                    )
                                }
                                .padding(horizontal = 6.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.Code,
                                contentDescription = null,
                                tint = if (devOptionsOn) studioPalette.accent else palette.secondaryLabel,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                "Nhà phát triển",
                                color = if (devOptionsOn) palette.label else palette.secondaryLabel,
                                fontSize = 10.sp,
                                fontWeight = if (devOptionsOn) FontWeight.Bold else FontWeight.Medium,
                                textAlign = TextAlign.Center,
                                lineHeight = 12.sp,
                                maxLines = 2
                            )
                        }

                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (usbDebugOn) studioPalette.accent.copy(alpha = 0.20f) else palette.secondaryFill)
                                .bouncyClick {
                                    flipPlatformSwitch(
                                        settingKey = android.provider.Settings.Global.ADB_ENABLED,
                                        label = "Gỡ lỗi USB",
                                        current = usbDebugOn,
                                        updateUi = { usbDebugOn = it },
                                        fallbackOpen = { VexelEmbeddedShizuku.openUsbDebuggingSettings(ctx) }
                                    )
                                }
                                .padding(horizontal = 6.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.Usb,
                                contentDescription = null,
                                tint = if (usbDebugOn) studioPalette.accent else palette.secondaryLabel,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                "Gỡ lỗi USB",
                                color = if (usbDebugOn) palette.label else palette.secondaryLabel,
                                fontSize = 10.sp,
                                fontWeight = if (usbDebugOn) FontWeight.Bold else FontWeight.Medium,
                                textAlign = TextAlign.Center,
                                lineHeight = 12.sp,
                                maxLines = 2
                            )
                        }

                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (wifiDebugOn) studioPalette.accent.copy(alpha = 0.20f) else palette.secondaryFill)
                                .bouncyClick {
                                    flipPlatformSwitch(
                                        settingKey = "adb_wifi_enabled",
                                        label = "Gỡ lỗi không dây",
                                        current = wifiDebugOn,
                                        updateUi = { wifiDebugOn = it },
                                        fallbackOpen = { VexelEmbeddedShizuku.openWirelessDebuggingSettings(ctx) }
                                    )
                                }
                                .padding(horizontal = 6.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.Wifi,
                                contentDescription = null,
                                tint = if (wifiDebugOn) studioPalette.accent else palette.secondaryLabel,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                "Gỡ lỗi không dây",
                                color = if (wifiDebugOn) palette.label else palette.secondaryLabel,
                                fontSize = 10.sp,
                                fontWeight = if (wifiDebugOn) FontWeight.Bold else FontWeight.Medium,
                                textAlign = TextAlign.Center,
                                lineHeight = 12.sp,
                                maxLines = 2
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    // 5. Expandable "Các phương thức khởi chạy khác" (Pairing, Direct 5-digit Port, Manual Code, Root)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.secondaryFill.copy(alpha = 0.65f))
                            .animateContentSize(animationSpec = tween(180))
                            .padding(horizontal = 11.dp, vertical = 9.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .bouncyClick { showOtherStartMethods = !showOtherStartMethods },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Các phương thức khởi chạy khác",
                                color = palette.label,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                if (showOtherStartMethods) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                contentDescription = null,
                                tint = palette.secondaryLabel,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        if (showOtherStartMethods) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(36.dp)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(studioPalette.accent)
                                        .bouncyClick {
                                            if (busyShizuku) return@bouncyClick
                                            VexelEmbeddedShizuku.startPairingService(ctx)
                                            Toast.makeText(
                                                ctx,
                                                "Chọn Ghép nối bằng mã rồi nhập 6 số lên thông báo",
                                                Toast.LENGTH_LONG
                                            ).show()
                                            VexelEmbeddedShizuku.openWirelessDebuggingSettings(ctx)
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("Ghép nối không dây", color = studioPalette.onAccent, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(36.dp)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(palette.canvas)
                                        .bouncyClick { runShizukuAction { VexelEmbeddedShizuku.startWithRoot(ctx) } },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("Chạy bằng Root", color = palette.label, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(palette.inputFill)
                                        .padding(horizontal = 10.dp, vertical = 9.dp)
                                ) {
                                    if (directConnectPort.isEmpty()) Text("Cổng 5 số (vd: 39349)", color = palette.secondaryLabel, fontSize = 12.sp)
                                    BasicTextField(
                                        value = directConnectPort,
                                        onValueChange = { directConnectPort = it.filter { c -> c.isDigit() }.take(5) },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        textStyle = TextStyle(color = palette.label, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold),
                                        cursorBrush = SolidColor(studioPalette.accent),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .height(36.dp)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(studioPalette.accent)
                                        .bouncyClick {
                                            val p = directConnectPort.toIntOrNull() ?: -1
                                            runShizukuAction { VexelEmbeddedShizuku.connectDirect(ctx, "127.0.0.1", p) }
                                        }
                                        .padding(horizontal = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("Kết nối", color = studioPalette.onAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }

                            Text(
                                if (showManualPair) "Ẩn nhập mã ghép nối thủ công" else "Nhập cổng và mã 6 số thủ công",
                                color = studioPalette.accent,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.bouncyClick { showManualPair = !showManualPair }
                            )

                            if (showManualPair) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(palette.inputFill)
                                            .padding(horizontal = 9.dp, vertical = 9.dp)
                                    ) {
                                        if (manualPort.isEmpty()) Text("Cổng", color = palette.secondaryLabel, fontSize = 12.sp)
                                        BasicTextField(
                                            value = manualPort,
                                            onValueChange = { manualPort = it.filter { c -> c.isDigit() }.take(5) },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            textStyle = TextStyle(color = palette.label, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold),
                                            cursorBrush = SolidColor(studioPalette.accent),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(palette.inputFill)
                                            .padding(horizontal = 9.dp, vertical = 9.dp)
                                    ) {
                                        if (manualCode.isEmpty()) Text("Mã 6 số", color = palette.secondaryLabel, fontSize = 12.sp)
                                        BasicTextField(
                                            value = manualCode,
                                            onValueChange = { manualCode = it.filter { c -> c.isDigit() }.take(6) },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            textStyle = TextStyle(color = palette.label, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold),
                                            cursorBrush = SolidColor(studioPalette.accent),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .height(36.dp)
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(studioPalette.accent)
                                            .bouncyClick {
                                                val p = manualPort.toIntOrNull() ?: -1
                                                runShizukuAction {
                                                    val res = VexelEmbeddedShizuku.pairAndConnect(ctx, "127.0.0.1", p, manualCode)
                                                    if (res.first) showManualPair = false
                                                    res
                                                }
                                            }
                                            .padding(horizontal = 12.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text("Ghép", color = studioPalette.onAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.secondaryFill)
                        .bouncyClick { showBgSetupDialog = false },
                    contentAlignment = Alignment.Center
                ) {
                    Text("Quay lại", color = palette.label, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    // Popup 2: So sánh Cơ bản và Nâng cao (non-outside-dismissable, 14dp corners)
    if (showCompareDialog) {
        Dialog(
            onDismissRequest = { showCompareDialog = false },
            properties = DialogProperties(dismissOnClickOutside = false, dismissOnBackPress = true)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.card)
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "So sánh Cơ bản và Nâng cao",
                    color = palette.label,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "Chế độ Cơ bản (Khuyên dùng)",
                        color = palette.label,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Cài đặt nhanh, không cần bật Tùy chọn nhà phát triển hay Gỡ lỗi không dây nên hoàn toàn an toàn với ứng dụng ngân hàng. Tuy nhiên bạn cần giữ Vexel trong đa nhiệm (không vuốt xóa), vì trên nhiều dòng máy việc vuốt tắt ứng dụng sẽ làm mất hiệu ứng chỉnh âm.",
                        color = palette.secondaryLabel,
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp
                    )
                }

                HorizontalDivider(thickness = 0.5.dp, color = dividerColor)

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "Chế độ Nâng cao (Shizuku)",
                        color = palette.label,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Cho phép vuốt xóa hẳn Vexel khỏi đa nhiệm mà chỉnh âm vẫn hoạt động bình thường, không cần mở ứng dụng khi nghe nhạc hay xem phim. Đổi lại bạn cần ghép nối Gỡ lỗi không dây và bấm Bắt đầu lại sau mỗi lần khởi động lại máy.",
                        color = palette.secondaryLabel,
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp
                    )
                }

                Spacer(Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.accent)
                        .bouncyClick { showCompareDialog = false },
                    contentAlignment = Alignment.Center
                ) {
                    Text("Quay lại", color = palette.onAccent, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    // Popup 3: Green-Frame Visual Guide Modal (non-outside-dismissable, 14dp corners)
    if (guideModalType != null) {
        Dialog(
            onDismissRequest = { guideModalType = null },
            properties = DialogProperties(dismissOnClickOutside = false, dismissOnBackPress = true)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.card)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (guideModalType == "notif") {
                    Text(
                        "Hướng dẫn bật Quyền truy cập thông báo",
                        color = palette.label,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(guideGreen.copy(alpha = 0.12f))
                            .border(2.dp, guideGreen, RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(guideGreen)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                "Bấm bật đúng dòng này trong Cài đặt",
                                color = Color.White,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Vexel Giữ chỉnh âm Harman",
                                color = palette.label,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            Box(
                                modifier = Modifier
                                    .width(40.dp)
                                    .height(22.dp)
                                    .clip(CircleShape)
                                    .background(guideGreen)
                                    .padding(2.dp),
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .background(Color.White)
                                )
                            }
                        }
                    }

                    if (Build.VERSION.SDK_INT >= 33) {
                        Text(
                            "Nếu công tắc bị mờ (Cài đặt bị hạn chế), hãy bấm Mở khóa cài đặt bị hạn chế, chọn dấu 3 chấm ở góc trên bên phải rồi chọn Cho phép cài đặt bị hạn chế, sau đó quay lại gạt bật.",
                            color = palette.secondaryLabel,
                            fontSize = 13.sp,
                            lineHeight = 19.sp
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(guideGreen)
                            .bouncyClick {
                                guideModalType = null
                                VexelKeepAliveHelper.openNotificationListenerSettings(ctx)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Đi tới mục cần bật", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                    }

                    if (Build.VERSION.SDK_INT >= 33) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.secondaryFill)
                                .bouncyClick {
                                    guideModalType = null
                                    VexelKeepAliveHelper.openAppDetailsSettings(ctx, showRestrictedHint = true)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Mở khóa cài đặt bị hạn chế", color = palette.label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                } else {
                    Text(
                        "Hướng dẫn bật Tự khởi chạy",
                        color = palette.label,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(guideGreen.copy(alpha = 0.12f))
                            .border(2.dp, guideGreen, RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(guideGreen)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                "Tìm Vexel và gạt bật",
                                color = Color.White,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Vexel",
                                color = palette.label,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            Box(
                                modifier = Modifier
                                    .width(40.dp)
                                    .height(22.dp)
                                    .clip(CircleShape)
                                    .background(guideGreen)
                                    .padding(2.dp),
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .background(Color.White)
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(guideGreen)
                            .bouncyClick {
                                guideModalType = null
                                VexelKeepAliveHelper.openManufacturerAutostart(ctx)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Mở mục Tự khởi chạy", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.secondaryFill)
                        .bouncyClick { guideModalType = null },
                    contentAlignment = Alignment.Center
                ) {
                    Text("Quay lại", color = palette.label, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    if (showSavePresetDialog) {
        SaveEqPresetDialog(
            palette = palette,
            onDismiss = { showSavePresetDialog = false },
            onConfirm = { name ->
                HarmanKardonEngine.saveUserPreset(ctx, name, dspState.bandOffsets, dspState.preampOffset)
                showSavePresetDialog = false
                Toast.makeText(ctx, "Đã lưu cấu hình \"$name\"", Toast.LENGTH_SHORT).show()
            }
        )
    }

    pendingDeletePreset?.let { presetToDelete ->
        Dialog(
            onDismissRequest = { pendingDeletePreset = null },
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
                Text("Xóa cấu hình EQ?", color = palette.label, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(
                    "Cấu hình \"${presetToDelete.name}\" sẽ bị xóa khỏi danh sách chọn nhanh.",
                    color = palette.secondaryLabel,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.secondaryFill)
                            .bouncyClick { pendingDeletePreset = null },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Quay lại", color = palette.label, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFFEF4444))
                            .bouncyClick {
                                HarmanKardonEngine.deleteUserPreset(ctx, presetToDelete.id)
                                pendingDeletePreset = null
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Xóa", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    if (showMi10sAdvancedDialog && dspState.mode == HarmanMode.MI10S_HARMAN) {
        Mi10sHarmanAdvancedDialog(
            dspState = dspState,
            volPct = dspState.volumePct,
            palette = studioPalette,
            onDismiss = { showMi10sAdvancedDialog = false },
            onSelectScenario = { sc -> HarmanKardonEngine.setMi10sScenario(ctx, sc) },
            onToggleMms0 = { en -> HarmanKardonEngine.setMi10sMms0Enabled(ctx, en) },
            onToggleMaxBass = { en -> HarmanKardonEngine.setMi10sMaxBassBoost(ctx, en) },
            onSelectEarCompen = { ear -> HarmanKardonEngine.setMi10sEarCompen(ctx, ear) },
            onEq7BandChange = { idx, v -> HarmanKardonEngine.updateMi10sEq7Band(ctx, idx, v) },
            onApplyEq7Preset = { preset -> HarmanKardonEngine.applyMi10sEq7Preset(ctx, preset) },
            onResetEq7 = { HarmanKardonEngine.resetMi10sEq7(ctx) }
        )
    }

    if (showEqStudioDialog && dspState.mode != HarmanMode.OFF && dspState.mode != HarmanMode.MI10S_HARMAN) {
        val eqMode = dspState.mode
        Dialog(
            onDismissRequest = { showEqStudioDialog = false },
            properties = DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false)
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
                    Text(
                        "Tùy chỉnh EQ · ${eqMode.title}",
                        color = studioPalette.label,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(studioPalette.secondaryFill)
                            .bouncyClick { showEqStudioDialog = false }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text("Xong", color = studioPalette.label, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(thickness = 0.6.dp, color = dividerColor)
                Spacer(Modifier.height(10.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                ) {
                    HarmanStudioTuningPanel(
                        mode = eqMode,
                        dspState = dspState,
                        palette = studioPalette,
                        activeBandIndex = activeEqBand,
                        onActiveBandChange = { activeEqBand = it },
                        onSelectTuningMode = { isCustom, tab ->
                            activeEqBand = null
                            HarmanKardonEngine.setTuningMode(ctx, eqMode, isCustom, tab)
                        },
                        onQuickUpdate = { b, v, t ->
                            HarmanKardonEngine.updateQuickTuning(ctx, eqMode, b, v, t)
                        },
                        onXyMoodChange = { x, y ->
                            HarmanKardonEngine.updateXyMood(ctx, eqMode, x, y)
                        },
                        onDetailedBandChange = { bandIdx, v ->
                            HarmanKardonEngine.updateDetailedBand(ctx, eqMode, bandIdx, v)
                        },
                        onPreampChange = { p ->
                            HarmanKardonEngine.updatePreamp(ctx, eqMode, p)
                        },
                        onBalanceChange = { bal ->
                            HarmanKardonEngine.updateBalance(ctx, eqMode, bal)
                        },
                        onSelectPreset = { preset ->
                            activeEqBand = null
                            HarmanKardonEngine.updateDetailedAll(ctx, eqMode, preset.bandOffsets, preset.preampOffset)
                        },
                        onRequestSavePreset = { showSavePresetDialog = true },
                        onRequestDeletePreset = { pendingDeletePreset = it },
                        onExportCode = { exportCurrentEqCode() },
                        onRequestImportCode = { showImportCodeDialog = true },
                        onOpenCommunityHub = {
                            showEqStudioDialog = false
                            harmanSubTab = 1
                        },
                        onReset = {
                            activeEqBand = null
                            HarmanKardonEngine.resetTuning(ctx, eqMode)
                        }
                    )
                }
            }
        }
    }

    if (showImportCodeDialog) {
        ImportEqCodeDialog(
            palette = palette,
            onDismiss = { showImportCodeDialog = false },
            onImport = { rawCode ->
                val targetMode = if (dspState.mode != HarmanMode.OFF) dspState.mode else lastActiveMode
                val ok = HarmanKardonEngine.applyImportedEqCode(ctx, targetMode, rawCode)
                if (ok) {
                    showImportCodeDialog = false
                    Toast.makeText(ctx, "Đã áp dụng cấu hình EQ từ mã chia sẻ", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(ctx, "Mã EQ không hợp lệ", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    if (showSpeakerLabDialog) {
        val targetMode = if (dspState.mode != HarmanMode.OFF) dspState.mode else lastActiveMode
        SpeakerLabDialog(
            palette = palette,
            balanceDb = dspState.balanceDb,
            onBalanceChange = { bal ->
                HarmanKardonEngine.updateBalance(ctx, targetMode, bal)
            },
            onDismiss = { showSpeakerLabDialog = false }
        )
    }

    if (showSleepTimerDialog) {
        SleepTimerDialog(
            palette = palette,
            timerState = sleepTimerState,
            onStartMinutes = { min -> HarmanSleepTimer.start(ctx, min) },
            onAdjustMinutes = { delta -> HarmanSleepTimer.adjustMinutes(ctx, delta) },
            onCancelTimer = { HarmanSleepTimer.cancel(ctx, restoreVolume = true) },
            onToggleTurnOffHarman = { HarmanSleepTimer.setTurnOffHarman(it) },
            onDismiss = { showSleepTimerDialog = false }
        )
    }

    if (showQuickSurfacesDialog) {
        Dialog(
            onDismissRequest = { showQuickSurfacesDialog = false },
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
                    "Thanh thông báo và Widget",
                    color = palette.label,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "Bật, tắt hoặc đổi nhanh chế độ Harman Kardon ngay từ thanh thông báo hoặc ngoài màn hình chính mà không cần mở ứng dụng.",
                    color = palette.secondaryLabel,
                    fontSize = 12.5.sp,
                    lineHeight = 17.5.sp
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.accent)
                        .bouncyClick {
                            HarmanSystemSurfaces.requestAddQuickTile(ctx)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "Thêm ô lên thanh thông báo",
                        color = palette.onAccent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.secondaryFill)
                        .bouncyClick {
                            HarmanSystemSurfaces.requestPinHomeWidget(ctx)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "Ghim Widget ra màn hình chính",
                        color = palette.label,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.secondaryFill.copy(alpha = 0.65f))
                        .bouncyClick { showQuickSurfacesDialog = false },
                    contentAlignment = Alignment.Center
                ) {
                    Text("Quay lại", color = palette.label, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    if (showBlindTestDialog) {
        BlindSoundTestDialog(
            palette = studioPalette,
            dspState = dspState,
            initialTrackIdx = previewTrackIdx,
            onTrackChanged = { idx -> previewTrackIdx = idx },
            onFinishSave = { baseMode, bands, preamp, name ->
                HarmanKardonEngine.applyMode(ctx, baseMode)
                HarmanKardonEngine.updateDetailedAll(ctx, baseMode, bands, preamp)
                HarmanKardonEngine.saveUserPreset(ctx, name, bands, preamp)
            },
            onDismiss = { showBlindTestDialog = false }
        )
    }

    if (showAdminUnlockDialog) {
        AdminUnlockDialog(
            palette = studioPalette,
            onDismiss = { showAdminUnlockDialog = false },
            onStateChanged = { adminRevision += 1 }
        )
    }

    if (showAudioBoosterDialog) {
        AudioBoosterDialog(
            palette = palette,
            onDismiss = { showAudioBoosterDialog = false }
        )
    }
}

internal data class PreviewTrackItem(
    val resId: Int,
    val title: String,
    val subtitle: String
)

internal val BUILTIN_PREVIEW_TRACKS = listOf(
    PreviewTrackItem(R.raw.preview_superstar_remix, "Sơn Tùng M-TP - Supercar Vanxi Remix", "0:55"),
    PreviewTrackItem(R.raw.preview_bass_drop_remix, "Revange", "0:31"),
    PreviewTrackItem(R.raw.preview_body_rock_remix, "Lightning moment", "0:42"),
    PreviewTrackItem(R.raw.preview_ban_chat_co_don_remix, "Siêu cô đơn × Sao mình chưa nắm tay nhau", "4:02"),
    PreviewTrackItem(R.raw.preview_con_mo_bang_gia_remix, "Cơn mưa băng giá", "4:19"),
    PreviewTrackItem(R.raw.harman_test_track, "Nhạc mẫu", "0:43")
)

@Composable
private fun HarmanLabTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    palette: VexelPalette,
    cardRadius: Dp,
    modifier: Modifier = Modifier,
    highlight: Boolean = false,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .heightIn(min = 112.dp)
            .clip(RoundedCornerShape(cardRadius))
            .background(palette.card)
            .then(
                if (highlight) Modifier.border(1.dp, palette.accent.copy(alpha = 0.45f), RoundedCornerShape(cardRadius))
                else Modifier
            )
            .bouncyClick { onClick() }
            .padding(13.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(if (highlight) palette.accent else palette.accent.copy(alpha = 0.13f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (highlight) palette.onAccent else palette.accent,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                color = palette.label,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                color = if (highlight) palette.accent else palette.secondaryLabel,
                fontSize = 11.sp,
                fontWeight = if (highlight) FontWeight.SemiBold else FontWeight.Normal,
                lineHeight = 14.5.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun HarmanStudioTuningPanel(
    mode: HarmanMode,
    dspState: HarmanDspState,
    palette: VexelPalette,
    activeBandIndex: Int?,
    onActiveBandChange: (Int?) -> Unit,
    onSelectTuningMode: (isCustom: Boolean, tab: Int) -> Unit,
    onQuickUpdate: (bass: Float, vocal: Float, treble: Float) -> Unit,
    onXyMoodChange: (x: Float, y: Float) -> Unit,
    onDetailedBandChange: (bandIndex: Int, value: Float) -> Unit,
    onPreampChange: (Float) -> Unit,
    onBalanceChange: (Float) -> Unit,
    onSelectPreset: (HarmanEqPreset) -> Unit,
    onRequestSavePreset: () -> Unit,
    onRequestDeletePreset: (HarmanEqPreset) -> Unit,
    onExportCode: () -> Unit,
    onRequestImportCode: () -> Unit,
    onOpenCommunityHub: () -> Unit,
    onReset: () -> Unit
) {
    val selectedSegment = when {
        !dspState.isCustomTuning -> 0
        dspState.tuningTab == 1 -> 2
        dspState.tuningTab == 2 -> 3
        else -> 1
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = tween(220)),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 4-segment switcher: Mặc định | Nhanh | 2 chiều | Chi tiết
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(palette.secondaryFill)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            listOf("Mặc định", "Nhanh", "2 chiều", "Chi tiết").forEachIndexed { idx, label ->
                val active = selectedSegment == idx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (active) palette.accent else Color.Transparent)
                        .bouncyClick {
                            when (idx) {
                                0 -> onSelectTuningMode(false, dspState.tuningTab)
                                1 -> onSelectTuningMode(true, 0)
                                2 -> onSelectTuningMode(true, 1)
                                else -> onSelectTuningMode(true, 2)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        color = if (active) palette.onAccent else palette.secondaryLabel,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }

        when (selectedSegment) {
            1 -> {
                HarmanQuickSliders(
                    bass = dspState.bassOffset,
                    vocal = dspState.vocalOffset,
                    treble = dspState.trebleOffset,
                    palette = palette,
                    onUpdate = onQuickUpdate,
                    onReset = onReset
                )
            }

            2 -> {
                HarmanMoodXyPad(
                    xyX = dspState.xyX,
                    xyY = dspState.xyY,
                    palette = palette,
                    onMoodChange = onXyMoodChange,
                    onReset = onReset
                )
            }

            3 -> {
                HarmanPresetStrip(
                    bandOffsets = dspState.bandOffsets,
                    preampOffset = dspState.preampOffset,
                    userPresets = dspState.userPresets,
                    palette = palette,
                    onSelectPreset = onSelectPreset,
                    onRequestSavePreset = onRequestSavePreset,
                    onRequestDeletePreset = onRequestDeletePreset
                )

                Harman10BandFaderDeck(
                    bandOffsets = dspState.bandOffsets,
                    palette = palette,
                    activeBandIndex = activeBandIndex,
                    onActiveBandChange = onActiveBandChange,
                    onBandChange = onDetailedBandChange
                )

                HarmanPreampSlider(
                    preamp = dspState.preampOffset,
                    palette = palette,
                    onChange = onPreampChange
                )

                HarmanBalanceSlider(
                    balanceDb = dspState.balanceDb,
                    palette = palette,
                    onChange = onBalanceChange
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .height(30.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(palette.secondaryFill)
                            .bouncyClick { onExportCode() }
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Xuất mã", color = palette.label, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Box(
                        modifier = Modifier
                            .height(30.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(palette.secondaryFill)
                            .bouncyClick { onRequestImportCode() }
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Nhập mã", color = palette.label, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Box(
                        modifier = Modifier
                            .height(30.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(palette.accent.copy(alpha = 0.14f))
                            .bouncyClick { onOpenCommunityHub() }
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Kho EQ", color = palette.accent, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.weight(1f))
                    if (dspState.bandOffsets.any { it != 0f } || dspState.preampOffset != 0f || dspState.balanceDb != 0f) {
                        Text(
                            "Đặt lại 0 dB",
                            color = palette.secondaryLabel,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .bouncyClick { onReset() }
                                .padding(vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}
