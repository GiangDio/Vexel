package com.douyin.downloader.compose

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import com.douyin.downloader.R
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import rikka.shizuku.Shizuku
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.regex.Pattern

enum class HarmanMode(val key: String, val title: String) {
    OFF("off", "Tắt"),
    SMOOTH("smooth", "Cân bằng"),
    STRONG_BASS("prev", "Bass mạnh"),
    STRONG_BASS_BETA("beta", "Bass mạnh Beta");

    companion object {
        fun fromKey(k: String?): HarmanMode = entries.firstOrNull { it.key.equals(k, true) } ?: OFF
    }
}

data class HarmanDspState(
    val mode: HarmanMode = HarmanMode.OFF,
    val shizukuInstalled: Boolean = false,
    val shizukuAlive: Boolean = false,
    val shizukuGranted: Boolean = false,
    val attachedSessions: Int = 0,
    val autoBoot: Boolean = true,
    val isCustomTuning: Boolean = false,
    val bassOffset: Float = 0f,
    val vocalOffset: Float = 0f,
    val lastStatus: String = "Đang tắt (Âm gốc)"
)

object HarmanPrefs {
    private const val PREF = "vexel_harman_dsp"
    fun getMode(ctx: Context): HarmanMode =
        HarmanMode.fromKey(ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString("mode", "off"))
    fun setMode(ctx: Context, mode: HarmanMode) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString("mode", mode.key).apply()
    fun isAutoBoot(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean("auto_boot", true)
    fun setAutoBoot(ctx: Context, v: Boolean) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean("auto_boot", v).apply()
    fun isCustomTuning(ctx: Context, mode: HarmanMode): Boolean =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean("custom_${mode.key}", false)
    fun setCustomTuning(ctx: Context, mode: HarmanMode, custom: Boolean) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean("custom_${mode.key}", custom).apply()
    fun getBassOffset(ctx: Context, mode: HarmanMode): Float =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getFloat("bass_${mode.key}", 0f).coerceIn(-6f, 6f)
    fun setBassOffset(ctx: Context, mode: HarmanMode, v: Float) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putFloat("bass_${mode.key}", v.coerceIn(-6f, 6f)).apply()
    fun getVocalOffset(ctx: Context, mode: HarmanMode): Float =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getFloat("vocal_${mode.key}", 0f).coerceIn(-6f, 6f)
    fun setVocalOffset(ctx: Context, mode: HarmanMode, v: Float) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putFloat("vocal_${mode.key}", v.coerceIn(-6f, 6f)).apply()
}

object HarmanKardonEngine {
    const val SHIZUKU_REQ_CODE = 1610
    private val _state = MutableStateFlow(HarmanDspState())
    val state: StateFlow<HarmanDspState> = _state.asStateFlow()

    private val attached = ConcurrentHashMap<Int, DynamicsProcessing>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val modeMutex = Mutex()
    private var pollJob: Job? = null
    private var applyJob: Job? = null

    private val TRACK_LINE = Pattern.compile(
        "^\\s*(?:[A-Z]\\s+)?\\d+\\s+(?:yes|no)\\s+\\d+/\\s*\\d+\\s+(\\d+)\\s+\\d+\\s+[A-Z]\\s+0x[0-9a-fA-F]+\\s+[0-9a-fA-F]+\\s+[0-9a-fA-F]+\\s+\\d+\\s+(\\d+)\\s+"
    )

    // Synced with HarmanDaemonMain V1652 single-layer Session 0 curves
    val PREV_GAINS = floatArrayOf(0.5f, 11.5f, 10.5f, 4.8f, -1.5f, 0.8f, 2.0f, 0.3f, 3.0f, 2.4f)
    val BETA_GAINS = floatArrayOf(8.5f, 14.5f, 13.0f, 7.2f, 0.5f, -1.2f, -1.0f, -1.5f, 0.2f, 0.0f)
    val SMOOTH_GAINS = floatArrayOf(1.5f, 5.5f, 5.5f, 2.0f, -1.0f, 0.0f, 1.2f, 1.0f, 2.5f, 2.0f)
    private val PER_SESSION_GAINS = floatArrayOf(0.0f, 3.5f, 3.0f, 1.5f, 0.0f, 0.5f, 0.8f, 0.3f, 0.8f, 0.5f)
    private val PER_SESSION_BETA_GAINS = floatArrayOf(3.2f, 4.4f, 3.5f, 1.8f, 0.0f, -0.5f, -0.2f, -0.5f, 0.0f, 0.0f)
    val OFF_GAINS = FloatArray(10) { 0f }

