package com.douyin.downloader.compose

import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.EnvironmentalReverb
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.PresetReverb
import android.os.Process
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.ConcurrentHashMap
import java.util.regex.Pattern

/**
 * Independent Shell (uid=2000) audio daemon launched once via `setsid app_process`.
 *
 * Glitch-Free In-Place Switching:
 * - Session 0 keeps a SINGLE persistent DynamicsProcessing instance (unified 10-band cutoffs)
 *   and hot-swaps EQ/MBC/Limiter/InputGain IN-PLACE without ever releasing/recreating the effect
 *   -> ZERO audio pop/click/glitch when switching between Bass mạnh / Bass Beta / Cân bằng / Tắt!
 *
 * Modes:
 * - "prev"   : Stable v16.3.0 Bass mạnh (pure DynamicsProcessing, no reverb).
 * - "smooth" : Stable gentle Cân bằng (0 dB input gain, no reverb).
 * - "beta"   : Deep Sub-Bass & Warm Resonant Chamber (enhanced 80-420Hz + richer warm Insert Reverb).
 * - "off"    : Disables effects cleanly without popping.
 */
object HarmanDaemonMain {
    const val PID_FILE = "/data/local/tmp/vexel_harman.pid"
    const val CTRL_PORT = 19855

    private val TRACK_LINE = Pattern.compile(
        "^\\s*(?:[A-Z]\\s+)?\\d+\\s+(?:yes|no)\\s+\\d+/\\s*\\d+\\s+(\\d+)\\s+\\d+\\s+[A-Z]\\s+0x[0-9a-fA-F]+\\s+[0-9a-fA-F]+\\s+[0-9a-fA-F]+\\s+\\d+\\s+(\\d+)\\s+"
    )

    // Unified 10-band cutoffs so Session 0 DynamicsProcessing can hot-swap seamlessly with ZERO glitch!
    private val UNIFIED_CUTOFFS = floatArrayOf(80f, 140f, 250f, 450f, 850f, 1700f, 3400f, 6500f, 12000f, 20000f)

    // 1. Single-layer Session 0 Bass mạnh (folded per-session punch directly into Session 0 -> zero per-session TikTok stutter!)
    private val PREV_GAINS = floatArrayOf(0.5f, 11.5f, 10.5f, 4.8f, -1.5f, 0.8f, 2.0f, 0.3f, 3.0f, 2.4f)
    private val PER_SESSION_PREV_GAINS = floatArrayOf(0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f)

    // 2. Stable gentle Cân bằng (safe, never loud/blasting)
    private val SMOOTH_GAINS = floatArrayOf(1.5f, 5.5f, 5.5f, 2.0f, -1.0f, 0.0f, 1.2f, 1.0f, 2.5f, 2.0f)

    // 3. Single-layer Session 0 Bass Beta (warm/dark deep sub-bass)
    private val BETA_GAINS = floatArrayOf(8.5f, 14.5f, 13.0f, 7.2f, 0.5f, -1.2f, -1.0f, -1.5f, 0.2f, 0.0f)
    private val PER_SESSION_BETA_GAINS = floatArrayOf(0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f)

    // 4. Flat 0 dB pass-through (used for glitch-free in-place switching to Cân bằng / Tắt without releasing handles)
    private val FLAT_GAINS = FloatArray(10) { 0f }

    private val attached = ConcurrentHashMap<Int, DynamicsProcessing>()
    private val attachedReverbs = ConcurrentHashMap<Int, EnvironmentalReverb>()
    private val attachedPresetReverbs = ConcurrentHashMap<Int, PresetReverb>()
    private val sessionMissCounts = ConcurrentHashMap<Int, Int>()
    private val stateLock = Any()

    @Volatile
    private var fallbackEq: Equalizer? = null
    @Volatile
    private var fallbackLoudness: LoudnessEnhancer? = null
    @Volatile
    private var dpLiteMode: Boolean = false

    @Volatile
    private var currentMode: String = "prev"
    @Volatile
    private var currentBassOffset: Float = 0f
    @Volatile
    private var currentVocalOffset: Float = 0f

