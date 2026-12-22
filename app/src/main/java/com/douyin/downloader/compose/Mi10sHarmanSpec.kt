package com.douyin.downloader.compose

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.round

enum class Mi10sScenario(
    val id: Int,
    val key: String,
    val label: String,
    val shortDesc: String
) {
    SMART(4, "smart", "Thông minh", "Tự nhận diện Nhạc, Video hoặc Giọng nói theo ứng dụng đang phát."),
    MUSIC(1, "music", "Nhạc", "Chuỗi NORM: MBC0 5 băng tần, EQ động MMS0 và giới hạn đỉnh LMT0 -1.0 dB."),
    VIDEO(2, "video", "Video", "Chuỗi MOVI: nền MBC0 5 băng tần kết hợp nén tổng SBC0 kéo rõ thoại và hiệu ứng phim."),
    VOICE(3, "voice", "Giọng nói", "Chuỗi VEM0: EQ 5 tầng Biquad và cửa sổ nén thoại 250–5000 Hz giúp lời nói tách biệt.");

    companion object {
        fun fromKey(k: String?): Mi10sScenario =
            entries.firstOrNull { it.key.equals(k, ignoreCase = true) } ?: SMART
    }
}

enum class Mi10sEarCompen(
    val id: Int,
    val key: String,
    val label: String,
    val detail: String
) {
    OFF(0, "off", "Tắt", "Giữ nguyên đáp tuyến gốc"),
    UNDER_30(1, "u30", "Dưới 30 tuổi", "6.5 kHz +5.5 dB (Q = 0.707)"),
    AGE_30_60(2, "30_60", "30–60 tuổi", "6.0 kHz +6.0 dB (Q = 0.707)"),
    OVER_60(3, "o60", "Trên 60 tuổi", "4.0 kHz +8.0 dB (Q = 0.707)");

    companion object {
        fun fromKey(k: String?): Mi10sEarCompen =
            entries.firstOrNull { it.key.equals(k, ignoreCase = true) } ?: OFF
    }
}

data class Mi10sEqPreset(
    val id: String,
    val name: String,
    val bands7: List<Float>
)

data class Mi10sMbcBandSpec(
    val cutoffHz: Float,
    val attackMs: Float,
    val releaseMs: Float,
    val ratio: Float,
    val thresholdDb: Float,
    val kneeWidthDb: Float,
    val noiseGateDb: Float,
    val expanderRatio: Float,
    val preGainDb: Float,
    val postGainDb: Float
)

data class Mi10sLimiterSpec(
    val attackMs: Float,
    val releaseMs: Float,
    val ratio: Float,
    val thresholdDb: Float,
    val postGainDb: Float
)

data class Mi10sDspSpecRow(
    val title: String,
    val value: String
)

/**
 * Exact DSP parameters extracted from Xiaomi Mi 10S (M2102J2SC / thyme):
 * - misound_res_spk.bin (MODL #0..#21, NORM/MOVI/GAME/SYSS/HMBU, MBC0 5-band, SBC0, PBE0, LMT0)
 * - adsp.b11 / adsp.b12 (MisoundFX4_VoiceEnhancer_Impl VEM0 5-stage Biquad + 512-tap 250-5000Hz FIR + 3 dynamics profiles, EarCompen_Impl, EQ_Impl 7-band)
 * - MiSound.apk (11 MIUI 7-band EQ presets)
 * - audio.primary.kona.so (Smart scenario app package classifier)
 */
object Mi10sHarmanSpec {
    const val EQ7_COUNT = 7
    const val MIN_EQ7_DB = -8f
    const val MAX_EQ7_DB = 8f

    // Exact center frequencies from adsp.b11 MisoundFX4_EQ_Impl (0xa11244..0xa1125c)
    val EQ7_FREQS_HZ = floatArrayOf(130f, 175f, 400f, 1000f, 2400f, 5650f, 8400f)
    val EQ7_LABELS = listOf("130", "175", "400", "1k", "2.4k", "5.6k", "8.4k")
    val EQ7_FULL_LABELS = listOf("130 Hz", "175 Hz", "400 Hz", "1 kHz", "2.4 kHz", "5.65 kHz", "8.4 kHz")
    val ZERO_EQ7: List<Float> = List(EQ7_COUNT) { 0f }

