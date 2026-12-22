package com.douyin.downloader.compose

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.widget.Toast
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import com.douyin.downloader.compose.VexelText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.random.Random

private data class BlindRoundSpec(
    val title: String,
    val hint: String,
    val deltaPlus: FloatArray,
    val deltaMinus: FloatArray
)

private object BlindTestEngine {
    val ROUNDS: List<BlindRoundSpec> = listOf(
        BlindRoundSpec(
            title = "Vòng 1/5: Lực trầm sâu",
            hint = "Nghe thử tiếng trống nền: thích mạnh chắc hay gọn nhẹ?",
            deltaPlus = floatArrayOf(4.0f, 4.5f, 2.0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
            deltaMinus = floatArrayOf(-1.5f, -1.0f, -0.5f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
        ),
        BlindRoundSpec(
            title = "Vòng 2/5: Độ ấm thân tiếng",
            hint = "So sánh độ dày ấm của nhạc cụ nền và tiếng bass trung.",
            deltaPlus = floatArrayOf(0f, 0.5f, 3.0f, 2.5f, 0.5f, 0f, 0f, 0f, 0f, 0f),
            deltaMinus = floatArrayOf(0f, 0f, -1.5f, -1.5f, 0f, 0.5f, 0f, 0f, 0f, 0f)
        ),
        BlindRoundSpec(
            title = "Vòng 3/5: Độ nổi giọng hát",
            hint = "Chú ý tiếng ca sĩ: thích sát tai rõ lời hay hòa đều vào nhạc?",
            deltaPlus = floatArrayOf(0f, 0f, 0f, 0.5f, 2.5f, 4.0f, 3.0f, 0.5f, 0f, 0f),
            deltaMinus = floatArrayOf(0f, 0f, 0f, 0f, -1.0f, -1.5f, -1.0f, 0f, 0f, 0f)
        ),
        BlindRoundSpec(
            title = "Vòng 4/5: Độ sáng và chi tiết",
            hint = "Nghe tiếng tí tách cao: thích sáng rõ hay êm dịu?",
            deltaPlus = floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 1.5f, 3.5f, 4.5f, 3.5f),
            deltaMinus = floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, -0.5f, -2.0f, -2.5f, -2.5f)
        ),
        BlindRoundSpec(
            title = "Vòng 5/5: Phong cách tổng thể",
            hint = "Lượt cuối: thích sôi động bùng nổ hay mộc mạc tự nhiên?",
            deltaPlus = floatArrayOf(1.5f, 2.0f, 0.5f, -0.5f, -1.0f, 0f, 0.5f, 1.5f, 2.0f, 1.5f),
            deltaMinus = floatArrayOf(-0.5f, -0.5f, 0f, 0.5f, 1.0f, 1.0f, 0.5f, -0.5f, -0.5f, -0.5f)
        )
    )

    fun mergeBands(base: List<Float>, delta: FloatArray): List<Float> =
        List(HarmanEqSpec.BAND_COUNT) { i ->
            HarmanEqSpec.clampBand(base.getOrElse(i) { 0f } + delta.getOrElse(i) { 0f })
        }

    fun classifyProfile(bands: List<Float>): Pair<String, Float> {
        val bassAvg = (bands[0] + bands[1] + bands[2]) / 3f
        val vocalAvg = (bands[4] + bands[5] + bands[6]) / 3f
        val trebleAvg = (bands[7] + bands[8] + bands[9]) / 3f
        val maxBoost = bands.maxOrNull() ?: 0f
        val suggestedPreamp = if (maxBoost >= 5.5f) -1.0f else if (maxBoost >= 3.5f) -0.5f else 0f

        val label = when {
            bassAvg >= 2.5f && trebleAvg >= 2.0f -> "Sôi động bùng nổ"
            bassAvg >= 2.5f && trebleAvg <= 0f -> "Trầm sâu ấm áp"
            vocalAvg >= 2.0f && trebleAvg >= 1.5f -> "Giọng hát sáng rõ"
            vocalAvg >= 2.0f -> "Giọng hát nổi bật"
            trebleAvg >= 2.0f -> "Chi tiết thanh thoát"
            else -> "Cân bằng tự nhiên"
        }
        return label to suggestedPreamp
    }
}

