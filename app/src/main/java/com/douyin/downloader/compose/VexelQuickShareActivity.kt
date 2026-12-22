package com.douyin.downloader.compose

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.webkit.CookieManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import com.douyin.downloader.compose.VexelText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import coil3.compose.AsyncImage
import com.douyin.downloader.AppearanceManager
import com.douyin.downloader.DownloadHistoryStore
import com.douyin.downloader.DouyinProfileFetcher
import com.douyin.downloader.DouyinResolver
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Application-scoped background downloader used by VexelQuickShareActivity so
 * downloads keep running smoothly with system progress bar after the sheet closes.
 */
object VexelQuickShareBackgroundDownloader {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private const val CH_PROGRESS = "vexel_dl_progress"
    private const val CH_DONE = "vexel_downloads"
    private const val NOTIF_PROGRESS_ID = 9001

    private fun ensureChannels(ctx: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CH_PROGRESS) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CH_PROGRESS, "Tiến trình tải ngầm", NotificationManager.IMPORTANCE_LOW).apply {
                        setShowBadge(false)
                    }
                )
            }
            if (nm.getNotificationChannel(CH_DONE) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CH_DONE, "Tải xuống hoàn tất", NotificationManager.IMPORTANCE_DEFAULT)
                )
            }
        }
    }

    private fun updateProgress(ctx: Context, title: String, text: String, pct: Int) {
        try {
            ensureChannels(ctx)
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val b = NotificationCompat.Builder(ctx, CH_PROGRESS)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(title)
                .setContentText(text)
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
            if (pct in 0..100) b.setProgress(100, pct, false) else b.setProgress(0, 0, true)
            nm.notify(NOTIF_PROGRESS_ID, b.build())
        } catch (_: Throwable) {}
    }

    private fun finishNotification(ctx: Context, title: String, text: String, success: Boolean) {
        try {
            ensureChannels(ctx)
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(NOTIF_PROGRESS_ID)
            val b = NotificationCompat.Builder(ctx, CH_DONE)
                .setSmallIcon(if (success) android.R.drawable.stat_sys_download_done else android.R.drawable.stat_notify_error)
                .setContentTitle(title)
                .setContentText(text)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            nm.notify((System.currentTimeMillis() % 10000).toInt() + 1000, b.build())
        } catch (_: Throwable) {}
    }

    private fun downloadToFile(url: String, dest: File, cookie: String, onPct: (Int) -> Unit): Boolean {
        return try {
            val isIg = url.contains("cdninstagram", true) || url.contains("downloadgram", true) || url.contains("instagram", true)
            val ref = when {
                url.contains("bilibili", true) || url.contains("bilivideo", true) -> "https://www.bilibili.com/"
                url.contains("tiktok", true) -> "https://www.tiktok.com/"
                url.contains("downloadgram", true) -> "https://downloadgram.org/"
                url.contains("xhscdn", true) || url.contains("xiaohongshu", true) || url.contains("rednotecdn", true) || url.contains("rednote", true) -> "https://www.rednote.com/"
                url.contains("threads", true) -> "https://www.threads.net/"
                isIg -> "https://www.instagram.com/"
                else -> "https://www.douyin.com/"
            }
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/133.0.0.0 Safari/537.36")
                .header("Referer", ref)
                .apply { if (cookie.isNotEmpty() && !isIg) header("Cookie", cookie) }
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return false
                val body = resp.body ?: return false
                val total = body.contentLength()
                var readTotal = 0L
                var lastPct = -1
                body.byteStream().use { inp ->
                    FileOutputStream(dest).use { out ->
                        val buf = ByteArray(32 * 1024)
                        while (true) {
                            val n = inp.read(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                            readTotal += n
                            if (total > 0L) {
                                val p = ((readTotal * 100L) / total).toInt().coerceIn(0, 100)
                                if (p != lastPct && (p % 5 == 0 || p == 100)) {
                                    lastPct = p
                                    onPct(p)
                                }
                            }
                        }
                    }
                }
                dest.exists() && dest.length() > 512L
            }
        } catch (_: Throwable) {
            false
        }
    }

    private fun saveMedia(ctx: Context, src: File, fileName: String, mediaKind: String): String? {
        return try {
            val mime = when (mediaKind) {
                "image" -> "image/jpeg"
                "audio" -> "audio/mpeg"
                else -> "video/mp4"
            }
            val collection = when (mediaKind) {
                "image" -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                "audio" -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                else -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            }
            val relPath = when (mediaKind) {
                "image" -> "${Environment.DIRECTORY_PICTURES}/Vexel"
                "audio" -> "${Environment.DIRECTORY_MUSIC}/Vexel"
                else -> "${Environment.DIRECTORY_MOVIES}/Vexel"
            }
            val cv = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
            }
            val resolver = ctx.contentResolver
            val uri = resolver.insert(collection, cv) ?: return null
            resolver.openOutputStream(uri)?.use { out ->
                src.inputStream().use { inp -> inp.copyTo(out) }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cv.clear()
                cv.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, cv, null, null)
            }
            uri.toString()
        } catch (_: Throwable) {
            null
        }
    }

    fun enqueue(
        appContext: Context,
        sourceUrl: String,
        res: DouyinResolver.DirectMediaResult,
        chosenQuality: Int,
        selectedPhotoIndices: Set<Int>? = null,
        liveFormatMode: Int = 0
    ) {
        val ctx = appContext.applicationContext
        scope.launch {
            val titleShort = (res.title ?: "Vexel").take(42)
            updateProgress(ctx, "Vexel • Đang tải ngầm", titleShort, -1)
            val cookie = try { CookieManager.getInstance().getCookie("https://www.douyin.com") ?: "" } catch (_: Throwable) { "" }
            val tmpDir = File(ctx.cacheDir, "vexel_qs").apply { mkdirs() }
            val safeName = DouyinResolver.sanitizeFileName(res.title ?: "Vexel_${System.currentTimeMillis()}")
            try {
                val photos = res.photoUrls
                val liveClips = res.liveClipUrls
                val isGallery = chosenQuality != 4 && photos.isNotEmpty() && (res.masterVideoUrl.isNullOrEmpty() || liveClips.isNotEmpty())
                if (isGallery) {
                    val indices = selectedPhotoIndices?.filter { it in photos.indices }?.sorted() ?: photos.indices.toList()
                    val isLiveExport = liveClips.any { it.isNotBlank() } && liveFormatMode != 2
                    val doneAtom = AtomicInteger(0)
                    val firstUri = AtomicReference<String?>(null)
                    val dateStamp = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date())
                    val sem = Semaphore(3)
                    coroutineScope {
                        indices.map { idx ->
                            async {
                                sem.acquire()
                                try {
                                    val tmpImg = File(tmpDir, "qs_img_${idx}_${System.nanoTime()}.jpg")
                                    if (downloadToFile(photos[idx], tmpImg, cookie) {}) {
                                        var savedUri: String? = null
                                        val clipUrl = if (isLiveExport) liveClips.getOrNull(idx) else null
                                        if (!clipUrl.isNullOrBlank()) {
                                            val tmpMp4 = File(tmpDir, "qs_live_${idx}_${System.nanoTime()}.mp4")
                                            if (downloadToFile(clipUrl, tmpMp4, cookie) {}) {
                                                savedUri = if (liveFormatMode == 1) {
                                                    LivePhotoFormatPackager.saveXiaomiMvimgLivePhoto(ctx, tmpImg.readBytes(), tmpMp4, "MVIMG_${dateStamp}_${idx + 1}.jpg")
                                                } else {
                                                    LivePhotoFormatPackager.saveVivoV2200LivePhoto(ctx, tmpImg.readBytes(), tmpMp4, "IMG_${dateStamp}_LIVE_${idx + 1}")
                                                }
                                                tmpMp4.delete()
                                            }
                                        }
                                        if (savedUri == null) {
                                            savedUri = saveMedia(ctx, tmpImg, "${safeName.take(36)}_${idx + 1}_${System.currentTimeMillis() % 10000}.jpg", "image")
                                        }
                                        tmpImg.delete()
                                        if (savedUri != null) firstUri.compareAndSet(null, savedUri)
                                        val d = doneAtom.incrementAndGet()
                                        val pct = (d * 100) / indices.size.coerceAtLeast(1)
                                        updateProgress(ctx, "Vexel • Đang tải ngầm", "Đã xong $d/${indices.size} mục...", pct)
                                    }
                                } finally {
                                    sem.release()
                                }
                            }
                        }.awaitAll()
                    }
                    val ok = doneAtom.get()
                    if (ok > 0) {
                        DownloadHistoryStore.record(
                            ctx,
                            res.itemId?.takeIf { it.isNotBlank() } ?: "qs_${System.currentTimeMillis() % 100000}",
                            sourceUrl,
                            res.title ?: "Album ảnh",
                            "",
                            res.coverUrl.ifEmpty { photos.firstOrNull() ?: "" },
                            if (isLiveExport) "live_photo" else "photo",
                            firstUri.get() ?: ""
                        )
                        finishNotification(ctx, "Vexel • Tải xong!", "Đã lưu $ok/${indices.size} ảnh vào thư viện.", true)
                    } else {
                        finishNotification(ctx, "Vexel • Tải thất bại", "Không thể tải ảnh từ liên kết này.", false)
                    }
                    return@launch
                }

                // Video or Audio MP3
                val targetUrl = when (chosenQuality) {
                    4 -> res.audioUrl ?: res.fast720pUrl ?: res.masterVideoUrl
                    3 -> res.fast720pUrl ?: res.fast1080pUrl ?: res.masterVideoUrl
                    2 -> res.fast1080pUrl ?: res.masterVideoUrl
                    else -> res.masterVideoUrl ?: res.fast1080pUrl
                }
                if (targetUrl.isNullOrBlank()) {
                    finishNotification(ctx, "Vexel • Lỗi tải", "Không tìm thấy đường dẫn media hợp lệ.", false)
                    return@launch
                }
                val isAudio = chosenQuality == 4
                val ext = if (isAudio) "mp3" else "mp4"
                val tmpFile = File(tmpDir, "qs_${System.nanoTime()}.$ext")
                val ok = downloadToFile(targetUrl, tmpFile, cookie) { pct ->
                    updateProgress(ctx, "Vexel • Đang tải ngầm ($pct%)", titleShort, pct)
                }
                if (ok) {
                    val savedUri = saveMedia(ctx, tmpFile, "${safeName.take(44)}_${System.currentTimeMillis() % 10000}.$ext", if (isAudio) "audio" else "video")
                    tmpFile.delete()
                    DownloadHistoryStore.record(
                        ctx,
                        res.itemId?.takeIf { it.isNotBlank() } ?: "qs_${System.currentTimeMillis() % 100000}",
                        sourceUrl,
                        res.title ?: "Vexel_Media",
                        "",
                        res.coverUrl,
                        if (isAudio) "audio" else "video",
                        savedUri ?: ""
                    )
                    finishNotification(ctx, "Vexel • Tải hoàn tất!", titleShort, true)
                } else {
                    tmpFile.delete()
                    finishNotification(ctx, "Vexel • Tải thất bại", "Kết nối gián đoạn — thử mở trong Vexel.", false)
                }
            } catch (_: Throwable) {
                finishNotification(ctx, "Vexel • Lỗi tải ngầm", "Đã xảy ra lỗi khi tải.", false)
            }
        }
    }
}

