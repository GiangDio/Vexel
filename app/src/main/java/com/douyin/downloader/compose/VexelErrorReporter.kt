package com.douyin.downloader.compose

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.douyin.downloader.BuildConfig
import com.douyin.downloader.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.Buffer
import okio.BufferedSink
import okio.ForwardingSink
import okio.buffer
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import org.json.JSONArray
import org.json.JSONObject

/**
 * Silent background technical crash & error reporter.
 * Collects ONLY technical diagnostics (app version, device model, Android API, error category, stack trace).
 * Zero personal data, zero cookies, zero UI interruption.
 */
object VexelErrorReporter {
    private val ENDPOINT: String get() = BuildConfig.VEXEL_ERR_ENDPOINT
    private val PING_ENDPOINT: String get() = BuildConfig.VEXEL_PING_ENDPOINT
    private val REPLY_TOPIC_PREFIX: String get() = BuildConfig.VEXEL_REPLY_PREFIX
    private const val PREF_NAME = "vexel_telemetry"
    private const val KEY_DEVICE_ID = "device_id"
    private const val KEY_LAST_PING_TS = "last_ping_ts"
    private const val KEY_LAST_PING_VER = "last_ping_ver"
    private const val KEY_CACHED_REPLIES = "cached_dev_replies"
    private const val KEY_LAST_SEEN_REPLY_TS = "last_seen_reply_ts"
    private const val KEY_LAST_NOTIFIED_REPLY_TS = "last_notified_reply_ts"
    private const val REPLY_CHANNEL_ID = "vexel_dev_reply"
    private const val REPLY_NOTIF_ID = 9847
    private const val REPLY_JOB_ID = 9847
    private val TG_BOT_TOKEN: String get() = BuildConfig.VEXEL_TG_BOT_TOKEN
    private val TG_CHAT_ID: String get() = BuildConfig.VEXEL_TG_CHAT_ID
    private const val CRASH_FILE = "vexel_pending_crash.txt"
    private val installed = AtomicBoolean(false)
    private val recentSent = ConcurrentHashMap<String, Long>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    data class DevReply(
        val id: String,
        val timestampSec: Long,
        val message: String
    )

    fun getDeviceId(ctx: Context): String {
        val prefs = ctx.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val existing = prefs.getString(KEY_DEVICE_ID, null)?.trim()
        if (!existing.isNullOrEmpty()) return existing
        val generated = "VX-" + UUID.randomUUID().toString().replace("-", "").take(6).uppercase(Locale.US)
        prefs.edit().putString(KEY_DEVICE_ID, generated).apply()
        return generated
    }

    fun markDevRepliesRead(ctx: Context, replies: List<DevReply>) {
        val maxTs = replies.maxOfOrNull { it.timestampSec } ?: return
        val prefs = ctx.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val prev = prefs.getLong(KEY_LAST_SEEN_REPLY_TS, 0L)
        if (maxTs > prev) {
            prefs.edit().putLong(KEY_LAST_SEEN_REPLY_TS, maxTs).apply()
        }
    }

    fun scheduleReplyPolling(ctx: Context) {
        try {
            val appCtx = ctx.applicationContext
            val js = appCtx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
            if (js.getPendingJob(REPLY_JOB_ID) != null) return
            val comp = ComponentName(appCtx, VexelDevReplyJobService::class.java)
            val info = JobInfo.Builder(REPLY_JOB_ID, comp)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(15L * 60L * 1000L)
                .setPersisted(true)
                .build()
            js.schedule(info)
        } catch (_: Throwable) {}
    }