    private fun applyUserOffsets(base: FloatArray, isGlobal: Boolean, isOff: Boolean): FloatArray {
        if (isOff) return base
        val b = currentBassOffset.coerceIn(-6f, 6f)
        val v = currentVocalOffset.coerceIn(-6f, 6f)
        if (b == 0f && v == 0f) return base
        val scale = if (isGlobal) 1.0f else 0.35f
        val out = base.copyOf()
        // Bass bands: 80, 140, 250, 450 Hz
        out[0] = (out[0] + b * 0.70f * scale).coerceIn(-12f, 15f)
        out[1] = (out[1] + b * 1.00f * scale).coerceIn(-12f, 15f)
        out[2] = (out[2] + b * 0.90f * scale).coerceIn(-12f, 15f)
        out[3] = (out[3] + b * 0.45f * scale).coerceIn(-12f, 15f)
        // Vocal bands: 850, 1700, 3400, 6500 Hz
        out[4] = (out[4] + v * 0.55f * scale).coerceIn(-12f, 15f)
        out[5] = (out[5] + v * 1.00f * scale).coerceIn(-12f, 15f)
        out[6] = (out[6] + v * 0.85f * scale).coerceIn(-12f, 15f)
        out[7] = (out[7] + v * 0.30f * scale).coerceIn(-12f, 15f)
        return out
    }

