package com.douyin.downloader.compose

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs
import kotlin.math.round

data class HarmanEqPreset(
    val id: String,
    val name: String,
    val bandOffsets: List<Float>,
    val preampOffset: Float = 0f,
    val isBuiltIn: Boolean = false
)

data class DecodedEqCode(
    val bands: List<Float>,
    val preamp: Float,
    val balance: Float
)

data class AudioOutputProfile(
    val key: String,
    val label: String,
    val isSpeaker: Boolean
)

object HarmanEqSpec {
    const val BAND_COUNT = 10
    const val MIN_BAND_OFFSET = -8f
    const val MAX_BAND_OFFSET = 8f
    const val MIN_PREAMP_OFFSET = -4f
    const val MAX_PREAMP_OFFSET = 4f
    const val MIN_BALANCE_DB = -6f
    const val MAX_BALANCE_DB = 6f
    const val MAX_USER_PRESETS = 8
    const val SHARE_CODE_PREFIX = "VXEQ1-"

    val DEFAULT_SPEAKER_PROFILE = AudioOutputProfile("speaker", "Loa ngoài", true)

    val BAND_FREQS_HZ = floatArrayOf(
        80f, 140f, 250f, 450f, 850f, 1700f, 3400f, 6500f, 12000f, 20000f
    )

    val BAND_LABELS = listOf(
        "80", "140", "250", "450", "850", "1.7k", "3.4k", "6.5k", "12k", "20k"
    )

    val BAND_FULL_LABELS = listOf(
        "80 Hz", "140 Hz", "250 Hz", "450 Hz", "850 Hz",
        "1.7 kHz", "3.4 kHz", "6.5 kHz", "12 kHz", "20 kHz"
    )

    val ZERO_BANDS: List<Float> = List(BAND_COUNT) { 0f }

    val BUILT_IN_PRESETS: List<HarmanEqPreset> = listOf(
        HarmanEqPreset(
            id = "flat",
            name = "Mặc định",
            bandOffsets = ZERO_BANDS,
            preampOffset = 0f,
            isBuiltIn = true
        ),
        HarmanEqPreset(
            id = "vocal",
            name = "Vocal nổi",
            bandOffsets = listOf(-1.5f, -1.0f, -0.5f, 0.5f, 2.5f, 4.0f, 3.5f, 1.5f, 0.5f, 0.0f),
            preampOffset = 0f,
            isBuiltIn = true
        ),
        HarmanEqPreset(
            id = "edm",
            name = "EDM",
            bandOffsets = listOf(4.5f, 5.0f, 3.0f, 0.5f, -1.5f, -0.5f, 1.5f, 3.0f, 4.0f, 3.5f),
            preampOffset = -1.0f,
            isBuiltIn = true
        ),
        HarmanEqPreset(
            id = "warm",
            name = "Ấm áp",
            bandOffsets = listOf(2.0f, 3.0f, 2.5f, 1.5f, 0.5f, -0.5f, -1.5f, -2.5f, -3.0f, -3.5f),
            preampOffset = 0f,
            isBuiltIn = true
        ),
        HarmanEqPreset(
            id = "movie",
            name = "Xem phim",
            bandOffsets = listOf(3.5f, 3.0f, 1.0f, 0.5f, 2.0f, 3.5f, 2.5f, 1.0f, 2.0f, 1.5f),
            preampOffset = 0f,
            isBuiltIn = true
        ),
        HarmanEqPreset(
            id = "bright",
            name = "Sáng rõ",
            bandOffsets = listOf(-1.0f, -0.5f, 0.0f, 0.5f, 1.0f, 2.0f, 3.0f, 4.5f, 5.0f, 4.5f),
            preampOffset = -0.5f,
            isBuiltIn = true
        )
    )