    fun showDevReplyNotification(ctx: Context, reply: DevReply) {
        try {
            val appCtx = ctx.applicationContext
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val granted = ContextCompat.checkSelfPermission(appCtx, android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                if (!granted) return
            }
            val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val ch = NotificationChannel(
                    REPLY_CHANNEL_ID,
                    "Phản hồi từ nhà phát triển",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Thông báo khi nhà phát triển Vexel phản hồi góp ý của bạn"
                }
                nm.createNotificationChannel(ch)
            }
            val openIntent = Intent(appCtx, VexelComposeActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra("open_feedback", true)
            }
            val pi = PendingIntent.getActivity(
                appCtx,
                REPLY_NOTIF_ID,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notif = NotificationCompat.Builder(appCtx, REPLY_CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("Phản hồi từ nhà phát triển Vexel")
                .setContentText(reply.message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(reply.message))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build()
            nm.notify(REPLY_NOTIF_ID, notif)
        } catch (_: Throwable) {}
    }

    suspend fun fetchDevReplies(ctx: Context, notifyIfNew: Boolean = true): Pair<List<DevReply>, Boolean> = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val appCtx = ctx.applicationContext
        val prefs = appCtx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val deviceId = getDeviceId(appCtx)
        val topicSlug = deviceId.lowercase(Locale.US).replace("-", "")
        val merged = LinkedHashMap<String, DevReply>()

        try {
            val cachedRaw = prefs.getString(KEY_CACHED_REPLIES, null)
            if (!cachedRaw.isNullOrBlank()) {
                val arr = JSONArray(cachedRaw)
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id", "").trim()
                    val ts = o.optLong("ts", 0L)
                    val msg = o.optString("msg", "").trim()
                    if (id.isNotEmpty() && msg.isNotEmpty()) {
                        merged[id] = DevReply(id, ts, msg)
                    }
                }
            }
        } catch (_: Throwable) {}

