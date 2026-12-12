package com.douyin.downloader.compose

import android.content.Context
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Wraps the official yt-dlp engine (io.github.junkfood02.youtubedl-android) for YouTube downloads
 * and muxes high-resolution video + audio losslessly using Vexel's bundled FFmpegKit.
 */
object YtDlpEngine {
    private val initMutex = Mutex()
    @Volatile
    private var initialized = false
    private const val PREF = "vexel_ytdlp"

    suspend fun ensureInitialized(ctx: Context): Boolean = withContext(Dispatchers.IO) {
        if (initialized) return@withContext true
        initMutex.withLock {
            if (initialized) return@withLock true
            return@withLock try {
                val appCtx = ctx.applicationContext
                YoutubeDL.getInstance().init(appCtx)
                initialized = true
                // Silently update yt-dlp nightly at most once every 24h so extractors stay current
                val sp = appCtx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                val lastUpd = sp.getLong("last_update_ms", 0L)
                if (System.currentTimeMillis() - lastUpd > 24L * 60L * 60L * 1000L) {
                    try {
                        YoutubeDL.getInstance().updateYoutubeDL(appCtx, YoutubeDL.UpdateChannel.NIGHTLY)
                        sp.edit().putLong("last_update_ms", System.currentTimeMillis()).apply()
                    } catch (_: Throwable) {}
                }
                true
            } catch (t: Throwable) {
                VexelErrorReporter.reportError(ctx, "YTDLP_INIT_ERR", "init failed: ${t.message}", t)
                false
            }
        }
    }

    private val SIZE_SPEED_REGEX = Regex(
        """of\s+~?\s*([0-9.]+)\s*(KiB|MiB|GiB|KB|MB|GB)(?:.*?at\s+([0-9.]+)\s*(KiB|MiB|GiB|KB|MB|GB)/s)?""",
        RegexOption.IGNORE_CASE
    )

    private fun toMb(value: Float, unit: String): Float = when (unit.lowercase()) {
        "gib", "gb" -> value * 1024f
        "kib", "kb" -> value / 1024f
        else -> value
    }

    private fun formatProgressLine(pct: Float, rawLine: String, fallbackLabel: String): String {
        val pInt = pct.toInt().coerceIn(0, 100)
        val m = SIZE_SPEED_REGEX.find(rawLine)
        if (m != null) {
            val totVal = m.groupValues[1].toFloatOrNull()
            val totUnit = m.groupValues[2]
            if (totVal != null && totVal > 0f) {
                val totMb = toMb(totVal, totUnit)
                val doneMb = (totMb * (pct.coerceIn(0f, 100f) / 100f))
                val spdVal = m.groupValues.getOrNull(3)?.toFloatOrNull()
                val spdUnit = m.groupValues.getOrNull(4).orEmpty()
                return if (spdVal != null && spdVal > 0f && spdUnit.isNotEmpty()) {
                    val mbps = toMb(spdVal, spdUnit)
                    String.format(java.util.Locale.US, "%.1f / %.1f MB • %.2f MB/s (%d%%)", doneMb, totMb, mbps, pInt)
                } else {
                    String.format(java.util.Locale.US, "%.1f / %.1f MB (%d%%)", doneMb, totMb, pInt)
                }
            }
        }
        return "$fallbackLabel ($pInt%)..."
    }