    private val BASS_WEIGHTS = floatArrayOf(0.75f, 1.00f, 0.90f, 0.45f, 0f, 0f, 0f, 0f, 0f, 0f)
    private val VOCAL_WEIGHTS = floatArrayOf(0f, 0f, 0f, 0.15f, 0.60f, 1.00f, 0.85f, 0.25f, 0f, 0f)
    private val TREBLE_WEIGHTS = floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0.35f, 0.85f, 1.00f, 0.85f)

    fun snapHalfDb(v: Float): Float {
        val snapped = round(v * 2f) / 2f
        return if (snapped == -0.0f) 0f else snapped
    }

    fun clampBand(v: Float): Float =
        snapHalfDb(v.coerceIn(MIN_BAND_OFFSET, MAX_BAND_OFFSET))

    fun clampPreamp(v: Float): Float =
        snapHalfDb(v.coerceIn(MIN_PREAMP_OFFSET, MAX_PREAMP_OFFSET))

    fun clampBalance(v: Float): Float =
        snapHalfDb(v.coerceIn(MIN_BALANCE_DB, MAX_BALANCE_DB))

    fun formatBalance(v: Float): String {
        val r = clampBalance(v)
        return when {
            r < 0f -> "Trái +${String.format(Locale.US, "%.1f", abs(r))} dB"
            r > 0f -> "Phải +${String.format(Locale.US, "%.1f", r)} dB"
            else -> "Cân bằng"
        }
    }

    fun encodeShareCode(bands: List<Float>, preamp: Float, balance: Float): String {
        val norm = normalizeBands(bands)
        val p = clampPreamp(preamp)
        val bal = clampBalance(balance)
        val bytes = ByteArray(12)
        for (i in 0 until BAND_COUNT) {
            bytes[i] = round(norm[i] * 2f).toInt().coerceIn(-127, 127).toByte()
        }
        bytes[10] = round(p * 2f).toInt().coerceIn(-127, 127).toByte()
        bytes[11] = round(bal * 2f).toInt().coerceIn(-127, 127).toByte()
        val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP or Base64.URL_SAFE or Base64.NO_PADDING)
        return "$SHARE_CODE_PREFIX$encoded"
    }

    fun decodeShareCode(raw: String): DecodedEqCode? {
        val trimmed = raw.trim().replace("\\s+".toRegex(), "")
        if (!trimmed.startsWith(SHARE_CODE_PREFIX, ignoreCase = true)) return null
        val payload = trimmed.substring(SHARE_CODE_PREFIX.length)
        if (payload.isEmpty()) return null
        return try {
            val bytes = Base64.decode(payload, Base64.URL_SAFE or Base64.NO_PADDING)
            if (bytes.size != 12) return null
            val bands = List(BAND_COUNT) { i -> clampBand(bytes[i].toInt() / 2f) }
            val preamp = clampPreamp(bytes[10].toInt() / 2f)
            val balance = clampBalance(bytes[11].toInt() / 2f)
            DecodedEqCode(bands = bands, preamp = preamp, balance = balance)
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Fletcher-Munson quiet-listening compensation (< 45% vol) and smart anti-clip bass trim (> 72% vol).
     */
    fun computeDynamicLoudnessAdjustment(volPct: Int, mode: HarmanMode): Pair<FloatArray, Float> {
        if (mode == HarmanMode.OFF) return FloatArray(BAND_COUNT) to 0f
        val v = volPct.coerceIn(0, 100)
        return when {
            v < 45 -> {
                val s = ((45 - v) / 45f).coerceIn(0f, 1f)
                val curve = floatArrayOf(2.4f, 2.0f, 1.2f, 0.4f, 0f, 0f, 0f, 0.4f, 1.2f, 1.5f)
                FloatArray(BAND_COUNT) { i -> curve[i] * s } to 0f
            }
            v > 72 -> {
                val s = ((v - 72) / 28f).coerceIn(0f, 1f)
                val curve = floatArrayOf(-4.2f, -3.5f, -2.0f, -0.8f, 0f, 0f, 0f, 0f, 0f, 0f)
                FloatArray(BAND_COUNT) { i -> curve[i] * s } to (-1.5f * s)
            }
            else -> FloatArray(BAND_COUNT) to 0f
        }
    }

    fun nearestBandLabelForFreq(freqHz: Float): String {
        var bestIdx = 0
        var bestDist = abs(BAND_FREQS_HZ[0] - freqHz)
        for (i in 1 until BAND_FREQS_HZ.size) {
            val d = abs(BAND_FREQS_HZ[i] - freqHz)
            if (d < bestDist) {
                bestDist = d
                bestIdx = i
            }
        }
        return BAND_FULL_LABELS[bestIdx]
    }

    // 4 Studio Corners for the 2D Sound Mood XY Pad (center 0.5, 0.5 = 0 dB neutral)
    private val XY_TOP_LEFT_ENERGETIC = floatArrayOf(5.0f, 5.5f, 3.5f, 0.5f, -1.5f, 0.5f, 2.0f, 3.5f, 4.5f, 3.5f)
    private val XY_TOP_RIGHT_BRIGHT = floatArrayOf(-1.5f, -1.0f, 0.0f, 0.5f, 2.0f, 4.0f, 4.5f, 5.0f, 5.5f, 4.5f)
    private val XY_BOTTOM_LEFT_WARM = floatArrayOf(4.0f, 4.5f, 3.5f, 2.0f, 0.5f, -0.5f, -1.5f, -2.5f, -3.5f, -4.0f)
    private val XY_BOTTOM_RIGHT_VOCAL = floatArrayOf(-1.5f, -1.0f, -0.5f, 0.5f, 3.0f, 4.5f, 3.5f, 1.0f, 0.0f, -0.5f)

    /**
     * Radial center-zero bilinear blend across the 4 mood corners:
     * (0,0)=Sôi động, (1,0)=Sáng rõ, (0,1)=Trầm ấm, (1,1)=Giọng hát, (0.5,0.5)=Cân bằng (0 dB).
     */
    fun xyTo10BandsAndPreamp(xRaw: Float, yRaw: Float): Pair<List<Float>, Float> {
        val x = xRaw.coerceIn(0f, 1f)
        val y = yRaw.coerceIn(0f, 1f)
        val dx = (x - 0.5f) * 2f
        val dy = (y - 0.5f) * 2f
        val radius = kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceIn(0f, 1f)
        if (radius < 0.06f) return ZERO_BANDS to 0f

        val wTL = (1f - x) * (1f - y)
        val wTR = x * (1f - y)
        val wBL = (1f - x) * y
        val wBR = x * y

        // Scale intensity smoothly by distance from center so center stays pure 0 dB
        val intensity = ((radius - 0.06f) / 0.94f).coerceIn(0f, 1f)
        val bands = List(BAND_COUNT) { i ->
            val blended = wTL * XY_TOP_LEFT_ENERGETIC[i] +
                wTR * XY_TOP_RIGHT_BRIGHT[i] +
                wBL * XY_BOTTOM_LEFT_WARM[i] +
                wBR * XY_BOTTOM_RIGHT_VOCAL[i]
            clampBand(blended * intensity)
        }
        val preampRaw = (wTL * -0.5f + wTR * -0.5f) * intensity
        return bands to clampPreamp(preampRaw)
    }

    fun describeXyMood(xRaw: Float, yRaw: Float): String {
        val x = xRaw.coerceIn(0f, 1f)
        val y = yRaw.coerceIn(0f, 1f)
        val dx = (x - 0.5f) * 2f
        val dy = (y - 0.5f) * 2f
        val radius = kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
        if (radius < 0.14f) return "Cân bằng (0 dB)"
        val pct = (radius.coerceIn(0f, 1f) * 100f).toInt()
        val label = when {
            dx <= -0.2f && dy <= -0.2f -> "Sôi động"
            dx >= 0.2f && dy <= -0.2f -> "Sáng rõ"
            dx <= -0.2f && dy >= 0.2f -> "Trầm ấm"
            dx >= 0.2f && dy >= 0.2f -> "Giọng hát"
            dy < -0.2f -> "Sôi động & Sáng"
            dy > 0.2f -> "Trầm ấm & Vocal"
            dx < -0.2f -> "Thiên trầm"
            else -> "Thiên sáng & Lời"
        }
        return "$label ($pct%)"
    }

    fun normalizeBands(bands: List<Float>): List<Float> =
        List(BAND_COUNT) { idx -> clampBand(bands.getOrElse(idx) { 0f }) }

    fun quickTo10Bands(bass: Float, vocal: Float, treble: Float): FloatArray {
        val b = clampBand(bass)
        val v = clampBand(vocal)
        val t = clampBand(treble)
        return FloatArray(BAND_COUNT) { i ->
            clampBand(b * BASS_WEIGHTS[i] + v * VOCAL_WEIGHTS[i] + t * TREBLE_WEIGHTS[i])
        }
    }

    fun estimateQuickFrom10Bands(bands: List<Float>): Triple<Float, Float, Float> {
        val norm = normalizeBands(bands)
        val bassEst = clampBand((norm[0] * 0.35f + norm[1] * 0.45f + norm[2] * 0.20f))
        val vocalEst = clampBand((norm[4] * 0.25f + norm[5] * 0.45f + norm[6] * 0.30f))
        val trebleEst = clampBand((norm[7] * 0.30f + norm[8] * 0.40f + norm[9] * 0.30f))
        return Triple(bassEst, vocalEst, trebleEst)
    }

    fun serializeBands(bands: List<Float>): String =
        normalizeBands(bands).joinToString(",") { String.format(Locale.US, "%.1f", it) }

    fun parseBands(raw: String?): List<Float> {
        if (raw.isNullOrBlank()) return ZERO_BANDS
        val parts = raw.split(",")
        return List(BAND_COUNT) { idx ->
            clampBand(parts.getOrNull(idx)?.trim()?.toFloatOrNull() ?: 0f)
        }
    }

    fun serializeUserPresets(list: List<HarmanEqPreset>): String {
        val arr = JSONArray()
        list.take(MAX_USER_PRESETS).forEach { p ->
            val obj = JSONObject()
            obj.put("id", p.id)
            obj.put("name", p.name)
            obj.put("bands", serializeBands(p.bandOffsets))
            obj.put("preamp", clampPreamp(p.preampOffset).toDouble())
            arr.put(obj)
        }
        return arr.toString()
    }

    fun parseUserPresets(raw: String?): List<HarmanEqPreset> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            val out = mutableListOf<HarmanEqPreset>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val name = obj.optString("name").trim()
                if (id.isEmpty() || name.isEmpty()) continue
                val bands = parseBands(obj.optString("bands"))
                val preamp = clampPreamp(obj.optDouble("preamp", 0.0).toFloat())
                out.add(
                    HarmanEqPreset(
                        id = id,
                        name = name,
                        bandOffsets = bands,
                        preampOffset = preamp,
                        isBuiltIn = false
                    )
                )
            }
            out.take(MAX_USER_PRESETS)
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun findMatchingPresetId(
        bands: List<Float>,
        preamp: Float,
        allPresets: List<HarmanEqPreset>
    ): String? {
        val norm = normalizeBands(bands)
        val p = clampPreamp(preamp)
        for (preset in allPresets) {
            if (abs(preset.preampOffset - p) > 0.15f) continue
            var same = true
            for (i in 0 until BAND_COUNT) {
                if (abs(preset.bandOffsets.getOrElse(i) { 0f } - norm[i]) > 0.15f) {
                    same = false
                    break
                }
            }
            if (same) return preset.id
        }
        return null
    }

    fun formatDb(v: Float): String {
        val r = snapHalfDb(v)
        return when {
            r > 0f -> "+${String.format(Locale.US, "%.1f", r)} dB"
            else -> "${String.format(Locale.US, "%.1f", r)} dB"
        }
    }

    fun formatDbShort(v: Float): String {
        val r = snapHalfDb(v)
        val asInt = r.toInt()
        val isWhole = abs(r - asInt) < 0.05f
        return when {
            r > 0f && isWhole -> "+$asInt"
            r > 0f -> "+${String.format(Locale.US, "%.1f", r)}"
            isWhole -> "$asInt"
            else -> String.format(Locale.US, "%.1f", r)
        }
    }
}
