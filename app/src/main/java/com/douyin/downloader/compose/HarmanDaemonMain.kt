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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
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

    // 1. JBL Charge/Flip V-Shape punchy bass + clear vocal + sparkling treble
    private val PREV_GAINS = floatArrayOf(3.0f, 10.2f, 8.0f, 2.2f, -1.8f, 1.8f, 2.8f, 2.4f, 4.2f, 3.2f)
    private val PER_SESSION_PREV_GAINS = floatArrayOf(0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f)

    // 2. Stable gentle Cân bằng (safe, never loud/blasting)
    private val SMOOTH_GAINS = floatArrayOf(1.5f, 5.5f, 5.5f, 2.0f, -1.0f, 0.0f, 1.2f, 1.0f, 2.5f, 2.0f)

    // 3. BOSE SoundLink deep warm sub-bass with slightly recessed mid/vocal
    private val BETA_GAINS = floatArrayOf(8.5f, 14.5f, 13.0f, 7.2f, -0.5f, -2.2f, -1.8f, -1.5f, 0.2f, 0.0f)
    private val PER_SESSION_BETA_GAINS = floatArrayOf(0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f)

    // 4. Flat 0 dB pass-through (used for glitch-free in-place switching to Cân bằng / Tắt without releasing handles)
    private val FLAT_GAINS = FloatArray(10) { 0f }

    private val attached = ConcurrentHashMap<Int, DynamicsProcessing>()
    private val attachedReverbs = ConcurrentHashMap<Int, EnvironmentalReverb>()
    private val attachedPresetReverbs = ConcurrentHashMap<Int, PresetReverb>()
    private val sessionMissCounts = ConcurrentHashMap<Int, Int>()
    private val stateLock = Any()

    @Volatile
    private var reapplyToggle: Boolean = false
    @Volatile
    private var lastReapplyMs: Long = 0L
    private var lastActiveMediaPiids: Set<Int> = emptySet()
    private val PIID_PATTERN = Pattern.compile("piid:(\\d+)")
    private val PKG_PATTERN = Pattern.compile("pkg:([a-zA-Z0-9_.-]+)")

    @Volatile
    private var fallbackEq: Equalizer? = null
    @Volatile
    private var fallbackLoudness: LoudnessEnhancer? = null
    @Volatile
    private var dpLiteMode: Boolean = false
    @Volatile
    private var dpMbcBandCount: Int = 5

    @Volatile
    private var currentMode: String = "prev"
    @Volatile
    private var currentBandOffsets: FloatArray = FloatArray(10) { 0f }
    @Volatile
    private var currentPreampOffset: Float = 0f
    @Volatile
    private var currentBalanceDb: Float = 0f

    // Mi 10S Harman Kardon daemon state
    @Volatile
    private var mi10sScenario: Mi10sScenario = Mi10sScenario.SMART
    @Volatile
    private var mi10sResolvedScenario: Mi10sScenario = Mi10sScenario.MUSIC
    @Volatile
    private var mi10sDetectedPkg: String = ""
    @Volatile
    private var mi10sMms0Enabled: Boolean = true
    @Volatile
    private var mi10sMaxBassBoost: Boolean = false
    @Volatile
    private var mi10sEarCompen: Mi10sEarCompen = Mi10sEarCompen.OFF
    @Volatile
    private var mi10sEq7Bands: List<Float> = Mi10sHarmanSpec.ZERO_EQ7
    @Volatile
    private var mi10sVolPct: Int = 50

    private val diagRing = ArrayDeque<String>()

    private fun logDiag(msg: String) {
        val ts = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())
        val line = "[$ts] $msg"
        synchronized(diagRing) {
            diagRing.addLast(line)
            while (diagRing.size > 100) diagRing.removeFirst()
        }
        println(line)
        System.out.flush()
    }

    private fun attachDiagListeners(dp: DynamicsProcessing, sessionId: Int) {
        try {
            dp.setEnableStatusListener { _, enabled ->
                logDiag("DAEMON_DP_ENABLE sid=$sessionId enabled=$enabled")
            }
        } catch (_: Throwable) {}
        try {
            dp.setControlStatusListener { _, controlGranted ->
                logDiag("DAEMON_DP_CONTROL sid=$sessionId control=$controlGranted")
            }
        } catch (_: Throwable) {}
    }

    private fun okReply(): String {
        if (currentMode != "off" && attached[0] == null && fallbackEq == null) {
            return "ERR:NO_SESSION0_PERM:${Process.myUid()}\n"
        }
        val eff = if (mi10sScenario == Mi10sScenario.SMART) mi10sResolvedScenario else mi10sScenario
        return "OK:$currentMode:${Process.myPid()}:V1662:${eff.key}:$mi10sDetectedPkg:${Process.myUid()}\n"
    }

    private fun buildDiagDump(): String {
        val dp0 = attached[0]
        val sb = StringBuilder()
        sb.appendLine(
            "mode=$currentMode pid=${Process.myPid()} ver=V1661 dpLite=$dpLiteMode mbc=$dpMbcBandCount " +
                "mi10s=${mi10sScenario.key}/${mi10sResolvedScenario.key}($mi10sDetectedPkg) " +
                "dp0Id=${dp0?.id} dp0Enabled=${dp0?.enabled} dp0Control=${dp0?.hasControl()} " +
                "fbEq=${fallbackEq?.enabled} fbLoud=${fallbackLoudness?.enabled}"
        )
        sb.appendLine("--- DAEMON_EVENTS ---")
        synchronized(diagRing) {
            diagRing.forEach { sb.appendLine(it) }
        }
        sb.appendLine("--- AUDIO_FLINGER ---")
        try {
            val p = Runtime.getRuntime().exec(
                arrayOf(
                    "sh",
                    "-c",
                    "dumpsys media.audio_flinger | grep -v threadLoop_standby | grep -iE 'Output thread|Effect Chains|DynamicsProcessing|Equalizer|Loudness|OFFLOAD|DIRECT|MMAP|MIXER|Session 0|Active|Tracks|standby' | head -n 120"
                )
            )
            p.waitFor(2, TimeUnit.SECONDS)
            sb.appendLine(p.inputStream.bufferedReader().use { it.readText() })
        } catch (t: Throwable) {
            sb.appendLine("AF_ERR:${t.message}")
        }
        sb.append("END_DIAG\n")
        return sb.toString()
    }

    private fun parseBandCsv(csv: String): FloatArray? {
        val parts = csv.split(",")
        if (parts.size < 10) return null
        return FloatArray(10) { i ->
            (parts[i].trim().toFloatOrNull() ?: 0f).coerceIn(-8f, 8f)
        }
    }

    private fun legacyBassVocalTo10Bands(bass: Float, vocal: Float): FloatArray {
        val b = bass.coerceIn(-8f, 8f)
        val v = vocal.coerceIn(-8f, 8f)
        val bw = floatArrayOf(0.75f, 1.00f, 0.90f, 0.45f, 0f, 0f, 0f, 0f, 0f, 0f)
        val vw = floatArrayOf(0f, 0f, 0f, 0.15f, 0.60f, 1.00f, 0.85f, 0.25f, 0f, 0f)
        return FloatArray(10) { i -> (b * bw[i] + v * vw[i]).coerceIn(-8f, 8f) }
    }

    private fun applyUserOffsets(base: FloatArray, isGlobal: Boolean, isOff: Boolean): FloatArray {
        if (isOff) return base
        val offsets = currentBandOffsets
        var allZero = true
        for (o in offsets) {
            if (o != 0f) {
                allZero = false
                break
            }
        }
        if (allZero) return base
        val scale = if (isGlobal) 1.0f else 0.35f
        val out = base.copyOf()
        for (i in 0 until minOf(out.size, offsets.size)) {
            out[i] = (out[i] + offsets[i].coerceIn(-8f, 8f) * scale).coerceIn(-12f, 15f)
        }
        return out
    }

    private fun buildMbcForDaemon(mode: String, bandCount: Int, effEps: Float): DynamicsProcessing.Mbc {
        val m = DynamicsProcessing.Mbc(true, true, bandCount)
        if (bandCount >= 5) {
            when (mode) {
                "off" -> {
                    for (i in 0 until 5) {
                        val f = floatArrayOf(200f, 800f, 3000f, 6000f, 18000f)[i]
                        m.setBand(i, DynamicsProcessing.MbcBand(true, f, 50f, 200f, 1.0f, 0f, 6f, -90f, 1.0f, 0.0f, 0.0f))
                    }
                }
                "mi10s" -> {
                    val effScenario = if (mi10sScenario == Mi10sScenario.SMART) mi10sResolvedScenario else mi10sScenario
                    val specs = Mi10sHarmanSpec.computeMi10sMbc5Bands(effScenario, mi10sMaxBassBoost, effEps)
                    for (i in 0 until 5) {
                        val s = specs[i]
                        m.setBand(i, DynamicsProcessing.MbcBand(true, s.cutoffHz, s.attackMs, s.releaseMs, s.ratio, s.thresholdDb, s.kneeWidthDb, s.noiseGateDb, s.expanderRatio, s.preGainDb, s.postGainDb))
                    }
                }
                "smooth" -> {
                    m.setBand(0, DynamicsProcessing.MbcBand(true, 160f, 35f, 140f, 1.3f, -14f, 6f, -65f, 1.0f, 0.3f, 1.0f + effEps))
                    m.setBand(1, DynamicsProcessing.MbcBand(true, 320f, 35f, 140f, 1.3f, -14f, 6f, -65f, 1.0f, 0.3f, 1.0f + effEps))
                    m.setBand(2, DynamicsProcessing.MbcBand(true, 1500f, 25f, 140f, 1.2f, -12f, 6f, -65f, 1.0f, 0.0f, 0.0f + effEps))
                    m.setBand(3, DynamicsProcessing.MbcBand(true, 3500f, 25f, 140f, 1.2f, -12f, 6f, -65f, 1.0f, 0.0f, 0.0f + effEps))
                    m.setBand(4, DynamicsProcessing.MbcBand(true, 20000f, 15f, 120f, 1.2f, -14f, 6f, -65f, 1.0f, 0.0f, 0.3f + effEps))
                }
                "beta" -> {
                    m.setBand(0, DynamicsProcessing.MbcBand(true, 200f, 12f, 70f, 1.5f, -14f, 6f, -90f, 1.0f, 1.4f, 3.5f + effEps))
                    m.setBand(1, DynamicsProcessing.MbcBand(true, 480f, 12f, 70f, 1.5f, -14f, 6f, -90f, 1.0f, 1.4f, 3.5f + effEps))
                    m.setBand(2, DynamicsProcessing.MbcBand(true, 1600f, 10f, 65f, 1.5f, -14f, 6f, -90f, 1.0f, 1.4f, 2.8f + effEps))
                    m.setBand(3, DynamicsProcessing.MbcBand(true, 3200f, 10f, 65f, 1.5f, -14f, 6f, -90f, 1.0f, 1.4f, 2.8f + effEps))
                    m.setBand(4, DynamicsProcessing.MbcBand(true, 20000f, 8f, 60f, 1.4f, -14f, 6f, -90f, 1.0f, 1.2f, 2.0f + effEps))
                }
                else -> {
                    // JBL Charge/Flip fast punchy 5-band MBC
                    m.setBand(0, DynamicsProcessing.MbcBand(true, 200f, 8f, 55f, 1.6f, -14f, 6f, -90f, 1.0f, 1.4f, 3.6f + effEps))
                    m.setBand(1, DynamicsProcessing.MbcBand(true, 450f, 10f, 55f, 1.6f, -14f, 6f, -90f, 1.0f, 1.3f, 3.2f + effEps))
                    m.setBand(2, DynamicsProcessing.MbcBand(true, 1600f, 10f, 60f, 1.4f, -14f, 6f, -90f, 1.0f, 1.1f, 2.8f + effEps))
                    m.setBand(3, DynamicsProcessing.MbcBand(true, 3400f, 8f, 55f, 1.4f, -14f, 6f, -90f, 1.0f, 1.2f, 3.0f + effEps))
                    m.setBand(4, DynamicsProcessing.MbcBand(true, 20000f, 8f, 55f, 1.4f, -14f, 6f, -90f, 1.0f, 1.2f, 2.6f + effEps))
                }
            }
        } else {
            when (mode) {
                "off" -> {
                    m.setBand(0, DynamicsProcessing.MbcBand(true, 420f, 50f, 200f, 1.0f, 0f, 6f, -90f, 1.0f, 0.0f, 0.0f))
                    m.setBand(1, DynamicsProcessing.MbcBand(true, 3200f, 50f, 200f, 1.0f, 0f, 6f, -90f, 1.0f, 0.0f, 0.0f))
                    m.setBand(2, DynamicsProcessing.MbcBand(true, 20000f, 50f, 200f, 1.0f, 0f, 6f, -90f, 1.0f, 0.0f, 0.0f))
                }
                "mi10s" -> {
                    val effScenario = if (mi10sScenario == Mi10sScenario.SMART) mi10sResolvedScenario else mi10sScenario
                    if (effScenario == Mi10sScenario.VOICE) {
                        m.setBand(0, DynamicsProcessing.MbcBand(true, 250f, 12f, 80f, 1.4f, -14f, 6f, -90f, 1.0f, 0.0f, -0.8f + effEps))
                        m.setBand(1, DynamicsProcessing.MbcBand(true, 5000f, 10f, 100f, 2.2f, -12f, 6f, -90f, 1.0f, 0.8f, 3.6f + effEps))
                        m.setBand(2, DynamicsProcessing.MbcBand(true, 18000f, 10f, 60f, 1.5f, -12f, 6f, -90f, 1.0f, 0.0f, 0.8f + effEps))
                    } else {
                        val bGain = if (mi10sMaxBassBoost) 4.6f else 3.0f
                        val mGain = if (mi10sMaxBassBoost) 3.8f else 2.3f
                        val tGain = if (mi10sMaxBassBoost) 3.8f else 2.1f
                        m.setBand(0, DynamicsProcessing.MbcBand(true, 250f, 10f, 50f, 2.0f, -12f, 6f, -90f, 1.0f, 0.4f, bGain + effEps))
                        m.setBand(1, DynamicsProcessing.MbcBand(true, 3000f, 10f, 50f, 2.0f, -16f, 6f, -90f, 1.0f, 0.4f, mGain + effEps))
                        m.setBand(2, DynamicsProcessing.MbcBand(true, 18000f, 10f, 50f, 2.0f, -12f, 6f, -90f, 1.0f, 0.4f, tGain + effEps))
                    }
                }
                "smooth" -> {
                    m.setBand(0, DynamicsProcessing.MbcBand(true, 280f, 35f, 140f, 1.3f, -14f, 6f, -65f, 1.0f, 0.3f, 1.0f + effEps))
                    m.setBand(1, DynamicsProcessing.MbcBand(true, 3500f, 25f, 140f, 1.2f, -12f, 6f, -65f, 1.0f, 0.0f, 0.0f + effEps))
                    m.setBand(2, DynamicsProcessing.MbcBand(true, 20000f, 15f, 120f, 1.2f, -14f, 6f, -65f, 1.0f, 0.0f, 0.3f + effEps))
                }
                "beta" -> {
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

    private fun buildParamsAndApply(dp: DynamicsProcessing, sessionId: Int, mode: String, eps: Float = 0f) {
        val isGlobal = sessionId == 0
        val isOff = mode == "off"
        val isSmooth = mode == "smooth"
        val isBeta = mode == "beta"
        val isMi10s = mode == "mi10s"
        val effEps = if (isOff) 0f else eps

        val eqGains = if (isMi10s) {
            if (!isGlobal) {
                FLAT_GAINS
            } else {
                val effScenario = if (mi10sScenario == Mi10sScenario.SMART) mi10sResolvedScenario else mi10sScenario
                Mi10sHarmanSpec.computeMi10s10BandGains(
                    effectiveScenario = effScenario,
                    volPct = mi10sVolPct,
                    mms0Enabled = mi10sMms0Enabled,
                    maxBassBoost = mi10sMaxBassBoost,
                    eq7Bands = mi10sEq7Bands,
                    earCompen = mi10sEarCompen
                )
            }
        } else {
            val baseGains = when {
                isOff -> FLAT_GAINS
                !isGlobal && isSmooth -> FLAT_GAINS
                !isGlobal && isBeta -> PER_SESSION_BETA_GAINS
                !isGlobal -> PER_SESSION_PREV_GAINS
                isBeta -> BETA_GAINS
                isSmooth -> SMOOTH_GAINS
                else -> PREV_GAINS
            }
            applyUserOffsets(baseGains, isGlobal, isOff)
        }

        val preEq = DynamicsProcessing.Eq(true, true, UNIFIED_CUTOFFS.size)
        for (i in UNIFIED_CUTOFFS.indices) {
            val g = if (effEps != 0f) (eqGains[i] + effEps).coerceIn(-12f, 15f) else eqGains[i]
            preEq.setBand(i, DynamicsProcessing.EqBand(true, UNIFIED_CUTOFFS[i], g))
        }

        val baseInputGain = when {
            isOff -> 0.0f
            !isGlobal && (isSmooth || isMi10s) -> 0.0f
            !isGlobal && isBeta -> 2.2f
            !isGlobal -> 2.2f
            isMi10s -> {
                val effScenario = if (mi10sScenario == Mi10sScenario.SMART) mi10sResolvedScenario else mi10sScenario
                Mi10sHarmanSpec.computeMi10sInputGainDb(effScenario, mi10sVolPct, mi10sMms0Enabled, mi10sMaxBassBoost)
            }
            isSmooth -> (0.5f + currentPreampOffset.coerceIn(-4f, 4f)).coerceIn(-6f, 10f)
            isBeta -> (5.5f + currentPreampOffset.coerceIn(-4f, 4f)).coerceIn(-6f, 10f)
            else -> (6.2f + currentPreampOffset.coerceIn(-4f, 4f)).coerceIn(-6f, 10f)
        }
        val bal = if (isGlobal && !isOff && !isMi10s) currentBalanceDb.coerceIn(-6f, 6f) else 0f
        if (kotlin.math.abs(bal) >= 0.05f) {
            val leftGain = if (bal > 0f) (baseInputGain - bal).coerceIn(-12f, 10f) else baseInputGain
            val rightGain = if (bal < 0f) (baseInputGain + bal).coerceIn(-12f, 10f) else baseInputGain
            try {
                dp.setInputGainbyChannel(0, leftGain + effEps)
                dp.setInputGainbyChannel(1, rightGain + effEps)
            } catch (_: Throwable) {
                dp.setInputGainAllChannelsTo(baseInputGain + effEps)
            }
        } else {
            dp.setInputGainAllChannelsTo(baseInputGain + effEps)
        }
        dp.setPreEqAllChannelsTo(preEq)

        if (isGlobal && !dpLiteMode) {
            dp.setMbcAllChannelsTo(buildMbcForDaemon(mode, dpMbcBandCount, effEps))

            val lim = when (mode) {
                "off" -> DynamicsProcessing.Limiter(true, true, 0, 5.0f, 100.0f, 1.0f, 0.0f, 0.0f)
                "mi10s" -> {
                    val effScenario = if (mi10sScenario == Mi10sScenario.SMART) mi10sResolvedScenario else mi10sScenario
                    val spec = Mi10sHarmanSpec.computeMi10sLimiter(effScenario, effEps)
                    DynamicsProcessing.Limiter(true, true, 0, spec.attackMs, spec.releaseMs, spec.ratio, spec.thresholdDb, spec.postGainDb)
                }
                "smooth" -> DynamicsProcessing.Limiter(true, true, 0, 2.0f, 80.0f, 8.0f, -0.5f, 0.0f + effEps)
                "beta" -> DynamicsProcessing.Limiter(true, true, 0, 1.0f, 45.0f, 14.0f, -4.0f, 3.0f + effEps)
                else -> DynamicsProcessing.Limiter(true, true, 0, 1.5f, 45.0f, 10.0f, -4.0f, 4.0f + effEps)
            }
            dp.setLimiterAllChannelsTo(lim)
        }
    }

    private fun reapplySession0InPlace(dp0: DynamicsProcessing, mode: String) {
        if (mode == "off") return
        reapplyToggle = !reapplyToggle
        val eps = if (reapplyToggle) 0.05f else 0.0f
        try {
            buildParamsAndApply(dp0, 0, mode, eps)
            try { dp0.setEnabled(true) } catch (_: Throwable) {}
            lastReapplyMs = System.currentTimeMillis()
            logDiag("DAEMON_REAPPLY mode=$mode eps=$eps")
        } catch (_: Throwable) {
            try { dp0.release() } catch (_: Throwable) {}
            try {
                attached[0] = createAndAttach(0, mode)
                lastReapplyMs = System.currentTimeMillis()
            } catch (_: Throwable) {}
        }
    }

    private data class ActiveAudioScan(val piids: Set<Int>, val activePkg: String?)

    private fun scanActiveMediaAudio(): ActiveAudioScan? {
        val out = mutableSetOf<Int>()
        var detectedPkg: String? = null
        var readAnyLine = false
        var proc: java.lang.Process? = null
        return try {
            proc = Runtime.getRuntime().exec(arrayOf("dumpsys", "audio"))
            BufferedReader(InputStreamReader(proc.inputStream)).use { br ->
                var line: String?
                while (br.readLine().also { line = it } != null) {
                    readAnyLine = true
                    val l = line!!
                    if (l.contains("state:started") && (l.contains("USAGE_MEDIA") || l.contains("USAGE_GAME"))) {
                        val m = PIID_PATTERN.matcher(l)
                        if (m.find()) {
                            m.group(1)?.toIntOrNull()?.let { out.add(it) }
                        }
                        val pm = PKG_PATTERN.matcher(l)
                        if (pm.find()) {
                            val pkg = pm.group(1)
                            if (!pkg.isNullOrBlank() && pkg != "com.vexel.downloader") {
                                detectedPkg = pkg
                            }
                        }
                    }
                }
            }
            val finished = proc.waitFor(1500, TimeUnit.MILLISECONDS)
            if (!finished) {
                proc.destroyForcibly()
                return null
            }
            if (readAnyLine) ActiveAudioScan(out, detectedPkg) else null
        } catch (_: Throwable) {
            try { proc?.destroyForcibly() } catch (_: Throwable) {}
            null
        }
    }

    private fun createAndAttach(sessionId: Int, mode: String): DynamicsProcessing {
        val isGlobal = sessionId == 0

        fun tryBuild(mbcBands: Int): DynamicsProcessing {
            val cb = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                2, true, UNIFIED_CUTOFFS.size, isGlobal, if (isGlobal) mbcBands else 0, false, 0, isGlobal
            )
            cb.setPreferredFrameDuration(10.0f)
            val dp = DynamicsProcessing(Int.MAX_VALUE, sessionId, cb.build())
            dpLiteMode = false
            dpMbcBandCount = mbcBands
            attachDiagListeners(dp, sessionId)
            buildParamsAndApply(dp, sessionId, mode)
            val rc = dp.setEnabled(true)
            logDiag("DAEMON_DP_ATTACHED sid=$sessionId tier=1 mbc=$mbcBands id=${dp.id} rc=$rc enabled=${dp.enabled} control=${dp.hasControl()}")
            return dp
        }

        return try {
            tryBuild(5)
        } catch (_: Throwable) {
            try {
                tryBuild(3)
            } catch (tier1Err: Throwable) {
                logDiag("TIER1_DP_FAILED sid=$sessionId err=${tier1Err.javaClass.simpleName}:${tier1Err.message}")
                val liteCb = DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                    2, true, UNIFIED_CUTOFFS.size, false, 0, false, 0, false
                )
                dpLiteMode = true
                val dpLite = DynamicsProcessing(0, sessionId, liteCb.build())
                attachDiagListeners(dpLite, sessionId)
                buildParamsAndApply(dpLite, sessionId, mode)
                val rc = dpLite.setEnabled(true)
                logDiag("DAEMON_DP_ATTACHED sid=$sessionId tier=2 id=${dpLite.id} rc=$rc enabled=${dpLite.enabled} control=${dpLite.hasControl()}")
                dpLite
            }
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

    private fun updateTuningInPlace(bands: FloatArray, preamp: Float, balance: Float = 0f) {
        synchronized(stateLock) {
            currentBandOffsets = FloatArray(10) { i -> bands.getOrElse(i) { 0f }.coerceIn(-8f, 8f) }
            currentPreampOffset = preamp.coerceIn(-4f, 4f)
            currentBalanceDb = balance.coerceIn(-6f, 6f)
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
            "mi10s" -> "mi10s"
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
                            sock.tcpNoDelay = true
                            sock.soTimeout = 1500
                            val line = BufferedReader(InputStreamReader(sock.getInputStream())).readLine()?.trim().orEmpty()
                            val reply = when {
                                line == "PING" -> okReply()
                                line == "STOP" -> {
                                    try {
                                        sock.getOutputStream().write("OK:STOPPED\n".toByteArray(Charsets.UTF_8))
                                        sock.getOutputStream().flush()
                                    } catch (_: Throwable) {}
                                    try { sock.close() } catch (_: Throwable) {}
                                    try { srv.close() } catch (_: Throwable) {}
                                    cleanupAll()
                                    System.exit(0)
                                    ""
                                }
                                line == "DIAG" -> buildDiagDump()
                                line == "REAPPLY" -> {
                                    synchronized(stateLock) {
                                        val m = currentMode
                                        if (m != "off") {
                                            val dp0 = attached[0]
                                            if (dp0 != null) {
                                                reapplySession0InPlace(dp0, m)
                                            } else if (fallbackEq == null) {
                                                try {
                                                    attached[0] = createAndAttach(0, m)
                                                    lastReapplyMs = System.currentTimeMillis()
                                                } catch (_: Throwable) {
                                                    applyLegacyFallback(m)
                                                }
                                            } else {
                                                try { fallbackEq?.enabled = true } catch (_: Throwable) {}
                                                try { fallbackLoudness?.enabled = true } catch (_: Throwable) {}
                                            }
                                        }
                                    }
                                    okReply()
                                }
                                line.startsWith("MI10S:") -> {
                                    val parts = line.removePrefix("MI10S:").split("|")
                                    val sc = Mi10sScenario.fromKey(parts.getOrNull(0))
                                    val mms0 = parts.getOrNull(1)?.trim() != "0"
                                    val maxBass = parts.getOrNull(2)?.trim() == "1"
                                    val ear = Mi10sEarCompen.fromKey(parts.getOrNull(3))
                                    val eq7 = Mi10sHarmanSpec.parseEq7(parts.getOrNull(4))
                                    val vol = parts.getOrNull(5)?.trim()?.toIntOrNull()?.coerceIn(0, 100) ?: mi10sVolPct
                                    synchronized(stateLock) {
                                        mi10sScenario = sc
                                        if (sc != Mi10sScenario.SMART) {
                                            mi10sResolvedScenario = sc
                                            mi10sDetectedPkg = ""
                                        }
                                        mi10sMms0Enabled = mms0
                                        mi10sMaxBassBoost = maxBass
                                        mi10sEarCompen = ear
                                        mi10sEq7Bands = eq7
                                        mi10sVolPct = vol
                                        if (currentMode == "mi10s") {
                                            attached[0]?.let { dp0 ->
                                                try {
                                                    buildParamsAndApply(dp0, 0, "mi10s")
                                                    if (!dp0.enabled) dp0.setEnabled(true)
                                                } catch (_: Throwable) {}
                                            }
                                        }
                                    }
                                    okReply()
                                }
                                line.startsWith("MODE:") -> {
                                    val parts = line.removePrefix("MODE:").split("|")
                                    val target = parts.getOrNull(0)?.trim().orEmpty()
                                    val p1 = parts.getOrNull(1)?.trim().orEmpty()
                                    val p2 = parts.getOrNull(2)?.trim()
                                    val p3 = parts.getOrNull(3)?.trim()
                                    if (p1.contains(",")) {
                                        parseBandCsv(p1)?.let { currentBandOffsets = it }
                                        p2?.toFloatOrNull()?.let { currentPreampOffset = it.coerceIn(-4f, 4f) }
                                        currentBalanceDb = p3?.toFloatOrNull()?.coerceIn(-6f, 6f) ?: 0f
                                    } else {
                                        val b = p1.toFloatOrNull()
                                        val v = p2?.toFloatOrNull()
                                        if (b != null || v != null) {
                                            currentBandOffsets = legacyBassVocalTo10Bands(b ?: 0f, v ?: 0f)
                                            currentPreampOffset = 0f
                                            currentBalanceDb = 0f
                                        }
                                    }
                                    switchMode(target)
                                    okReply()
                                }
                                line.startsWith("TUNE10:") -> {
                                    val parts = line.removePrefix("TUNE10:").split("|")
                                    val bands = parseBandCsv(parts.getOrNull(0).orEmpty()) ?: FloatArray(10) { 0f }
                                    val preamp = parts.getOrNull(1)?.trim()?.toFloatOrNull() ?: 0f
                                    val balance = parts.getOrNull(2)?.trim()?.toFloatOrNull() ?: 0f
                                    updateTuningInPlace(bands, preamp, balance)
                                    okReply()
                                }
                                line.startsWith("TUNE:") -> {
                                    val parts = line.removePrefix("TUNE:").split("|")
                                    val b = parts.getOrNull(0)?.trim()?.toFloatOrNull() ?: 0f
                                    val v = parts.getOrNull(1)?.trim()?.toFloatOrNull() ?: 0f
                                    updateTuningInPlace(legacyBassVocalTo10Bands(b, v), 0f, 0f)
                                    okReply()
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

    /**
     * Android 11 (SDK 30) libaudioeffect_jni.so calls strlen(opPackageName) on ActivityThread.currentOpPackageName()
     * inside AudioEffect.<init>; in standalone app_process without ActivityThread, currentOpPackageName() is null -> SIGSEGV!
     * Initialize Looper + ActivityThread.systemMain() (with reflection fallback setting mBoundApplication.appInfo.packageName)
     * so currentOpPackageName() is guaranteed non-null under both uid=0 (Root) and uid=2000 (Shizuku/Shell).
     */
    private fun ensureActivityThreadForAudioEffect() {
        // Only Android 11 (SDK 30) and below segfault in libaudioeffect_jni.so when opPackageName is null.
        // Skip completely on Android 12+ so newer OEMs run the exact original standalone daemon path.
        if (android.os.Build.VERSION.SDK_INT > android.os.Build.VERSION_CODES.R) return
        try {
            if (android.os.Looper.getMainLooper() == null) {
                @Suppress("DEPRECATION")
                android.os.Looper.prepareMainLooper()
            }
        } catch (_: Throwable) {}
        try {
            val atClass = Class.forName("android.app.ActivityThread")
            val targetPkg = when (Process.myUid()) {
                2000 -> "com.android.shell"
                0 -> "android"
                else -> "com.vexel.downloader"
            }
            var at = atClass.getMethod("currentActivityThread").invoke(null)
            if (at == null) {
                at = runCatching { atClass.getMethod("systemMain").invoke(null) }.getOrNull()
                    ?: atClass.getMethod("currentActivityThread").invoke(null)
            }
            if (at != null) {
                // Android 11 ActivityThread.currentOpPackageName() reads mInitialApplication.getOpPackageName() -> ContextImpl.mOpPackageName
                val app = runCatching { atClass.getMethod("getApplication").invoke(at) }.getOrNull()
                if (app != null) {
                    var ctxObj: Any? = app
                    while (ctxObj is android.content.ContextWrapper) {
                        ctxObj = ctxObj.baseContext
                    }
                    if (ctxObj != null) {
                        for (fieldName in listOf("mOpPackageName", "mBasePackageName")) {
                            runCatching {
                                val f = ctxObj.javaClass.getDeclaredField(fieldName).apply { isAccessible = true }
                                f.set(ctxObj, targetPkg)
                            }
                        }
                    }
                }
            }
            val resolved = runCatching { atClass.getMethod("currentOpPackageName").invoke(null) }.getOrNull()
            println("AT_INIT_OK uid=${Process.myUid()} opPkg=$resolved")
            System.out.flush()
        } catch (t: Throwable) {
            println("AT_INIT_WARN: ${t.javaClass.simpleName}: ${t.message}")
            System.out.flush()
        }
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val initialMode = args.firstOrNull()?.lowercase() ?: "prev"

        ensureActivityThreadForAudioEffect()

        try {
            File(PID_FILE).writeText(Process.myPid().toString())
        } catch (_: Throwable) {}

        Runtime.getRuntime().addShutdownHook(Thread { cleanupAll() })

        startControlSocketServer()
        switchMode(initialMode)
        println("HarmanDaemonMain V1662 ACTIVE mode=$currentMode pid=${Process.myPid()}")
        System.out.flush()

        while (true) {
            try {
                val modeSnap = currentMode
                val scan = if (modeSnap != "off") scanActiveMediaAudio() else null
                val activePiids = scan?.piids
                synchronized(stateLock) {
                    if (currentMode == modeSnap) {
                        var smartSwitched = false
                        if (modeSnap == "mi10s" && mi10sScenario == Mi10sScenario.SMART && scan?.activePkg != null) {
                            val nextSc = Mi10sHarmanSpec.classifyPackageName(scan.activePkg)
                            if (nextSc != mi10sResolvedScenario || scan.activePkg != mi10sDetectedPkg) {
                                mi10sResolvedScenario = nextSc
                                mi10sDetectedPkg = scan.activePkg
                                smartSwitched = true
                                logDiag("SMART_DETECT pkg=${scan.activePkg} -> ${nextSc.key}")
                            }
                        }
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
                                    val en = dp0.enabled
                                    val ctrl = dp0.hasControl()
                                    if (!en || !ctrl) {
                                        logDiag("WATCHDOG_CHECK enabled=$en hasControl=$ctrl")
                                    }
                                    if (!ctrl) {
                                        try { dp0.release() } catch (_: Throwable) {}
                                        try {
                                            attached[0] = createAndAttach(0, modeSnap)
                                            logDiag("WATCHDOG_REATTACHED ok=true")
                                        } catch (re: Throwable) {
                                            logDiag("WATCHDOG_REATTACH_ERR ${re.message}")
                                        }
                                    } else {
                                        if (!en) {
                                            dp0.setEnabled(true)
                                        }
                                        val expectedBand1 = if (modeSnap == "mi10s") {
                                            val effScenario = if (mi10sScenario == Mi10sScenario.SMART) mi10sResolvedScenario else mi10sScenario
                                            Mi10sHarmanSpec.computeMi10s10BandGains(
                                                effScenario, mi10sVolPct, mi10sMms0Enabled, mi10sMaxBassBoost, mi10sEq7Bands, mi10sEarCompen
                                            )[1]
                                        } else {
                                            (when (modeSnap) {
                                                "beta" -> BETA_GAINS[1]
                                                "smooth" -> SMOOTH_GAINS[1]
                                                else -> PREV_GAINS[1]
                                            } + currentBandOffsets[1].coerceIn(-8f, 8f)).coerceIn(-12f, 15f)
                                        }
                                        val actualBand1 = try {
                                            dp0.getPreEqBandByChannelIndex(0, 1).gain
                                        } catch (_: Throwable) {
                                            null
                                        }
                                        val drifted = actualBand1 != null && kotlin.math.abs(actualBand1 - expectedBand1) > 0.5f
                                        val newlyStarted = if (activePiids != null) {
                                            val diff = activePiids - lastActiveMediaPiids
                                            lastActiveMediaPiids = activePiids
                                            diff
                                        } else {
                                            emptySet()
                                        }
                                        val nowMs = System.currentTimeMillis()
                                        if (smartSwitched || drifted || (newlyStarted.isNotEmpty() && nowMs - lastReapplyMs >= 1200L)) {
                                            reapplySession0InPlace(dp0, modeSnap)
                                        }
                                    }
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