    fun getEffectiveGains(mode: HarmanMode, isCustom: Boolean, bassOffset: Float, vocalOffset: Float, isGlobal: Boolean = true): FloatArray {
        val base = when {
            mode == HarmanMode.OFF -> OFF_GAINS
            !isGlobal && mode == HarmanMode.STRONG_BASS_BETA -> PER_SESSION_BETA_GAINS
            !isGlobal -> PER_SESSION_GAINS
            mode == HarmanMode.STRONG_BASS_BETA -> BETA_GAINS
            mode == HarmanMode.STRONG_BASS -> PREV_GAINS
            else -> SMOOTH_GAINS
        }
        if (mode == HarmanMode.OFF || !isCustom) return base
        val b = bassOffset.coerceIn(-6f, 6f)
        val v = vocalOffset.coerceIn(-6f, 6f)
        if (b == 0f && v == 0f) return base
        val scale = if (isGlobal) 1.0f else 0.35f
        val out = base.copyOf()
        out[0] = (out[0] + b * 0.70f * scale).coerceIn(-12f, 15f)
        out[1] = (out[1] + b * 1.00f * scale).coerceIn(-12f, 15f)
        out[2] = (out[2] + b * 0.90f * scale).coerceIn(-12f, 15f)
        out[3] = (out[3] + b * 0.45f * scale).coerceIn(-12f, 15f)
        out[4] = (out[4] + v * 0.55f * scale).coerceIn(-12f, 15f)
        out[5] = (out[5] + v * 1.00f * scale).coerceIn(-12f, 15f)
        out[6] = (out[6] + v * 0.85f * scale).coerceIn(-12f, 15f)
        out[7] = (out[7] + v * 0.30f * scale).coerceIn(-12f, 15f)
        return out
    }

    fun refreshShizukuStatusAsync(ctx: Context) {
        val appCtx = ctx.applicationContext
        scope.launch {
            refreshShizukuStatus(appCtx)
        }
    }

    fun refreshShizukuStatus(ctx: Context) {
        VexelEmbeddedShizuku.initState(ctx)
        val embeddedReady = VexelEmbeddedShizuku.isReady(ctx)
        val daemonAlive = sendDaemonCommand("PING")?.startsWith("OK:") == true
        val extAlive = try { Shizuku.pingBinder() } catch (_: Throwable) { false }
        val extGranted = extAlive && try {
            !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Throwable) {
            false
        }
        _state.value = _state.value.copy(
            shizukuInstalled = true, // Shizuku is built directly into Vexel
            shizukuAlive = embeddedReady || daemonAlive || extAlive,
            shizukuGranted = embeddedReady || daemonAlive || extGranted,
            autoBoot = HarmanPrefs.isAutoBoot(ctx)
        )
    }