    /**
     * Downloads a YouTube video (4K/1080p/720p) or audio-only using yt-dlp and muxes into [outFile].
     * Returns Pair(success, errorDetail).
     */
    suspend fun downloadYouTube(
        ctx: Context,
        youtubeUrl: String,
        chosenQuality: Int,
        outFile: File,
        onProgress: (Float, String) -> Unit
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        if (!ensureInitialized(ctx)) {
            return@withContext false to "Không khởi tạo được bộ tải video"
        }

        val workDir = File(ctx.cacheDir, "ytdlp_${System.nanoTime()}").apply { mkdirs() }
        val runTag = "${System.currentTimeMillis()}_${java.util.UUID.randomUUID().toString().take(6)}"
        try {
            if (chosenQuality == 4) {
                // Audio-only via yt-dlp
                val audOut = File(workDir, "audio.%(ext)s")
                val req = YoutubeDLRequest(youtubeUrl).apply {
                    addOption("--no-playlist")
                    addOption("--no-mtime")
                    addOption("-f", "bestaudio[ext=m4a]/bestaudio")
                    addOption("-o", audOut.absolutePath)
                }
                YoutubeDL.getInstance().execute(req, "vexel_yt_aud_$runTag") { pct, _, line ->
                    val p = (pct / 100f).coerceIn(0f, 1f)
                    if (pct >= 0f) {
                        onProgress(p, formatProgressLine(pct, line, "Đang tải âm thanh"))
                    }
                }
                val dlFile = workDir.listFiles()?.firstOrNull { it.isFile && it.length() > 1024L }
                    ?: return@withContext false to "Không tải được tệp âm thanh"
                dlFile.copyTo(outFile, overwrite = true)
                return@withContext true to ""
            }

            // Video + Audio separate download -> lossless FFmpegKit mux
            val vidFmt = when (chosenQuality) {
                2 -> "bestvideo[height<=1080][ext=mp4]/bestvideo[height<=1080]/best[height<=1080]/best"
                3 -> "bestvideo[height<=720][ext=mp4]/bestvideo[height<=720]/best[height<=720]/best"
                else -> "bestvideo[ext=mp4]/bestvideo/best"
            }

            onProgress(0.05f, "Đang chuẩn bị tải video...")
            val vidTemplate = File(workDir, "vid.%(ext)s")
            val vidReq = YoutubeDLRequest(youtubeUrl).apply {
                addOption("--no-playlist")
                addOption("--no-mtime")
                addOption("--retries", "3")
                addOption("--fragment-retries", "3")
                addOption("-f", vidFmt)
                addOption("-o", vidTemplate.absolutePath)
            }
            YoutubeDL.getInstance().execute(vidReq, "vexel_yt_vid_$runTag") { pct, _, line ->
                if (pct >= 0f) {
                    onProgress((pct / 100f) * 0.80f, formatProgressLine(pct, line, "Đang tải video"))
                }
            }

            val vidFile = workDir.listFiles()?.firstOrNull { it.isFile && it.name.startsWith("vid.") && it.length() > 1024L }
                ?: return@withContext false to "Không tải được tệp video"

            // Download best audio track
            onProgress(0.82f, "Đang tải âm thanh...")
            val audTemplate = File(workDir, "aud.%(ext)s")
            var audFile: File? = null
            try {
                val audReq = YoutubeDLRequest(youtubeUrl).apply {
                    addOption("--no-playlist")
                    addOption("--no-mtime")
                    addOption("--retries", "3")
                    addOption("-f", "bestaudio[ext=m4a]/bestaudio")
                    addOption("-o", audTemplate.absolutePath)
                }
                YoutubeDL.getInstance().execute(audReq, "vexel_yt_aud2_$runTag") { pct, _, line ->
                    if (pct >= 0f) {
                        onProgress(0.82f + (pct / 100f) * 0.12f, formatProgressLine(pct, line, "Đang tải âm thanh"))
                    }
                }
                audFile = workDir.listFiles()?.firstOrNull { it.isFile && it.name.startsWith("aud.") && it.length() > 1024L }
            } catch (_: Throwable) {}

            if (audFile != null) {
                onProgress(0.95f, "Đang xử lý video...")
                val cmd = "-y -i \"${vidFile.absolutePath}\" -i \"${audFile.absolutePath}\" -c copy -movflags +faststart \"${outFile.absolutePath}\""
                val sess = FFmpegKit.execute(cmd)
                if (!ReturnCode.isSuccess(sess.returnCode) || !outFile.exists() || outFile.length() < 1024L) {
                    // Fallback: re-encode audio to AAC if webm/opus audio won't copy into mp4
                    val cmd2 = "-y -i \"${vidFile.absolutePath}\" -i \"${audFile.absolutePath}\" -c:v copy -c:a aac -b:a 192k -movflags +faststart \"${outFile.absolutePath}\""
                    val sess2 = FFmpegKit.execute(cmd2)
                    if (!ReturnCode.isSuccess(sess2.returnCode) || !outFile.exists() || outFile.length() < 1024L) {
                        vidFile.copyTo(outFile, overwrite = true)
                    }
                }
            } else {
                vidFile.copyTo(outFile, overwrite = true)
            }

            (outFile.exists() && outFile.length() > 1024L) to ""
        } catch (t: Throwable) {
            val err = t.message?.lines()?.lastOrNull { it.isNotBlank() }?.take(180) ?: t.javaClass.simpleName
            VexelErrorReporter.reportError(ctx, "YTDLP_ERR", "q=$chosenQuality url=${youtubeUrl.substringBefore("?").take(80)} err=$err", t)
            false to err
        } finally {
            try { workDir.deleteRecursively() } catch (_: Throwable) {}
        }
    }
}