    private fun buildParamsAndApply(dp: DynamicsProcessing, sessionId: Int, mode: String) {
        val isGlobal = sessionId == 0
        val isOff = mode == "off"
        val isSmooth = mode == "smooth"
        val isBeta = mode == "beta"

        val baseGains = when {
            isOff -> FLAT_GAINS
            !isGlobal && isSmooth -> FLAT_GAINS
            !isGlobal && isBeta -> PER_SESSION_BETA_GAINS
            !isGlobal -> PER_SESSION_PREV_GAINS
            isBeta -> BETA_GAINS
            isSmooth -> SMOOTH_GAINS
            else -> PREV_GAINS
        }
        val eqGains = applyUserOffsets(baseGains, isGlobal, isOff)

        val preEq = DynamicsProcessing.Eq(true, true, UNIFIED_CUTOFFS.size)
        for (i in UNIFIED_CUTOFFS.indices) {
            preEq.setBand(i, DynamicsProcessing.EqBand(true, UNIFIED_CUTOFFS[i], eqGains[i]))
        }

        dp.setInputGainAllChannelsTo(
            when {
                isOff -> 0.0f
                !isGlobal && isSmooth -> 0.0f
                !isGlobal && isBeta -> 2.2f
                !isGlobal -> 2.2f
                isSmooth -> 0.5f
                isBeta -> 5.5f
                else -> 6.2f
            }
        )
        dp.setPreEqAllChannelsTo(preEq)

        if (isGlobal && !dpLiteMode) {
            val m = DynamicsProcessing.Mbc(true, true, 3)
            when (mode) {
                "off" -> {
                    // 100% unity pass-through (zero gain, 1:1 ratio) so Tắt sounds identical to stock with ZERO pop
                    m.setBand(0, DynamicsProcessing.MbcBand(true, 420f, 50f, 200f, 1.0f, 0f, 6f, -90f, 1.0f, 0.0f, 0.0f))
                    m.setBand(1, DynamicsProcessing.MbcBand(true, 3200f, 50f, 200f, 1.0f, 0f, 6f, -90f, 1.0f, 0.0f, 0.0f))
                    m.setBand(2, DynamicsProcessing.MbcBand(true, 20000f, 50f, 200f, 1.0f, 0f, 6f, -90f, 1.0f, 0.0f, 0.0f))
                }
                "smooth" -> {
                    m.setBand(0, DynamicsProcessing.MbcBand(true, 280f, 35f, 140f, 1.3f, -14f, 6f, -65f, 1.0f, 0.3f, 1.0f))
                    m.setBand(1, DynamicsProcessing.MbcBand(true, 3500f, 25f, 140f, 1.2f, -12f, 6f, -65f, 1.0f, 0.0f, 0.0f))
                    m.setBand(2, DynamicsProcessing.MbcBand(true, 20000f, 15f, 120f, 1.2f, -14f, 6f, -65f, 1.0f, 0.0f, 0.3f))
                }
                "beta" -> {
                    // Clean Mi 10S loudness leveling with deeper sub-bass weight (480Hz) and zero clipping headroom
                    m.setBand(0, DynamicsProcessing.MbcBand(true, 480f, 12f, 70f, 1.5f, -14f, 6f, -90f, 1.0f, 1.4f, 3.5f))
                    m.setBand(1, DynamicsProcessing.MbcBand(true, 3200f, 10f, 65f, 1.5f, -14f, 6f, -90f, 1.0f, 1.4f, 2.8f))
                    m.setBand(2, DynamicsProcessing.MbcBand(true, 20000f, 8f, 60f, 1.4f, -14f, 6f, -90f, 1.0f, 1.2f, 2.0f))
                }
                else -> {
                    // Independent 3-band Mi 10S loudness leveling (fast 60-70ms release -> zero pumping)
                    m.setBand(0, DynamicsProcessing.MbcBand(true, 420f, 12f, 70f, 1.5f, -14f, 6f, -90f, 1.0f, 1.5f, 3.5f))
                    m.setBand(1, DynamicsProcessing.MbcBand(true, 3200f, 10f, 65f, 1.5f, -14f, 6f, -90f, 1.0f, 1.5f, 3.2f))
                    m.setBand(2, DynamicsProcessing.MbcBand(true, 20000f, 8f, 60f, 1.4f, -14f, 6f, -90f, 1.0f, 1.2f, 2.4f))
                }
            }
            dp.setMbcAllChannelsTo(m)

            val lim = when (mode) {
                "off" -> DynamicsProcessing.Limiter(true, true, 0, 5.0f, 100.0f, 1.0f, 0.0f, 0.0f)
                "smooth" -> DynamicsProcessing.Limiter(true, true, 0, 2.0f, 80.0f, 8.0f, -0.5f, 0.0f)
                // Bass Beta: 1.0 dB peak headroom + fast 1.0ms brickwall ratio to prevent TikTok bass transient clipping
                "beta" -> DynamicsProcessing.Limiter(true, true, 0, 1.0f, 45.0f, 14.0f, -4.0f, 3.0f)
                // Fast transparent loudness maximizer (+4.0 dB solid RMS boost, 45ms release -> zero pumping)
                else -> DynamicsProcessing.Limiter(true, true, 0, 1.5f, 45.0f, 10.0f, -4.0f, 4.0f)
            }
            dp.setLimiterAllChannelsTo(lim)
        }
    }

