package com.douyin.downloader.compose

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import com.douyin.downloader.compose.VexelText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.PI
import kotlin.math.ln
import kotlin.math.exp
import kotlin.math.sin

private class SpeakerToneEngine {
    companion object {
        private const val SAMPLE_RATE = 48_000
        private const val CHUNK_FRAMES = 1024
    }

    @Volatile
    private var running = false
    @Volatile
    private var currentFreqHz = 440f
    @Volatile
    private var leftAmp = 1f
    @Volatile
    private var rightAmp = 1f
    @Volatile
    private var waterMode = false

    private var worker: Thread? = null

    fun isRunning(): Boolean = running

    fun setSweepFreq(hz: Float) {
        currentFreqHz = hz.coerceIn(60f, 16_000f)
    }

    fun startWaterEject() {
        stop()
        waterMode = true
        leftAmp = 1f
        rightAmp = 1f
        currentFreqHz = 165f
        startLoop()
    }

    fun startBalanceTone(channel: Int) {
        stop()
        waterMode = false
        currentFreqHz = 440f
        leftAmp = if (channel <= 0) 1f else 0f
        rightAmp = if (channel >= 0) 1f else 0f
        startLoop()
    }

    fun startSweepTone(initialHz: Float) {
        stop()
        waterMode = false
        currentFreqHz = initialHz.coerceIn(60f, 16_000f)
        leftAmp = 1f
        rightAmp = 1f
        startLoop()
    }

