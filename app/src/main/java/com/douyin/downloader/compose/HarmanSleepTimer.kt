package com.douyin.downloader.compose

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

data class SleepTimerState(
    val active: Boolean = false,
    val remainingSec: Int = 0,
    val totalSec: Int = 0,
    val fading: Boolean = false,
    val turnOffHarmanOnFinish: Boolean = false
)

/**
 * Smart Sleep Timer with smooth 30-second fade-out, universal media pause (KEYCODE_MEDIA_PAUSE
 * + transient AudioFocus), optional Harman shutoff, and automatic pre-fade volume restoration.
 */
object HarmanSleepTimer {
    private const val FADE_WINDOW_SEC = 30

    private val _state = MutableStateFlow(SleepTimerState())
    val state: StateFlow<SleepTimerState> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var timerJob: Job? = null

    @Volatile
    private var endElapsedMs: Long = 0L
    @Volatile
    private var savedPreFadeVol: Int = -1
    @Volatile
    private var lastAppliedFadeVol: Int = -1

    fun formatCountdown(totalSec: Int): String {
        val clamped = totalSec.coerceAtLeast(0)
        val h = clamped / 3600
        val m = (clamped % 3600) / 60
        val s = clamped % 60
        return if (h > 0) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.US, "%02d:%02d", m, s)
        }
    }

    fun start(ctx: Context, minutes: Int, turnOffHarmanOnFinish: Boolean = _state.value.turnOffHarmanOnFinish) {
        val appCtx = ctx.applicationContext
        val clampedMin = minutes.coerceIn(1, 180)
        val totalSec = clampedMin * 60
        cancel(appCtx, restoreVolume = true)

        endElapsedMs = SystemClock.elapsedRealtime() + totalSec * 1000L
        savedPreFadeVol = -1
        lastAppliedFadeVol = -1
        _state.value = SleepTimerState(
            active = true,
            remainingSec = totalSec,
            totalSec = totalSec,
            fading = false,
            turnOffHarmanOnFinish = turnOffHarmanOnFinish
        )

        timerJob = scope.launch {
            val am = appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            while (isActive) {
                val remMs = endElapsedMs - SystemClock.elapsedRealtime()
                if (remMs <= 0L) {
                    finishTimer(appCtx, am)
                    break
                }
                val remSec = ((remMs + 999L) / 1000L).toInt().coerceAtLeast(1)
                val isFading = remSec <= FADE_WINDOW_SEC

                if (isFading && am != null) {
                    if (savedPreFadeVol < 0) {
                        savedPreFadeVol = try {
                            am.getStreamVolume(AudioManager.STREAM_MUSIC)
                        } catch (_: Throwable) {
                            -1
                        }
                    }
                    if (savedPreFadeVol > 0) {
                        val frac = (remMs.toFloat() / (FADE_WINDOW_SEC * 1000f)).coerceIn(0f, 1f)
                        val targetVol = (savedPreFadeVol * frac).roundToInt().coerceIn(0, savedPreFadeVol)
                        if (targetVol != lastAppliedFadeVol) {
                            lastAppliedFadeVol = targetVol
                            try {
                                am.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
                            } catch (_: Throwable) {}
                        }
                    }
                }

                _state.value = _state.value.copy(
                    active = true,
                    remainingSec = remSec,
                    fading = isFading
                )
                delay(if (isFading) 350L else 1000L)
            }
        }
    }

    fun adjustMinutes(ctx: Context, deltaMin: Int) {
        val cur = _state.value
        if (!cur.active) return
        val appCtx = ctx.applicationContext
        val newRemMs = (endElapsedMs - SystemClock.elapsedRealtime() + deltaMin * 60_000L)
            .coerceIn(60_000L, 180 * 60_000L)
        endElapsedMs = SystemClock.elapsedRealtime() + newRemMs
        val newRemSec = (newRemMs / 1000L).toInt()

        // If user added time past the 30s fade window, smoothly restore pre-fade volume
        if (newRemSec > FADE_WINDOW_SEC && savedPreFadeVol > 0) {
            restoreSavedVolume(appCtx)
        }
        _state.value = cur.copy(
            remainingSec = newRemSec,
            totalSec = maxOf(cur.totalSec, newRemSec),
            fading = newRemSec <= FADE_WINDOW_SEC
        )
    }

    fun setTurnOffHarman(enabled: Boolean) {
        _state.value = _state.value.copy(turnOffHarmanOnFinish = enabled)
    }

    fun cancel(ctx: Context, restoreVolume: Boolean = true) {
        timerJob?.cancel()
        timerJob = null
        if (restoreVolume && savedPreFadeVol > 0) {
            restoreSavedVolume(ctx.applicationContext)
        }
        savedPreFadeVol = -1
        lastAppliedFadeVol = -1
        _state.value = _state.value.copy(
            active = false,
            remainingSec = 0,
            totalSec = 0,
            fading = false
        )
    }

    private fun restoreSavedVolume(appCtx: Context) {
        val vol = savedPreFadeVol
        savedPreFadeVol = -1
        lastAppliedFadeVol = -1
        if (vol <= 0) return
        try {
            val am = appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            am?.setStreamVolume(AudioManager.STREAM_MUSIC, vol, 0)
        } catch (_: Throwable) {}
    }

    private suspend fun finishTimer(appCtx: Context, am: AudioManager?) {
        val turnOffHarman = _state.value.turnOffHarmanOnFinish
        val restoreVol = savedPreFadeVol
        savedPreFadeVol = -1
        lastAppliedFadeVol = -1

        _state.value = SleepTimerState(
            active = false,
            remainingSec = 0,
            totalSec = 0,
            fading = false,
            turnOffHarmanOnFinish = turnOffHarman
        )

        if (am != null) {
            // 1. Dispatch universal KEYCODE_MEDIA_PAUSE
            try {
                val now = SystemClock.uptimeMillis()
                am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE, 0))
                am.dispatchMediaKeyEvent(KeyEvent(now, now + 20, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE, 0))
            } catch (_: Throwable) {}

            // 2. Request exclusive AudioFocus so stubborn players (YouTube/TikTok/Spotify) pause reliably
            var focusReq: AudioFocusRequest? = null
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    focusReq = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                        .setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                .build()
                        )
                        .setOnAudioFocusChangeListener {}
                        .build()
                    am.requestAudioFocus(focusReq)
                } else {
                    @Suppress("DEPRECATION")
                    am.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
                }
            } catch (_: Throwable) {}

            if (turnOffHarman) {
                HarmanKardonEngine.applyMode(appCtx, HarmanMode.OFF)
            }

            // 3. Wait briefly for players to settle paused, then restore user's original volume
            delay(1300L)
            if (restoreVol > 0) {
                try {
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, restoreVol, 0)
                } catch (_: Throwable) {}
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && focusReq != null) {
                    am.abandonAudioFocusRequest(focusReq)
                }
            } catch (_: Throwable) {}
        } else if (turnOffHarman) {
            HarmanKardonEngine.applyMode(appCtx, HarmanMode.OFF)
        }
    }
}

