package com.douyin.downloader.compose

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.audiofx.Visualizer
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max

data class VisualizerFrame(
    val bars: List<Float> = List(HarmanLiveVisualizer.BAR_COUNT) { 0f },
    val peaks: List<Float> = List(HarmanLiveVisualizer.BAR_COUNT) { 0f },
    val active: Boolean = false
)

/**
 * Real-time logarithmic 24-band RTA spectrum engine on Android global output mix (session 0).
 * Only runs while the Harman Kardon screen is visible and the user enables Live Visualizer;
 * immediately releases hardware capture on ON_PAUSE / dispose so background power usage is 0%.
 */
object HarmanLiveVisualizer {
    const val BAR_COUNT = 24

    private val _frame = MutableStateFlow(VisualizerFrame())
    val frame: StateFlow<VisualizerFrame> = _frame.asStateFlow()

    private val lock = Any()
    private var visualizer: Visualizer? = null
    private val smoothBars = FloatArray(BAR_COUNT)
    private val peakCaps = FloatArray(BAR_COUNT)
    private val zeroList = List(BAR_COUNT) { 0f }

    fun hasRecordAudioPermission(ctx: Context): Boolean {
        return ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun start(ctx: Context): Boolean {
        if (!hasRecordAudioPermission(ctx)) return false
        synchronized(lock) {
            if (visualizer != null) return true
            return try {
                val v = Visualizer(0)
                val range = Visualizer.getCaptureSizeRange()
                val captureSize = range[1].coerceAtMost(1024).coerceAtLeast(range[0])
                v.captureSize = captureSize
                try {
                    v.scalingMode = Visualizer.SCALING_MODE_NORMALIZED
                } catch (_: Throwable) {}

                val maxRate = Visualizer.getMaxCaptureRate().coerceAtMost(30_000)
                v.setDataCaptureListener(
                    object : Visualizer.OnDataCaptureListener {
                        override fun onWaveFormDataCapture(
                            vis: Visualizer?,
                            waveform: ByteArray?,
                            samplingRate: Int
                        ) = Unit

                        override fun onFftDataCapture(
                            vis: Visualizer?,
                            fft: ByteArray?,
                            samplingRate: Int
                        ) {
                            if (fft == null || fft.size < 8) return
                            processFft(fft, samplingRate)
                        }
                    },
                    maxRate,
                    false,
                    true
                )
                v.enabled = true
                visualizer = v
                _frame.value = VisualizerFrame(
                    bars = smoothBars.toList(),
                    peaks = peakCaps.toList(),
                    active = true
                )
                true
            } catch (_: Throwable) {
                stopInternal()
                false
            }
        }
    }

    fun stop() {
        synchronized(lock) {
            stopInternal()
        }
    }

    private fun stopInternal() {
        visualizer?.let { v ->
            try { v.enabled = false } catch (_: Throwable) {}
            try { v.setDataCaptureListener(null, 0, false, false) } catch (_: Throwable) {}
            try { v.release() } catch (_: Throwable) {}
        }
        visualizer = null
        smoothBars.fill(0f)
        peakCaps.fill(0f)
        _frame.value = VisualizerFrame(bars = zeroList, peaks = zeroList, active = false)
    }

    private fun processFft(fft: ByteArray, samplingRateMilliHz: Int) {
        val sampleRateHz = (samplingRateMilliHz / 1000.0).coerceIn(8_000.0, 96_000.0)
        val nBins = fft.size / 2
        if (nBins < 4) return

        val nyquist = sampleRateHz / 2.0
        val minFreq = 55.0
        val maxFreq = nyquist.coerceAtMost(16_000.0)
        val minLog = ln(minFreq)
        val maxLog = ln(maxFreq)

        for (i in 0 until BAR_COUNT) {
            val fLow = exp(minLog + (maxLog - minLog) * (i.toDouble() / BAR_COUNT))
            val fHigh = exp(minLog + (maxLog - minLog) * ((i + 1).toDouble() / BAR_COUNT))
            val binStart = ((fLow / nyquist) * nBins).toInt().coerceIn(1, nBins - 1)
            val binEnd = ((fHigh / nyquist) * nBins).toInt().coerceIn(binStart, nBins - 1)

            var peakMag = 0.0
            for (b in binStart..binEnd) {
                val re = fft[b * 2].toDouble()
                val im = fft[b * 2 + 1].toDouble()
                val mag = hypot(re, im)
                if (mag > peakMag) peakMag = mag
            }

            // Convert magnitude to perceptually balanced 0..1 bar height with slight high-frequency tilt
            val db = if (peakMag > 0.5) 20.0 * log10(peakMag) else 0.0
            val tilt = 1.0 + (i.toDouble() / BAR_COUNT) * 0.22
            val rawLevel = (((db - 4.0) / 34.0) * tilt).toFloat().coerceIn(0f, 1f)

            val prev = smoothBars[i]
            val next = if (rawLevel > prev) {
                prev + (rawLevel - prev) * 0.62f
            } else {
                max(0f, prev * 0.80f - 0.012f)
            }
            smoothBars[i] = next

            val prevPeak = peakCaps[i]
            peakCaps[i] = if (next >= prevPeak) {
                next
            } else {
                max(next, prevPeak - 0.022f)
            }
        }

        _frame.value = VisualizerFrame(
            bars = smoothBars.toList(),
            peaks = peakCaps.toList(),
            active = true
        )
    }
}