    fun requestShizukuPermission(ctx: Context): Boolean {
        refreshShizukuStatus(ctx)
        val s = _state.value
        if (!s.shizukuAlive) return false
        if (s.shizukuGranted) return true
        return try {
            Shizuku.requestPermission(SHIZUKU_REQ_CODE)
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun getMusicVolumePercent(ctx: Context): Int {
        return try {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            (cur * 100) / max
        } catch (_: Throwable) {
            50
        }
    }

    private fun createAndAttach(sessionId: Int, mode: HarmanMode): DynamicsProcessing {
        val isPrev = mode == HarmanMode.STRONG_BASS || mode == HarmanMode.STRONG_BASS_BETA
        val isBeta = mode == HarmanMode.STRONG_BASS_BETA
        val isSmooth = mode == HarmanMode.SMOOTH
        val isGlobal = sessionId == 0
        val eqCutoffs = floatArrayOf(80f, 140f, 250f, 450f, 850f, 1700f, 3400f, 6500f, 12000f, 20000f)
        val curState = _state.value
        val eqGains = getEffectiveGains(mode, curState.isCustomTuning, curState.bassOffset, curState.vocalOffset, isGlobal)

        val cb = DynamicsProcessing.Config.Builder(
            DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
            2, true, eqCutoffs.size, isGlobal, if (isGlobal) 3 else 0, false, 0, isGlobal
        )
        cb.setPreferredFrameDuration(10.0f)

        val preEq = DynamicsProcessing.Eq(true, true, eqCutoffs.size)
        for (i in eqCutoffs.indices) {
            preEq.setBand(i, DynamicsProcessing.EqBand(true, eqCutoffs[i], eqGains[i]))
        }
        cb.setPreEqAllChannelsTo(preEq)

        var mbc: DynamicsProcessing.Mbc? = null
        var limiter: DynamicsProcessing.Limiter? = null
        if (isGlobal) {
            val m = DynamicsProcessing.Mbc(true, true, 3)
            when {
                isSmooth -> {
                    m.setBand(0, DynamicsProcessing.MbcBand(true, 280f, 35f, 140f, 1.3f, -14f, 6f, -65f, 1.0f, 0.3f, 1.0f))
                    m.setBand(1, DynamicsProcessing.MbcBand(true, 3500f, 25f, 140f, 1.2f, -12f, 6f, -65f, 1.0f, 0.0f, 0.0f))
                    m.setBand(2, DynamicsProcessing.MbcBand(true, 20000f, 15f, 120f, 1.2f, -14f, 6f, -65f, 1.0f, 0.0f, 0.3f))
                }
                isBeta -> {
                    m.setBand(0, DynamicsProcessing.MbcBand(true, 480f, 12f, 70f, 1.5f, -14f, 6f, -90f, 1.0f, 1.4f, 3.5f))
                    m.setBand(1, DynamicsProcessing.MbcBand(true, 3200f, 10f, 65f, 1.5f, -14f, 6f, -90f, 1.0f, 1.4f, 2.8f))
                    m.setBand(2, DynamicsProcessing.MbcBand(true, 20000f, 8f, 60f, 1.4f, -14f, 6f, -90f, 1.0f, 1.2f, 2.0f))
                }
                else -> {
                    m.setBand(0, DynamicsProcessing.MbcBand(true, 420f, 12f, 70f, 1.5f, -14f, 6f, -90f, 1.0f, 1.5f, 3.5f))
                    m.setBand(1, DynamicsProcessing.MbcBand(true, 3200f, 10f, 65f, 1.5f, -14f, 6f, -90f, 1.0f, 1.5f, 3.2f))
                    m.setBand(2, DynamicsProcessing.MbcBand(true, 20000f, 8f, 60f, 1.4f, -14f, 6f, -90f, 1.0f, 1.2f, 2.4f))
                }
            }
            cb.setMbcAllChannelsTo(m)
            mbc = m

            val lim = when {
                isSmooth -> DynamicsProcessing.Limiter(true, true, 0, 2.0f, 80.0f, 8.0f, -0.5f, 0.0f)
                isBeta -> DynamicsProcessing.Limiter(true, true, 0, 1.0f, 45.0f, 14.0f, -4.0f, 3.0f)
                else -> DynamicsProcessing.Limiter(true, true, 0, 1.5f, 45.0f, 10.0f, -4.0f, 4.0f)
            }
            cb.setLimiterAllChannelsTo(lim)
            limiter = lim
        }

        val inputGain = when {
            !isGlobal -> 2.2f
            isSmooth -> 0.5f
            isBeta -> 4.4f
            else -> 5.5f
        }

        return try {
            // Tier 1: Full Harman architecture (zero change for working devices)
            val dp = DynamicsProcessing(Int.MAX_VALUE, sessionId, cb.build())
            dp.setInputGainAllChannelsTo(inputGain)
            dp.setPreEqAllChannelsTo(preEq)
            if (mbc != null) dp.setMbcAllChannelsTo(mbc)
            if (limiter != null) dp.setLimiterAllChannelsTo(limiter)
            dp.setEnabled(true)
            dp
        } catch (tier1Err: Throwable) {
            // Tier 2: Lightweight PreEq-only with priority=0 and default frame duration (for OriginOS Android 16/17 HALs that reject MBC/Limiter on session 0)
            val liteCb = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                2, true, eqCutoffs.size, false, 0, false, 0, false
            )
            liteCb.setPreEqAllChannelsTo(preEq)
            val dpLite = DynamicsProcessing(0, sessionId, liteCb.build())
            dpLite.setInputGainAllChannelsTo(inputGain.coerceAtMost(3.0f))
            dpLite.setPreEqAllChannelsTo(preEq)
            dpLite.setEnabled(true)
            dpLite
        }
    }

    @Volatile
    private var fallbackEq: Equalizer? = null

    @Volatile
    private var fallbackLoudness: LoudnessEnhancer? = null

    private fun attachLegacyFallback(mode: HarmanMode): Boolean {
        return try {
            val eq = Equalizer(0, 0)
            val bands = eq.numberOfBands.toInt()
            val range = eq.bandLevelRange
            val minLv = range[0].toInt()
            val maxLv = range[1].toInt()
            val isSmooth = mode == HarmanMode.SMOOTH
            val isBeta = mode == HarmanMode.STRONG_BASS_BETA
            for (b in 0 until bands) {
                val freqHz = eq.getCenterFreq(b.toShort()) / 1000
                val targetMb = when {
                    freqHz <= 120 -> if (isSmooth) 250 else if (isBeta) 550 else 500
                    freqHz <= 350 -> if (isSmooth) 150 else if (isBeta) 350 else 300
                    freqHz <= 1200 -> if (isSmooth) 100 else 150
                    freqHz <= 4000 -> if (isSmooth) 150 else 250
                    else -> if (isSmooth) 200 else 300
                }
                eq.setBandLevel(b.toShort(), targetMb.coerceIn(minLv, maxLv).toShort())
            }
            eq.enabled = true
            fallbackEq = eq

            try {
                val le = LoudnessEnhancer(0)
                le.setTargetGain(if (isSmooth) 150 else 350)
                le.enabled = true
                fallbackLoudness = le
            } catch (_: Throwable) {}
            true
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Queries AudioFlinger STREAM_MUSIC sessions via Shizuku shell privilege (UID 2000)
     * using Shizuku.newProcess so per-session attachment works identically to VivoHarmanDsp.java!
     */
    private fun findMusicSessionsViaShizuku(ctx: Context): Set<Int> {
        val sessions = mutableSetOf<Int>()
        // 1. Primary: Built-in Vexel Shizuku (Embedded Wireless ADB Shell — no external app needed!)
        val embeddedOut = VexelEmbeddedShizuku.execShell(ctx, "dumpsys media.audio_flinger")
        if (!embeddedOut.isNullOrBlank()) {
            for (line in embeddedOut.lineSequence()) {
                val m = TRACK_LINE.matcher(line)
                if (m.find()) {
                    val sid = m.group(1)?.toIntOrNull() ?: 0
                    val st = m.group(2)?.toIntOrNull() ?: -1
                    if (st == 3 && sid > 0) sessions.add(sid)
                }
            }
            return sessions
        }
        // 2. Fallback: External Shizuku app if user already runs it
        try {
            val newProcMethod = Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java
            ).apply { isAccessible = true }
            val proc = newProcMethod.invoke(null, arrayOf("dumpsys", "media.audio_flinger"), null, null) as? Process ?: return sessions
            BufferedReader(InputStreamReader(proc.inputStream)).use { br ->
                var line: String?
                while (br.readLine().also { line = it } != null) {
                    val m = TRACK_LINE.matcher(line!!)
                    if (m.find()) {
                        val sid = m.group(1)?.toIntOrNull() ?: 0
                        val st = m.group(2)?.toIntOrNull() ?: -1
                        if (st == 3 && sid > 0) sessions.add(sid)
                    }
                }
            }
            proc.waitFor()
        } catch (_: Throwable) {}
        return sessions
    }

    fun releaseAll(resetState: Boolean = true) {
        pollJob?.cancel()
        pollJob = null
        val keys = attached.keys.toList()
        for (k in keys) {
            attached.remove(k)?.let { dp ->
                try { dp.setEnabled(false); dp.release() } catch (_: Throwable) {}
            }
        }
        fallbackEq?.let { eq ->
            try { eq.enabled = false; eq.release() } catch (_: Throwable) {}
        }
        fallbackEq = null
        fallbackLoudness?.let { le ->
            try { le.enabled = false; le.release() } catch (_: Throwable) {}
        }
        fallbackLoudness = null
        if (resetState) {
            _state.value = _state.value.copy(
                mode = HarmanMode.OFF,
                attachedSessions = 0,
                lastStatus = "Đã tắt DSP — Đang phát âm thanh gốc"
            )
        }
    }

    private val KILL_ALL_DAEMONS_SNIPPET =
        "for p in \$(pidof app_process64 app_process32 app_process 2>/dev/null); do " +
            "tr '\\0' ' ' < /proc/\$p/cmdline 2>/dev/null | grep -q HarmanDaemonMain && kill -9 \$p 2>/dev/null; " +
            "done; rm -f ${HarmanDaemonMain.PID_FILE}"

    private fun stopIndependentDaemonViaShell(ctx: Context) {
        val cmd = "$KILL_ALL_DAEMONS_SNIPPET; true"
        if (VexelEmbeddedShizuku.isReady(ctx)) {
            VexelEmbeddedShizuku.execShell(ctx, cmd)
            return
        }
        try {
            if (Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                val m = Shizuku::class.java.getDeclaredMethod("newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java).apply { isAccessible = true }
                (m.invoke(null, arrayOf("sh", "-c", cmd), null, null) as? Process)?.waitFor()
            }
        } catch (_: Throwable) {}
    }

    private fun startIndependentDaemonViaShell(ctx: Context, mode: HarmanMode): Boolean {
        val apkPath = try {
            ctx.applicationInfo.sourceDir
        } catch (_: Throwable) {
            return false
        }
        if (apkPath.isNullOrBlank()) return false

        val pidFile = HarmanDaemonMain.PID_FILE
        val launchCmd = "$KILL_ALL_DAEMONS_SNIPPET; " +
            "sleep 0.1; " +
            "(trap '' HUP; setsid env CLASSPATH='$apkPath' app_process /system/bin com.douyin.downloader.compose.HarmanDaemonMain ${mode.key} >/data/local/tmp/vexel_harman.log 2>&1 </dev/null &); " +
            "i=0; while [ \$i -lt 10 ]; do sleep 0.25; " +
            "if [ -f $pidFile ] && kill -0 \$(cat $pidFile) 2>/dev/null; then cat $pidFile; break; fi; " +
            "i=\$((i+1)); done"

        // 1. Built-in Shizuku (Embedded Wireless ADB)
        if (VexelEmbeddedShizuku.isReady(ctx)) {
            val out = VexelEmbeddedShizuku.execShell(ctx, launchCmd)
            if ((!out.isNullOrBlank() && out.any { it.isDigit() }) || sendDaemonCommand("PING")?.startsWith("OK:") == true) {
                return true
            }
            val errLog = VexelEmbeddedShizuku.execShell(ctx, "tail -n 20 /data/local/tmp/vexel_harman.log 2>&1")?.trim().orEmpty()
            VexelErrorReporter.reportError(
                ctx,
                "HARMAN_DAEMON_ERR",
                "Daemon start failed mode=${mode.key} out=${out?.take(80)} log=${errLog.take(300)}"
            )
        }
        // 2. External Shizuku fallback
        try {
            if (Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                val m = Shizuku::class.java.getDeclaredMethod("newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java).apply { isAccessible = true }
                val proc = m.invoke(null, arrayOf("sh", "-c", launchCmd), null, null) as? Process
                val out = proc?.inputStream?.bufferedReader()?.use { it.readText() }
                proc?.waitFor()
                if ((!out.isNullOrBlank() && out.any { it.isDigit() }) || sendDaemonCommand("PING")?.startsWith("OK:") == true) {
                    return true
                }
            }
        } catch (_: Throwable) {}
        return false
    }

    /**
     * Proactively launches HarmanDaemonMain in standby ("off" -> zero DSP touch until user picks a mode!)
     * right after pairing / connecting Wireless ADB, so even if the user turns off Developer Options
     * BEFORE selecting a mode, the independent daemon is already alive on 127.0.0.1:19855!
     */
    fun ensureDaemonStandby(ctx: Context) {
        val appCtx = ctx.applicationContext
        scope.launch {
            modeMutex.withLock {
                val ping = sendDaemonCommand("PING")
                if (ping != null && ping.startsWith("OK:")) {
                    if (!ping.contains(DAEMON_VER)) {
                        ensureDaemonUpgraded(appCtx, HarmanPrefs.getMode(appCtx), ping)
                    }
                    return@withLock
                }
                val savedMode = HarmanPrefs.getMode(appCtx)
                val started = startIndependentDaemonViaShell(appCtx, savedMode)
                if (started) {
                    try { appCtx.stopService(Intent(appCtx, HarmanDspService::class.java)) } catch (_: Throwable) {}
                    _state.value = _state.value.copy(
                        shizukuAlive = true,
                        shizukuGranted = true,
                        attachedSessions = if (savedMode == HarmanMode.OFF) 0 else 1
                    )
                }
            }
        }
    }

    fun sendDaemonCommand(cmd: String): String? {
        return try {
            Socket().use { sock ->
                sock.connect(InetSocketAddress("127.0.0.1", HarmanDaemonMain.CTRL_PORT), 350)
                sock.soTimeout = 1000
                sock.getOutputStream().write("$cmd\n".toByteArray())
                sock.getOutputStream().flush()
                BufferedReader(InputStreamReader(sock.getInputStream())).readLine()?.trim()
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun isIndependentDaemonAlive(ctx: Context): Boolean {
        if (sendDaemonCommand("PING")?.startsWith("OK:") == true) return true
        if (!VexelEmbeddedShizuku.isReady(ctx)) return false
        val pidFile = HarmanDaemonMain.PID_FILE
        val out = VexelEmbeddedShizuku.execShell(ctx, "if [ -f $pidFile ] && kill -0 \$(cat $pidFile) 2>/dev/null; then echo ALIVE; fi")
        return out?.contains("ALIVE") == true
    }

    private const val DAEMON_VER = "V1653"

    private suspend fun ensureDaemonUpgraded(ctx: Context, targetMode: HarmanMode, lastReply: String): Boolean {
        if (lastReply.contains(DAEMON_VER)) return true
        // 1. Try in-daemon self-upgrade over loopback socket (works WITHOUT Wi-Fi for V1635+ daemons)
        val apkPath = try { ctx.applicationInfo.sourceDir } catch (_: Throwable) { null }
        if (!apkPath.isNullOrBlank()) {
            val upg = sendDaemonCommand("UPGRADE:$apkPath|${targetMode.key}")
            if (upg == "OK:UPGRADING") {
                delay(600L)
                return true
            }
        }
        // 2. Old daemon (V1630..V1634) does not support UPGRADE -> auto-connect built-in Shizuku and restart!
        if (!VexelEmbeddedShizuku.isReady(ctx) && VexelEmbeddedShizuku.isPaired(ctx)) {
            VexelEmbeddedShizuku.connectAuto(ctx)
            refreshShizukuStatus(ctx)
        }
        return startIndependentDaemonViaShell(ctx, targetMode)
    }

    fun syncStateOnAppLaunch(ctx: Context) {
        val appCtx = ctx.applicationContext
        val ping = sendDaemonCommand("PING")
        val saved = HarmanPrefs.getMode(appCtx)
        if (ping != null && ping.startsWith("OK:")) {
            val daemonMode = HarmanMode.fromKey(ping.split(":").getOrNull(1))
            val targetMode = if (saved != HarmanMode.OFF) saved else daemonMode
            val isCustom = HarmanPrefs.isCustomTuning(appCtx, targetMode)
            val bassOff = HarmanPrefs.getBassOffset(appCtx, targetMode)
            val vocalOff = HarmanPrefs.getVocalOffset(appCtx, targetMode)
            val effB = if (isCustom) bassOff else 0f
            val effV = if (isCustom) vocalOff else 0f
            if (!ping.contains(DAEMON_VER)) {
                scope.launch {
                    val upgraded = ensureDaemonUpgraded(appCtx, targetMode, ping)
                    if (upgraded) {
                        if (isCustom && (effB != 0f || effV != 0f)) {
                            sendDaemonCommand("TUNE:$effB|$effV")
                        }
                    } else if (targetMode != daemonMode) {
                        sendDaemonCommand("MODE:${targetMode.key}|$effB|$effV")
                    }
                    _state.value = _state.value.copy(
                        mode = targetMode,
                        isCustomTuning = isCustom,
                        bassOffset = bassOff,
                        vocalOffset = vocalOff,
                        shizukuAlive = true,
                        shizukuGranted = true,
                        attachedSessions = if (targetMode != HarmanMode.OFF) 1 else 0
                    )
                }
                _state.value = _state.value.copy(
                    mode = targetMode,
                    isCustomTuning = isCustom,
                    bassOffset = bassOff,
                    vocalOffset = vocalOff,
                    shizukuAlive = true,
                    shizukuGranted = true,
                    attachedSessions = if (targetMode != HarmanMode.OFF) 1 else 0
                )
                return
            }
            if (targetMode != daemonMode) {
                sendDaemonCommand("MODE:${targetMode.key}|$effB|$effV")
            } else if (isCustom && (effB != 0f || effV != 0f)) {
                sendDaemonCommand("TUNE:$effB|$effV")
            }
            _state.value = _state.value.copy(
                mode = targetMode,
                isCustomTuning = isCustom,
                bassOffset = bassOff,
                vocalOffset = vocalOff,
                shizukuAlive = true,
                shizukuGranted = true,
                attachedSessions = if (targetMode != HarmanMode.OFF) 1 else 0
            )
            return
        }
        if (saved != HarmanMode.OFF) {
            applyMode(appCtx, saved)
        }
    }

    fun updateCustomTuning(ctx: Context, mode: HarmanMode, isCustom: Boolean, bassOffset: Float, vocalOffset: Float) {
        val appCtx = ctx.applicationContext
        val b = bassOffset.coerceIn(-6f, 6f)
        val v = vocalOffset.coerceIn(-6f, 6f)
        HarmanPrefs.setCustomTuning(appCtx, mode, isCustom)
        HarmanPrefs.setBassOffset(appCtx, mode, b)
        HarmanPrefs.setVocalOffset(appCtx, mode, v)

        _state.value = _state.value.copy(
            isCustomTuning = isCustom,
            bassOffset = b,
            vocalOffset = v
        )

        val effB = if (isCustom) b else 0f
        val effV = if (isCustom) v else 0f
        scope.launch {
            val reply = sendDaemonCommand("TUNE:$effB|$effV")
            if (reply == null || !reply.startsWith("OK:")) {
                // In-app fallback: update PreEq in-place on attached handles with zero pop!
                val cutoffs = floatArrayOf(80f, 140f, 250f, 450f, 850f, 1700f, 3400f, 6500f, 12000f, 20000f)
                for ((sid, dp) in attached) {
                    try {
                        val gains = getEffectiveGains(mode, isCustom, b, v, sid == 0)
                        val preEq = DynamicsProcessing.Eq(true, true, cutoffs.size)
                        for (i in cutoffs.indices) {
                            preEq.setBand(i, DynamicsProcessing.EqBand(true, cutoffs[i], gains[i]))
                        }
                        dp.setPreEqAllChannelsTo(preEq)
                    } catch (_: Throwable) {}
                }
            }
        }
    }

    fun applyMode(ctx: Context, mode: HarmanMode) {
        val appCtx = ctx.applicationContext
        HarmanPrefs.setMode(appCtx, mode)
        val isCustom = HarmanPrefs.isCustomTuning(appCtx, mode)
        val bassOff = HarmanPrefs.getBassOffset(appCtx, mode)
        val vocalOff = HarmanPrefs.getVocalOffset(appCtx, mode)
        val effB = if (isCustom) bassOff else 0f
        val effV = if (isCustom) vocalOff else 0f
        applyJob?.cancel()

        // Optimistically update UI immediately on main thread (ZERO blocking IPC!)
        _state.value = _state.value.copy(
            mode = mode,
            isCustomTuning = isCustom,
            bassOffset = bassOff,
            vocalOffset = vocalOff,
            lastStatus = if (mode == HarmanMode.OFF) "Đã tắt" else "Đang bật ${mode.title}"
        )

        applyJob = scope.launch {
            modeMutex.withLock {
                releaseAll(resetState = (mode == HarmanMode.OFF))

                // 1. FAST PATH (~2ms, works WITHOUT Wi-Fi / WITHOUT ADB!): talk directly to running Shell daemon socket!
                val fastReply = sendDaemonCommand("MODE:${mode.key}|$effB|$effV")
                if (fastReply != null && fastReply.startsWith("OK:")) {
                    if (!fastReply.contains(DAEMON_VER)) {
                        ensureDaemonUpgraded(appCtx, mode, fastReply)
                    }
                    try { appCtx.stopService(Intent(appCtx, HarmanDspService::class.java)) } catch (_: Throwable) {}
                    _state.value = _state.value.copy(
                        mode = mode,
                        shizukuAlive = true,
                        shizukuGranted = true,
                        attachedSessions = if (mode == HarmanMode.OFF) 0 else 1
                    )
                    return@withLock
                }

                if (mode == HarmanMode.OFF) {
                    try { appCtx.stopService(Intent(appCtx, HarmanDspService::class.java)) } catch (_: Throwable) {}
                    stopIndependentDaemonViaShell(appCtx)
                    return@withLock
                }

                // 2. Daemon not running yet -> connect built-in Shizuku once and launch independent uid=2000 socket daemon!
                refreshShizukuStatus(appCtx)
                if (!VexelEmbeddedShizuku.isReady(appCtx) && VexelEmbeddedShizuku.isPaired(appCtx)) {
                    VexelEmbeddedShizuku.connectAuto(appCtx)
                    refreshShizukuStatus(appCtx)
                }

                val daemonStarted = startIndependentDaemonViaShell(appCtx, mode)
                if (daemonStarted) {
                    try { appCtx.stopService(Intent(appCtx, HarmanDspService::class.java)) } catch (_: Throwable) {}
                    _state.value = _state.value.copy(
                        mode = mode,
                        shizukuAlive = true,
                        shizukuGranted = true,
                        attachedSessions = 1
                    )
                    return@withLock
                }

                // 3. Fallback if Shizuku never paired or Wireless ADB off: Foreground Service in-process
                if (mode == HarmanMode.OFF) {
                    try { appCtx.stopService(Intent(appCtx, HarmanDspService::class.java)) } catch (_: Throwable) {}
                    return@withLock
                }
                try {
                    val svcIntent = Intent(appCtx, HarmanDspService::class.java).apply {
                        putExtra("mode", mode.key)
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        appCtx.startForegroundService(svcIntent)
                    } else {
                        appCtx.startService(svcIntent)
                    }
                } catch (_: Throwable) {
                    activateInternal(appCtx, mode)
                }
            }
        }
    }

    internal fun activateInternal(ctx: Context, mode: HarmanMode) {
        refreshShizukuStatus(ctx)
        releaseAll()
        if (mode == HarmanMode.OFF) return

        // 1. Always attach to global session 0 first (Tier 1 full DP -> Tier 2 lite DP -> Tier 3 Equalizer+Loudness fallback for Vivo Android 16/17 without Shizuku)
        var usedLegacyFallback = false
        try {
            attached[0] = createAndAttach(0, mode)
        } catch (e: Throwable) {
            if (attachLegacyFallback(mode)) {
                usedLegacyFallback = true
            } else {
                VexelErrorReporter.reportError(ctx, "HARMAN_ERR", "DP+Legacy attach failed mode=${mode.key}: ${e.message}", e)
                _state.value = _state.value.copy(
                    mode = HarmanMode.OFF,
                    lastStatus = "Cần bật Shizuku để kích hoạt trên thiết bị này"
                )
                return
            }
        }

        val shizukuOk = _state.value.shizukuGranted
        val isPerSession = mode == HarmanMode.STRONG_BASS && shizukuOk

        _state.value = _state.value.copy(
            mode = mode,
            attachedSessions = if (usedLegacyFallback) 1 else attached.size,
            lastStatus = "Đang bật ${mode.title}"
        )

        // 2. Keep Session 0 alive on OriginOS even without Shizuku + poll per-session if Shizuku reconnects!
        val appCtx = ctx.applicationContext
        val isBassMode = mode == HarmanMode.STRONG_BASS || mode == HarmanMode.STRONG_BASS_BETA
        pollJob = scope.launch {
            var lastReconnectAttemptMs = 0L
            while (isActive) {
                try {
                    if (usedLegacyFallback) {
                        fallbackEq?.let { if (!it.enabled) it.enabled = true }
                        fallbackLoudness?.let { if (!it.enabled) it.enabled = true }
                    } else {
                        val dp0 = attached[0]
                        if (dp0 != null) {
                            if (!dp0.enabled) dp0.setEnabled(true)
                        } else {
                            try { attached[0] = createAndAttach(0, mode) } catch (_: Throwable) {}
                        }
                    }

                    if (isBassMode) {
                        if (!VexelEmbeddedShizuku.isReady(appCtx) && VexelEmbeddedShizuku.isPaired(appCtx)) {
                            val now = SystemClock.elapsedRealtime()
                            if (now - lastReconnectAttemptMs >= 10_000L) {
                                lastReconnectAttemptMs = now
                                VexelEmbeddedShizuku.connectAuto(appCtx)
                                refreshShizukuStatus(appCtx)
                            }
                        }

                        if (_state.value.shizukuGranted || VexelEmbeddedShizuku.isReady(appCtx)) {
                            val live = findMusicSessionsViaShizuku(appCtx)
                            for (sid in live) {
                                if (!attached.containsKey(sid)) {
                                    try {
                                        attached[sid] = createAndAttach(sid, mode)
                                    } catch (_: Throwable) {}
                                }
                            }
                            val existing = attached.keys.toList()
                            for (sid in existing) {
                                if (sid != 0 && sid !in live) {
                                    attached.remove(sid)?.let { dp ->
                                        try { dp.setEnabled(false); dp.release() } catch (_: Throwable) {}
                                    }
                                }
                            }
                            _state.value = _state.value.copy(
                                attachedSessions = attached.size,
                                shizukuAlive = true,
                                shizukuGranted = true
                            )
                        }
                    }
                } catch (_: Throwable) {}
                delay(1200L)
            }
        }
    }

    internal fun scheduleRestart(ctx: Context, delayMs: Long = 450L) {
        try {
            val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val itn = Intent(ctx, HarmanBootReceiver::class.java).apply {
                action = HarmanBootReceiver.ACTION_RESTART_DSP
            }
            val pi = PendingIntent.getBroadcast(
                ctx,
                9401,
                itn,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val triggerAt = SystemClock.elapsedRealtime() + delayMs
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
            } else {
                am.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
            }
        } catch (_: Throwable) {}
    }
}

class HarmanDspService : Service() {
    companion object {
        private const val CH_ID = "vexel_harman_dsp"
        private const val NOTIF_ID = 9400
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val mode = HarmanMode.fromKey(intent?.getStringExtra("mode")).takeIf { it != HarmanMode.OFF }
            ?: HarmanPrefs.getMode(this)

        // ALWAYS call startForeground() first to satisfy Android's startForegroundService() contract even when mode == OFF!
        val notif = buildNotification(if (mode == HarmanMode.OFF) HarmanMode.SMOOTH else mode)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(NOTIF_ID, notif)
            }
        } catch (_: Throwable) {
            // Android 14-17 blocks FGS start in some background states: stopSelf immediately
            if (mode != HarmanMode.OFF) {
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    HarmanKardonEngine.activateInternal(applicationContext, mode)
                }
            }
            stopSelf()
            return START_NOT_STICKY
        }

        if (mode == HarmanMode.OFF) {
            HarmanKardonEngine.releaseAll()
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                } else {
                    @Suppress("DEPRECATION")
                    stopForeground(true)
                }
            } catch (_: Throwable) {}
            stopSelf()
            return START_NOT_STICKY
        }

        val appCtx = applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            HarmanKardonEngine.activateInternal(appCtx, mode)
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // User swiped Vexel away from Recents: keep Harman Kardon alive & self-revive if OS kills process!
        if (HarmanPrefs.getMode(this) != HarmanMode.OFF) {
            HarmanKardonEngine.scheduleRestart(this, 400L)
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        val wanted = HarmanPrefs.getMode(this)
        if (wanted == HarmanMode.OFF) {
            HarmanKardonEngine.releaseAll()
        } else {
            // Killed by OS while still enabled -> revive immediately so effect is never lost!
            HarmanKardonEngine.scheduleRestart(this, 500L)
        }
        super.onDestroy()
    }

    private fun buildNotification(mode: HarmanMode): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CH_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CH_ID, "Chỉnh âm Harman Kardon", NotificationManager.IMPORTANCE_LOW).apply {
                        setShowBadge(false)
                    }
                )
            }
        }
        val pi = PendingIntent.getActivity(
            this,
            0,
            Intent(this, VexelComposeActivity::class.java).apply { addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP) },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CH_ID)
            .setSmallIcon(R.drawable.ic_notif_vexel)
            .setContentTitle("Vexel · Chỉnh âm Harman Kardon")
            .setContentText("Đang chạy ngầm: ${mode.title}")
            .setContentIntent(pi)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }
}

class HarmanBootReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_RESTART_DSP = "com.vexel.harman.RESTART_DSP"
    }

    override fun onReceive(context: Context, intent: Intent?) {
        val act = intent?.action ?: return
        val isRestart = act == ACTION_RESTART_DSP
        val isBoot = act == Intent.ACTION_BOOT_COMPLETED ||
            act == Intent.ACTION_LOCKED_BOOT_COMPLETED ||
            act == "android.intent.action.QUICKBOOT_POWERON" ||
            act == "com.htc.intent.action.QUICKBOOT_POWERON" ||
            act == Intent.ACTION_MY_PACKAGE_REPLACED

        if (!isRestart && !isBoot) return
        if (isBoot && !HarmanPrefs.isAutoBoot(context)) return

        val appCtx = context.applicationContext
        val savedMode = HarmanPrefs.getMode(appCtx)
        if (savedMode == HarmanMode.OFF) return

        // Use goAsync() so Android does not kill the boot broadcast before DSP attaches!
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                // 1. Immediately attach Session 0 DSP in-process (works even when Android 15 blocks mediaPlayback FGS on BOOT_COMPLETED and before Wireless ADB is re-enabled!)
                HarmanKardonEngine.activateInternal(appCtx, savedMode)

                // 2. Start foreground service ONLY on Android <= 14 (Android 15+ blocks mediaPlayback FGS from background/boot)
                if (Build.VERSION.SDK_INT < 35) {
                    try {
                        val svcIntent = Intent(appCtx, HarmanDspService::class.java).apply {
                            putExtra("mode", savedMode.key)
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            appCtx.startForegroundService(svcIntent)
                        } else {
                            appCtx.startService(svcIntent)
                        }
                    } catch (_: Throwable) {}
                }

                // 3. If Wireless Debugging / Shizuku happens to be ready, upgrade to independent shell daemon too
                if (VexelEmbeddedShizuku.isPaired(appCtx)) {
                    VexelEmbeddedShizuku.connectAuto(appCtx)
                    if (VexelEmbeddedShizuku.isReady(appCtx)) {
                        HarmanKardonEngine.applyMode(appCtx, savedMode)
                    }
                }
            } catch (_: Throwable) {
            } finally {
                try { pending.finish() } catch (_: Throwable) {}
            }
        }
    }
}