@Composable
fun SleepTimerDialog(
    palette: VexelPalette,
    timerState: SleepTimerState,
    onStartMinutes: (Int) -> Unit,
    onAdjustMinutes: (Int) -> Unit,
    onCancelTimer: () -> Unit,
    onToggleTurnOffHarman: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val switchColors = SwitchDefaults.colors(
        checkedThumbColor = palette.onAccent,
        checkedTrackColor = palette.accent,
        uncheckedThumbColor = palette.secondaryLabel,
        uncheckedTrackColor = palette.secondaryFill,
        uncheckedBorderColor = palette.border
    )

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
                text = "Hẹn giờ tắt nhạc",
                color = palette.label,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )

            Text(
                text = "30 giây cuối sẽ giảm dần âm lượng cho êm tai rồi tự tạm dừng nhạc, sau đó khôi phục lại mức âm lượng cũ của máy.",
                color = palette.secondaryLabel,
                fontSize = 12.5.sp,
                lineHeight = 17.5.sp
            )

            if (timerState.active) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.secondaryFill.copy(alpha = 0.6f))
                        .padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = HarmanSleepTimer.formatCountdown(timerState.remainingSec),
                        color = palette.accent,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (timerState.fading) "Đang giảm nhỏ âm lượng từ từ..." else "Đang đếm ngược",
                        color = palette.secondaryLabel,
                        fontSize = 12.sp
                    )
                    val progress = if (timerState.totalSec > 0) {
                        (timerState.remainingSec.toFloat() / timerState.totalSec.toFloat()).coerceIn(0f, 1f)
                    } else 0f
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = palette.accent,
                        trackColor = palette.card
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(palette.card)
                                .bouncyClick { onAdjustMinutes(-5) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("-5 phút", color = palette.label, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(palette.card)
                                .bouncyClick { onAdjustMinutes(5) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("+5 phút", color = palette.label, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(Color(0xFFEF4444))
                                .bouncyClick { onCancelTimer() },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Hủy giờ", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(15, 30, 45, 60).forEach { min ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.accent)
                                .bouncyClick { onStartMinutes(min) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${min} phút",
                                color = palette.onAccent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Tắt luôn Harman khi hết giờ",
                        color = palette.label,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Trả loa về âm thanh gốc sau khi tạm dừng nhạc",
                        color = palette.secondaryLabel,
                        fontSize = 11.5.sp
                    )
                }
                Spacer(Modifier.width(10.dp))
                Switch(
                    checked = timerState.turnOffHarmanOnFinish,
                    onCheckedChange = onToggleTurnOffHarman,
                    colors = switchColors
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.secondaryFill)
                    .bouncyClick { onDismiss() },
                contentAlignment = Alignment.Center
            ) {
                Text("Quay lại", color = palette.label, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