@Composable
fun BlindSoundTestDialog(
    palette: VexelPalette,
    dspState: HarmanDspState,
    initialTrackIdx: Int = 0,
    onTrackChanged: (Int) -> Unit = {},
    onFinishSave: (HarmanMode, List<Float>, Float, String) -> Unit,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current

    val origMode = remember { dspState.mode }
    val origCustom = remember { dspState.isCustomTuning }
    val origTab = remember { dspState.tuningTab }
    val origBands = remember { dspState.bandOffsets }
    val origPreamp = remember { dspState.preampOffset }
    val origBalance = remember { dspState.balanceDb }
    val testBaseMode = remember {
        if (origMode != HarmanMode.OFF && origMode != HarmanMode.MI10S_HARMAN) origMode else HarmanMode.SMOOTH
    }

    var completed by remember { mutableStateOf(false) }
    var roundIdx by remember { mutableIntStateOf(0) }
    var accBands by remember { mutableStateOf(HarmanEqSpec.ZERO_BANDS) }
    var swapSides by remember { mutableStateOf(Random.nextBoolean()) }
    var listeningSide by remember { mutableIntStateOf(0) }
    var committed by remember { mutableStateOf(false) }

    var trackIdx by remember { mutableIntStateOf(initialTrackIdx.mod(BUILTIN_PREVIEW_TRACKS.size)) }
    var showTrackPicker by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(false) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }

    fun candidateFor(side: Int): List<Float> {
        val spec = BlindTestEngine.ROUNDS[roundIdx]
        val isPlus = if (swapSides) (side == 1) else (side == 0)
        return BlindTestEngine.mergeBands(accBands, if (isPlus) spec.deltaPlus else spec.deltaMinus)
    }

    fun applyPreviewBands(bands: List<Float>, preamp: Float = 0f) {
        if (HarmanKardonEngine.state.value.mode != testBaseMode) {
            HarmanKardonEngine.applyMode(ctx, testBaseMode)
        }
        HarmanKardonEngine.updateDetailedAll(ctx, testBaseMode, bands, preamp)
    }

    fun restoreOriginal() {
        if (committed) return
        if (origMode == HarmanMode.OFF) {
            HarmanKardonEngine.applyMode(ctx, HarmanMode.OFF)
        } else {
            HarmanKardonEngine.applyMode(ctx, origMode)
            if (origMode != HarmanMode.MI10S_HARMAN) {
                HarmanKardonEngine.updateDetailedAll(ctx, origMode, origBands, origPreamp, origBalance)
                HarmanKardonEngine.setTuningMode(ctx, origMode, origCustom, origTab)
            }
        }
    }

    fun loadTrack(index: Int, autoPlay: Boolean) {
        val safeIdx = index.mod(BUILTIN_PREVIEW_TRACKS.size)
        val item = BUILTIN_PREVIEW_TRACKS[safeIdx]
        try {
            player?.let { old ->
                try { if (old.isPlaying) old.stop() } catch (_: Throwable) {}
                try { old.release() } catch (_: Throwable) {}
            }
            player = null
            trackIdx = safeIdx
            onTrackChanged(safeIdx)
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                val afd = ctx.resources.openRawResourceFd(item.resId)
                setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                afd.close()
                isLooping = false
                setOnCompletionListener {
                    loadTrack((safeIdx + 1) % BUILTIN_PREVIEW_TRACKS.size, autoPlay = true)
                }
                prepare()
            }
            player = mp
            if (autoPlay) {
                mp.start()
                isPlaying = true
            } else {
                isPlaying = false
            }
        } catch (_: Throwable) {
            isPlaying = false
        }
    }

    fun toggleTrack() {
        try {
            val cur = player
            if (cur != null && isPlaying) {
                cur.pause()
                isPlaying = false
            } else if (cur != null) {
                cur.start()
                isPlaying = true
            } else {
                loadTrack(trackIdx, autoPlay = true)
            }
        } catch (_: Throwable) {
            isPlaying = false
        }
    }

    LaunchedEffect(Unit) {
        loadTrack(trackIdx, autoPlay = true)
        applyPreviewBands(candidateFor(0))
    }

    DisposableEffect(Unit) {
        onDispose {
            try {
                player?.let { mp ->
                    if (mp.isPlaying) mp.stop()
                    mp.release()
                }
            } catch (_: Throwable) {}
            player = null
            restoreOriginal()
        }
    }

    val currentTrack = BUILTIN_PREVIEW_TRACKS[trackIdx.coerceIn(0, BUILTIN_PREVIEW_TRACKS.lastIndex)]

    Dialog(
        onDismissRequest = {
            restoreOriginal()
            onDismiss()
        },
        properties = DialogProperties(dismissOnClickOutside = false, dismissOnBackPress = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(palette.card)
                .animateContentSize(animationSpec = tween(180))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Tìm gu âm thanh",
                    color = palette.label,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (completed) "Đã hoàn tất phân tích gu nghe của bạn" else BlindTestEngine.ROUNDS[roundIdx].title,
                    color = palette.accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            // Synced Music Track Bar (same playlist as Studio Preview)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.secondaryFill)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(6.dp))
                            .bouncyClick { showTrackPicker = !showTrackPicker }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            Icons.Rounded.QueueMusic,
                            contentDescription = "Chọn nhạc",
                            tint = palette.accent,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = currentTrack.title,
                            color = palette.label,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Icon(
                            if (showTrackPicker) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            tint = palette.secondaryLabel,
                            modifier = Modifier.size(15.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(palette.canvas)
                            .bouncyClick { loadTrack(trackIdx - 1, autoPlay = true) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.SkipPrevious, contentDescription = "Bài trước", tint = palette.label, modifier = Modifier.size(15.dp))
                    }
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(palette.accent)
                            .bouncyClick { toggleTrack() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Tạm dừng" else "Phát",
                            tint = palette.onAccent,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(palette.canvas)
                            .bouncyClick { loadTrack(trackIdx + 1, autoPlay = true) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.SkipNext, contentDescription = "Bài sau", tint = palette.label, modifier = Modifier.size(15.dp))
                    }
                }

                if (showTrackPicker) {
                    HorizontalDivider(thickness = 0.5.dp, color = palette.border.copy(alpha = 0.45f))
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        BUILTIN_PREVIEW_TRACKS.forEachIndexed { idx, item ->
                            val selected = idx == trackIdx
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(if (selected) palette.accent.copy(alpha = 0.14f) else Color.Transparent)
                                    .bouncyClick {
                                        loadTrack(idx, autoPlay = true)
                                        showTrackPicker = false
                                    }
                                    .padding(horizontal = 6.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.MusicNote,
                                    contentDescription = null,
                                    tint = if (selected) palette.accent else palette.secondaryLabel,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = item.title,
                                    color = if (selected) palette.accent else palette.label,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = item.subtitle,
                                    color = palette.secondaryLabel,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                }
            }

            LinearProgressIndicator(
                progress = { if (completed) 1f else (roundIdx.toFloat() / BlindTestEngine.ROUNDS.size.toFloat()) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp)),
                color = palette.accent,
                trackColor = palette.secondaryFill
            )

            if (!completed) {
                val spec = BlindTestEngine.ROUNDS[roundIdx]
                Text(
                    text = spec.hint,
                    color = palette.secondaryLabel,
                    fontSize = 12.sp,
                    lineHeight = 16.5.sp
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(0 to "Âm thanh A", 1 to "Âm thanh B").forEach { (side, label) ->
                        val active = listeningSide == side
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .height(80.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(if (active) palette.accent else palette.secondaryFill)
                                .bouncyClick {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    listeningSide = side
                                    applyPreviewBands(candidateFor(side))
                                },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = label,
                                color = if (active) palette.onAccent else palette.label,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = if (active) "Đang nghe" else "Chạm để nghe",
                                color = if (active) palette.onAccent.copy(alpha = 0.85f) else palette.secondaryLabel,
                                fontSize = 11.sp
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.accent)
                        .bouncyClick {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            accBands = candidateFor(listeningSide)
                            if (roundIdx + 1 >= BlindTestEngine.ROUNDS.size) {
                                completed = true
                                val (_, sugPreamp) = BlindTestEngine.classifyProfile(accBands)
                                applyPreviewBands(accBands, sugPreamp)
                            } else {
                                roundIdx += 1
                                swapSides = Random.nextBoolean()
                                listeningSide = 0
                                applyPreviewBands(candidateFor(0))
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (listeningSide == 0) "Chọn Âm thanh A hay hơn" else "Chọn Âm thanh B hay hơn",
                        color = palette.onAccent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            } else {
                val (profileLabel, sugPreamp) = remember(accBands) {
                    BlindTestEngine.classifyProfile(accBands)
                }
                val resultGains = remember(accBands, testBaseMode) {
                    HarmanKardonEngine.getEffectiveGains(testBaseMode, true, accBands, isGlobal = true)
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.secondaryFill.copy(alpha = 0.55f))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Gu phù hợp: $profileLabel",
                        color = palette.label,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    HarmanEqCurveChart(
                        gains = resultGains,
                        activeBandIndex = null,
                        isOff = false,
                        palette = palette,
                        modifier = Modifier.fillMaxWidth().height(106.dp)
                    )
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.secondaryFill)
                            .bouncyClick {
                                accBands = HarmanEqSpec.ZERO_BANDS
                                roundIdx = 0
                                completed = false
                                swapSides = Random.nextBoolean()
                                listeningSide = 0
                                applyPreviewBands(candidateFor(0))
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Làm lại", color = palette.label, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1.4f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.accent)
                            .bouncyClick {
                                committed = true
                                onFinishSave(testBaseMode, accBands, sugPreamp, "Gu của tôi")
                                Toast.makeText(ctx, "Đã áp dụng và lưu \"Gu của tôi\"", Toast.LENGTH_LONG).show()
                                onDismiss()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Áp dụng & Lưu", color = palette.onAccent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.secondaryFill.copy(alpha = 0.7f))
                    .bouncyClick {
                        restoreOriginal()
                        onDismiss()
                    },
                contentAlignment = Alignment.Center
            ) {
                Text("Quay lại", color = palette.label, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
