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
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.douyin.downloader.R
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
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
import java.util.concurrent.atomic.AtomicBoolean
import java.util.regex.Pattern

enum class HarmanMode(val key: String, val title: String) {
    OFF("off", "Tắt"),
    SMOOTH("smooth", "Cân bằng"),
    STRONG_BASS("prev", "JBL"),
    STRONG_BASS_BETA("beta", "BOSE"),
    MI10S_HARMAN("mi10s", "Harman Kardon");

    companion object {
        fun fromKey(k: String?): HarmanMode = entries.firstOrNull { it.key.equals(k, true) } ?: OFF
    }
}

data class HarmanDspState(
    val mode: HarmanMode = HarmanMode.OFF,
    val shizukuInstalled: Boolean = false,
    val shizukuAlive: Boolean = false,
    val shizukuGranted: Boolean = false,
    val runningAsRoot: Boolean = false,
    val keepAliveNotifEnabled: Boolean = false,
    val keepAliveBound: Boolean = false,
    val batteryUnrestricted: Boolean = false,
    val attachedSessions: Int = 0,
    val autoBoot: Boolean = true,
    val isCustomTuning: Boolean = false,
    val tuningTab: Int = 0,
    val bassOffset: Float = 0f,
    val vocalOffset: Float = 0f,
    val trebleOffset: Float = 0f,
    val bandOffsets: List<Float> = HarmanEqSpec.ZERO_BANDS,
    val preampOffset: Float = 0f,
    val balanceDb: Float = 0f,
    val xyX: Float = 0.5f,
    val xyY: Float = 0.5f,
    val visualizerEnabled: Boolean = false,
    val dynamicLoudness: Boolean = false,
    val autoDeviceProfile: Boolean = false,
    val activeDeviceKey: String = HarmanEqSpec.DEFAULT_SPEAKER_PROFILE.key,
    val activeDeviceLabel: String = HarmanEqSpec.DEFAULT_SPEAKER_PROFILE.label,
    val volumePct: Int = 50,
    val userPresets: List<HarmanEqPreset> = emptyList(),
    val mi10sScenario: Mi10sScenario = Mi10sScenario.SMART,
    val mi10sResolvedScenario: Mi10sScenario = Mi10sScenario.MUSIC,
    val mi10sDetectedApp: String = "",
    val mi10sMms0Enabled: Boolean = true,
    val mi10sMaxBassBoost: Boolean = false,
    val mi10sEarCompen: Mi10sEarCompen = Mi10sEarCompen.OFF,
    val mi10sEq7Bands: List<Float> = Mi10sHarmanSpec.ZERO_EQ7,
    val lastStatus: String = "Đang tắt (Âm gốc)"
)

object HarmanPrefs {
    private const val PREF = "vexel_harman_dsp"
    private const val KEY_USER_PRESETS = "user_eq_presets_v1"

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
    fun getTuningTab(ctx: Context, mode: HarmanMode): Int =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getInt("tune_tab_${mode.key}", 0).coerceIn(0, 2)
    fun setTuningTab(ctx: Context, mode: HarmanMode, tab: Int) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putInt("tune_tab_${mode.key}", tab.coerceIn(0, 2)).apply()
    fun getBassOffset(ctx: Context, mode: HarmanMode): Float =
        HarmanEqSpec.clampBand(ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getFloat("bass_${mode.key}", 0f))
    fun setBassOffset(ctx: Context, mode: HarmanMode, v: Float) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putFloat("bass_${mode.key}", HarmanEqSpec.clampBand(v)).apply()
    fun getVocalOffset(ctx: Context, mode: HarmanMode): Float =
        HarmanEqSpec.clampBand(ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getFloat("vocal_${mode.key}", 0f))
    fun setVocalOffset(ctx: Context, mode: HarmanMode, v: Float) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putFloat("vocal_${mode.key}", HarmanEqSpec.clampBand(v)).apply()
    fun getTrebleOffset(ctx: Context, mode: HarmanMode): Float =
        HarmanEqSpec.clampBand(ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getFloat("treble_${mode.key}", 0f))
    fun setTrebleOffset(ctx: Context, mode: HarmanMode, v: Float) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putFloat("treble_${mode.key}", HarmanEqSpec.clampBand(v)).apply()
    fun getPreampOffset(ctx: Context, mode: HarmanMode): Float =
        HarmanEqSpec.clampPreamp(ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getFloat("preamp_${mode.key}", 0f))
    fun setPreampOffset(ctx: Context, mode: HarmanMode, v: Float) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putFloat("preamp_${mode.key}", HarmanEqSpec.clampPreamp(v)).apply()
    fun getBalanceDb(ctx: Context, mode: HarmanMode): Float =
        HarmanEqSpec.clampBalance(ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getFloat("balance_${mode.key}", 0f))
    fun setBalanceDb(ctx: Context, mode: HarmanMode, v: Float) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putFloat("balance_${mode.key}", HarmanEqSpec.clampBalance(v)).apply()
    fun getXyX(ctx: Context, mode: HarmanMode): Float =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getFloat("xy_x_${mode.key}", 0.5f).coerceIn(0f, 1f)
    fun getXyY(ctx: Context, mode: HarmanMode): Float =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getFloat("xy_y_${mode.key}", 0.5f).coerceIn(0f, 1f)
    fun setXyMood(ctx: Context, mode: HarmanMode, x: Float, y: Float) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putFloat("xy_x_${mode.key}", x.coerceIn(0f, 1f))
            .putFloat("xy_y_${mode.key}", y.coerceIn(0f, 1f))
            .apply()
    fun isVisualizerEnabled(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean("live_visualizer", false)
    fun setVisualizerEnabled(ctx: Context, v: Boolean) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean("live_visualizer", v).apply()
    fun isDynamicLoudness(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean("dynamic_loudness", false)
    fun setDynamicLoudness(ctx: Context, v: Boolean) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean("dynamic_loudness", v).apply()
    fun isAutoDeviceProfile(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean("auto_device_profile", false)
    fun setAutoDeviceProfile(ctx: Context, v: Boolean) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean("auto_device_profile", v).apply()
    fun getDeviceMode(ctx: Context, deviceKey: String, isSpeaker: Boolean): HarmanMode {
        val prefs = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val safeKey = "dev_mode_" + deviceKey.replace("[^a-zA-Z0-9_-]".toRegex(), "_").take(48)
        val saved = prefs.getString(safeKey, null)
        return if (saved != null) HarmanMode.fromKey(saved) else if (isSpeaker) getMode(ctx) else HarmanMode.OFF
    }
    fun setDeviceMode(ctx: Context, deviceKey: String, mode: HarmanMode) {
        val safeKey = "dev_mode_" + deviceKey.replace("[^a-zA-Z0-9_-]".toRegex(), "_").take(48)
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString(safeKey, mode.key).apply()
    }

    fun getBandOffsets(ctx: Context, mode: HarmanMode): List<Float> {
        val prefs = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val raw = prefs.getString("bands_${mode.key}", null)
        if (!raw.isNullOrBlank()) {
            return HarmanEqSpec.parseBands(raw)
        }
        val legacyB = prefs.getFloat("bass_${mode.key}", 0f)
        val legacyV = prefs.getFloat("vocal_${mode.key}", 0f)
        val legacyT = prefs.getFloat("treble_${mode.key}", 0f)
        if (legacyB == 0f && legacyV == 0f && legacyT == 0f) {
            return HarmanEqSpec.ZERO_BANDS
        }
        val migrated = HarmanEqSpec.quickTo10Bands(legacyB, legacyV, legacyT).toList()
        setBandOffsets(ctx, mode, migrated)
        return migrated
    }

    fun setBandOffsets(ctx: Context, mode: HarmanMode, bands: List<Float>) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit()
            .putString("bands_${mode.key}", HarmanEqSpec.serializeBands(bands))
            .apply()
    }

    fun getUserPresets(ctx: Context): List<HarmanEqPreset> {
        val raw = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY_USER_PRESETS, null)
        return HarmanEqSpec.parseUserPresets(raw)
    }

    fun saveUserPreset(ctx: Context, name: String, bands: List<Float>, preamp: Float): List<HarmanEqPreset> {
        val cleanName = name.trim().take(24)
        if (cleanName.isEmpty()) return getUserPresets(ctx)
        val current = getUserPresets(ctx).toMutableList()
        val existingIdx = current.indexOfFirst { it.name.equals(cleanName, ignoreCase = true) }
        val entry = HarmanEqPreset(
            id = if (existingIdx >= 0) current[existingIdx].id else "u_${System.currentTimeMillis()}",
            name = cleanName,
            bandOffsets = HarmanEqSpec.normalizeBands(bands),
            preampOffset = HarmanEqSpec.clampPreamp(preamp),
            isBuiltIn = false
        )
        if (existingIdx >= 0) {
            current[existingIdx] = entry
        } else {
            if (current.size >= HarmanEqSpec.MAX_USER_PRESETS) {
                current.removeAt(0)
            }
            current.add(entry)
        }
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_USER_PRESETS, HarmanEqSpec.serializeUserPresets(current))
            .apply()
        return current
    }

