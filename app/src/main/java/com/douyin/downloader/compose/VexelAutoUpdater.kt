package com.douyin.downloader.compose

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

object VexelAutoUpdater {
    private const val UPDATE_MANIFEST_URL =
        "https://drive.usercontent.google.com/download?id=1BikvWpTPKnAJiuuuyD78XpJ8F11_J39E&export=download"

    private val manifestClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    data class UpdateHighlight(
        val title: String,
        val desc: String,
        val preview: String = ""
    )

    data class UpdateInfo(
        val versionCode: Int,
        val versionName: String,
        val changelog: String,
        val apkUrl: String,
        val forceUpdate: Boolean = false,
        val highlights: List<UpdateHighlight> = emptyList()
    )

    fun getCurrentVersionCode(ctx: Context): Int {
        return try {
            val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pi.longVersionCode.toInt()
            else @Suppress("DEPRECATION") pi.versionCode
        } catch (_: Throwable) {
            84
        }
    }

    fun getCurrentVersionName(ctx: Context): String {
        return try {
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "16.1.0"
        } catch (_: Throwable) {
            "16.1.0"
        }
    }

    suspend fun checkForUpdate(ctx: Context): UpdateInfo? = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url("$UPDATE_MANIFEST_URL&t=${System.currentTimeMillis()}")
                .header("User-Agent", "VexelUpdater/16.1")
                .header("Cache-Control", "no-cache")
                .build()
            val body = manifestClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                resp.body?.string() ?: return@withContext null
            }
            val j = JSONObject(body.trim())
            val remoteCode = j.optInt("versionCode", 0)
            val remoteName = j.optString("versionName", "").trim()
            val fallbackChangelog = j.optString("changelog", j.optString("releaseNotes", "Cải thiện hiệu năng và sửa lỗi.")).trim()
            val apkUrl = j.optString("apkUrl", "").trim()
            val force = j.optBoolean("forceUpdate", false)

            val localCode = getCurrentVersionCode(ctx)
            if (remoteCode > localCode && apkUrl.startsWith("http")) {
                val combinedChangelog = buildMissedChangelog(j, localCode, fallbackChangelog)
                val highlights = parseHighlights(j)
                UpdateInfo(remoteCode, remoteName.ifEmpty { "v$remoteCode" }, combinedChangelog, apkUrl, force, highlights)
            } else null
        } catch (_: Throwable) {
            null
        }
    }

    private fun parseHighlights(root: JSONObject): List<UpdateHighlight> {
        val arr = root.optJSONArray("highlights") ?: return emptyList()
        val out = mutableListOf<UpdateHighlight>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val title = o.optString("title", "").trim()
            val desc = o.optString("desc", "").trim()
            val preview = o.optString("preview", "").trim()
            if (title.isNotEmpty()) {
                out.add(UpdateHighlight(title = title, desc = desc, preview = preview))
            }
        }
        return out
    }

    private fun buildMissedChangelog(root: JSONObject, localCode: Int, fallback: String): String {
        val arr = root.optJSONArray("history") ?: return fallback
        if (arr.length() == 0) return fallback
        val missed = mutableListOf<Triple<Int, String, List<String>>>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val code = item.optInt("versionCode", 0)
            if (code <= localCode) continue
            val verName = item.optString("versionName", "").trim().ifEmpty { "v$code" }
            val lines = mutableListOf<String>()
            val changesArr = item.optJSONArray("changes")
            if (changesArr != null) {
                for (k in 0 until changesArr.length()) {
                    val line = changesArr.optString(k, "").trim()
                    if (line.isNotEmpty()) lines.add(line)
                }
            } else {
                val single = item.optString("changelog", "").trim()
                if (single.isNotEmpty()) lines.add(single)
            }
            if (lines.isNotEmpty()) missed.add(Triple(code, verName, lines))
        }
        if (missed.isEmpty()) return fallback
        missed.sortByDescending { it.first }
        if (missed.size == 1) {
            return missed[0].third.joinToString("\n") { if (it.startsWith("-")) it else "- $it" }
        }
        return missed.joinToString("\n\n") { (_, verName, lines) ->
            val header = "Vexel $verName"
            val bullets = lines.joinToString("\n") { if (it.startsWith("-")) it else "- $it" }
            "$header\n$bullets"
        }
    }

    suspend fun downloadApk(
        ctx: Context,
        apkUrl: String,
        onProgress: (Float, String) -> Unit
    ): File? = downloadApk(ctx, UpdateInfo(0, "update", "", apkUrl, false), onProgress)

    suspend fun downloadApk(
        ctx: Context,
        info: UpdateInfo,
        onProgress: (Float, String) -> Unit
    ): File? = withContext(Dispatchers.IO) {
        try {
            val dir = File(ctx.cacheDir, "vexel_updates").apply { mkdirs() }
            val outFile = File(dir, "Vexel_${info.versionName}.apk")
            if (outFile.exists()) outFile.delete()

            val req = Request.Builder().url(info.apkUrl).header("User-Agent", "VexelUpdater/16.1").build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val body = resp.body ?: return@withContext null
                val total = body.contentLength()
                var downloaded = 0L
                body.byteStream().use { inp ->
                    FileOutputStream(outFile).use { out ->
                        val buf = ByteArray(32 * 1024)
                        while (true) {
                            val n = inp.read(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                            downloaded += n
                            val pct = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0.35f
                            val mbDone = downloaded / (1024f * 1024f)
                            val detail = if (total > 0L) {
                                String.format(java.util.Locale.US, "%.1f / %.1f MB (%d%%)", mbDone, total / (1024f * 1024f), (pct * 100).toInt())
                            } else {
                                String.format(java.util.Locale.US, "Đã tải %.1f MB...", mbDone)
                            }
                            withContext(Dispatchers.Main) { onProgress(pct, detail) }
                        }
                    }
                }
            }
            if (outFile.exists() && outFile.length() > 1_000_000L) outFile else null
        } catch (_: Throwable) {
            null
        }
    }

    fun installApk(ctx: Context, apkFile: File) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ctx.packageManager.canRequestPackageInstalls()) {
                Toast.makeText(ctx, "Hãy bật 'Cho phép từ nguồn này' để cài bản cập nhật Vexel", Toast.LENGTH_LONG).show()
                val permIntent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ctx.startActivity(permIntent)
                return
            }
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(intent)
        } catch (e: Throwable) {
            Toast.makeText(ctx, "Không mở được trình cài đặt: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
}