    private fun createAndAttach(sessionId: Int, mode: String): DynamicsProcessing {
        val isGlobal = sessionId == 0
        val cb = DynamicsProcessing.Config.Builder(
            DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
            2, true, UNIFIED_CUTOFFS.size, isGlobal, if (isGlobal) 3 else 0, false, 0, isGlobal
        )
        cb.setPreferredFrameDuration(10.0f)

        return try {
            dpLiteMode = false
            val dp = DynamicsProcessing(Int.MAX_VALUE, sessionId, cb.build())
            buildParamsAndApply(dp, sessionId, mode)
            val rc = dp.setEnabled(true)
            println("ATTACHED_DP session=$sessionId mode=$mode rc=$rc enabled=${dp.enabled}")
            System.out.flush()
            dp
        } catch (tier1Err: Throwable) {
            println("TIER1_DP_FAILED session=$sessionId err=${tier1Err.javaClass.simpleName}:${tier1Err.message}")
            // Tier 2: PreEq-only with priority=0 and default frame duration (for Android 16/17 HALs that reject MBC/Limiter on session 0)
            val liteCb = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                2, true, UNIFIED_CUTOFFS.size, false, 0, false, 0, false
            )
            dpLiteMode = true
            val dpLite = DynamicsProcessing(0, sessionId, liteCb.build())
            buildParamsAndApply(dpLite, sessionId, mode)
            val rc = dpLite.setEnabled(true)
            println("ATTACHED_DP_LITE session=$sessionId mode=$mode rc=$rc enabled=${dpLite.enabled}")
            System.out.flush()
            dpLite
        }
    }

    private fun releaseLegacyFallback() {
        fallbackEq?.let { eq ->
            try { eq.enabled = false; eq.release() } catch (_: Throwable) {}
        }
        fallbackEq = null
        fallbackLoudness?.let { le ->
            try { le.enabled = false; le.release() } catch (_: Throwable) {}
        }
        fallbackLoudness = null
    }

    private fun applyLegacyFallback(mode: String) {
        if (mode == "off") {
            releaseLegacyFallback()
            return
        }
        try {
            val eq = fallbackEq ?: Equalizer(0, 0).also { fallbackEq = it }
            val bands = eq.numberOfBands.toInt()
            val range = eq.bandLevelRange
            val minLv = range[0].toInt()
            val maxLv = range[1].toInt()
            val isSmooth = mode == "smooth"
            val isBeta = mode == "beta"
            for (b in 0 until bands) {
                val freqHz = eq.getCenterFreq(b.toShort()) / 1000
                val targetMb = when {
                    freqHz <= 120 -> if (isSmooth) 250 else if (isBeta) 600 else 550
                    freqHz <= 350 -> if (isSmooth) 150 else if (isBeta) 400 else 350
                    freqHz <= 1200 -> if (isSmooth) 100 else 150
                    freqHz <= 4000 -> if (isSmooth) 150 else 250
                    else -> if (isSmooth) 200 else 300
                }
                eq.setBandLevel(b.toShort(), targetMb.coerceIn(minLv, maxLv).toShort())
            }
            eq.enabled = true
            try {
                val le = fallbackLoudness ?: LoudnessEnhancer(0).also { fallbackLoudness = it }
                le.setTargetGain(if (isSmooth) 150 else 400)
                le.enabled = true
            } catch (_: Throwable) {}
            println("ATTACHED_LEGACY_FALLBACK mode=$mode")
            System.out.flush()
        } catch (e: Throwable) {
            println("LEGACY_FALLBACK_FAILED err=${e.message}")
            System.out.flush()
        }
    }

    /**
     * Strong, clearly audible spacious Insert EnvironmentalReverb for Bass Beta ONLY.
     */
    private fun createAndAttachBetaReverb(sessionId: Int): EnvironmentalReverb? {
        if (sessionId <= 0) return null
        return try {
            val r = EnvironmentalReverb(Int.MAX_VALUE, sessionId)
            // Soft-attach at -10000 mB (silent) first so mid-playback attachment never pops
            try { r.roomLevel = (-10000).toShort() } catch (_: Throwable) {}
            val rc = r.setEnabled(true)
            try { Thread.sleep(10L) } catch (_: Throwable) {}
            try { r.roomHFLevel = (-300).toShort() } catch (_: Throwable) {}
            try { r.decayTime = 1700 } catch (_: Throwable) {}
            try { r.decayHFRatio = 750.toShort() } catch (_: Throwable) {}
            try { r.reflectionsLevel = 300.toShort() } catch (_: Throwable) {}
            try { r.reflectionsDelay = 22 } catch (_: Throwable) {}
            try { r.reverbLevel = 800.toShort() } catch (_: Throwable) {}
            try { r.reverbDelay = 40 } catch (_: Throwable) {}
            try { r.diffusion = 1000.toShort() } catch (_: Throwable) {}
            try { r.density = 1000.toShort() } catch (_: Throwable) {}
            try { r.roomLevel = (-200).toShort() } catch (_: Throwable) {}
            println("ATTACHED_BETA2_ENV_REVERB_SOFT session=$sessionId rc=$rc enabled=${r.enabled} room=${r.roomLevel} rev=${r.reverbLevel} decay=${r.decayTime}")
            System.out.flush()
            r
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Insert PresetReverb (PRESET_LARGEHALL) for Bass Beta ONLY — gives unmistakable, wide hall resonance ("vang")
     * even on HALs where EnvironmentalReverb wet mix is capped; switches to PRESET_NONE in-place for zero pop!
     */
    private fun createAndAttachBetaPresetReverb(sessionId: Int): PresetReverb? {
        if (sessionId <= 0) return null
        return try {
            val pr = PresetReverb(Int.MAX_VALUE, sessionId)
            // Soft-attach at PRESET_NONE first so mid-playback attachment on TikTok NEVER glitches or underruns!
            pr.preset = PresetReverb.PRESET_NONE
            val rc = pr.setEnabled(true)
            try { Thread.sleep(10L) } catch (_: Throwable) {}
            pr.preset = PresetReverb.PRESET_LARGEHALL
            println("ATTACHED_BETA_PRESET_REVERB_SOFT session=$sessionId rc=$rc enabled=${pr.enabled} preset=${pr.preset}")
            System.out.flush()
            pr
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Returns null if dumpsys failed so callers NEVER tear down active sessions on a transient glitch!
     */
    private fun findMusicSessions(): Set<Int>? {
        val out = mutableSetOf<Int>()
        var readAnyLine = false
        try {
            val proc = Runtime.getRuntime().exec(arrayOf("dumpsys", "media.audio_flinger"))
            BufferedReader(InputStreamReader(proc.inputStream)).use { br ->
                var line: String?
                while (br.readLine().also { line = it } != null) {
                    readAnyLine = true
                    val m = TRACK_LINE.matcher(line!!)
                    if (m.find()) {
                        val sid = m.group(1)?.toIntOrNull() ?: 0
                        val st = m.group(2)?.toIntOrNull() ?: -1
                        if (st == 3 && sid > 0) out.add(sid)
                    }
                }
            }
            proc.waitFor()
        } catch (_: Throwable) {
            return null
        }
        return if (readAnyLine) out else null
    }

    private fun muteAllReverbsInPlace() {
        for (r in attachedReverbs.values) {
            try { r.roomLevel = (-10000).toShort() } catch (_: Throwable) {}
        }
        for (pr in attachedPresetReverbs.values) {
            try { pr.preset = PresetReverb.PRESET_NONE } catch (_: Throwable) {}
        }
    }

    private fun releaseAllReverbs() {
        for (k in attachedReverbs.keys.toList()) {
            attachedReverbs.remove(k)?.let { r ->
                try { r.roomLevel = (-10000).toShort(); r.setEnabled(false); r.release() } catch (_: Throwable) {}
            }
        }
        for (k in attachedPresetReverbs.keys.toList()) {
            attachedPresetReverbs.remove(k)?.let { pr ->
                try { pr.preset = PresetReverb.PRESET_NONE; pr.setEnabled(false); pr.release() } catch (_: Throwable) {}
            }
        }
    }

    private fun cleanupAll() {
        for (k in attached.keys.toList()) {
            attached.remove(k)?.let { dp ->
                try { dp.setEnabled(false); dp.release() } catch (_: Throwable) {}
            }
        }
        releaseAllReverbs()
        releaseLegacyFallback()
    }

    private fun syncPerSessions(mode: String, forceUpdateParams: Boolean = false) {
        // Pure single-layer Session 0 mode: NEVER attach stacked per-session DP or Reverb onto TikTok/ExoPlayer AudioTracks!
        // Clean up any leftover per-session handles if present and skip dumpsys polling completely (0% CPU, 0% buffer chop).
        val staleSids = attached.keys.filter { it != 0 }
        for (sid in staleSids) {
            attached.remove(sid)?.let { dp ->
                try { dp.setEnabled(false); dp.release() } catch (_: Throwable) {}
            }
        }
        if (attachedReverbs.isNotEmpty() || attachedPresetReverbs.isNotEmpty()) {
            releaseAllReverbs()
        }
        return
    }

    private fun updateTuningInPlace(bassOffset: Float, vocalOffset: Float) {
        synchronized(stateLock) {
            currentBassOffset = bassOffset.coerceIn(-6f, 6f)
            currentVocalOffset = vocalOffset.coerceIn(-6f, 6f)
            val m = currentMode
            for ((sid, dp) in attached) {
                try {
                    buildParamsAndApply(dp, sid, m)
                } catch (_: Throwable) {}
            }
        }
    }

    /**
     * 100% Glitch-free in-place mode switching for ALL 4 modes (prev / beta / smooth / off):
     * NEVER calls dp.release() or dp.setEnabled(false) on active AudioEffect handles during playback.
     * Instead, hot-swaps Session 0 and all active per-session handles to neutral 0 dB pass-through
     * when switching to Cân bằng (per-session) or Tắt (all handles), and mutes reverb roomLevel to -100 dB.
     */
    private fun switchMode(newModeRaw: String) {
        val m = when (newModeRaw.trim().lowercase()) {
            "prev" -> "prev"
            "smooth" -> "smooth"
            "beta" -> "beta"
            else -> "off"
        }
        synchronized(stateLock) {
            currentMode = m

            // 1. Hot-swap Session 0 in-place (even for "off" -> 0 dB unity pass-through, ZERO pop!)
            val dp0 = attached[0]
            if (dp0 != null) {
                try {
                    buildParamsAndApply(dp0, 0, m)
                    if (!dp0.enabled) dp0.setEnabled(true)
                } catch (_: Throwable) {
                    if (m != "off") {
                        try { dp0.release() } catch (_: Throwable) {}
                        try { attached[0] = createAndAttach(0, m) } catch (_: Throwable) {}
                    }
                }
            } else if (m != "off") {
                try {
                    attached[0] = createAndAttach(0, m)
                    releaseLegacyFallback()
                } catch (_: Throwable) {
                    applyLegacyFallback(m)
                }
            } else {
                releaseLegacyFallback()
            }

            // 2. Mute reverb in-place (never release during active playback!)
            if (m != "beta") muteAllReverbsInPlace()

            // 3. Hot-swap every currently attached per-session handle immediately in-place (no dumpsys delay!)
            for ((sid, dp) in attached) {
                if (sid != 0) {
                    try {
                        buildParamsAndApply(dp, sid, m)
                        if (!dp.enabled) dp.setEnabled(true)
                    } catch (_: Throwable) {}
                }
            }

            // 4. Sync newly started / ended sessions
            syncPerSessions(m, forceUpdateParams = true)
            println("SWITCHED_INPLACE mode=$m")
            System.out.flush()
        }
    }

    private fun startControlSocketServer() {
        val t = Thread {
            while (true) {
                try {
                    val srv = ServerSocket(CTRL_PORT, 8, InetAddress.getByName("127.0.0.1"))
                    srv.reuseAddress = true
                    println("CTRL_SOCKET listening 127.0.0.1:$CTRL_PORT")
                    System.out.flush()
                    while (true) {
                        val sock = srv.accept()
                        try {
                            sock.soTimeout = 1500
                            val line = BufferedReader(InputStreamReader(sock.getInputStream())).readLine()?.trim().orEmpty()
                            val reply = when {
                                line == "PING" -> "OK:$currentMode:${Process.myPid()}:V1653\n"
                                line.startsWith("MODE:") -> {
                                    val parts = line.removePrefix("MODE:").split("|")
                                    val target = parts.getOrNull(0)?.trim().orEmpty()
                                    val b = parts.getOrNull(1)?.trim()?.toFloatOrNull()
                                    val v = parts.getOrNull(2)?.trim()?.toFloatOrNull()
                                    if (b != null) currentBassOffset = b.coerceIn(-6f, 6f)
                                    if (v != null) currentVocalOffset = v.coerceIn(-6f, 6f)
                                    switchMode(target)
                                    "OK:$currentMode:${Process.myPid()}:V1653\n"
                                }
                                line.startsWith("TUNE:") -> {
                                    val parts = line.removePrefix("TUNE:").split("|")
                                    val b = parts.getOrNull(0)?.trim()?.toFloatOrNull() ?: 0f
                                    val v = parts.getOrNull(1)?.trim()?.toFloatOrNull() ?: 0f
                                    updateTuningInPlace(b, v)
                                    "OK:$currentMode:${Process.myPid()}:V1653\n"
                                }
                                line.startsWith("UPGRADE:") -> {
                                    val parts = line.removePrefix("UPGRADE:").split("|")
                                    val newApk = parts.getOrNull(0)?.trim().orEmpty()
                                    val nextMode = parts.getOrNull(1)?.trim()?.ifEmpty { currentMode } ?: currentMode
                                    if (newApk.isNotEmpty() && File(newApk).exists()) {
                                        sock.getOutputStream().write("OK:UPGRADING\n".toByteArray())
                                        sock.getOutputStream().flush()
                                        try { sock.close() } catch (_: Throwable) {}
                                        try { srv.close() } catch (_: Throwable) {}
                                        cleanupAll()
                                        try {
                                            Runtime.getRuntime().exec(
                                                arrayOf(
                                                    "sh", "-c",
                                                    "sleep 0.15; setsid env CLASSPATH='$newApk' app_process /system/bin com.douyin.downloader.compose.HarmanDaemonMain $nextMode >/data/local/tmp/vexel_harman.log 2>&1 </dev/null &"
                                                )
                                            )
                                        } catch (_: Throwable) {}
                                        System.exit(0)
                                    }
                                    "ERR\n"
                                }
                                else -> "ERR\n"
                            }
                            sock.getOutputStream().write(reply.toByteArray())
                            sock.getOutputStream().flush()
                        } catch (_: Throwable) {
                        } finally {
                            try { sock.close() } catch (_: Throwable) {}
                        }
                    }
                } catch (_: Throwable) {
                    try { Thread.sleep(1000L) } catch (_: InterruptedException) { break }
                }
            }
        }
        t.isDaemon = true
        t.start()
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val initialMode = args.firstOrNull()?.lowercase() ?: "prev"

        try {
            File(PID_FILE).writeText(Process.myPid().toString())
        } catch (_: Throwable) {}

        Runtime.getRuntime().addShutdownHook(Thread { cleanupAll() })

        startControlSocketServer()
        switchMode(initialMode)
        println("HarmanDaemonMain V1653 ACTIVE mode=$currentMode pid=${Process.myPid()}")
        System.out.flush()

        while (true) {
            try {
                val modeSnap = currentMode
                synchronized(stateLock) {
                    if (currentMode == modeSnap) {
                        if (modeSnap != "off") {
                            val dp0 = attached[0]
                            if (dp0 == null) {
                                if (fallbackEq == null) {
                                    try {
                                        attached[0] = createAndAttach(0, modeSnap)
                                    } catch (_: Throwable) {
                                        applyLegacyFallback(modeSnap)
                                    }
                                } else {
                                    try { if (fallbackEq?.enabled == false) fallbackEq?.enabled = true } catch (_: Throwable) {}
                                    try { if (fallbackLoudness?.enabled == false) fallbackLoudness?.enabled = true } catch (_: Throwable) {}
                                }
                            } else {
                                try {
                                    if (!dp0.enabled) dp0.setEnabled(true)
                                } catch (_: Throwable) {
                                    try { dp0.release() } catch (_: Throwable) {}
                                    try { attached[0] = createAndAttach(0, modeSnap) } catch (_: Throwable) {}
                                }
                            }
                        }
                        syncPerSessions(modeSnap, forceUpdateParams = false)
                    }
                }
                // Poll every 2.0s instead of 400ms so dumpsys media.audio_flinger NEVER stalls AudioFlinger mixer!
                Thread.sleep(2000L)
            } catch (_: InterruptedException) {
                break
            } catch (_: Throwable) {
                try { Thread.sleep(2000L) } catch (_: InterruptedException) { break }
            }
        }
        cleanupAll()
    }
}