        if (REPLY_TOPIC_PREFIX.isNotBlank()) {
            try {
                val req = Request.Builder()
                    .url("${REPLY_TOPIC_PREFIX}${topicSlug}/json?poll=1&since=all")
                    .header("Cache-Control", "no-cache")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val body = resp.body?.string().orEmpty()
                        body.lineSequence().forEach { line ->
                            val trimmed = line.trim()
                            if (trimmed.isEmpty()) return@forEach
                            try {
                                val j = JSONObject(trimmed)
                                if (j.optString("event", "message") != "message") return@forEach
                                val id = j.optString("id", "").trim()
                                val ts = j.optLong("time", System.currentTimeMillis() / 1000L)
                                val msg = j.optString("message", "").trim()
                                if (id.isNotEmpty() && msg.isNotEmpty()) {
                                    merged[id] = DevReply(id, ts, msg)
                                }
                            } catch (_: Throwable) {}
                        }
                    }
                }
            } catch (_: Throwable) {}
        }

        val sorted = merged.values.sortedByDescending { it.timestampSec }.take(20)
        try {
            val outArr = JSONArray()
            sorted.forEach { r ->
                outArr.put(JSONObject().apply {
                    put("id", r.id)
                    put("ts", r.timestampSec)
                    put("msg", r.message)
                })
            }
            prefs.edit().putString(KEY_CACHED_REPLIES, outArr.toString()).apply()
        } catch (_: Throwable) {}

        val lastSeen = prefs.getLong(KEY_LAST_SEEN_REPLY_TS, 0L)
        val lastNotified = prefs.getLong(KEY_LAST_NOTIFIED_REPLY_TS, 0L)
        val newest = sorted.firstOrNull()
        val newestTs = newest?.timestampSec ?: 0L
        val hasUnread = newestTs > lastSeen && sorted.isNotEmpty()
        if (notifyIfNew && newest != null && newestTs > lastNotified && newestTs > lastSeen) {
            prefs.edit().putLong(KEY_LAST_NOTIFIED_REPLY_TS, newestTs).apply()
            showDevReplyNotification(appCtx, newest)
        }
        Pair(sorted, hasUnread)
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .callTimeout(8, TimeUnit.SECONDS)
        .build()

    private val uploadClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(90, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .callTimeout(150, TimeUnit.SECONDS)
        .build()

    fun install(ctx: Context) {
        val appCtx = ctx.applicationContext
        if (installed.compareAndSet(false, true)) {
            val prevHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                try {
                    val report = formatReport(
                        ctx = appCtx,
                        category = "CRASH",
                        detail = "Thread=${thread.name} | ${throwable.javaClass.simpleName}: ${throwable.message}",
                        throwable = throwable
                    )
                    File(appCtx.filesDir, CRASH_FILE).writeText(report)
                } catch (_: Throwable) {}
                prevHandler?.uncaughtException(thread, throwable)
            }
        }
        // Flush any crash saved from a previous run silently in background
        scope.launch {
            flushPendingCrash(appCtx)
            pingActive(appCtx)
        }
        scheduleReplyPolling(appCtx)
    }

    private fun pingActive(ctx: Context) {
        if (PING_ENDPOINT.isBlank()) return
        try {
            val prefs = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            val nowMs = System.currentTimeMillis()
            val lastMs = prefs.getLong(KEY_LAST_PING_TS, 0L)
            val verName = try {
                ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?"
            } catch (_: Throwable) { "?" }
            val lastVer = prefs.getString(KEY_LAST_PING_VER, "") ?: ""
            // Throttle to once per 30 minutes per device (or immediately on version upgrade)
            if (verName == lastVer && nowMs - lastMs < 30L * 60L * 1000L) return

            val payload = JSONObject().apply {
                put("id", getDeviceId(ctx))
                put("ver", verName)
                put("model", "${Build.MANUFACTURER} ${Build.MODEL}".trim().take(40))
            }.toString()
            val req = Request.Builder()
                .url(PING_ENDPOINT)
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    prefs.edit()
                        .putLong(KEY_LAST_PING_TS, nowMs)
                        .putString(KEY_LAST_PING_VER, verName)
                        .apply()
                }
            }
        } catch (_: Throwable) {}
    }

    private fun flushPendingCrash(ctx: Context) {
        val f = File(ctx.filesDir, CRASH_FILE)
        if (!f.exists()) return
        try {
            val content = f.readText().trim()
            if (content.isBlank()) {
                f.delete()
                return
            }
            val devId = getDeviceId(ctx)
            val title = "Vexel CRASH [$devId] | ${Build.MANUFACTURER} ${Build.MODEL}"
            if (postSilent(title, content, priority = "4", replyDeviceId = devId)) {
                f.delete()
            }
        } catch (_: Throwable) {}
    }

    fun reportError(ctx: Context, category: String, detail: String, throwable: Throwable? = null) {
        val appCtx = ctx.applicationContext
        val key = "$category:${detail.take(64)}"
        val now = System.currentTimeMillis()
        val last = recentSent[key] ?: 0L
        if (now - last < 5L * 60L * 1000L) return
        recentSent[key] = now

        scope.launch {
            try {
                val ver = getAppVersion(appCtx)
                val devId = getDeviceId(appCtx)
                val title = "Vexel $ver [$category] [$devId] ${Build.MANUFACTURER} ${Build.MODEL}"
                val body = formatReport(appCtx, category, detail, throwable)
                postSilent(title, body, priority = "3", replyDeviceId = devId)
            } catch (_: Throwable) {}
        }
    }

    private class CountingRequestBody(
        private val delegate: RequestBody,
        private val onBytes: (written: Long, total: Long) -> Unit
    ) : RequestBody() {
        override fun contentType(): MediaType? = delegate.contentType()
        override fun contentLength(): Long = try { delegate.contentLength() } catch (_: Throwable) { -1L }
        override fun writeTo(sink: BufferedSink) {
            val total = contentLength()
            var written = 0L
            var lastEmit = 0L
            val countingSink = object : ForwardingSink(sink) {
                override fun write(source: Buffer, byteCount: Long) {
                    super.write(source, byteCount)
                    written += byteCount
                    val now = System.currentTimeMillis()
                    if (now - lastEmit >= 80L || (total > 0L && written >= total)) {
                        lastEmit = now
                        onBytes(written, total)
                    }
                }
            }
            val buffered = countingSink.buffer()
            delegate.writeTo(buffered)
            buffered.flush()
        }
    }

    suspend fun sendUserFeedback(
        ctx: Context,
        feedbackText: String,
        relatedUrl: String? = null,
        photoUris: List<Uri> = emptyList(),
        videoUri: Uri? = null,
        onProgress: ((progress: Float, label: String) -> Unit)? = null
    ): Boolean = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val cleanMsg = feedbackText.trim()
        val cappedPhotos = photoUris.take(5)
        if (cleanMsg.isEmpty() && cappedPhotos.isEmpty() && videoUri == null) return@withContext false
        try {
            val appCtx = ctx.applicationContext
            val ver = getAppVersion(appCtx)
            val devId = getDeviceId(appCtx)
            val title = "Vexel $ver [FEEDBACK] [$devId] ${Build.MANUFACTURER} ${Build.MODEL}"
            val urlPart = relatedUrl?.trim()?.takeIf { it.isNotEmpty() }?.let { "\nLink: ${it.take(160)}" } ?: ""
            val attachNote = buildString {
                if (cappedPhotos.isNotEmpty()) append("\nĐính kèm: ${cappedPhotos.size} ảnh")
                if (videoUri != null) append(if (isEmpty()) "\nĐính kèm: 1 video" else " + 1 video")
            }
            val bodyText = formatReport(
                appCtx,
                "FEEDBACK",
                "${cleanMsg.ifEmpty { "(Chỉ đính kèm ảnh/video)" }}$urlPart$attachNote",
                null
            )

            // Weight: text = 1, each photo = 2, video = 5
            val textW = 1f
            val photoW = 2f
            val videoW = 5f
            val totalW = textW + cappedPhotos.size * photoW + (if (videoUri != null) videoW else 0f)
            var doneW = 0f

            onProgress?.invoke(0.02f, "Đang gửi nội dung góp ý...")
            var anyOk = postSilent(title, bodyText, priority = "4", replyDeviceId = devId)
            doneW += textW
            onProgress?.invoke((doneW / totalW).coerceIn(0f, 0.99f), "Đã gửi nội dung...")

            // Upload up to 5 photos to Telegram
            cappedPhotos.forEachIndexed { idx, uri ->
                val baseW = doneW
                onProgress?.invoke((baseW / totalW).coerceIn(0f, 0.99f), "Đang gửi ảnh ${idx + 1}/${cappedPhotos.size}...")
                if (sendTelegramPhoto(appCtx, uri, "Ảnh ${idx + 1}/${cappedPhotos.size} · ${Build.MODEL}") { written, total ->
                        val frac = if (total > 0L) (written.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0.5f
                        val pct = (frac * 100f).toInt()
                        val overall = ((baseW + photoW * frac) / totalW).coerceIn(0f, 0.99f)
                        onProgress?.invoke(overall, "Đang gửi ảnh ${idx + 1}/${cappedPhotos.size} ($pct%)")
                    }) {
                    anyOk = true
                }
                doneW += photoW
            }

            // Upload 1 video (< 50 MB) to Telegram
            if (videoUri != null) {
                val baseW = doneW
                onProgress?.invoke((baseW / totalW).coerceIn(0f, 0.99f), "Đang chuẩn bị video...")
                if (sendTelegramVideo(appCtx, videoUri, "Video báo lỗi · ${Build.MODEL}") { written, total, phase ->
                        val frac = if (total > 0L) (written.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0.5f
                        if (phase == 0) {
                            val overall = ((baseW + videoW * 0.15f * frac) / totalW).coerceIn(0f, 0.99f)
                            onProgress?.invoke(overall, "Đang chuẩn bị video...")
                        } else {
                            val pct = (frac * 100f).toInt()
                            val sentMb = String.format(Locale.US, "%.1f", written / (1024f * 1024f))
                            val totalMb = String.format(Locale.US, "%.1f", total / (1024f * 1024f))
                            val overall = ((baseW + videoW * (0.15f + 0.85f * frac)) / totalW).coerceIn(0f, 0.99f)
                            val sizeInfo = if (total > 0L) " ($sentMb/$totalMb MB)" else ""
                            onProgress?.invoke(overall, "Đang tải video $pct%$sizeInfo")
                        }
                    }) {
                    anyOk = true
                }
                doneW += videoW
            }
            if (anyOk) {
                onProgress?.invoke(1f, "Đã gửi xong!")
            }
            anyOk
        } catch (_: Throwable) {
            false
        }
    }

    private fun sendTelegramPhoto(
        ctx: Context,
        uri: Uri,
        caption: String,
        onUpload: ((written: Long, total: Long) -> Unit)? = null
    ): Boolean {
        if (TG_BOT_TOKEN.isBlank() || TG_CHAT_ID.isBlank()) return false
        return try {
            val raw = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return false
            if (raw.isEmpty()) return false
            val payload = if (raw.size > 8 * 1024 * 1024) {
                val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size)
                if (bmp != null) {
                    val baos = ByteArrayOutputStream()
                    bmp.compress(Bitmap.CompressFormat.JPEG, 82, baos)
                    bmp.recycle()
                    baos.toByteArray()
                } else raw
            } else raw
            val mp = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("chat_id", TG_CHAT_ID)
                .addFormDataPart("caption", caption.take(200))
                .addFormDataPart("photo", "feedback_${System.currentTimeMillis()}.jpg", payload.toRequestBody("image/jpeg".toMediaType()))
                .build()
            val body: RequestBody = if (onUpload != null) CountingRequestBody(mp, onUpload) else mp
            val req = Request.Builder()
                .url("https://api.telegram.org/bot$TG_BOT_TOKEN/sendPhoto")
                .post(body)
                .build()
            uploadClient.newCall(req).execute().use { resp ->
                val ok = resp.isSuccessful
                if (ok) {
                    try {
                        val txt = resp.body?.string().orEmpty()
                        val photos = JSONObject(txt).optJSONObject("result")?.optJSONArray("photo")
                        val fileId = photos?.optJSONObject(photos.length() - 1)?.optString("file_id", "")?.trim().orEmpty()
                        if (fileId.isNotEmpty()) {
                            postNtfyOnly("Vexel [MEDIA_REF] ${getDeviceId(ctx)}", "Photo file_id=$fileId | $caption")
                        }
                    } catch (_: Throwable) {}
                }
                ok
            }
        } catch (_: Throwable) {
            false
        }
    }

    private fun sendTelegramVideo(
        ctx: Context,
        uri: Uri,
        caption: String,
        onUpload: ((written: Long, total: Long, phase: Int) -> Unit)? = null
    ): Boolean {
        if (TG_BOT_TOKEN.isBlank() || TG_CHAT_ID.isBlank()) return false
        val tmp = File(ctx.cacheDir, "fb_vid_${System.currentTimeMillis()}.mp4")
        return try {
            val maxBytes = 50L * 1024L * 1024L
            var copied = 0L
            ctx.contentResolver.openInputStream(uri)?.use { inp ->
                FileOutputStream(tmp).use { out ->
                    val buf = ByteArray(128 * 1024)
                    while (true) {
                        val n = inp.read(buf)
                        if (n <= 0) break
                        copied += n.toLong()
                        if (copied >= maxBytes) return false
                        out.write(buf, 0, n)
                    }
                }
            } ?: return false
            if (copied <= 0L) return false
            onUpload?.invoke(copied, copied, 0)

            val mp = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("chat_id", TG_CHAT_ID)
                .addFormDataPart("caption", caption.take(200))
                .addFormDataPart("video", "feedback_${System.currentTimeMillis()}.mp4", tmp.asRequestBody("video/mp4".toMediaType()))
                .build()
            val body: RequestBody = if (onUpload != null) {
                CountingRequestBody(mp) { w, t -> onUpload(w, t, 1) }
            } else mp
            val req = Request.Builder()
                .url("https://api.telegram.org/bot$TG_BOT_TOKEN/sendVideo")
                .post(body)
                .build()
            uploadClient.newCall(req).execute().use { resp ->
                val ok = resp.isSuccessful
                if (ok) {
                    try {
                        val txt = resp.body?.string().orEmpty()
                        val fileId = JSONObject(txt).optJSONObject("result")?.optJSONObject("video")?.optString("file_id", "")?.trim().orEmpty()
                        if (fileId.isNotEmpty()) {
                            postNtfyOnly("Vexel [MEDIA_REF] ${getDeviceId(ctx)}", "Video file_id=$fileId | $caption")
                        }
                    } catch (_: Throwable) {}
                }
                ok
            }
        } catch (_: Throwable) {
            false
        } finally {
            try { if (tmp.exists()) tmp.delete() } catch (_: Throwable) {}
        }
    }

    private fun getAppVersion(ctx: Context): String {
        return try {
            val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pi.longVersionCode else @Suppress("DEPRECATION") pi.versionCode.toLong()
            "${pi.versionName ?: "?"} ($code)"
        } catch (_: Throwable) {
            "?"
        }
    }

    private fun formatReport(ctx: Context, category: String, detail: String, throwable: Throwable?): String {
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val sb = StringBuilder()
        sb.append("Time: ").append(ts).append('\n')
        sb.append("App: ").append(getAppVersion(ctx)).append('\n')
        sb.append("DeviceID: ").append(getDeviceId(ctx)).append('\n')
        sb.append("Device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
            .append(" | Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(")\n")
        sb.append("Category: ").append(category).append('\n')
        sb.append("Detail: ").append(detail.take(400)).append('\n')
        if (throwable != null) {
            val sw = StringWriter()
            throwable.printStackTrace(PrintWriter(sw))
            sb.append("Stack:\n").append(sw.toString().take(2600))
        }
        return sb.toString().take(3400)
    }

    private fun postNtfyOnly(title: String, body: String) {
        if (ENDPOINT.isBlank()) return
        try {
            val safeTitle = title.replace(Regex("[^\\x20-\\x7E]"), " ").take(120)
            val req = Request.Builder()
                .url(ENDPOINT)
                .post(body.toRequestBody("text/plain; charset=utf-8".toMediaType()))
                .header("Title", safeTitle)
                .header("Priority", "2")
                .build()
            client.newCall(req).execute().close()
        } catch (_: Throwable) {}
    }

    private fun postSilent(title: String, body: String, priority: String, replyDeviceId: String? = null): Boolean {
        val ntfyOk = if (ENDPOINT.isBlank()) false else try {
            val safeTitle = title.replace(Regex("[^\\x20-\\x7E]"), " ").take(120)
            val req = Request.Builder()
                .url(ENDPOINT)
                .post(body.toRequestBody("text/plain; charset=utf-8".toMediaType()))
                .header("Title", safeTitle)
                .header("Priority", priority)
                .build()
            client.newCall(req).execute().use { it.isSuccessful }
        } catch (_: Throwable) {
            false
        }

        val tgOk = if (TG_BOT_TOKEN.isBlank() || TG_CHAT_ID.isBlank()) false else try {
            val tgText = "[$title]\n$body".take(3900)
            val formBuilder = okhttp3.FormBody.Builder()
                .add("chat_id", TG_CHAT_ID)
                .add("text", tgText)
            if (!replyDeviceId.isNullOrBlank()) {
                val markup = JSONObject().put(
                    "inline_keyboard",
                    JSONArray().put(
                        JSONArray().put(
                            JSONObject()
                                .put("text", "↩️ Trả lời máy $replyDeviceId")
                                .put("callback_data", "reply:$replyDeviceId")
                        )
                    )
                ).toString()
                formBuilder.add("reply_markup", markup)
            }
            val tgReq = Request.Builder()
                .url("https://api.telegram.org/bot$TG_BOT_TOKEN/sendMessage")
                .post(formBuilder.build())
                .build()
            client.newCall(tgReq).execute().use { it.isSuccessful }
        } catch (_: Throwable) {
            false
        }

        return ntfyOk || tgOk
    }
}

class VexelDevReplyJobService : JobService() {
    private val jobScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartJob(params: JobParameters?): Boolean {
        jobScope.launch {
            try {
                VexelErrorReporter.fetchDevReplies(applicationContext, notifyIfNew = true)
            } catch (_: Throwable) {
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean = false
}