    fun deleteUserPreset(ctx: Context, id: String): List<HarmanEqPreset> {
        val current = getUserPresets(ctx).filterNot { it.id == id }
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_USER_PRESETS, HarmanEqSpec.serializeUserPresets(current))
            .apply()
        return current
    }

    fun getMi10sScenario(ctx: Context): Mi10sScenario =
        Mi10sScenario.fromKey(ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString("mi10s_scenario", "smart"))
    fun setMi10sScenario(ctx: Context, s: Mi10sScenario) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString("mi10s_scenario", s.key).apply()
    fun isMi10sMms0Enabled(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean("mi10s_mms0", true)
    fun setMi10sMms0Enabled(ctx: Context, v: Boolean) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean("mi10s_mms0", v).apply()
    fun isMi10sMaxBassBoost(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean("mi10s_max_bass", false)
    fun setMi10sMaxBassBoost(ctx: Context, v: Boolean) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean("mi10s_max_bass", v).apply()
    fun getMi10sEarCompen(ctx: Context): Mi10sEarCompen =
        Mi10sEarCompen.fromKey(ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString("mi10s_ear_compen", "off"))
    fun setMi10sEarCompen(ctx: Context, e: Mi10sEarCompen) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString("mi10s_ear_compen", e.key).apply()
    fun getMi10sEq7Bands(ctx: Context): List<Float> =
        Mi10sHarmanSpec.parseEq7(ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString("mi10s_eq7", null))
    fun setMi10sEq7Bands(ctx: Context, bands7: List<Float>) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString("mi10s_eq7", Mi10sHarmanSpec.serializeEq7(bands7)).apply()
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
    private var prefsSaveJob: Job? = null

    private data class TuneRequest(
        val mode: HarmanMode,
        val bands: List<Float>,
        val preamp: Float,
        val balance: Float
    )

    private val tuneChannel = Channel<TuneRequest>(Channel.CONFLATED)

    init {
        scope.launch {
            for (req in tuneChannel) {
                val reply = if (req.mode == HarmanMode.MI10S_HARMAN) {
                    sendDaemonCommand(buildMi10sSocketCommand(_state.value))
                } else {
                    val csv = HarmanEqSpec.serializeBands(req.bands)
                    sendDaemonCommand("TUNE10:$csv|${req.preamp}|${req.balance}")
                }
                if (reply == null || !reply.startsWith("OK:")) {
                    for ((sid, dp) in attached) {
                        try {
                            applyInProcessParams(dp, sid, req.mode, inProcDpLiteMode)
                        } catch (_: Throwable) {}
                    }
                    fallbackEq?.let { eq ->
                        try { applyLegacyEqBands(eq, req.mode, 0) } catch (_: Throwable) {}
                    }
                } else {
                    parseSmartStatusFromReply(reply)
                }
            }
        }
    }

    @Volatile
    private var inProcDpLiteMode: Boolean = false
    @Volatile
    private var inProcMbcBandCount: Int = 5
    @Volatile
    private var inProcReapplyToggle: Boolean = false
    private val playbackWatcherRegistered = AtomicBoolean(false)
    private var playbackReapplyJob: Job? = null
    @Volatile
    private var lastMediaCount: Int = 0
    @Volatile
    private var lastMediaPiids: Set<Int> = emptySet()
    private val PIID_PATTERN = Pattern.compile("piid:(\\d+)")

    private val TRACK_LINE = Pattern.compile(
        "^\\s*(?:[A-Z]\\s+)?\\d+\\s+(?:yes|no)\\s+\\d+/\\s*\\d+\\s+(\\d+)\\s+\\d+\\s+[A-Z]\\s+0x[0-9a-fA-F]+\\s+[0-9a-fA-F]+\\s+[0-9a-fA-F]+\\s+\\d+\\s+(\\d+)\\s+"
    )

    // Synced with HarmanDaemonMain V1660 single-layer Session 0 curves
    // JBL Charge/Flip V-Shape punchy bass + clear vocal + sparkling treble
    val PREV_GAINS = floatArrayOf(3.0f, 10.2f, 8.0f, 2.2f, -1.8f, 1.8f, 2.8f, 2.4f, 4.2f, 3.2f)
    // BOSE SoundLink deep warm sub-bass with slightly recessed mid/vocal
    val BETA_GAINS = floatArrayOf(8.5f, 14.5f, 13.0f, 7.2f, -0.5f, -2.2f, -1.8f, -1.5f, 0.2f, 0.0f)
    val SMOOTH_GAINS = floatArrayOf(1.5f, 5.5f, 5.5f, 2.0f, -1.0f, 0.0f, 1.2f, 1.0f, 2.5f, 2.0f)
    private val PER_SESSION_GAINS = floatArrayOf(0.0f, 3.5f, 3.0f, 1.5f, 0.0f, 0.5f, 0.8f, 0.3f, 0.8f, 0.5f)
    private val PER_SESSION_BETA_GAINS = floatArrayOf(3.2f, 4.4f, 3.5f, 1.8f, 0.0f, -0.5f, -0.2f, -0.5f, 0.0f, 0.0f)
    val OFF_GAINS = FloatArray(10) { 0f }

    private fun computeEffectiveDspBandsAndPreamp(
        mode: HarmanMode,
        isCustom: Boolean,
        userBands: List<Float>,
        userPreamp: Float,
        dynamicLoudness: Boolean,
        volPct: Int
    ): Pair<List<Float>, Float> {
        if (mode == HarmanMode.OFF) return HarmanEqSpec.ZERO_BANDS to 0f
        val baseUserBands = if (isCustom) userBands else HarmanEqSpec.ZERO_BANDS
        val baseUserPreamp = if (isCustom) userPreamp else 0f
        if (!dynamicLoudness) return baseUserBands to baseUserPreamp
        val (dynBands, dynPreamp) = HarmanEqSpec.computeDynamicLoudnessAdjustment(volPct, mode)
        val mergedBands = List(HarmanEqSpec.BAND_COUNT) { i ->
            (baseUserBands.getOrElse(i) { 0f } + dynBands[i]).coerceIn(-8f, 8f)
        }
        val mergedPreamp = (baseUserPreamp + dynPreamp).coerceIn(-4f, 4f)
        return mergedBands to mergedPreamp
    }

    fun getEffectiveGains(
        mode: HarmanMode,
        isCustom: Boolean,
        bandOffsets: List<Float>,
        isGlobal: Boolean = true,
        dynamicLoudness: Boolean = false,
        volumePct: Int = 50
    ): FloatArray {
        if (mode == HarmanMode.MI10S_HARMAN) {
            val st = _state.value
            val effScenario = if (st.mi10sScenario == Mi10sScenario.SMART) st.mi10sResolvedScenario else st.mi10sScenario
            val full = Mi10sHarmanSpec.computeMi10s10BandGains(
                effectiveScenario = effScenario,
                volPct = volumePct,
                mms0Enabled = st.mi10sMms0Enabled,
                maxBassBoost = st.mi10sMaxBassBoost,
                eq7Bands = st.mi10sEq7Bands,
                earCompen = st.mi10sEarCompen
            )
            return if (isGlobal) full else FloatArray(full.size) { i -> (full[i] * 0.35f).coerceIn(-6f, 6f) }
        }
        val base = when {
            mode == HarmanMode.OFF -> OFF_GAINS
            !isGlobal && mode == HarmanMode.STRONG_BASS_BETA -> PER_SESSION_BETA_GAINS
            !isGlobal -> PER_SESSION_GAINS
            mode == HarmanMode.STRONG_BASS_BETA -> BETA_GAINS
            mode == HarmanMode.STRONG_BASS -> PREV_GAINS
            else -> SMOOTH_GAINS
        }
        if (mode == HarmanMode.OFF) return base
        val (effOffsets, _) = computeEffectiveDspBandsAndPreamp(
            mode = mode,
            isCustom = isCustom,
            userBands = bandOffsets,
            userPreamp = 0f,
            dynamicLoudness = dynamicLoudness && isGlobal,
            volPct = volumePct
        )
        if (!isCustom && !dynamicLoudness) return base
        val scale = if (isGlobal) 1.0f else 0.35f
        val out = base.copyOf()
        for (i in out.indices) {
            val offset = effOffsets.getOrElse(i) { 0f }.coerceIn(-8f, 8f)
            out[i] = (out[i] + offset * scale).coerceIn(-12f, 15f)
        }
        return out
    }

    fun isInProcessAttached(): Boolean = attached.containsKey(0) || fallbackEq != null

    fun getDiagSnapshot(): String {
        val dp0 = attached[0]
        val fbEq = fallbackEq
        val fbLe = fallbackLoudness
        val s = _state.value
        val dp0En = try { dp0?.enabled } catch (_: Throwable) { null }
        val dp0Ctrl = try { dp0?.hasControl() } catch (_: Throwable) { null }
        val dp0Id = try { dp0?.id } catch (_: Throwable) { null }
        val eqEn = try { fbEq?.enabled } catch (_: Throwable) { null }
        val eqCtrl = try { fbEq?.hasControl() } catch (_: Throwable) { null }
        val leEn = try { fbLe?.enabled } catch (_: Throwable) { null }
        return "mode=${s.mode.key} dp0=(id=$dp0Id,en=$dp0En,ctrl=$dp0Ctrl) fbEq=(en=$eqEn,ctrl=$eqCtrl) fbLe=$leEn shizuku=(alive=${s.shizukuAlive},grant=${s.shizukuGranted}) keepAlive=(notif=${s.keepAliveNotifEnabled},bound=${s.keepAliveBound},batt=${s.batteryUnrestricted})"
    }

    fun sendDaemonCommandMulti(cmd: String, timeoutMs: Int = 3500): String? {
        return try {
            Socket().use { sock ->
                sock.connect(InetSocketAddress("127.0.0.1", HarmanDaemonMain.CTRL_PORT), 400)
                sock.soTimeout = timeoutMs
                sock.getOutputStream().write("$cmd\n".toByteArray())
                sock.getOutputStream().flush()
                val br = BufferedReader(InputStreamReader(sock.getInputStream()))
                val sb = StringBuilder()
                while (true) {
                    val line = br.readLine() ?: break
                    if (line == "END_DIAG") break
                    sb.appendLine(line)
                }
                sb.toString().trim()
            }
        } catch (_: Throwable) {
            null
        }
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
        val pingReply = sendDaemonCommand("PING")
        val daemonAlive = pingReply?.startsWith("OK:") == true
        val daemonIsRoot = daemonAlive && pingReply!!.trim().split(":").getOrNull(6) == "0"
        if (daemonIsRoot) {
            VexelEmbeddedShizuku.markRootRunningFromDaemon()
        }
        val rootActive = VexelEmbeddedShizuku.isRootActive() || daemonIsRoot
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
            runningAsRoot = rootActive,
            keepAliveNotifEnabled = VexelKeepAliveHelper.isNotificationListenerEnabled(ctx),
            keepAliveBound = VexelAudioKeepAliveService.isBound.value,
            batteryUnrestricted = VexelKeepAliveHelper.isBatteryUnrestricted(ctx),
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

    private fun buildMbcForMode(mode: HarmanMode, bandCount: Int, effEps: Float): DynamicsProcessing.Mbc {
        val curState = _state.value
        val isSmooth = mode == HarmanMode.SMOOTH
        val isBeta = mode == HarmanMode.STRONG_BASS_BETA
        val isMi10s = mode == HarmanMode.MI10S_HARMAN
        val m = DynamicsProcessing.Mbc(true, true, bandCount)
        if (bandCount >= 5) {
            when {
                isMi10s -> {
                    val effScenario = if (curState.mi10sScenario == Mi10sScenario.SMART) curState.mi10sResolvedScenario else curState.mi10sScenario
                    val specs = Mi10sHarmanSpec.computeMi10sMbc5Bands(effScenario, curState.mi10sMaxBassBoost, effEps)
                    for (i in 0 until 5) {
                        val s = specs[i]
                        m.setBand(i, DynamicsProcessing.MbcBand(true, s.cutoffHz, s.attackMs, s.releaseMs, s.ratio, s.thresholdDb, s.kneeWidthDb, s.noiseGateDb, s.expanderRatio, s.preGainDb, s.postGainDb))
                    }
                }
                isSmooth -> {
                    m.setBand(0, DynamicsProcessing.MbcBand(true, 160f, 35f, 140f, 1.3f, -14f, 6f, -65f, 1.0f, 0.3f, 1.0f + effEps))
                    m.setBand(1, DynamicsProcessing.MbcBand(true, 320f, 35f, 140f, 1.3f, -14f, 6f, -65f, 1.0f, 0.3f, 1.0f + effEps))
                    m.setBand(2, DynamicsProcessing.MbcBand(true, 1500f, 25f, 140f, 1.2f, -12f, 6f, -65f, 1.0f, 0.0f, 0.0f + effEps))
                    m.setBand(3, DynamicsProcessing.MbcBand(true, 3500f, 25f, 140f, 1.2f, -12f, 6f, -65f, 1.0f, 0.0f, 0.0f + effEps))
                    m.setBand(4, DynamicsProcessing.MbcBand(true, 20000f, 15f, 120f, 1.2f, -14f, 6f, -65f, 1.0f, 0.0f, 0.3f + effEps))
                }
                isBeta -> {
                    m.setBand(0, DynamicsProcessing.MbcBand(true, 200f, 12f, 70f, 1.5f, -14f, 6f, -90f, 1.0f, 1.4f, 3.5f + effEps))
                    m.setBand(1, DynamicsProcessing.MbcBand(true, 480f, 12f, 70f, 1.5f, -14f, 6f, -90f, 1.0f, 1.4f, 3.5f + effEps))
                    m.setBand(2, DynamicsProcessing.MbcBand(true, 1600f, 10f, 65f, 1.5f, -14f, 6f, -90f, 1.0f, 1.4f, 2.8f + effEps))
                    m.setBand(3, DynamicsProcessing.MbcBand(true, 3200f, 10f, 65f, 1.5f, -14f, 6f, -90f, 1.0f, 1.4f, 2.8f + effEps))
                    m.setBand(4, DynamicsProcessing.MbcBand(true, 20000f, 8f, 60f, 1.4f, -14f, 6f, -90f, 1.0f, 1.2f, 2.0f + effEps))
                }
                else -> {
                    // JBL Charge/Flip fast punchy 5-band MBC (tight kick + crisp vocal/treble energy)
                    m.setBand(0, DynamicsProcessing.MbcBand(true, 200f, 8f, 55f, 1.6f, -14f, 6f, -90f, 1.0f, 1.4f, 3.6f + effEps))
                    m.setBand(1, DynamicsProcessing.MbcBand(true, 450f, 10f, 55f, 1.6f, -14f, 6f, -90f, 1.0f, 1.3f, 3.2f + effEps))
                    m.setBand(2, DynamicsProcessing.MbcBand(true, 1600f, 10f, 60f, 1.4f, -14f, 6f, -90f, 1.0f, 1.1f, 2.8f + effEps))
                    m.setBand(3, DynamicsProcessing.MbcBand(true, 3400f, 8f, 55f, 1.4f, -14f, 6f, -90f, 1.0f, 1.2f, 3.0f + effEps))
                    m.setBand(4, DynamicsProcessing.MbcBand(true, 20000f, 8f, 55f, 1.4f, -14f, 6f, -90f, 1.0f, 1.2f, 2.6f + effEps))
                }
            }
        } else {
            when {
                isMi10s -> {
                    val effScenario = if (curState.mi10sScenario == Mi10sScenario.SMART) curState.mi10sResolvedScenario else curState.mi10sScenario
                    if (effScenario == Mi10sScenario.VOICE) {
                        m.setBand(0, DynamicsProcessing.MbcBand(true, 250f, 12f, 80f, 1.4f, -14f, 6f, -90f, 1.0f, 0.0f, -0.8f + effEps))
                        m.setBand(1, DynamicsProcessing.MbcBand(true, 5000f, 10f, 100f, 2.2f, -12f, 6f, -90f, 1.0f, 0.8f, 3.6f + effEps))
                        m.setBand(2, DynamicsProcessing.MbcBand(true, 18000f, 10f, 60f, 1.5f, -12f, 6f, -90f, 1.0f, 0.0f, 0.8f + effEps))
                    } else {
                        val bGain = if (curState.mi10sMaxBassBoost) 4.6f else 3.0f
                        val mGain = if (curState.mi10sMaxBassBoost) 3.8f else 2.3f
                        val tGain = if (curState.mi10sMaxBassBoost) 3.8f else 2.1f
                        m.setBand(0, DynamicsProcessing.MbcBand(true, 250f, 10f, 50f, 2.0f, -12f, 6f, -90f, 1.0f, 0.4f, bGain + effEps))
                        m.setBand(1, DynamicsProcessing.MbcBand(true, 3000f, 10f, 50f, 2.0f, -16f, 6f, -90f, 1.0f, 0.4f, mGain + effEps))
                        m.setBand(2, DynamicsProcessing.MbcBand(true, 18000f, 10f, 50f, 2.0f, -12f, 6f, -90f, 1.0f, 0.4f, tGain + effEps))
                    }
                }
                isSmooth -> {
                    m.setBand(0, DynamicsProcessing.MbcBand(true, 280f, 35f, 140f, 1.3f, -14f, 6f, -65f, 1.0f, 0.3f, 1.0f + effEps))
                    m.setBand(1, DynamicsProcessing.MbcBand(true, 3500f, 25f, 140f, 1.2f, -12f, 6f, -65f, 1.0f, 0.0f, 0.0f + effEps))
                    m.setBand(2, DynamicsProcessing.MbcBand(true, 20000f, 15f, 120f, 1.2f, -14f, 6f, -65f, 1.0f, 0.0f, 0.3f + effEps))
                }
                isBeta -> {
                    m.setBand(0, DynamicsProcessing.MbcBand(true, 480f, 12f, 70f, 1.5f, -14f, 6f, -90f, 1.0f, 1.4f, 3.5f + effEps))
                    m.setBand(1, DynamicsProcessing.MbcBand(true, 3200f, 10f, 65f, 1.5f, -14f, 6f, -90f, 1.0f, 1.4f, 2.8f + effEps))
                    m.setBand(2, DynamicsProcessing.MbcBand(true, 20000f, 8f, 60f, 1.4f, -14f, 6f, -90f, 1.0f, 1.2f, 2.0f + effEps))
                }
                else -> {
                    m.setBand(0, DynamicsProcessing.MbcBand(true, 420f, 12f, 70f, 1.5f, -14f, 6f, -90f, 1.0f, 1.5f, 3.5f + effEps))
                    m.setBand(1, DynamicsProcessing.MbcBand(true, 3200f, 10f, 65f, 1.5f, -14f, 6f, -90f, 1.0f, 1.5f, 3.2f + effEps))
                    m.setBand(2, DynamicsProcessing.MbcBand(true, 20000f, 8f, 60f, 1.4f, -14f, 6f, -90f, 1.0f, 1.2f, 2.4f + effEps))
                }
            }
        }
        return m
    }

    private fun buildLimiterForMode(mode: HarmanMode, effEps: Float): DynamicsProcessing.Limiter {
        val curState = _state.value
        return when (mode) {
            HarmanMode.MI10S_HARMAN -> {
                val effScenario = if (curState.mi10sScenario == Mi10sScenario.SMART) curState.mi10sResolvedScenario else curState.mi10sScenario
                val spec = Mi10sHarmanSpec.computeMi10sLimiter(effScenario, effEps)
                DynamicsProcessing.Limiter(true, true, 0, spec.attackMs, spec.releaseMs, spec.ratio, spec.thresholdDb, spec.postGainDb)
            }
            HarmanMode.SMOOTH -> DynamicsProcessing.Limiter(true, true, 0, 2.0f, 80.0f, 8.0f, -0.5f, 0.0f + effEps)
            HarmanMode.STRONG_BASS_BETA -> DynamicsProcessing.Limiter(true, true, 0, 1.0f, 45.0f, 14.0f, -4.0f, 3.0f + effEps)
            else -> DynamicsProcessing.Limiter(true, true, 0, 1.5f, 45.0f, 10.0f, -4.0f, 4.0f + effEps)
        }
    }

    private fun applyInProcessParams(dp: DynamicsProcessing, sessionId: Int, mode: HarmanMode, isLite: Boolean, eps: Float = 0f) {
        val isBeta = mode == HarmanMode.STRONG_BASS_BETA
        val isSmooth = mode == HarmanMode.SMOOTH
        val isMi10s = mode == HarmanMode.MI10S_HARMAN
        val isGlobal = sessionId == 0
        val effEps = if (mode == HarmanMode.OFF) 0f else eps
        val eqCutoffs = HarmanEqSpec.BAND_FREQS_HZ
        val curState = _state.value
        val eqGains = getEffectiveGains(
            mode = mode,
            isCustom = curState.isCustomTuning,
            bandOffsets = curState.bandOffsets,
            isGlobal = isGlobal,
            dynamicLoudness = curState.dynamicLoudness,
            volumePct = curState.volumePct
        )
        val (_, preampOff) = computeEffectiveDspBandsAndPreamp(
            mode = mode,
            isCustom = curState.isCustomTuning,
            userBands = curState.bandOffsets,
            userPreamp = curState.preampOffset,
            dynamicLoudness = curState.dynamicLoudness && isGlobal,
            volPct = curState.volumePct
        )

        val preEq = DynamicsProcessing.Eq(true, true, eqCutoffs.size)
        for (i in eqCutoffs.indices) {
            val g = if (effEps != 0f) (eqGains[i] + effEps).coerceIn(-12f, 15f) else eqGains[i]
            preEq.setBand(i, DynamicsProcessing.EqBand(true, eqCutoffs[i], g))
        }
        val baseInputGain = when {
            !isGlobal -> 2.2f
            isMi10s -> {
                val effScenario = if (curState.mi10sScenario == Mi10sScenario.SMART) curState.mi10sResolvedScenario else curState.mi10sScenario
                Mi10sHarmanSpec.computeMi10sInputGainDb(effScenario, curState.volumePct, curState.mi10sMms0Enabled, curState.mi10sMaxBassBoost)
            }
            isSmooth -> (0.5f + preampOff).coerceIn(-6f, 10f)
            isBeta -> (4.4f + preampOff).coerceIn(-6f, 10f)
            else -> (5.5f + preampOff).coerceIn(-6f, 10f)
        }
        val effectiveInputGain = if (isLite) baseInputGain.coerceIn(-4f, 4.5f) else baseInputGain
        val bal = if (isGlobal && !isMi10s && curState.isCustomTuning && mode != HarmanMode.OFF) curState.balanceDb.coerceIn(-6f, 6f) else 0f
        if (kotlin.math.abs(bal) >= 0.05f) {
            val leftGain = if (bal > 0f) (effectiveInputGain - bal).coerceIn(-12f, 10f) else effectiveInputGain
            val rightGain = if (bal < 0f) (effectiveInputGain + bal).coerceIn(-12f, 10f) else effectiveInputGain
            try {
                dp.setInputGainbyChannel(0, leftGain + effEps)
                dp.setInputGainbyChannel(1, rightGain + effEps)
            } catch (_: Throwable) {
                dp.setInputGainAllChannelsTo(effectiveInputGain + effEps)
            }
        } else {
            dp.setInputGainAllChannelsTo(effectiveInputGain + effEps)
        }
        dp.setPreEqAllChannelsTo(preEq)

        if (isGlobal && !isLite) {
            dp.setMbcAllChannelsTo(buildMbcForMode(mode, inProcMbcBandCount, effEps))
            dp.setLimiterAllChannelsTo(buildLimiterForMode(mode, effEps))
        }
    }

    private fun createAndAttach(sessionId: Int, mode: HarmanMode): DynamicsProcessing {
        val isGlobal = sessionId == 0
        val eqCutoffs = HarmanEqSpec.BAND_FREQS_HZ
        val curState = _state.value
        val eqGains = getEffectiveGains(mode, curState.isCustomTuning, curState.bandOffsets, isGlobal, curState.dynamicLoudness, curState.volumePct)

        val preEq = DynamicsProcessing.Eq(true, true, eqCutoffs.size)
        for (i in eqCutoffs.indices) {
            preEq.setBand(i, DynamicsProcessing.EqBand(true, eqCutoffs[i], eqGains[i]))
        }

        fun tryBuildWithMbcCount(mbcBands: Int): DynamicsProcessing {
            val cb = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                2, true, eqCutoffs.size, isGlobal, if (isGlobal) mbcBands else 0, false, 0, isGlobal
            )
            cb.setPreferredFrameDuration(10.0f)
            cb.setPreEqAllChannelsTo(preEq)
            if (isGlobal) {
                cb.setMbcAllChannelsTo(buildMbcForMode(mode, mbcBands, 0f))
                cb.setLimiterAllChannelsTo(buildLimiterForMode(mode, 0f))
            }
            val dp = DynamicsProcessing(Int.MAX_VALUE, sessionId, cb.build())
            inProcDpLiteMode = false
            inProcMbcBandCount = mbcBands
            try {
                dp.setEnableStatusListener { _, enabled ->
                    VexelDiagLogger.log(null, "INPROC_DP_ENABLE", "sid=$sessionId enabled=$enabled", immediate = !enabled)
                }
                dp.setControlStatusListener { _, controlGranted ->
                    VexelDiagLogger.log(null, "INPROC_DP_CONTROL", "sid=$sessionId control=$controlGranted", immediate = !controlGranted)
                }
            } catch (_: Throwable) {}
            applyInProcessParams(dp, sessionId, mode, isLite = false)
            dp.setEnabled(true)
            VexelDiagLogger.log(null, "INPROC_ATTACH", "tier=1 mbc=$mbcBands sid=$sessionId mode=${mode.key} id=${dp.id} en=${dp.enabled} ctrl=${dp.hasControl()}")
            return dp
        }

        return try {
            tryBuildWithMbcCount(5)
        } catch (_: Throwable) {
            try {
                tryBuildWithMbcCount(3)
            } catch (tier1Err: Throwable) {
                VexelDiagLogger.log(null, "INPROC_TIER1_FAIL", "sid=$sessionId err=${tier1Err.message}")
                inProcDpLiteMode = true
                val liteCb = DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                    2, true, eqCutoffs.size, false, 0, false, 0, false
                )
                liteCb.setPreEqAllChannelsTo(preEq)
                val dpLite = DynamicsProcessing(0, sessionId, liteCb.build())
                try {
                    dpLite.setEnableStatusListener { _, enabled ->
                        VexelDiagLogger.log(null, "INPROC_DP_ENABLE", "sid=$sessionId tier=2 enabled=$enabled", immediate = !enabled)
                    }
                    dpLite.setControlStatusListener { _, controlGranted ->
                        VexelDiagLogger.log(null, "INPROC_DP_CONTROL", "sid=$sessionId tier=2 control=$controlGranted", immediate = !controlGranted)
                    }
                } catch (_: Throwable) {}
                applyInProcessParams(dpLite, sessionId, mode, isLite = true)
                dpLite.setEnabled(true)
                VexelDiagLogger.log(null, "INPROC_ATTACH", "tier=2 sid=$sessionId mode=${mode.key} id=${dpLite.id} en=${dpLite.enabled} ctrl=${dpLite.hasControl()}")
                dpLite
            }
        }
    }

    @Volatile
    private var fallbackEq: Equalizer? = null

    @Volatile
    private var fallbackLoudness: LoudnessEnhancer? = null

    private fun applyLegacyEqBands(eq: Equalizer, mode: HarmanMode, deltaMb: Int = 0) {
        val bands = eq.numberOfBands.toInt()
        val range = eq.bandLevelRange
        val minLv = range[0].toInt()
        val maxLv = range[1].toInt()
        val isSmooth = mode == HarmanMode.SMOOTH
        val isBeta = mode == HarmanMode.STRONG_BASS_BETA
        val curState = _state.value
        val userBands = if (curState.isCustomTuning) curState.bandOffsets else HarmanEqSpec.ZERO_BANDS
        val preampMb = if (curState.isCustomTuning) (curState.preampOffset * 100f).toInt() else 0
        for (b in 0 until bands) {
            val freqHz = eq.getCenterFreq(b.toShort()) / 1000
            val baseMb = when {
                freqHz <= 120 -> if (isSmooth) 250 else if (isBeta) 550 else 500
                freqHz <= 350 -> if (isSmooth) 150 else if (isBeta) 350 else 300
                freqHz <= 1200 -> if (isSmooth) 100 else 150
                freqHz <= 4000 -> if (isSmooth) 150 else 250
                else -> if (isSmooth) 200 else 300
            }
            var bestIdx = 0
            var bestDist = kotlin.math.abs(HarmanEqSpec.BAND_FREQS_HZ[0] - freqHz)
            for (i in 1 until HarmanEqSpec.BAND_FREQS_HZ.size) {
                val d = kotlin.math.abs(HarmanEqSpec.BAND_FREQS_HZ[i] - freqHz)
                if (d < bestDist) {
                    bestDist = d
                    bestIdx = i
                }
            }
            val userMb = (userBands.getOrElse(bestIdx) { 0f } * 100f).toInt()
            val targetMb = baseMb + userMb + deltaMb
            eq.setBandLevel(b.toShort(), targetMb.coerceIn(minLv, maxLv).toShort())
        }
        eq.enabled = true
        fallbackLoudness?.let { le ->
            try {
                le.setTargetGain(((if (isSmooth) 150 else 350) + preampMb + deltaMb).coerceIn(-400, 900))
                le.enabled = true
            } catch (_: Throwable) {}
        }
    }

    private fun attachLegacyFallback(mode: HarmanMode): Boolean {
        return try {
            val eq = Equalizer(0, 0)
            fallbackEq = eq
            try {
                val le = LoudnessEnhancer(0)
                fallbackLoudness = le
            } catch (_: Throwable) {}
            applyLegacyEqBands(eq, mode, 0)
            VexelDiagLogger.log(null, "INPROC_LEGACY_ATTACH", "mode=${mode.key} eqEn=${eq.enabled} eqCtrl=${eq.hasControl()}")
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
                lastStatus = "Đã tắt chỉnh âm, đang phát âm thanh gốc"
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

    fun startIndependentDaemonViaRoot(ctx: Context, mode: HarmanMode): Boolean {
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
            "i=0; while [ \$i -lt 12 ]; do sleep 0.2; " +
            "if [ -f $pidFile ] && kill -0 \$(cat $pidFile) 2>/dev/null; then cat $pidFile; break; fi; " +
            "i=\$((i+1)); done"

        val out = VexelEmbeddedShizuku.execSuCommand(launchCmd, 5000L)
        if ((!out.isNullOrBlank() && out.any { it.isDigit() }) || sendDaemonCommand("PING")?.startsWith("OK:") == true) {
            return true
        }
        return false
    }

    private fun startIndependentDaemonViaShell(ctx: Context, mode: HarmanMode): Boolean {
        if (VexelEmbeddedShizuku.isRootActive()) {
            if (startIndependentDaemonViaRoot(ctx, mode)) return true
        }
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
                sock.tcpNoDelay = true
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

    private const val DAEMON_VER = "V1662"

    private suspend fun ensureDaemonUpgraded(ctx: Context, targetMode: HarmanMode, lastReply: String): Boolean {
        if (lastReply.contains(DAEMON_VER)) return true
        // 1. Try in-daemon self-upgrade over loopback socket (works WITHOUT Wi-Fi for V1635+ daemons)
        val apkPath = try { ctx.applicationInfo.sourceDir } catch (_: Throwable) { null }
        if (!apkPath.isNullOrBlank()) {
            val upg = sendDaemonCommand("UPGRADE:$apkPath|${targetMode.key}")
            if (upg == "OK:UPGRADING") {
                delay(800L)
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

    fun detectActiveOutputProfile(ctx: Context): AudioOutputProfile {
        return try {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return HarmanEqSpec.DEFAULT_SPEAKER_PROFILE
            val outs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            val bt = outs.firstOrNull { d ->
                d.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        (d.type == AudioDeviceInfo.TYPE_BLE_HEADSET || d.type == AudioDeviceInfo.TYPE_BLE_SPEAKER))
            }
            if (bt != null) {
                val rawName = bt.productName?.toString()?.trim().orEmpty().ifEmpty { "Bluetooth" }
                return AudioOutputProfile("bt:${rawName.lowercase()}", "BT: $rawName", false)
            }
            val wired = outs.firstOrNull { d ->
                d.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    d.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    d.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    d.type == AudioDeviceInfo.TYPE_USB_DEVICE
            }
            if (wired != null) {
                val rawName = wired.productName?.toString()?.trim().orEmpty()
                val label = if (wired.type == AudioDeviceInfo.TYPE_USB_HEADSET || wired.type == AudioDeviceInfo.TYPE_USB_DEVICE) {
                    if (rawName.isNotEmpty() && !rawName.equals(Build.MODEL, true)) "USB: $rawName" else "Tai nghe USB"
                } else {
                    "Tai nghe dây"
                }
                return AudioOutputProfile("wired:${label.lowercase()}", label, false)
            }
            HarmanEqSpec.DEFAULT_SPEAKER_PROFILE
        } catch (_: Throwable) {
            HarmanEqSpec.DEFAULT_SPEAKER_PROFILE
        }
    }

    fun refreshAudioEnvironment(ctx: Context) {
        val appCtx = ctx.applicationContext
        val vol = getMusicVolumePercent(appCtx)
        val profile = detectActiveOutputProfile(appCtx)
        val cur = _state.value
        val volChanged = cur.volumePct != vol
        _state.value = cur.copy(
            volumePct = vol,
            activeDeviceKey = profile.key,
            activeDeviceLabel = profile.label,
            dynamicLoudness = HarmanPrefs.isDynamicLoudness(appCtx),
            autoDeviceProfile = HarmanPrefs.isAutoDeviceProfile(appCtx)
        )
        if (volChanged && ((_state.value.dynamicLoudness && _state.value.mode != HarmanMode.OFF) ||
                (_state.value.mode == HarmanMode.MI10S_HARMAN && _state.value.mi10sMms0Enabled))) {
            dispatchCurrentTuningNow()
        }
        // Poll Shizuku daemon for Smart scenario auto-detected app when in Mi 10S Smart mode
        if (_state.value.mode == HarmanMode.MI10S_HARMAN && _state.value.mi10sScenario == Mi10sScenario.SMART) {
            scope.launch {
                val reply = sendDaemonCommand("PING")
                if (reply != null) parseSmartStatusFromReply(reply)
            }
        }
    }

    private fun handleOutputDeviceChanged(appCtx: Context) {
        val prevKey = _state.value.activeDeviceKey
        val next = detectActiveOutputProfile(appCtx)
        if (next.key == prevKey) {
            if (_state.value.activeDeviceLabel != next.label) {
                _state.value = _state.value.copy(activeDeviceLabel = next.label)
            }
            return
        }
        val autoEnabled = HarmanPrefs.isAutoDeviceProfile(appCtx)
        if (autoEnabled) {
            HarmanPrefs.setDeviceMode(appCtx, prevKey, HarmanPrefs.getMode(appCtx))
            val targetMode = HarmanPrefs.getDeviceMode(appCtx, next.key, next.isSpeaker)
            _state.value = _state.value.copy(
                activeDeviceKey = next.key,
                activeDeviceLabel = next.label
            )
            if (targetMode != HarmanPrefs.getMode(appCtx)) {
                applyMode(appCtx, targetMode, saveToActiveDevice = false)
            }
        } else {
            _state.value = _state.value.copy(
                activeDeviceKey = next.key,
                activeDeviceLabel = next.label
            )
        }
    }

    fun ensurePlaybackWatcher(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val appCtx = ctx.applicationContext
        if (!playbackWatcherRegistered.compareAndSet(false, true)) return
        try {
            val am = appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (am == null) {
                playbackWatcherRegistered.set(false)
                return
            }
            val initialProfile = detectActiveOutputProfile(appCtx)
            val initialVol = getMusicVolumePercent(appCtx)
            _state.value = _state.value.copy(
                activeDeviceKey = initialProfile.key,
                activeDeviceLabel = initialProfile.label,
                volumePct = initialVol,
                dynamicLoudness = HarmanPrefs.isDynamicLoudness(appCtx),
                autoDeviceProfile = HarmanPrefs.isAutoDeviceProfile(appCtx)
            )
            am.registerAudioDeviceCallback(object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                    handleOutputDeviceChanged(appCtx)
                }

                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                    handleOutputDeviceChanged(appCtx)
                }
            }, null)

            try {
                val volRx = object : BroadcastReceiver() {
                    override fun onReceive(c: Context?, intent: Intent?) {
                        if (intent?.action != "android.media.VOLUME_CHANGED_ACTION") return
                        val stream = intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1)
                        if (stream != AudioManager.STREAM_MUSIC) return
                        val nextVol = getMusicVolumePercent(appCtx)
                        val cur = _state.value
                        if (nextVol != cur.volumePct) {
                            _state.value = cur.copy(volumePct = nextVol)
                            if ((cur.dynamicLoudness && cur.mode != HarmanMode.OFF) ||
                                (cur.mode == HarmanMode.MI10S_HARMAN && cur.mi10sMms0Enabled)) {
                                dispatchCurrentTuningNow()
                            }
                        }
                    }
                }
                val filter = IntentFilter("android.media.VOLUME_CHANGED_ACTION")
                ContextCompat.registerReceiver(appCtx, volRx, filter, ContextCompat.RECEIVER_EXPORTED)
            } catch (_: Throwable) {}

            am.registerAudioPlaybackCallback(object : AudioManager.AudioPlaybackCallback() {
                override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {
                    val list = configs.orEmpty()
                    val activeMedia = list.filter { cfg ->
                        val usage = cfg.audioAttributes.usage
                        if (usage != AudioAttributes.USAGE_MEDIA && usage != AudioAttributes.USAGE_GAME) {
                            return@filter false
                        }
                        val stateInt = try {
                            cfg.javaClass.getMethod("getPlayerState").invoke(cfg) as? Int
                        } catch (_: Throwable) {
                            null
                        }
                        stateInt == 2 || cfg.toString().contains("state:started") || (stateInt == null && am.isMusicActive)
                    }
                    val mediaCount = activeMedia.size
                    val currentPiids = mutableSetOf<Int>()
                    for (cfg in activeMedia) {
                        val piid = try {
                            (cfg.javaClass.getMethod("getPlayerInterfaceId").invoke(cfg) as? Int)?.takeIf { it > 0 }
                        } catch (_: Throwable) {
                            null
                        }
                        if (piid != null) {
                            currentPiids.add(piid)
                        } else {
                            val m = PIID_PATTERN.matcher(cfg.toString())
                            if (m.find()) {
                                m.group(1)?.toIntOrNull()?.let { currentPiids.add(it) }
                            }
                        }
                    }
                    val triggered = (mediaCount > 0 && lastMediaCount == 0) ||
                        (currentPiids.isNotEmpty() && (currentPiids - lastMediaPiids).isNotEmpty())
                    lastMediaCount = mediaCount
                    lastMediaPiids = currentPiids
                    // Basic-mode Smart scenario auto-detection from Android AudioAttributes.contentType
                    val curSt = _state.value
                    if (curSt.mode == HarmanMode.MI10S_HARMAN && curSt.mi10sScenario == Mi10sScenario.SMART && activeMedia.isNotEmpty()) {
                        val contentTypes = activeMedia.map { it.audioAttributes.contentType }
                        val detected = when {
                            AudioAttributes.CONTENT_TYPE_SPEECH in contentTypes -> Mi10sScenario.VOICE
                            AudioAttributes.CONTENT_TYPE_MOVIE in contentTypes -> Mi10sScenario.VIDEO
                            else -> Mi10sScenario.MUSIC
                        }
                        if (!curSt.shizukuAlive && detected != curSt.mi10sResolvedScenario) {
                            _state.value = curSt.copy(mi10sResolvedScenario = detected, mi10sDetectedApp = "")
                            dispatchCurrentTuningNow()
                        }
                    }
                    if (triggered && HarmanPrefs.getMode(appCtx) != HarmanMode.OFF) {
                        playbackReapplyJob?.cancel()
                        playbackReapplyJob = scope.launch {
                            delay(220L)
                            triggerTrackChangeReapply(appCtx)
                            if (Build.VERSION.SDK_INT >= 35) {
                                delay(680L)
                                triggerTrackChangeReapply(appCtx)
                            }
                        }
                    }
                }
            }, null)
        } catch (_: Throwable) {
            playbackWatcherRegistered.set(false)
        }
    }

    private suspend fun triggerTrackChangeReapply(appCtx: Context) {
        if (HarmanPrefs.getMode(appCtx) == HarmanMode.OFF) return
        val reply = sendDaemonCommand("REAPPLY")
        if (reply != null && reply.startsWith("OK:")) return
        if (isInProcessAttached()) {
            reapplyInProcessInPlace(appCtx)
        }
    }

    private fun reapplyInProcessInPlace(ctx: Context) {
        val mode = HarmanPrefs.getMode(ctx)
        if (mode == HarmanMode.OFF) return
        val dp0 = attached[0]
        if (dp0 != null) {
            try {
                if (!dp0.hasControl()) {
                    try { dp0.release() } catch (_: Throwable) {}
                    try { attached[0] = createAndAttach(0, mode) } catch (_: Throwable) {}
                    return
                }
                inProcReapplyToggle = !inProcReapplyToggle
                val eps = if (inProcReapplyToggle) 0.05f else 0.0f
                applyInProcessParams(dp0, 0, mode, inProcDpLiteMode, eps)
                dp0.setEnabled(true)
            } catch (_: Throwable) {
                try { dp0.release() } catch (_: Throwable) {}
                try { attached[0] = createAndAttach(0, mode) } catch (_: Throwable) {}
            }
            return
        }
        val eq = fallbackEq
        if (eq != null) {
            try {
                inProcReapplyToggle = !inProcReapplyToggle
                val delta = if (inProcReapplyToggle) 5 else 0
                applyLegacyEqBands(eq, mode, delta)
            } catch (_: Throwable) {}
        }
    }

    private fun buildMi10sSocketCommand(st: HarmanDspState): String {
        val eq7Csv = Mi10sHarmanSpec.serializeEq7(st.mi10sEq7Bands)
        val mmsFlag = if (st.mi10sMms0Enabled) 1 else 0
        val maxBassFlag = if (st.mi10sMaxBassBoost) 1 else 0
        return "MI10S:${st.mi10sScenario.key}|$mmsFlag|$maxBassFlag|${st.mi10sEarCompen.key}|$eq7Csv|${st.volumePct}"
    }

    private fun parseSmartStatusFromReply(reply: String) {
        // Format: OK:<mode>:<pid>:<ver>[:<resolvedScenario>:<pkg>]
        val parts = reply.trim().split(":")
        if (parts.size >= 5) {
            val resolvedKey = parts[4].trim()
            if (resolvedKey.isNotEmpty()) {
                val resolved = Mi10sScenario.fromKey(resolvedKey).let {
                    if (it == Mi10sScenario.SMART) Mi10sScenario.MUSIC else it
                }
                val pkg = parts.getOrNull(5)?.trim().orEmpty()
                val cur = _state.value
                if (cur.mi10sResolvedScenario != resolved || cur.mi10sDetectedApp != pkg) {
                    _state.value = cur.copy(
                        mi10sResolvedScenario = resolved,
                        mi10sDetectedApp = pkg
                    )
                }
            }
        }
    }

    fun setMi10sScenario(ctx: Context, scenario: Mi10sScenario) {
        val appCtx = ctx.applicationContext
        HarmanPrefs.setMi10sScenario(appCtx, scenario)
        val cur = _state.value
        val nextResolved = if (scenario == Mi10sScenario.SMART) cur.mi10sResolvedScenario else scenario
        _state.value = cur.copy(
            mi10sScenario = scenario,
            mi10sResolvedScenario = nextResolved,
            mi10sDetectedApp = if (scenario == Mi10sScenario.SMART) cur.mi10sDetectedApp else ""
        )
        if (cur.mode == HarmanMode.MI10S_HARMAN) {
            dispatchCurrentTuningNow()
        } else {
            applyMode(appCtx, HarmanMode.MI10S_HARMAN)
        }
    }

    fun setMi10sMms0Enabled(ctx: Context, enabled: Boolean) {
        val appCtx = ctx.applicationContext
        HarmanPrefs.setMi10sMms0Enabled(appCtx, enabled)
        _state.value = _state.value.copy(mi10sMms0Enabled = enabled)
        if (_state.value.mode == HarmanMode.MI10S_HARMAN) dispatchCurrentTuningNow()
    }

    fun setMi10sMaxBassBoost(ctx: Context, enabled: Boolean) {
        val appCtx = ctx.applicationContext
        HarmanPrefs.setMi10sMaxBassBoost(appCtx, enabled)
        _state.value = _state.value.copy(mi10sMaxBassBoost = enabled)
        if (_state.value.mode == HarmanMode.MI10S_HARMAN) dispatchCurrentTuningNow()
    }

    fun setMi10sEarCompen(ctx: Context, compen: Mi10sEarCompen) {
        val appCtx = ctx.applicationContext
        HarmanPrefs.setMi10sEarCompen(appCtx, compen)
        _state.value = _state.value.copy(mi10sEarCompen = compen)
        if (_state.value.mode == HarmanMode.MI10S_HARMAN) dispatchCurrentTuningNow()
    }

    fun updateMi10sEq7Band(ctx: Context, bandIndex: Int, value: Float) {
        if (bandIndex !in 0 until Mi10sHarmanSpec.EQ7_COUNT) return
        val appCtx = ctx.applicationContext
        val snapped = Mi10sHarmanSpec.clampEq7(value)
        val cur = _state.value
        val updated = cur.mi10sEq7Bands.toMutableList().apply {
            while (size < Mi10sHarmanSpec.EQ7_COUNT) add(0f)
            set(bandIndex, snapped)
        }.toList()
        _state.value = cur.copy(mi10sEq7Bands = updated)
        if (cur.mode == HarmanMode.MI10S_HARMAN) dispatchCurrentTuningNow()
        prefsSaveJob?.cancel()
        prefsSaveJob = scope.launch {
            delay(250L)
            HarmanPrefs.setMi10sEq7Bands(appCtx, updated)
        }
    }

    fun applyMi10sEq7Preset(ctx: Context, bands7: List<Float>) {
        val appCtx = ctx.applicationContext
        val norm = Mi10sHarmanSpec.normalizeEq7(bands7)
        HarmanPrefs.setMi10sEq7Bands(appCtx, norm)
        _state.value = _state.value.copy(mi10sEq7Bands = norm)
        if (_state.value.mode == HarmanMode.MI10S_HARMAN) dispatchCurrentTuningNow()
    }

    fun resetMi10sEq7(ctx: Context) {
        applyMi10sEq7Preset(ctx, Mi10sHarmanSpec.ZERO_EQ7)
    }

    private fun buildModeSocketPayload(
        mode: HarmanMode,
        isCustom: Boolean,
        bands: List<Float>,
        preamp: Float,
        balance: Float,
        dynamicLoudness: Boolean,
        volPct: Int
    ): String {
        val (effBands, effPreamp) = computeEffectiveDspBandsAndPreamp(
            mode = mode,
            isCustom = isCustom,
            userBands = bands,
            userPreamp = preamp,
            dynamicLoudness = dynamicLoudness,
            volPct = volPct
        )
        val effBal = if (isCustom && mode != HarmanMode.OFF) balance else 0f
        return "${mode.key}|${HarmanEqSpec.serializeBands(effBands)}|$effPreamp|$effBal"
    }

    private fun dispatchCurrentTuningNow() {
        val cur = _state.value
        val (effBands, effPreamp) = computeEffectiveDspBandsAndPreamp(
            mode = cur.mode,
            isCustom = cur.isCustomTuning,
            userBands = cur.bandOffsets,
            userPreamp = cur.preampOffset,
            dynamicLoudness = cur.dynamicLoudness,
            volPct = cur.volumePct
        )
        val effBal = if (cur.isCustomTuning && cur.mode != HarmanMode.OFF) cur.balanceDb else 0f
        tuneChannel.trySend(TuneRequest(cur.mode, effBands, effPreamp, effBal))
    }

    private fun schedulePersistTuning(
        appCtx: Context,
        mode: HarmanMode,
        isCustom: Boolean,
        tab: Int,
        bands: List<Float>,
        preamp: Float,
        balance: Float,
        bass: Float,
        vocal: Float,
        treble: Float
    ) {
        prefsSaveJob?.cancel()
        prefsSaveJob = scope.launch {
            delay(250L)
            HarmanPrefs.setCustomTuning(appCtx, mode, isCustom)
            HarmanPrefs.setTuningTab(appCtx, mode, tab)
            HarmanPrefs.setBandOffsets(appCtx, mode, bands)
            HarmanPrefs.setPreampOffset(appCtx, mode, preamp)
            HarmanPrefs.setBalanceDb(appCtx, mode, balance)
            HarmanPrefs.setBassOffset(appCtx, mode, bass)
            HarmanPrefs.setVocalOffset(appCtx, mode, vocal)
            HarmanPrefs.setTrebleOffset(appCtx, mode, treble)
        }
    }

    fun syncStateOnAppLaunch(ctx: Context) {
        val appCtx = ctx.applicationContext
        ensurePlaybackWatcher(appCtx)
        val presets = HarmanPrefs.getUserPresets(appCtx)
        val dynLoud = HarmanPrefs.isDynamicLoudness(appCtx)
        val autoDev = HarmanPrefs.isAutoDeviceProfile(appCtx)
        val visOn = HarmanPrefs.isVisualizerEnabled(appCtx)
        val mi10sScenario = HarmanPrefs.getMi10sScenario(appCtx)
        val mi10sMms0 = HarmanPrefs.isMi10sMms0Enabled(appCtx)
        val mi10sMaxBass = HarmanPrefs.isMi10sMaxBassBoost(appCtx)
        val mi10sEar = HarmanPrefs.getMi10sEarCompen(appCtx)
        val mi10sEq7 = HarmanPrefs.getMi10sEq7Bands(appCtx)
        val profile = detectActiveOutputProfile(appCtx)
        val volPct = getMusicVolumePercent(appCtx)
        val ping = sendDaemonCommand("PING")
        val saved = HarmanPrefs.getMode(appCtx)
        if (ping != null && ping.startsWith("OK:")) {
            val daemonMode = HarmanMode.fromKey(ping.split(":").getOrNull(1))
            val targetMode = if (saved != HarmanMode.OFF) saved else daemonMode
            val isCustom = HarmanPrefs.isCustomTuning(appCtx, targetMode)
            val tuneTab = HarmanPrefs.getTuningTab(appCtx, targetMode)
            val bassOff = HarmanPrefs.getBassOffset(appCtx, targetMode)
            val vocalOff = HarmanPrefs.getVocalOffset(appCtx, targetMode)
            val trebleOff = HarmanPrefs.getTrebleOffset(appCtx, targetMode)
            val bands = HarmanPrefs.getBandOffsets(appCtx, targetMode)
            val preamp = HarmanPrefs.getPreampOffset(appCtx, targetMode)
            val balance = HarmanPrefs.getBalanceDb(appCtx, targetMode)
            val xyX = HarmanPrefs.getXyX(appCtx, targetMode)
            val xyY = HarmanPrefs.getXyY(appCtx, targetMode)
            val (effBands, effPreamp) = computeEffectiveDspBandsAndPreamp(
                targetMode, isCustom, bands, preamp, dynLoud, volPct
            )
            val effBal = if (isCustom && targetMode != HarmanMode.OFF) balance else 0f
            val effCsv = HarmanEqSpec.serializeBands(effBands)
            val hasCustomOffset = (isCustom && (bands.any { it != 0f } || preamp != 0f || balance != 0f)) || (dynLoud && targetMode != HarmanMode.OFF)
            val nextState = _state.value.copy(
                mode = targetMode,
                isCustomTuning = isCustom,
                tuningTab = tuneTab,
                bassOffset = bassOff,
                vocalOffset = vocalOff,
                trebleOffset = trebleOff,
                bandOffsets = bands,
                preampOffset = preamp,
                balanceDb = balance,
                xyX = xyX,
                xyY = xyY,
                visualizerEnabled = visOn,
                dynamicLoudness = dynLoud,
                autoDeviceProfile = autoDev,
                activeDeviceKey = profile.key,
                activeDeviceLabel = profile.label,
                volumePct = volPct,
                userPresets = presets,
                mi10sScenario = mi10sScenario,
                mi10sResolvedScenario = if (mi10sScenario == Mi10sScenario.SMART) _state.value.mi10sResolvedScenario else mi10sScenario,
                mi10sMms0Enabled = mi10sMms0,
                mi10sMaxBassBoost = mi10sMaxBass,
                mi10sEarCompen = mi10sEar,
                mi10sEq7Bands = mi10sEq7,
                shizukuAlive = true,
                shizukuGranted = true,
                attachedSessions = if (targetMode != HarmanMode.OFF) 1 else 0
            )
            parseSmartStatusFromReply(ping)
            if (!ping.contains(DAEMON_VER)) {
                scope.launch {
                    val upgraded = ensureDaemonUpgraded(appCtx, targetMode, ping)
                    if (upgraded) {
                        if (targetMode == HarmanMode.MI10S_HARMAN) {
                            sendDaemonCommand(buildMi10sSocketCommand(nextState))
                        } else if (hasCustomOffset) {
                            sendDaemonCommand("TUNE10:$effCsv|$effPreamp|$effBal")
                        }
                    } else if (targetMode != daemonMode) {
                        sendDaemonCommand("MODE:${buildModeSocketPayload(targetMode, isCustom, bands, preamp, balance, dynLoud, volPct)}")
                    }
                    _state.value = nextState
                    HarmanSystemSurfaces.refreshAll(appCtx)
                }
                _state.value = nextState
                HarmanSystemSurfaces.refreshAll(appCtx)
                return
            }
            if (targetMode != daemonMode) {
                sendDaemonCommand("MODE:${buildModeSocketPayload(targetMode, isCustom, bands, preamp, balance, dynLoud, volPct)}")
                if (targetMode == HarmanMode.MI10S_HARMAN) {
                    sendDaemonCommand(buildMi10sSocketCommand(nextState))
                }
            } else if (targetMode == HarmanMode.MI10S_HARMAN) {
                sendDaemonCommand(buildMi10sSocketCommand(nextState))
            } else if (hasCustomOffset) {
                sendDaemonCommand("TUNE10:$effCsv|$effPreamp|$effBal")
            }
            _state.value = nextState
            HarmanSystemSurfaces.refreshAll(appCtx)
            return
        }
        _state.value = _state.value.copy(
            userPresets = presets,
            visualizerEnabled = visOn,
            dynamicLoudness = dynLoud,
            autoDeviceProfile = autoDev,
            activeDeviceKey = profile.key,
            activeDeviceLabel = profile.label,
            volumePct = volPct,
            mi10sScenario = mi10sScenario,
            mi10sResolvedScenario = if (mi10sScenario == Mi10sScenario.SMART) _state.value.mi10sResolvedScenario else mi10sScenario,
            mi10sMms0Enabled = mi10sMms0,
            mi10sMaxBassBoost = mi10sMaxBass,
            mi10sEarCompen = mi10sEar,
            mi10sEq7Bands = mi10sEq7
        )
        if (saved != HarmanMode.OFF) {
            applyMode(appCtx, saved)
        } else {
            HarmanSystemSurfaces.refreshAll(appCtx)
        }
    }

    fun setTuningMode(ctx: Context, mode: HarmanMode, isCustom: Boolean, tab: Int) {
        val appCtx = ctx.applicationContext
        val cleanTab = tab.coerceIn(0, 2)
        HarmanPrefs.setCustomTuning(appCtx, mode, isCustom)
        HarmanPrefs.setTuningTab(appCtx, mode, cleanTab)
        val cur = _state.value
        _state.value = cur.copy(
            isCustomTuning = isCustom,
            tuningTab = cleanTab
        )
        dispatchCurrentTuningNow()
    }

    fun updateXyMood(ctx: Context, mode: HarmanMode, xRaw: Float, yRaw: Float) {
        val appCtx = ctx.applicationContext
        val x = xRaw.coerceIn(0f, 1f)
        val y = yRaw.coerceIn(0f, 1f)
        val (bands, preamp) = HarmanEqSpec.xyTo10BandsAndPreamp(x, y)
        val (estB, estV, estT) = HarmanEqSpec.estimateQuickFrom10Bands(bands)
        val cur = _state.value
        _state.value = cur.copy(
            isCustomTuning = true,
            tuningTab = 1,
            xyX = x,
            xyY = y,
            bandOffsets = bands,
            preampOffset = preamp,
            bassOffset = estB,
            vocalOffset = estV,
            trebleOffset = estT
        )
        dispatchCurrentTuningNow()
        prefsSaveJob?.cancel()
        prefsSaveJob = scope.launch {
            delay(250L)
            HarmanPrefs.setCustomTuning(appCtx, mode, true)
            HarmanPrefs.setTuningTab(appCtx, mode, 1)
            HarmanPrefs.setXyMood(appCtx, mode, x, y)
            HarmanPrefs.setBandOffsets(appCtx, mode, bands)
            HarmanPrefs.setPreampOffset(appCtx, mode, preamp)
            HarmanPrefs.setBassOffset(appCtx, mode, estB)
            HarmanPrefs.setVocalOffset(appCtx, mode, estV)
            HarmanPrefs.setTrebleOffset(appCtx, mode, estT)
        }
    }

    fun setVisualizerEnabled(ctx: Context, enabled: Boolean) {
        val appCtx = ctx.applicationContext
        HarmanPrefs.setVisualizerEnabled(appCtx, enabled)
        _state.value = _state.value.copy(visualizerEnabled = enabled)
    }

    fun updateQuickTuning(ctx: Context, mode: HarmanMode, bassOffset: Float, vocalOffset: Float, trebleOffset: Float) {
        val appCtx = ctx.applicationContext
        val b = HarmanEqSpec.clampBand(bassOffset)
        val v = HarmanEqSpec.clampBand(vocalOffset)
        val t = HarmanEqSpec.clampBand(trebleOffset)
        val bands = HarmanEqSpec.quickTo10Bands(b, v, t).toList()
        val cur = _state.value
        _state.value = cur.copy(
            isCustomTuning = true,
            tuningTab = 0,
            bassOffset = b,
            vocalOffset = v,
            trebleOffset = t,
            bandOffsets = bands
        )
        dispatchCurrentTuningNow()
        schedulePersistTuning(appCtx, mode, true, 0, bands, cur.preampOffset, cur.balanceDb, b, v, t)
    }

    fun updateDetailedBand(ctx: Context, mode: HarmanMode, bandIndex: Int, value: Float) {
        if (bandIndex !in 0 until HarmanEqSpec.BAND_COUNT) return
        val appCtx = ctx.applicationContext
        val snapped = HarmanEqSpec.clampBand(value)
        val cur = _state.value
        val updated = cur.bandOffsets.toMutableList().apply {
            while (size < HarmanEqSpec.BAND_COUNT) add(0f)
            set(bandIndex, snapped)
        }.toList()
        val (estB, estV, estT) = HarmanEqSpec.estimateQuickFrom10Bands(updated)
        _state.value = cur.copy(
            isCustomTuning = true,
            tuningTab = 2,
            bandOffsets = updated,
            bassOffset = estB,
            vocalOffset = estV,
            trebleOffset = estT
        )
        dispatchCurrentTuningNow()
        schedulePersistTuning(appCtx, mode, true, 2, updated, cur.preampOffset, cur.balanceDb, estB, estV, estT)
    }

    fun updateDetailedAll(ctx: Context, mode: HarmanMode, bands: List<Float>, preamp: Float, balance: Float? = null) {
        val appCtx = ctx.applicationContext
        val normBands = HarmanEqSpec.normalizeBands(bands)
        val cleanPreamp = HarmanEqSpec.clampPreamp(preamp)
        val cur = _state.value
        val cleanBal = if (balance != null) HarmanEqSpec.clampBalance(balance) else cur.balanceDb
        val (estB, estV, estT) = HarmanEqSpec.estimateQuickFrom10Bands(normBands)
        HarmanPrefs.setCustomTuning(appCtx, mode, true)
        HarmanPrefs.setTuningTab(appCtx, mode, 2)
        HarmanPrefs.setBandOffsets(appCtx, mode, normBands)
        HarmanPrefs.setPreampOffset(appCtx, mode, cleanPreamp)
        HarmanPrefs.setBalanceDb(appCtx, mode, cleanBal)
        HarmanPrefs.setBassOffset(appCtx, mode, estB)
        HarmanPrefs.setVocalOffset(appCtx, mode, estV)
        HarmanPrefs.setTrebleOffset(appCtx, mode, estT)

        _state.value = cur.copy(
            isCustomTuning = true,
            tuningTab = 2,
            bandOffsets = normBands,
            preampOffset = cleanPreamp,
            balanceDb = cleanBal,
            bassOffset = estB,
            vocalOffset = estV,
            trebleOffset = estT
        )
        dispatchCurrentTuningNow()
    }

    fun updatePreamp(ctx: Context, mode: HarmanMode, preamp: Float) {
        val appCtx = ctx.applicationContext
        val cleanPreamp = HarmanEqSpec.clampPreamp(preamp)
        val cur = _state.value
        _state.value = cur.copy(
            isCustomTuning = true,
            tuningTab = 2,
            preampOffset = cleanPreamp
        )
        dispatchCurrentTuningNow()
        schedulePersistTuning(
            appCtx, mode, true, 2, cur.bandOffsets, cleanPreamp, cur.balanceDb,
            cur.bassOffset, cur.vocalOffset, cur.trebleOffset
        )
    }

    fun updateBalance(ctx: Context, mode: HarmanMode, balanceDb: Float) {
        val appCtx = ctx.applicationContext
        val cleanBal = HarmanEqSpec.clampBalance(balanceDb)
        val cur = _state.value
        _state.value = cur.copy(
            isCustomTuning = true,
            balanceDb = cleanBal
        )
        dispatchCurrentTuningNow()
        schedulePersistTuning(
            appCtx, mode, true, cur.tuningTab, cur.bandOffsets, cur.preampOffset, cleanBal,
            cur.bassOffset, cur.vocalOffset, cur.trebleOffset
        )
    }

    fun setDynamicLoudness(ctx: Context, enabled: Boolean) {
        val appCtx = ctx.applicationContext
        HarmanPrefs.setDynamicLoudness(appCtx, enabled)
        val vol = getMusicVolumePercent(appCtx)
        _state.value = _state.value.copy(dynamicLoudness = enabled, volumePct = vol)
        if (_state.value.mode != HarmanMode.OFF) {
            dispatchCurrentTuningNow()
        }
    }

    fun setAutoDeviceProfile(ctx: Context, enabled: Boolean) {
        val appCtx = ctx.applicationContext
        HarmanPrefs.setAutoDeviceProfile(appCtx, enabled)
        val profile = detectActiveOutputProfile(appCtx)
        if (enabled) {
            HarmanPrefs.setDeviceMode(appCtx, profile.key, HarmanPrefs.getMode(appCtx))
        }
        _state.value = _state.value.copy(
            autoDeviceProfile = enabled,
            activeDeviceKey = profile.key,
            activeDeviceLabel = profile.label
        )
    }

    fun applyImportedEqCode(ctx: Context, mode: HarmanMode, rawCode: String): Boolean {
        val decoded = HarmanEqSpec.decodeShareCode(rawCode) ?: return false
        updateDetailedAll(ctx, mode, decoded.bands, decoded.preamp, decoded.balance)
        return true
    }

    fun resetTuning(ctx: Context, mode: HarmanMode) {
        val appCtx = ctx.applicationContext
        val zero = HarmanEqSpec.ZERO_BANDS
        HarmanPrefs.setBandOffsets(appCtx, mode, zero)
        HarmanPrefs.setPreampOffset(appCtx, mode, 0f)
        HarmanPrefs.setBalanceDb(appCtx, mode, 0f)
        HarmanPrefs.setXyMood(appCtx, mode, 0.5f, 0.5f)
        HarmanPrefs.setBassOffset(appCtx, mode, 0f)
        HarmanPrefs.setVocalOffset(appCtx, mode, 0f)
        HarmanPrefs.setTrebleOffset(appCtx, mode, 0f)
        val cur = _state.value
        _state.value = cur.copy(
            bandOffsets = zero,
            preampOffset = 0f,
            balanceDb = 0f,
            xyX = 0.5f,
            xyY = 0.5f,
            bassOffset = 0f,
            vocalOffset = 0f,
            trebleOffset = 0f
        )
        dispatchCurrentTuningNow()
    }

    fun saveUserPreset(ctx: Context, name: String, bands: List<Float>, preamp: Float) {
        val updated = HarmanPrefs.saveUserPreset(ctx.applicationContext, name, bands, preamp)
        _state.value = _state.value.copy(userPresets = updated)
    }

    fun deleteUserPreset(ctx: Context, id: String) {
        val updated = HarmanPrefs.deleteUserPreset(ctx.applicationContext, id)
        _state.value = _state.value.copy(userPresets = updated)
    }

    fun applyMode(ctx: Context, mode: HarmanMode, saveToActiveDevice: Boolean = true) {
        val appCtx = ctx.applicationContext
        ensurePlaybackWatcher(appCtx)
        HarmanPrefs.setMode(appCtx, mode)
        val profile = detectActiveOutputProfile(appCtx)
        if (saveToActiveDevice && HarmanPrefs.isAutoDeviceProfile(appCtx)) {
            HarmanPrefs.setDeviceMode(appCtx, profile.key, mode)
        }
        val isCustom = HarmanPrefs.isCustomTuning(appCtx, mode)
        val tuneTab = HarmanPrefs.getTuningTab(appCtx, mode)
        val bassOff = HarmanPrefs.getBassOffset(appCtx, mode)
        val vocalOff = HarmanPrefs.getVocalOffset(appCtx, mode)
        val trebleOff = HarmanPrefs.getTrebleOffset(appCtx, mode)
        val bands = HarmanPrefs.getBandOffsets(appCtx, mode)
        val preamp = HarmanPrefs.getPreampOffset(appCtx, mode)
        val balance = HarmanPrefs.getBalanceDb(appCtx, mode)
        val xyX = HarmanPrefs.getXyX(appCtx, mode)
        val xyY = HarmanPrefs.getXyY(appCtx, mode)
        val visOn = HarmanPrefs.isVisualizerEnabled(appCtx)
        val presets = HarmanPrefs.getUserPresets(appCtx)
        val dynLoud = HarmanPrefs.isDynamicLoudness(appCtx)
        val autoDev = HarmanPrefs.isAutoDeviceProfile(appCtx)
        val mi10sScenario = HarmanPrefs.getMi10sScenario(appCtx)
        val mi10sMms0 = HarmanPrefs.isMi10sMms0Enabled(appCtx)
        val mi10sMaxBass = HarmanPrefs.isMi10sMaxBassBoost(appCtx)
        val mi10sEar = HarmanPrefs.getMi10sEarCompen(appCtx)
        val mi10sEq7 = HarmanPrefs.getMi10sEq7Bands(appCtx)
        val volPct = getMusicVolumePercent(appCtx)
        applyJob?.cancel()

        // Optimistically update UI immediately on main thread (ZERO blocking IPC!)
        val nextUiState = _state.value.copy(
            mode = mode,
            isCustomTuning = isCustom,
            tuningTab = tuneTab,
            bassOffset = bassOff,
            vocalOffset = vocalOff,
            trebleOffset = trebleOff,
            bandOffsets = bands,
            preampOffset = preamp,
            balanceDb = balance,
            xyX = xyX,
            xyY = xyY,
            visualizerEnabled = visOn,
            dynamicLoudness = dynLoud,
            autoDeviceProfile = autoDev,
            activeDeviceKey = profile.key,
            activeDeviceLabel = profile.label,
            volumePct = volPct,
            userPresets = presets,
            mi10sScenario = mi10sScenario,
            mi10sResolvedScenario = if (mi10sScenario == Mi10sScenario.SMART) _state.value.mi10sResolvedScenario else mi10sScenario,
            mi10sMms0Enabled = mi10sMms0,
            mi10sMaxBassBoost = mi10sMaxBass,
            mi10sEarCompen = mi10sEar,
            mi10sEq7Bands = mi10sEq7,
            lastStatus = if (mode == HarmanMode.OFF) "Đã tắt" else "Đang bật ${mode.title}"
        )
        _state.value = nextUiState
        HarmanSystemSurfaces.refreshAll(appCtx)

        applyJob = scope.launch {
            VexelDiagLogger.log(appCtx, "APPLY_MODE", "target=${mode.key}")
            modeMutex.withLock {
                // 1. FAST PATH (~2ms, works WITHOUT Wi-Fi / WITHOUT ADB!): talk directly to running Shell daemon socket!
                val fastReply = sendDaemonCommand("MODE:${buildModeSocketPayload(mode, isCustom, bands, preamp, balance, dynLoud, volPct)}")
                if (fastReply != null && fastReply.startsWith("OK:")) {
                    releaseAll(resetState = false)
                    if (!fastReply.contains(DAEMON_VER)) {
                        ensureDaemonUpgraded(appCtx, mode, fastReply)
                    }
                    if (mode == HarmanMode.MI10S_HARMAN) {
                        val miReply = sendDaemonCommand(buildMi10sSocketCommand(nextUiState))
                        if (miReply != null) parseSmartStatusFromReply(miReply)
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
                    releaseAll(resetState = true)
                    try { appCtx.stopService(Intent(appCtx, HarmanDspService::class.java)) } catch (_: Throwable) {}
                    stopIndependentDaemonViaShell(appCtx)
                    return@withLock
                }

                // 2. Only launch independent uid=2000 socket daemon if Shizuku is already ready (never stall Mode 1 with 6s autoConnect!)
                refreshShizukuStatus(appCtx)
                val extReady = try {
                    Shizuku.pingBinder() && !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
                } catch (_: Throwable) {
                    false
                }
                val daemonStarted = if (VexelEmbeddedShizuku.isReady(appCtx) || extReady) {
                    startIndependentDaemonViaShell(appCtx, mode)
                } else {
                    false
                }
                if (daemonStarted) {
                    releaseAll(resetState = false)
                    if (mode == HarmanMode.MI10S_HARMAN) {
                        val miReply = sendDaemonCommand(buildMi10sSocketCommand(nextUiState))
                        if (miReply != null) parseSmartStatusFromReply(miReply)
                    }
                    try { appCtx.stopService(Intent(appCtx, HarmanDspService::class.java)) } catch (_: Throwable) {}
                    _state.value = _state.value.copy(
                        mode = mode,
                        shizukuAlive = true,
                        shizukuGranted = true,
                        attachedSessions = 1
                    )
                    return@withLock
                }

                // 3. Fallback if Shizuku never paired or Wireless ADB off: update IN-PLACE if already attached (instant live switch on Android 11 deep_buffer!)
                if (isInProcessAttached()) {
                    activateInternal(appCtx, mode)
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

    @Volatile
    private var previewSessionId: Int = 0
    @Volatile
    private var previewOffloadGuard: LoudnessEnhancer? = null

    fun registerPreviewAudioSession(sessionId: Int) {
        // Only needed on Android 11 and below (e.g. Mi 10S) where Qualcomm routes MediaPlayer to compress-offload-playback2.
        // On Android 12+, Session 0 handles preview playback cleanly without per-session effects (avoiding track-change pop).
        if (Build.VERSION.SDK_INT > Build.VERSION_CODES.R) return
        if (sessionId <= 0) return
        val old = previewSessionId
        previewSessionId = sessionId
        if (old > 0 && old != sessionId) {
            attached.remove(old)?.let { runCatching { it.release() } }
        }
        try {
            previewOffloadGuard?.let { runCatching { it.enabled = false; it.release() } }
            previewOffloadGuard = LoudnessEnhancer(sessionId).apply {
                setTargetGain(0)
                enabled = true
            }
        } catch (_: Throwable) {}
        val curMode = _state.value.mode
        if (curMode != HarmanMode.OFF && isInProcessAttached()) {
            scope.launch {
                try {
                    val existing = attached[sessionId]
                    if (existing != null && existing.hasControl()) {
                        applyInProcessParams(existing, sessionId, curMode, isLite = false, eps = 0f)
                        existing.setEnabled(true)
                    } else {
                        existing?.let { runCatching { it.release() } }
                        attached[sessionId] = createAndAttach(sessionId, curMode)
                    }
                } catch (_: Throwable) {}
            }
        }
    }

    fun unregisterPreviewAudioSession(sessionId: Int) {
        if (Build.VERSION.SDK_INT > Build.VERSION_CODES.R) return
        if (sessionId <= 0) return
        if (previewSessionId == sessionId) {
            previewSessionId = 0
            previewOffloadGuard?.let { runCatching { it.enabled = false; it.release() } }
            previewOffloadGuard = null
        }
        attached.remove(sessionId)?.let { runCatching { it.release() } }
    }

    internal fun activateInternal(ctx: Context, mode: HarmanMode) {
        ensurePlaybackWatcher(ctx)
        refreshShizukuStatus(ctx)
        if (mode == HarmanMode.OFF) {
            releaseAll(resetState = true)
            return
        }

        // Fast IN-PLACE update if Session 0 DP is already attached and healthy!
        // Prevents Qualcomm Android 11 deep_buffer from dropping/ignoring newly recreated Session 0 effects mid-track!
        val existingDp0 = attached[0]
        if (existingDp0 != null) {
            try {
                if (existingDp0.hasControl()) {
                    inProcReapplyToggle = !inProcReapplyToggle
                    val eps = if (inProcReapplyToggle) 0.05f else 0.0f
                    applyInProcessParams(existingDp0, 0, mode, inProcDpLiteMode, eps)
                    existingDp0.setEnabled(true)
                    val psid = previewSessionId
                    if (psid > 0) {
                        try {
                            val psDp = attached[psid]
                            if (psDp != null && psDp.hasControl()) {
                                applyInProcessParams(psDp, psid, mode, isLite = false, eps = eps)
                                psDp.setEnabled(true)
                            } else {
                                psDp?.let { runCatching { it.release() } }
                                attached[psid] = createAndAttach(psid, mode)
                            }
                        } catch (_: Throwable) {}
                    }
                    _state.value = _state.value.copy(
                        mode = mode,
                        attachedSessions = attached.size.coerceAtLeast(1),
                        lastStatus = "Đang bật ${mode.title}"
                    )
                    return
                }
            } catch (_: Throwable) {}
        }

        releaseAll(resetState = false)

        // 1. Always attach to global session 0 first (Tier 1 full DP -> Tier 2 lite DP -> Tier 3 Equalizer+Loudness fallback for Vivo Android 16/17 without Shizuku)
        var usedLegacyFallback = false
        try {
            attached[0] = createAndAttach(0, mode)
            val psid = previewSessionId
            if (psid > 0) {
                try { attached[psid] = createAndAttach(psid, mode) } catch (_: Throwable) {}
            }
        } catch (e: Throwable) {
            if (attachLegacyFallback(mode)) {
                usedLegacyFallback = true
            } else {
                VexelErrorReporter.reportError(ctx, "HARMAN_ERR", "DP+Legacy attach failed mode=${mode.key}: ${e.message}", e)
                _state.value = _state.value.copy(
                    mode = HarmanMode.OFF,
                    lastStatus = "Cần bật chế độ Nâng cao (Shizuku) để kích hoạt trên thiết bị này"
                )
                return
            }
        }

        _state.value = _state.value.copy(
            mode = mode,
            attachedSessions = if (usedLegacyFallback) 1 else attached.size,
            lastStatus = "Đang bật ${mode.title}"
        )

        // 2. Keep Session 0 alive on Mode 1 (NotificationListenerService + HarmanDspService) without blocking autoConnect
        pollJob = scope.launch {
            while (isActive) {
                try {
                    if (usedLegacyFallback) {
                        fallbackEq?.let { if (!it.enabled) it.enabled = true }
                        fallbackLoudness?.let { if (!it.enabled) it.enabled = true }
                    } else {
                        val dp0 = attached[0]
                        if (dp0 != null) {
                            val en = dp0.enabled
                            val ctrl = dp0.hasControl()
                            if (!en || !ctrl) {
                                VexelDiagLogger.log(ctx, "INPROC_WATCHDOG", "dp0 en=$en ctrl=$ctrl -> fixing", immediate = !ctrl)
                            }
                            if (!ctrl) {
                                try { dp0.release() } catch (_: Throwable) {}
                                try { attached[0] = createAndAttach(0, mode) } catch (_: Throwable) {}
                            } else if (!en) {
                                dp0.setEnabled(true)
                            }
                        } else {
                            VexelDiagLogger.log(ctx, "INPROC_WATCHDOG", "dp0=null -> reattaching")
                            try { attached[0] = createAndAttach(0, mode) } catch (_: Throwable) {}
                        }
                    }
                } catch (_: Throwable) {}
                delay(2500L)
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
        VexelDiagLogger.init(applicationContext)
        val mode = HarmanMode.fromKey(intent?.getStringExtra("mode")).takeIf { it != HarmanMode.OFF }
            ?: HarmanPrefs.getMode(this)
        VexelDiagLogger.log(applicationContext, "SVC_START", "mode=${mode.key} startId=$startId")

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
        VexelDiagLogger.log(applicationContext, "SVC_TASK_REMOVED", "wanted=${HarmanPrefs.getMode(this).key}", immediate = true)
        // User swiped Vexel away from Recents: keep Harman Kardon alive & self-revive if OS kills process!
        if (HarmanPrefs.getMode(this) != HarmanMode.OFF) {
            HarmanKardonEngine.scheduleRestart(this, 400L)
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        val wanted = HarmanPrefs.getMode(this)
        VexelDiagLogger.log(applicationContext, "SVC_DESTROY", "wanted=${wanted.key}", immediate = true)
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
            .setContentTitle("Vexel Chỉnh âm Harman Kardon")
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
        VexelDiagLogger.init(appCtx)
        VexelDiagLogger.log(appCtx, "BOOT_RX", "act=$act mode=${savedMode.key}")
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
            } catch (_: Throwable) {
            } finally {
                try { pending.finish() } catch (_: Throwable) {}
            }
        }
    }
}