/**
 * Transparent overlay Share Sheet: triggered when user shares a link from TikTok, Douyin,
 * Xiaohongshu, Threads, Instagram, or Bilibili -> Vexel without leaving the current app!
 */
class VexelQuickShareActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val sharedText = if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            intent.getStringExtra(Intent.EXTRA_TEXT) ?: ""
        } else ""
        val extractedUrl = DouyinResolver.extractUrl(sharedText) ?: sharedText.trim()
        if (extractedUrl.isBlank()) {
            finish()
            return
        }

        // If it's a Profile URL (TikTok/Douyin user profile), hand off directly to full Vexel app!
        if (DouyinProfileFetcher.isProfileUrl(extractedUrl)) {
            openInFullApp(extractedUrl)
            return
        }

        enableEdgeToEdge()
        setContent {
            val sysDark = isSystemInDarkTheme()
            val themeMode = remember { AppearanceManager.getThemeMode(this) }
            val isDark = when (themeMode) {
                AppearanceManager.THEME_LIGHT -> false
                AppearanceManager.THEME_DARK -> true
                else -> sysDark
            }
            val extraPrefs = remember { AppExtraPrefs.load(this) }
            val cardBg = if (isDark) Color(0xFF1C1C1E) else Color(0xFFFFFFFF)
            val fillBg = if (isDark) Color(0xFF2C2C2E) else Color(0xFFF2F2F7)
            val labelCol = if (isDark) Color(0xFFFFFFFF) else Color(0xFF000000)
            val subCol = if (isDark) Color(0xFF8E8E93) else Color(0xFF6E6E73)
            val accentCol = if (isDark) Color(0xFF0A84FF) else Color(0xFF007AFF)

            var loading by remember { mutableStateOf(true) }
            var resolved by remember { mutableStateOf<DouyinResolver.DirectMediaResult?>(null) }
            var errorText by remember { mutableStateOf<String?>(null) }
            var isDup by remember { mutableStateOf(false) }

            LaunchedEffect(extractedUrl) {
                withContext(Dispatchers.IO) {
                    val cookie = try { CookieManager.getInstance().getCookie("https://www.douyin.com") ?: "" } catch (_: Throwable) { "" }
                    val r = DouyinResolver.resolveAnyUrl(extractedUrl, cookie)
                    val dup = DownloadHistoryStore.hasDownloaded(this@VexelQuickShareActivity, extractedUrl, r?.itemId)
                    withContext(Dispatchers.Main) {
                        resolved = r
                        isDup = dup
                        loading = false
                        if (r == null) errorText = "Không tự phân tích được link này. Thử mở trong Vexel để xác minh."
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { finish() },
                contentAlignment = Alignment.BottomCenter
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 10.dp, vertical = 10.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(cardBg)
                        .vexelGlitchBorder(isDark = isDark, cornerRadius = 24.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {}
                        .padding(horizontal = 18.dp, vertical = 16.dp)
                ) {
                    // Top header row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Vexel • Tải nhanh",
                            color = labelCol,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(fillBg)
                                .clickable { openInFullApp(extractedUrl) }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(Icons.Rounded.OpenInNew, contentDescription = null, tint = accentCol, modifier = Modifier.size(14.dp))
                                Text("Mở app", color = accentCol, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(fillBg)
                                .clickable { finish() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Đóng", tint = subCol, modifier = Modifier.size(16.dp))
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    if (loading) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 22.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            CircularProgressIndicator(color = accentCol, strokeWidth = 2.5.dp, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(12.dp))
                            Text("Đang phân tích liên kết...", color = subCol, fontSize = 14.sp)
                        }
                    } else if (errorText != null || resolved == null) {
                        Text(errorText ?: "Không lấy được dữ liệu.", color = Color(0xFFFF453A), fontSize = 13.5.sp)
                        Spacer(Modifier.height(12.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(accentCol)
                                .clickable { openInFullApp(extractedUrl) }
                                .padding(vertical = 13.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Mở trong Vexel", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        val mediaRes = resolved!!
                        if (isDup) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 10.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFFFF9F0A).copy(alpha = 0.16f))
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    "⚠️ Đã tải trước đó — Bấm chọn bên dưới để tải lại",
                                    color = if (isDark) Color(0xFFFFD60A) else Color(0xFFB45309),
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        val photos = mediaRes.photoUrls
                        val liveClips = mediaRes.liveClipUrls
                        val isGallery = photos.isNotEmpty() && (mediaRes.masterVideoUrl.isNullOrEmpty() || liveClips.isNotEmpty())

                        if (isGallery) {
                            val hasLive = liveClips.any { it.isNotBlank() }
                            var selected by remember(mediaRes) { mutableStateOf(photos.indices.toSet()) }
                            var fmtMode by remember(mediaRes) { mutableStateOf(if (hasLive) extraPrefs.defaultLiveFormat else 2) }

                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    if (hasLive) "Chọn Ảnh động (${selected.size}/${photos.size})" else "Chọn ảnh (${selected.size}/${photos.size})",
                                    color = labelCol,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    if (selected.size == photos.size) "Bỏ chọn" else "Chọn hết",
                                    color = accentCol,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.clickable {
                                        selected = if (selected.size == photos.size) emptySet() else photos.indices.toSet()
                                    }
                                )
                            }

                            if (hasLive) {
                                Spacer(Modifier.height(8.dp))
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf(0 to "Vivo (v2200)", 1 to "Xiaomi (MVIMG)", 2 to "Ảnh tĩnh").forEach { (m, l) ->
                                        val act = fmtMode == m
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(if (act) accentCol else fillBg)
                                                .clickable { fmtMode = m }
                                                .padding(vertical = 8.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(l, color = if (act) Color.White else labelCol, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }

                            Spacer(Modifier.height(10.dp))
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(3),
                                modifier = Modifier.fillMaxWidth().heightIn(max = 240.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                itemsIndexed(photos) { idx, imgUrl ->
                                    val isSel = idx in selected
                                    Box(
                                        modifier = Modifier
                                            .aspectRatio(0.8f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(fillBg)
                                            .border(if (isSel) 2.dp else 0.5.dp, if (isSel) accentCol else Color.Transparent, RoundedCornerShape(10.dp))
                                            .clickable { selected = if (isSel) selected - idx else selected + idx }
                                    ) {
                                        AsyncImage(model = imgUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(5.dp)
                                                .size(20.dp)
                                                .clip(CircleShape)
                                                .background(if (isSel) accentCol else Color.Black.copy(alpha = 0.45f))
                                                .border(1.dp, Color.White, CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (isSel) Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
                                        }
                                    }
                                }
                            }

                            Spacer(Modifier.height(10.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected.isNotEmpty()) accentCol else fillBg)
                                    .clickable {
                                        if (selected.isNotEmpty()) {
                                            Toast.makeText(this@VexelQuickShareActivity, "Đang tải ngầm ${selected.size} ảnh...", Toast.LENGTH_SHORT).show()
                                            VexelQuickShareBackgroundDownloader.enqueue(this@VexelQuickShareActivity, extractedUrl, mediaRes, 1, selected, fmtMode)
                                            finish()
                                        }
                                    }
                                    .padding(vertical = 13.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "Tải ngầm ${selected.size} ảnh đã chọn",
                                    color = if (selected.isNotEmpty()) Color.White else subCol,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            if (!mediaRes.audioUrl.isNullOrBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(fillBg)
                                        .clickable {
                                            Toast.makeText(this@VexelQuickShareActivity, "Đang tải ngầm nhạc nền MP3...", Toast.LENGTH_SHORT).show()
                                            VexelQuickShareBackgroundDownloader.enqueue(this@VexelQuickShareActivity, extractedUrl, mediaRes, 4)
                                            finish()
                                        }
                                        .padding(vertical = 11.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("♪ Chỉ tải nhạc nền MP3", color = labelCol, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        } else {
                            // Video Quick Quality Sheet
                            val previewCover = mediaRes.coverUrl.ifEmpty { mediaRes.photoUrls.firstOrNull() ?: "" }
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier.size(54.dp, 70.dp).clip(RoundedCornerShape(10.dp)).background(fillBg),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (previewCover.isNotEmpty()) {
                                        AsyncImage(model = previewCover, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                    } else {
                                        Icon(Icons.Rounded.Download, contentDescription = null, tint = subCol)
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(mediaRes.title ?: "Video", color = labelCol, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    if (mediaRes.musicTitle.isNotBlank()) {
                                        Text("♪ ${mediaRes.musicTitle}", color = subCol, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            listOf(
                                1 to "Tải chất lượng cao nhất (4K / Gốc)",
                                2 to "Chất lượng 1080p Full HD",
                                3 to "Chất lượng 720p HD (Nhẹ máy)",
                                4 to "Chỉ tải âm thanh (MP3)"
                            ).forEach { (q, lbl) ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 3.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (q == 1) accentCol else fillBg)
                                        .clickable {
                                            Toast.makeText(this@VexelQuickShareActivity, "Vexel đang tải ngầm...", Toast.LENGTH_SHORT).show()
                                            VexelQuickShareBackgroundDownloader.enqueue(this@VexelQuickShareActivity, extractedUrl, mediaRes, q)
                                            finish()
                                        }
                                        .padding(horizontal = 14.dp, vertical = 13.dp)
                                ) {
                                    Text(
                                        lbl,
                                        color = if (q == 1) Color.White else labelCol,
                                        fontSize = 13.5.sp,
                                        fontWeight = if (q == 1) FontWeight.Bold else FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun openInFullApp(url: String) {
        val fullIntent = Intent(this, VexelComposeActivity::class.java).apply {
            action = Intent.ACTION_SEND
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, url)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        startActivity(fullIntent)
        finish()
    }
}