    private fun startLoop() {
        running = true
        val t = Thread {
            var track: AudioTrack? = null
            try {
                val minBuf = AudioTrack.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_OUT_STEREO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(CHUNK_FRAMES * 4)

                track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf * 2)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()

                track.play()

                val pcm = ShortArray(CHUNK_FRAMES * 2)
                var phase = 0.0
                var modPhase = 0.0
                var env = 0f
                val maxAmp = 24_000.0
                val twoPi = 2.0 * PI

                while (running) {
                    val isWater = waterMode
                    val lGain = leftAmp
                    val rGain = rightAmp
                    val targetFreq = currentFreqHz.toDouble()

                    for (i in 0 until CHUNK_FRAMES) {
                        if (env < 1f) env = (env + 0.002f).coerceAtMost(1f)
                        val freq = if (isWater) {
                            modPhase += twoPi * 3.5 / SAMPLE_RATE
                            if (modPhase > twoPi) modPhase -= twoPi
                            165.0 + 35.0 * sin(modPhase)
                        } else {
                            targetFreq
                        }
                        phase += twoPi * freq / SAMPLE_RATE
                        if (phase > twoPi) phase -= twoPi

                        val raw = if (isWater) {
                            // Clean fundamental + gentle 2nd harmonic for stronger diaphragm excursion
                            (0.82 * sin(phase) + 0.18 * sin(phase * 2.0)) * env * maxAmp
                        } else {
                            sin(phase) * env * (maxAmp * 0.75)
                        }
                        val sL = (raw * lGain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                        val sR = (raw * rGain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                        pcm[i * 2] = sL
                        pcm[i * 2 + 1] = sR
                    }
                    track.write(pcm, 0, pcm.size)
                }

                // Soft fade-out chunk to prevent stop click
                for (i in 0 until CHUNK_FRAMES) {
                    val fade = 1f - (i.toFloat() / CHUNK_FRAMES)
                    val raw = sin(phase) * fade * (maxAmp * 0.5)
                    phase += twoPi * currentFreqHz.toDouble() / SAMPLE_RATE
                    pcm[i * 2] = (raw * leftAmp).toInt().toShort()
                    pcm[i * 2 + 1] = (raw * rightAmp).toInt().toShort()
                }
                try { track.write(pcm, 0, pcm.size) } catch (_: Throwable) {}
            } catch (_: Throwable) {
            } finally {
                try {
                    track?.pause()
                    track?.flush()
                    track?.stop()
                    track?.release()
                } catch (_: Throwable) {}
            }
        }
        t.isDaemon = true
        worker = t
        t.start()
    }

    fun stop() {
        running = false
        try { worker?.join(300L) } catch (_: Throwable) {}
        worker = null
    }
}

@Composable
fun SpeakerLabDialog(
    palette: VexelPalette,
    balanceDb: Float,
    onBalanceChange: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    val engine = remember { SpeakerToneEngine() }
    var tab by remember { mutableIntStateOf(0) }

    // Tab 0: Water eject
    var waterRunning by remember { mutableStateOf(false) }
    var waterElapsedMs by remember { mutableIntStateOf(0) }
    val waterTotalMs = 15_000

    // Tab 1: Balance test (-1 = Left, 0 = Both, 1 = Right, null = stopped)
    var activeChannel by remember { mutableStateOf<Int?>(null) }

    // Tab 2: Frequency sweep (log slider 0..1 -> 60..16000 Hz)
    var sweepSlider by remember { mutableFloatStateOf(0.28f) }
    var sweepPlaying by remember { mutableStateOf(false) }
    var autoSweeping by remember { mutableStateOf(false) }

    val minLog = remember { ln(60.0) }
    val maxLog = remember { ln(16_000.0) }
    val currentHz = remember(sweepSlider) {
        exp(minLog + sweepSlider.toDouble() * (maxLog - minLog)).toFloat()
    }

    fun stopAll() {
        engine.stop()
        waterRunning = false
        waterElapsedMs = 0
        activeChannel = null
        sweepPlaying = false
        autoSweeping = false
    }

    DisposableEffect(Unit) {
        onDispose { engine.stop() }
    }

    LaunchedEffect(waterRunning) {
        if (!waterRunning) return@LaunchedEffect
        waterElapsedMs = 0
        while (waterRunning && waterElapsedMs < waterTotalMs) {
            delay(100L)
            waterElapsedMs += 100
        }
        if (waterRunning) {
            engine.stop()
            waterRunning = false
            waterElapsedMs = 0
        }
    }

    LaunchedEffect(autoSweeping) {
        if (!autoSweeping) return@LaunchedEffect
        sweepPlaying = true
        engine.startSweepTone(currentHz)
        while (autoSweeping) {
            val next = sweepSlider + 0.008f
            if (next >= 1f) {
                sweepSlider = 1f
                engine.setSweepFreq(16_000f)
                delay(150L)
                autoSweeping = false
                sweepPlaying = false
                engine.stop()
                break
            } else {
                sweepSlider = next
                val hz = exp(minLog + next.toDouble() * (maxLog - minLog)).toFloat()
                engine.setSweepFreq(hz)
            }
            delay(75L)
        }
    }

    Dialog(
        onDismissRequest = {
            stopAll()
            onDismiss()
        },
        properties = DialogProperties(dismissOnClickOutside = false, dismissOnBackPress = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(palette.card)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Công cụ kiểm tra và vệ sinh loa",
                color = palette.label,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )

            // 3-tab selector
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.secondaryFill)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                listOf("Đẩy nước", "Trái / Phải", "Quét tần số").forEachIndexed { idx, label ->
                    val active = tab == idx
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (active) palette.accent else Color.Transparent)
                            .bouncyClick {
                                if (tab != idx) {
                                    stopAll()
                                    tab = idx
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

            when (tab) {
                0 -> {
                    Text(
                        text = "Phát sóng rung tần số thấp 165 Hz trong 15 giây giúp rung nhẹ màng loa để đẩy hơi ẩm và bụi mịn. Nên úp loa xuống dưới và tăng âm lượng khoảng 80%.",
                        color = palette.secondaryLabel,
                        fontSize = 12.5.sp,
                        lineHeight = 17.5.sp
                    )
                    LinearProgressIndicator(
                        progress = { (waterElapsedMs.toFloat() / waterTotalMs.toFloat()).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = palette.accent,
                        trackColor = palette.secondaryFill
                    )
                    val secLeft = ((waterTotalMs - waterElapsedMs) / 1000).coerceAtLeast(0)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (waterRunning) Color(0xFFEF4444) else palette.accent)
                            .bouncyClick {
                                if (waterRunning) {
                                    stopAll()
                                } else {
                                    waterRunning = true
                                    engine.startWaterEject()
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (waterRunning) "Dừng phát (còn ${secLeft}s)" else "Bắt đầu đẩy nước / bụi",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                1 -> {
                    Text(
                        text = "Phát âm mẫu riêng từng loa để so sánh độ lớn loa trên và loa dưới, sau đó kéo thanh Cân bằng ngay bên dưới cho 2 bên đều nhau.",
                        color = palette.secondaryLabel,
                        fontSize = 12.5.sp,
                        lineHeight = 17.5.sp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(-1 to "Loa Trái", 0 to "Cả hai", 1 to "Loa Phải").forEach { (ch, label) ->
                            val playingThis = activeChannel == ch
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (playingThis) palette.accent else palette.secondaryFill)
                                    .bouncyClick {
                                        if (playingThis) {
                                            stopAll()
                                        } else {
                                            activeChannel = ch
                                            engine.startBalanceTone(ch)
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (playingThis) "Dừng" else label,
                                    color = if (playingThis) palette.onAccent else palette.label,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    HarmanBalanceSlider(
                        balanceDb = balanceDb,
                        palette = palette,
                        onChange = onBalanceChange
                    )
                }

                else -> {
                    val hzLabel = if (currentHz >= 1000f) {
                        String.format(Locale.US, "%.1f kHz", currentHz / 1000f)
                    } else {
                        "${currentHz.toInt()} Hz"
                    }
                    val nearestBand = HarmanEqSpec.nearestBandLabelForFreq(currentHz)
                    Text(
                        text = "Quét từng tần số để phát hiện dải nào khiến loa bị rè, sau đó vào EQ Chi tiết hạ nhẹ đúng cột tương ứng.",
                        color = palette.secondaryLabel,
                        fontSize = 12.5.sp,
                        lineHeight = 17.5.sp
                    )
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = hzLabel,
                            color = palette.accent,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "Gần cột EQ: $nearestBand",
                            color = palette.secondaryLabel,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Slider(
                        value = sweepSlider,
                        onValueChange = { v ->
                            autoSweeping = false
                            sweepSlider = v
                            val hz = exp(minLog + v.toDouble() * (maxLog - minLog)).toFloat()
                            if (sweepPlaying) engine.setSweepFreq(hz)
                        },
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = palette.accent,
                            activeTrackColor = palette.accent,
                            inactiveTrackColor = palette.secondaryFill
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (sweepPlaying && !autoSweeping) Color(0xFFEF4444) else palette.accent)
                                .bouncyClick {
                                    if (sweepPlaying && !autoSweeping) {
                                        stopAll()
                                    } else {
                                        autoSweeping = false
                                        sweepPlaying = true
                                        engine.startSweepTone(currentHz)
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (sweepPlaying && !autoSweeping) "Dừng" else "Phát tần số này",
                                color = Color.White,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (autoSweeping) Color(0xFFEF4444) else palette.secondaryFill)
                                .bouncyClick {
                                    if (autoSweeping) {
                                        stopAll()
                                    } else {
                                        sweepSlider = 0f
                                        autoSweeping = true
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (autoSweeping) "Dừng quét" else "Quét tự động",
                                color = if (autoSweeping) Color.White else palette.label,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.secondaryFill)
                    .bouncyClick {
                        stopAll()
                        onDismiss()
                    },
                contentAlignment = Alignment.Center
            ) {
                Text("Quay lại", color = palette.label, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