    // Unified 10-band DynamicsProcessing cutoffs shared with HarmanKardonEngine & HarmanDaemonMain
    private val TARGET_10_FREQS_HZ = floatArrayOf(
        80f, 140f, 250f, 450f, 850f, 1700f, 3400f, 6500f, 12000f, 20000f
    )

    // 11 authentic MIUI 7-band EQ presets from MiSound.apk (array/dirac_equalizer_preset_values)
    val BUILT_IN_EQ7_PRESETS: List<Mi10sEqPreset> = listOf(
        Mi10sEqPreset("flat", "Mặc định", listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f)),
        Mi10sEqPreset("rock", "Rock", listOf(4f, 2f, -2f, 0f, -2f, -2f, 4f)),
        Mi10sEqPreset("jazz", "Jazz", listOf(0f, 0f, 0f, -2f, -3f, 0f, 0f)),
        Mi10sEqPreset("pop", "Pop", listOf(0f, -3f, -5f, 0f, 0f, -3f, 0f)),
        Mi10sEqPreset("classical", "Cổ điển", listOf(0f, 0f, 0f, 0f, 3f, 6f, 6f)),
        Mi10sEqPreset("hiphop", "Hip-hop", listOf(3f, 3f, -3f, 0f, -3f, 0f, 2f)),
        Mi10sEqPreset("blues", "Blues", listOf(2f, 4f, -6f, 4f, 0f, 1f, 2f)),
        Mi10sEqPreset("electronic", "Điện tử", listOf(3f, 3f, -1f, 0f, -3f, 0f, 0f)),
        Mi10sEqPreset("country", "Đồng quê", listOf(0f, 0f, -2f, -2f, 2f, 2f, 0f)),
        Mi10sEqPreset("dance", "Dance", listOf(0f, 4f, 2f, 0f, -2f, -2f, 4f)),
        Mi10sEqPreset("metal", "Metal", listOf(2f, 0f, 0f, -2f, -4f, 0f, 0f))
    )

    // Base 10-band acoustic curves derived from Mi 10S MODL + ACDB IIR (safe default vs max bass)
    private val NORM_SAFE_BASE = floatArrayOf(1.5f, 5.8f, 4.2f, 1.5f, -0.5f, 0.4f, -2.2f, 1.2f, 3.6f, 2.6f)
    private val NORM_MAX_BASS_BASE = floatArrayOf(4.5f, 9.8f, 7.6f, 3.2f, -0.8f, 0.4f, -2.5f, 1.2f, 4.0f, 3.0f)

    // Video (MOVI) shares MODL curve with slight dialog presence lift around 1.7-3.4kHz
    private val MOVI_SAFE_BASE = floatArrayOf(1.8f, 5.6f, 4.0f, 1.4f, -0.2f, 1.0f, -1.6f, 1.2f, 3.4f, 2.4f)
    private val MOVI_MAX_BASS_BASE = floatArrayOf(4.8f, 9.6f, 7.4f, 3.0f, -0.5f, 1.0f, -1.8f, 1.2f, 3.8f, 2.8f)

    // Exact 5-stage Biquad response of VEM0 (adsp.b12 @ 0x98e90) + gentle sub-250Hz trim for 250-5000Hz voice window:
    // 200Hz +4.2dB, 1kHz -1.2dB, 2.5-3kHz +2.9dB, 6-7kHz de-esser dip, 10-16kHz +3..+4dB air
    private val VEM0_VOICE_BASE = floatArrayOf(-2.5f, 1.2f, 4.0f, 2.4f, -0.8f, 1.6f, 2.6f, -1.2f, 3.2f, 3.8f)

    // EarCompen_Impl curves from adsp.b11 (scaled safely for speaker + headphone use)
    private val EAR_U30 = floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0.6f, 3.2f, 2.4f, 1.2f)
    private val EAR_30_60 = floatArrayOf(0f, 0f, 0f, 0f, 0f, 0.4f, 1.2f, 3.8f, 2.8f, 1.4f)
    private val EAR_O60 = floatArrayOf(0f, 0f, 0f, 0f, 0.4f, 1.4f, 4.2f, 4.0f, 2.4f, 1.0f)

    // Smart Scenario package classification lists from audio.primary.kona.so (0xc57e4, 0xc5f64, 0xc66e4)
    private val VIDEO_PACKAGES = setOf(
        "com.google.android.youtube",
        "com.ss.android.ugc.aweme",
        "com.ss.android.ugc.trill",
        "com.zhiliaoapp.musically",
        "com.ss.android.ugc.live",
        "com.ss.android.article.video",
        "tv.danmaku.bili",
        "com.miui.video",
        "com.miui.videoplayer",
        "com.smile.gifmaker",
        "com.kuaishou.nebula",
        "com.youku.phone",
        "com.qiyi.video",
        "com.tencent.qqlive",
        "com.baidu.haokan",
        "org.videolan.vlc",
        "com.hunantv.imgo.activity",
        "com.amazon.avod.thirdpartyclient",
        "com.mxtech.videoplayer.ad",
        "com.mxtech.videoplayer.pro",
        "com.mxtech.ffmpeg.v7_neon",
        "com.google.android.videos",
        "com.playit.videoplayer",
        "com.vidmix.app",
        "com.sina.weibo",
        "com.netflix.mediaclient",
        "com.facebook.katana"
    )

    private val VOICE_PACKAGES = setOf(
        "com.google.android.apps.podcasts",
        "com.ximalaya.ting.android",
        "com.ximalaya.ting.himalaya",
        "com.miui.fmradio",
        "com.miui.fm",
        "com.itings.myradio",
        "com.tencent.radio",
        "com.appgeneration.itunerfree",
        "com.podcast.podcasts",
        "com.jonathanantoine.Podcasts",
        "com.streema.podcast",
        "bubei.tingshu",
        "com.audible.application",
        "com.zing.zalo"
    )

    private val MUSIC_PACKAGES = setOf(
        "com.spotify.music",
        "com.google.android.apps.youtube.music",
        "com.apple.android.music",
        "com.zing.mp3",
        "com.nhaccuatui",
        "com.miui.player",
        "com.tencent.qqmusic",
        "com.netease.cloudmusic",
        "com.kugou.android",
        "com.tencent.ibg.joox",
        "com.google.android.music",
        "com.ting.mp3.android",
        "com.duomi.android",
        "com.sds.android.ttpod",
        "com.migu.music.mini",
        "cmccwm.mobilemusic",
        "com.soundcloud.android"
    )

    fun classifyPackageName(pkg: String?): Mi10sScenario {
        val clean = pkg?.trim()?.lowercase().orEmpty()
        if (clean.isEmpty()) return Mi10sScenario.MUSIC
        if (clean in VOICE_PACKAGES || clean.contains("podcast") || clean.contains("radio") || clean.contains("fmradio")) {
            return Mi10sScenario.VOICE
        }
        if (clean in VIDEO_PACKAGES || clean.contains("video") || clean.contains("youtube") && !clean.contains("music") ||
            clean.contains("tiktok") || clean.contains("aweme") || clean.contains("bili") || clean.contains("netflix")
        ) {
            return Mi10sScenario.VIDEO
        }
        if (clean in MUSIC_PACKAGES || clean.contains("music") || clean.contains("spotify") || clean.contains("mp3")) {
            return Mi10sScenario.MUSIC
        }
        return Mi10sScenario.MUSIC
    }

    fun clampEq7(v: Float): Float {
        val snapped = round(v.coerceIn(MIN_EQ7_DB, MAX_EQ7_DB) * 2f) / 2f
        return if (snapped == -0.0f) 0f else snapped
    }

    fun normalizeEq7(bands: List<Float>): List<Float> =
        List(EQ7_COUNT) { i -> clampEq7(bands.getOrElse(i) { 0f }) }

    fun serializeEq7(bands: List<Float>): String =
        normalizeEq7(bands).joinToString(",") {
            if (abs(it - round(it)) < 0.01f) round(it).toInt().toString() else String.format(java.util.Locale.US, "%.1f", it)
        }

    fun parseEq7(raw: String?): List<Float> {
        if (raw.isNullOrBlank()) return ZERO_EQ7
        val parts = raw.split(",")
        if (parts.size < EQ7_COUNT) return ZERO_EQ7
        return List(EQ7_COUNT) { i -> clampEq7(parts[i].trim().toFloatOrNull() ?: 0f) }
    }

    fun findMatchingPresetId(bands7: List<Float>): String? {
        val norm = normalizeEq7(bands7)
        return BUILT_IN_EQ7_PRESETS.firstOrNull { preset ->
            preset.bands7.indices.all { idx -> abs(preset.bands7[idx] - norm[idx]) < 0.05f }
        }?.id
    }

    /**
     * Log-frequency interpolation from Mi 10S 7-band EQ (130..8400 Hz) onto Vexel's 10 unified PreEQ bands.
     */
    fun project7BandsTo10Bands(bands7: List<Float>): FloatArray {
        val src = FloatArray(EQ7_COUNT) { i -> clampEq7(bands7.getOrElse(i) { 0f }) }
        val out = FloatArray(TARGET_10_FREQS_HZ.size)
        for (i in TARGET_10_FREQS_HZ.indices) {
            val f = TARGET_10_FREQS_HZ[i]
            out[i] = when {
                f <= EQ7_FREQS_HZ.first() -> src.first() * 0.75f
                f >= EQ7_FREQS_HZ.last() -> {
                    val decay = if (f > 15000f) 0.65f else 0.85f
                    src.last() * decay
                }
                else -> {
                    var lo = 0
                    for (k in 0 until EQ7_COUNT - 1) {
                        if (f >= EQ7_FREQS_HZ[k] && f <= EQ7_FREQS_HZ[k + 1]) {
                            lo = k
                            break
                        }
                    }
                    val t = ((ln(f.toDouble()) - ln(EQ7_FREQS_HZ[lo].toDouble())) /
                        (ln(EQ7_FREQS_HZ[lo + 1].toDouble()) - ln(EQ7_FREQS_HZ[lo].toDouble()))).toFloat().coerceIn(0f, 1f)
                    src[lo] * (1f - t) + src[lo + 1] * t
                }
            }
        }
        return out
    }

    /**
     * Volume-adaptive MMS0 curve modeled on Mi 10S MODL #0..#9 (16-step volume table).
     * Low volume (<45%): lifts bass (125-160 Hz) and air (8-10 kHz).
     * High volume (>72%): trims low bass progressively to prevent speaker distortion.
     */
    fun computeMms0VolumeDelta(volPct: Int, effectiveScenario: Mi10sScenario, maxBassBoost: Boolean): FloatArray {
        val v = volPct.coerceIn(0, 100)
        val out = FloatArray(TARGET_10_FREQS_HZ.size)
        val isVoice = effectiveScenario == Mi10sScenario.VOICE
        if (v < 45) {
            val s = ((45 - v) / 45f).coerceIn(0f, 1f)
            val bassScale = when {
                isVoice -> 0.45f
                maxBassBoost -> 1.45f
                else -> 1.0f
            }
            val lowCurve = floatArrayOf(2.4f, 3.6f, 2.4f, 0.8f, 0f, 0f, 0f, 0.8f, 2.2f, 1.8f)
            for (i in out.indices) {
                val mult = if (i <= 3) bassScale else 1.0f
                out[i] = lowCurve[i] * s * mult
            }
        } else if (v > 72) {
            val s = ((v - 72) / 28f).coerceIn(0f, 1f)
            val trimScale = if (isVoice) 0.5f else if (maxBassBoost) 0.85f else 1.0f
            val highTrim = floatArrayOf(-3.8f, -4.4f, -2.6f, -1.0f, 0f, 0f, 0f, 0f, 0f, 0f)
            for (i in out.indices) {
                out[i] = highTrim[i] * s * trimScale
            }
        }
        return out
    }

    fun computeMi10s10BandGains(
        effectiveScenario: Mi10sScenario,
        volPct: Int,
        mms0Enabled: Boolean,
        maxBassBoost: Boolean,
        eq7Bands: List<Float>,
        earCompen: Mi10sEarCompen
    ): FloatArray {
        val resolved = if (effectiveScenario == Mi10sScenario.SMART) Mi10sScenario.MUSIC else effectiveScenario
        val base = when (resolved) {
            Mi10sScenario.VOICE -> VEM0_VOICE_BASE
            Mi10sScenario.VIDEO -> if (maxBassBoost) MOVI_MAX_BASS_BASE else MOVI_SAFE_BASE
            else -> if (maxBassBoost) NORM_MAX_BASS_BASE else NORM_SAFE_BASE
        }
        val mmsDelta = if (mms0Enabled) computeMms0VolumeDelta(volPct, resolved, maxBassBoost) else FloatArray(10)
        val eqProj = project7BandsTo10Bands(eq7Bands)
        val earCurve = when (earCompen) {
            Mi10sEarCompen.UNDER_30 -> EAR_U30
            Mi10sEarCompen.AGE_30_60 -> EAR_30_60
            Mi10sEarCompen.OVER_60 -> EAR_O60
            Mi10sEarCompen.OFF -> FloatArray(10)
        }
        return FloatArray(10) { i ->
            (base[i] + mmsDelta[i] + eqProj[i] + earCurve[i]).coerceIn(-12f, 15f)
        }
    }

    fun computeMi10sInputGainDb(
        effectiveScenario: Mi10sScenario,
        volPct: Int,
        mms0Enabled: Boolean,
        maxBassBoost: Boolean
    ): Float {
        val resolved = if (effectiveScenario == Mi10sScenario.SMART) Mi10sScenario.MUSIC else effectiveScenario
        val base = when (resolved) {
            Mi10sScenario.VOICE -> 1.8f
            Mi10sScenario.VIDEO -> if (maxBassBoost) 3.4f else 2.2f
            else -> if (maxBassBoost) 3.8f else 2.4f
        }
        val highVolTrim = if (mms0Enabled && volPct > 78) {
            -((volPct - 78) / 22f) * 1.4f
        } else 0f
        return (base + highVolTrim).coerceIn(-4f, 6f)
    }

    /**
     * Exact 5-band MBC0 parameters from misound_res_spk.bin (NORM/MOVI) and VEM0 250-5000Hz voice window (adsp.b12).
     */
    fun computeMi10sMbc5Bands(
        effectiveScenario: Mi10sScenario,
        maxBassBoost: Boolean,
        eps: Float = 0f
    ): List<Mi10sMbcBandSpec> {
        val resolved = if (effectiveScenario == Mi10sScenario.SMART) Mi10sScenario.MUSIC else effectiveScenario
        return if (resolved == Mi10sScenario.VOICE) {
            // VEM0 voice window: 250-5000 Hz split across 3 voice profiles from adsp.b12 (10/80/-12, 10/100/-12, 15/120/-8)
            listOf(
                Mi10sMbcBandSpec(250f, 12f, 80f, 1.4f, -14f, 6f, -90f, 1.0f, 0.0f, -0.8f + eps),
                Mi10sMbcBandSpec(800f, 10f, 80f, 2.0f, -12f, 6f, -90f, 1.0f, 0.6f, 3.0f + eps),
                Mi10sMbcBandSpec(2500f, 10f, 100f, 2.2f, -12f, 6f, -90f, 1.0f, 0.8f, 3.8f + eps),
                Mi10sMbcBandSpec(5000f, 15f, 120f, 2.0f, -8f, 6f, -90f, 1.0f, 0.6f, 3.2f + eps),
                Mi10sMbcBandSpec(18000f, 10f, 60f, 1.5f, -12f, 6f, -90f, 1.0f, 0.0f, 0.8f + eps)
            )
        } else {
            // Exact MBC0 cutoffs (200 / 800 / 3000 / 6000 / 18000 Hz), Ratio 2:1, Atk 10ms, Rel 50ms, Thresh -12/-12/-16/-12/-12
            val makeup = if (maxBassBoost) {
                floatArrayOf(5.0f, 3.0f, 4.0f, 4.0f, 4.0f)
            } else {
                floatArrayOf(3.2f, 1.8f, 2.4f, 2.2f, 2.0f)
            }
            val pre = if (maxBassBoost) 0.6f else 0.2f
            listOf(
                Mi10sMbcBandSpec(200f, 10f, 50f, 2.0f, -12f, 6f, -90f, 1.0f, pre, makeup[0] + eps),
                Mi10sMbcBandSpec(800f, 10f, 50f, 2.0f, -12f, 6f, -90f, 1.0f, pre, makeup[1] + eps),
                Mi10sMbcBandSpec(3000f, 10f, 50f, 2.0f, -16f, 6f, -90f, 1.0f, pre, makeup[2] + eps),
                Mi10sMbcBandSpec(6000f, 10f, 50f, 2.0f, -12f, 6f, -90f, 1.0f, pre, makeup[3] + eps),
                Mi10sMbcBandSpec(18000f, 10f, 50f, 2.0f, -12f, 6f, -90f, 1.0f, pre, makeup[4] + eps)
            )
        }
    }

    /**
     * Exact LMT0 (-1.0 dB) for Music/Voice, and SBC0 (-8 dB, Ratio 2:1, Atk 10ms, Rel 50ms, +1.5 dB) for Video.
     */
    fun computeMi10sLimiter(effectiveScenario: Mi10sScenario, eps: Float = 0f): Mi10sLimiterSpec {
        val resolved = if (effectiveScenario == Mi10sScenario.SMART) Mi10sScenario.MUSIC else effectiveScenario
        return if (resolved == Mi10sScenario.VIDEO) {
            Mi10sLimiterSpec(attackMs = 10.0f, releaseMs = 50.0f, ratio = 2.0f, thresholdDb = -8.0f, postGainDb = 1.5f + eps)
        } else {
            Mi10sLimiterSpec(attackMs = 1.5f, releaseMs = 45.0f, ratio = 10.0f, thresholdDb = -1.0f, postGainDb = 0.0f + eps)
        }
    }

    /**
     * Technical DSP telemetry rows shown inside the expandable "Thông số DSP Mi 10S" panel.
     */
    fun buildSpecRows(
        effectiveScenario: Mi10sScenario,
        mms0Enabled: Boolean,
        maxBassBoost: Boolean,
        earCompen: Mi10sEarCompen
    ): List<Mi10sDspSpecRow> {
        val resolved = if (effectiveScenario == Mi10sScenario.SMART) Mi10sScenario.MUSIC else effectiveScenario
        val rows = mutableListOf<Mi10sDspSpecRow>()
        rows += Mi10sDspSpecRow("Động cơ gốc", "Qualcomm ADSP MisoundFX4 (0x1000a100) · Mi 10S (thyme)")
        when (resolved) {
            Mi10sScenario.VOICE -> {
                rows += Mi10sDspSpecRow("Cửa sổ thoại (VEM0)", "250 Hz – 5000 Hz · 3 profile nén (10/80/-12, 10/100/-12, 15/120/-8)")
                rows += Mi10sDspSpecRow("EQ giọng 5 tầng", "200 Hz +4.2 dB · 1 kHz -1.2 dB · 2.5–3 kHz +2.9 dB · 6.9 kHz -1.5 dB · 16 kHz +4.0 dB")
                rows += Mi10sDspSpecRow("Giới hạn đỉnh (LMT0)", "Threshold -1.0 dB · Ratio 10:1 · Attack 1.5 ms · Release 45 ms")
            }
            Mi10sScenario.VIDEO -> {
                rows += Mi10sDspSpecRow("Nén 5 băng (MBC0)", "200 / 800 / 3000 / 6000 / 18000 Hz · Ratio 2:1 · Atk 10 ms · Rel 50 ms")
                rows += Mi10sDspSpecRow("Ngưỡng & Bù MBC0", "Thresh -12/-12/-16/-12/-12 dB · Makeup " + if (maxBassBoost) "+5/+3/+4/+4/+4 dB" else "+3.2/+1.8/+2.4/+2.2/+2.0 dB")
                rows += Mi10sDspSpecRow("Nén tổng phim (SBC0)", "Threshold -8.0 dB · Ratio 2:1 · Attack 10 ms · Release 50 ms · Makeup +1.5 dB")
            }
            else -> {
                rows += Mi10sDspSpecRow("Nén 5 băng (MBC0)", "200 / 800 / 3000 / 6000 / 18000 Hz · Ratio 2:1 · Atk 10 ms · Rel 50 ms")
                rows += Mi10sDspSpecRow("Ngưỡng & Bù MBC0", "Thresh -12/-12/-16/-12/-12 dB · Makeup " + if (maxBassBoost) "+5/+3/+4/+4/+4 dB" else "+3.2/+1.8/+2.4/+2.2/+2.0 dB")
                rows += Mi10sDspSpecRow("Giới hạn đỉnh (LMT0)", "Threshold -1.0 dB · Ratio 10:1 · Attack 1.5 ms · Release 45 ms")
            }
        }
        rows += Mi10sDspSpecRow("Bù âm lượng (MMS0)", if (mms0Enabled) "Bật (MODL 10 nấc: tăng bass/air khi nhỏ, hạ bass khi lớn)" else "Đang tắt")
        rows += Mi10sDspSpecRow("Mức lực trầm", if (maxBassBoost) "Lực bass tối đa (gần mức gốc Mi 10S)" else "An toàn cho loa phổ thông")
        rows += Mi10sDspSpecRow("Bù thính lực", "${earCompen.label} (${earCompen.detail})")
        rows += Mi10sDspSpecRow("EQ 7 băng tần", "130 · 175 · 400 · 1000 · 2400 · 5650 · 8400 Hz")
        return rows
    }
}
