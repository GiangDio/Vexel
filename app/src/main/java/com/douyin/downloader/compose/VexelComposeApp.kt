package com.douyin.downloader.compose

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.webkit.CookieManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.res.painterResource
import com.douyin.downloader.R
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.activity.compose.rememberLauncherForActivityResult
import android.os.Build
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MotionPhotosOn
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.douyin.downloader.AffiliateCopyGenerator
import com.douyin.downloader.DouyinProfileFetcher
import com.douyin.downloader.DouyinResolver
import com.douyin.downloader.DouyinTranslator
import com.douyin.downloader.DownloadHistoryStore
import com.douyin.downloader.LiquidGlassManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun VexelAppRoot(
    initialSharedText: String? = null,
    openFeedbackTrigger: Int = 0,
    onDarkModeChanged: (Boolean) -> Unit = {}
) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var themeConfig by remember { mutableStateOf(ThemeConfig.load(ctx)) }
    var glassConfig by remember { mutableStateOf(GlassConfig.load(ctx)) }
    var extraPrefs by remember { mutableStateOf(AppExtraPrefs.load(ctx)) }
    val palette = rememberVexelPalette(themeConfig)

    LaunchedEffect(palette.isDark) { onDarkModeChanged(palette.isDark) }

    // Auto-request Gallery + Notifications + Background Battery Exemption on app launch
    fun requestBatteryExemptionIfNeeded() {
        try {
            val pm = ctx.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
            if (pm != null && !pm.isIgnoringBatteryOptimizations(ctx.packageName)) {
                val itn = Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.parse("package:${ctx.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ctx.startActivity(itn)
            }
        } catch (_: Throwable) {}
    }
    val startupPermsLauncher = rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        requestBatteryExemptionIfNeeded()
    }
    LaunchedEffect(Unit) {
        val needed = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            needed += android.Manifest.permission.POST_NOTIFICATIONS
            needed += android.Manifest.permission.READ_MEDIA_IMAGES
            needed += android.Manifest.permission.READ_MEDIA_VIDEO
            needed += android.Manifest.permission.READ_MEDIA_AUDIO
        } else {
            needed += android.Manifest.permission.READ_EXTERNAL_STORAGE
            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
                needed += android.Manifest.permission.WRITE_EXTERNAL_STORAGE
            }
        }
        val missing = needed.filter { perm ->
            androidx.core.content.ContextCompat.checkSelfPermission(ctx, perm) != android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            startupPermsLauncher.launch(missing.toTypedArray())
        } else {
            requestBatteryExemptionIfNeeded()
        }

        // Fast sync daemon first (~2ms over loopback); only attempt Wireless ADB reconnect if daemon isn't alive
        scope.launch(Dispatchers.IO) {
            VexelEmbeddedShizuku.initState(ctx)
            HarmanKardonEngine.syncStateOnAppLaunch(ctx)
            val daemonUp = HarmanKardonEngine.sendDaemonCommand("PING")?.startsWith("OK:") == true
            if (!daemonUp && VexelEmbeddedShizuku.isPaired(ctx) && !VexelEmbeddedShizuku.isReady(ctx)) {
                VexelEmbeddedShizuku.connectAuto(ctx)
            }
            HarmanKardonEngine.refreshShizukuStatus(ctx)
        }
    }

    // 3 Peer Tabs: 0 = Tải về, 1 = Ảnh động, 2 = Thư viện (Settings moved to top-right gear!)
    var activeTab by remember { mutableStateOf(0) }
    var liveEditorHasVideo by remember { mutableStateOf(false) }
    var unreadCompletedCount by remember { mutableStateOf(0) }
    var showSettings by remember { mutableStateOf(false) }
    var showCaptcha by remember { mutableStateOf(false) }
    var showProfile by remember { mutableStateOf(false) }
    var showCaptionSheet by remember { mutableStateOf(false) }
    var showHistorySheet by remember { mutableStateOf(false) }
    var showSidebar by remember { mutableStateOf(false) }
    var showSupportDialog by remember { mutableStateOf(false) }
    var showFeedbackDialog by remember { mutableStateOf(false) }
    var feedbackText by remember { mutableStateOf("") }
    var feedbackPhotoUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var feedbackVideoUri by remember { mutableStateOf<Uri?>(null) }
    var feedbackVideoSizeMb by remember { mutableFloatStateOf(0f) }
    var feedbackSending by remember { mutableStateOf(false) }
    var feedbackProgress by remember { mutableFloatStateOf(0f) }
    var feedbackProgressText by remember { mutableStateOf("") }
    var hideFeedbackBtn by remember { mutableStateOf(false) }
    var devReplies by remember { mutableStateOf<List<VexelErrorReporter.DevReply>>(emptyList()) }
    var hasUnreadDevReply by remember { mutableStateOf(false) }
    var devRepliesLoading by remember { mutableStateOf(false) }
    val supportDeviceId = remember { VexelErrorReporter.getDeviceId(ctx) }

    val feedbackPhotosPicker = rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        if (uris.isNotEmpty()) {
            feedbackPhotoUris = (feedbackPhotoUris + uris).distinct().take(5)
        }
    }
    val feedbackVideoPicker = rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            val bytes = try {
                ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getLong(0) else -1L
                } ?: -1L
            } catch (_: Throwable) { -1L }
            val maxBytes = 50L * 1024L * 1024L
            if (bytes >= maxBytes) {
                Toast.makeText(ctx, "Video vượt quá 50 MB, vui lòng chọn video dưới 50 MB.", Toast.LENGTH_LONG).show()
            } else {
                feedbackVideoUri = uri
                feedbackVideoSizeMb = if (bytes > 0L) bytes / (1024f * 1024f) else 0f
            }
        }
    }

    LaunchedEffect(activeTab) {
        if (activeTab == 0) unreadCompletedCount = 0
    }

    var inputUrl by remember { mutableStateOf(initialSharedText ?: "") }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var isDownloading by remember { mutableStateOf(false) }
    var dlProgress by remember { mutableFloatStateOf(0f) }
    var dlSpeedText by remember { mutableStateOf("") }
    var activeDownloadJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var pendingUpdate by remember { mutableStateOf<VexelAutoUpdater.UpdateInfo?>(null) }
    var updateDownloading by remember { mutableStateOf(false) }
    var updateProgress by remember { mutableFloatStateOf(0f) }
    var updateDetailText by remember { mutableStateOf("") }
    var downloadedUpdateFile by remember { mutableStateOf<File?>(null) }

    var lastDownloadedPath by remember { mutableStateOf<String?>(null) }
    var lastDownloadedImageUri by remember { mutableStateOf<String?>(null) }
    var lastDownloadedTitle by remember { mutableStateOf<String?>(null) }
    var lastDownloadedMusic by remember { mutableStateOf<String?>(null) }
    var lastDownloadedSizeMb by remember { mutableStateOf<String?>(null) }
    var lastTranslatedVi by remember { mutableStateOf<String?>(null) }
    var fullscreenVideoPath by remember { mutableStateOf<String?>(null) }

    // Quality choice pending modal when defaultQuality == 0 (Luôn hỏi)
    var pendingChoice by remember { mutableStateOf<Pair<String, DouyinResolver.DirectMediaResult>?>(null) }
    // Photo Album / Ảnh động Picker modal (select individual photos + Vivo/Xiaomi format!)
    var pendingGallery by remember { mutableStateOf<Pair<String, DouyinResolver.DirectMediaResult>?>(null) }
    // Smart Queue: failed items tracked for 1-tap retry!
    var failedRetryUrls by remember { mutableStateOf<List<String>>(emptyList()) }
    var failedRetryPosts by remember { mutableStateOf<List<DouyinProfileFetcher.ProfilePost>>(emptyList()) }

    var profileLoading by remember { mutableStateOf(false) }
    var profileTargetUrl by remember { mutableStateOf("") }
    var profileTitle by remember { mutableStateOf("Trang cá nhân Douyin") }
    var profileVideos by remember { mutableStateOf<List<DouyinProfileFetcher.ProfilePost>>(emptyList()) }

    var historyLoading by remember { mutableStateOf(true) }
    var historyList by remember { mutableStateOf<List<DownloadHistoryStore.Entry>>(emptyList()) }
    var selectedHistoryTs by remember { mutableStateOf<Set<Long>>(emptySet()) }
    val historySelectMode = selectedHistoryTs.isNotEmpty()

    fun openInSystemAlbum(entry: DownloadHistoryStore.Entry) {
        val rawUri = entry.savedUri?.trim() ?: ""
        val mime = when (entry.mediaType) {
            "photo_album", "live_photo" -> "image/*"
            "audio" -> "audio/*"
            else -> "video/*"
        }
        try {
            if (rawUri.startsWith("content://")) {
                val itn = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(Uri.parse(rawUri), mime)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ctx.startActivity(itn)
                return
            }
        } catch (_: Throwable) {}
        // Universal fallback across ALL Android OEMs (Vivo, Xiaomi, Samsung, OPPO, Pixel): open Gallery/Album!
        try {
            val galleryUri = when (entry.mediaType) {
                "photo_album", "live_photo" -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                "audio" -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                else -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            }
            val fallback = Intent(Intent.ACTION_VIEW, galleryUri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(fallback)
        } catch (_: Throwable) {
            try {
                val generic = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_APP_GALLERY)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ctx.startActivity(generic)
            } catch (_: Throwable) {
                Toast.makeText(ctx, "Không tìm thấy ứng dụng Album trên máy", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val notifProgressId = 9001
    val lastNotifTickAtom = remember { java.util.concurrent.atomic.AtomicLong(0L) }

    fun updateDownloadProgressNotification(title: String, detail: String, progressPct: Int, force: Boolean = false) {
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
                ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) return
            val now = System.currentTimeMillis()
            val prev = lastNotifTickAtom.get()
            if (!force && now - prev < 420L) return
            if (!force && !lastNotifTickAtom.compareAndSet(prev, now)) return
            if (force) lastNotifTickAtom.set(now)

            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            val chId = "vexel_dl_progress"
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                if (nm.getNotificationChannel(chId) == null) {
                    val ch = android.app.NotificationChannel(chId, "Tiến trình tải ngầm Vexel", android.app.NotificationManager.IMPORTANCE_LOW).apply {
                        setSound(null, null)
                        enableVibration(false)
                        setShowBadge(false)
                    }
                    nm.createNotificationChannel(ch)
                }
            }
            val pct = progressPct.coerceIn(0, 100)
            val indeterminate = progressPct < 0
            val launchIntent = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)
            val pi = if (launchIntent != null) {
                android.app.PendingIntent.getActivity(
                    ctx, 0, launchIntent,
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
                )
            } else null
            val n = androidx.core.app.NotificationCompat.Builder(ctx, chId)
                .setSmallIcon(R.drawable.ic_notif_vexel)
                .setContentTitle(if (indeterminate) title else "$title ($pct%)")
                .setContentText(detail)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setProgress(100, if (indeterminate) 0 else pct, indeterminate)
                .apply { if (pi != null) setContentIntent(pi) }
                .build()
            nm.notify(notifProgressId, n)
        } catch (_: Throwable) {}
    }

    fun cancelDownloadProgressNotification() {
        try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            nm.cancel(notifProgressId)
        } catch (_: Throwable) {}
    }

    fun postVexelNotification(title: String, message: String) {
        cancelDownloadProgressNotification()
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
                ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) return
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            val chId = "vexel_downloads"
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                if (nm.getNotificationChannel(chId) == null) {
                    nm.createNotificationChannel(
                        android.app.NotificationChannel(chId, "Tải xuống Vexel", android.app.NotificationManager.IMPORTANCE_DEFAULT)
                    )
                }
            }
            val n = androidx.core.app.NotificationCompat.Builder(ctx, chId)
                .setSmallIcon(R.drawable.ic_notif_vexel)
                .setContentTitle(title)
                .setContentText(message)
                .setAutoCancel(true)
                .build()
            nm.notify((System.currentTimeMillis() % 100000).toInt(), n)
        } catch (_: Throwable) {}
    }

    fun saveAudioToMediaStore(srcFile: File, displayName: String, isMp3: Boolean): String {
        val mime = if (isMp3) "audio/mpeg" else "audio/mp4"
        val cv = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Music/Vexel")
        }
        val uri = ctx.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cv)
            ?: throw IllegalStateException("Không thể lưu nhạc vào Music/Vexel")
        ctx.contentResolver.openOutputStream(uri)?.use { out ->
            srcFile.inputStream().use { inp -> inp.copyTo(out) }
        } ?: throw IllegalStateException("Không thể ghi dữ liệu nhạc")
        return uri.toString()
    }

    BackHandler(enabled = showSidebar || showCaptionSheet || showHistorySheet || pendingChoice != null || historySelectMode) {
        when {
            historySelectMode -> selectedHistoryTs = emptySet()
            pendingChoice != null -> pendingChoice = null
            showSidebar -> showSidebar = false
            showCaptionSheet -> showCaptionSheet = false
            showHistorySheet -> showHistorySheet = false
        }
    }

    fun getOutputFolder(): File {
        val parts = extraPrefs.outputDir.split("/")
        val base = when (parts.firstOrNull()) {
            "Movies" -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
            "Download" -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            else -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM)
        }
        val sub = parts.getOrNull(1) ?: "Vexel"
        return File(base, sub).apply { if (!exists()) mkdirs() }
    }

    val dlClient = remember {
        okhttp3.OkHttpClient.Builder()
            .dispatcher(okhttp3.Dispatcher().apply {
                maxRequests = 64
                maxRequestsPerHost = 16
            })
            .connectTimeout(12, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .connectionPool(okhttp3.ConnectionPool(16, 5, java.util.concurrent.TimeUnit.MINUTES))
            .build()
    }

    /**
     * MAX-SPEED Turbo Multi-Segment HTTP Range Downloader (up to 12 parallel OkHttp connections
     * with 256KB buffers & automatic per-chunk retry to saturate full Wi-Fi / 5G bandwidth!).
     */
    var lastDownloadErrDetail = ""

    suspend fun downloadStreamWithProgress(
        urlStr: String,
        outFile: File,
        cookie: String,
        reportUiProgress: Boolean = true
    ): Boolean = withContext(Dispatchers.IO) {
        lastDownloadErrDetail = ""
        val isBili = urlStr.contains("bilibili", true) || urlStr.contains("bilivideo", true) || urlStr.contains("akamaized", true) || urlStr.contains("upos-", true)
        val isYt = urlStr.contains("googlevideo.com", true) || urlStr.contains("youtube.com", true)
        val isFb = urlStr.contains("fbcdn.net", true) || urlStr.contains("facebook.com", true)
        val isIg = urlStr.contains("cdninstagram", true) || urlStr.contains("instagram.com", true) || urlStr.contains("downloadgram", true)
        val ua = when {
            isYt && urlStr.contains("c=ANDROID_VR", true) -> DouyinResolver.YT_VR_UA
            isYt -> DouyinResolver.YT_IOS_UA
            isBili || isFb || isIg -> "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/133.0.0.0 Safari/537.36"
            else -> "Mozilla/5.0 (iPhone; CPU iPhone OS 16_6 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/16.6 Mobile/15E148 Safari/604.1"
        }
        val ref = when {
            isBili -> "https://www.bilibili.com/"
            isFb -> "https://www.facebook.com/"
            isYt -> ""
            urlStr.contains("downloadgram", true) -> "https://downloadgram.org/"
            isIg -> "https://www.instagram.com/"
            urlStr.contains("tiktok", true) -> "https://www.tiktok.com/"
            else -> "https://www.douyin.com/"
        }
        val sendCookie = cookie.isNotEmpty() && !isBili && !isYt && !isFb && !isIg

        fun withYtRangeParam(base: String, start: Long, end: Long): String {
            val cleaned = base.replace(Regex("([?&])range=[^&]*"), "$1").replace("&&", "&").trimEnd('&', '?')
            val sep = if (cleaned.contains("?")) "&" else "?"
            return "$cleaned${sep}range=$start-$end"
        }

        // 1. Fast Range probe to resolve final CDN URL + check 206 support + exact total bytes
        var finalUrl = urlStr
        var totalBytes = -1L
        var supportsRange = false
        if (isYt) {
            val clenM = java.util.regex.Pattern.compile("[?&]clen=(\\d+)").matcher(urlStr)
            if (clenM.find()) {
                totalBytes = clenM.group(1)?.toLongOrNull() ?: -1L
                if (totalBytes > 0L) supportsRange = true
            }
        }
        try {
            val probeUrl = if (isYt) withYtRangeParam(urlStr, 0L, 1L) else urlStr
            val probeReq = okhttp3.Request.Builder()
                .url(probeUrl)
                .header("User-Agent", ua)
                .apply { if (ref.isNotEmpty()) header("Referer", ref) }
                .apply { if (!isYt) header("Range", "bytes=0-1") }
                .apply { if (sendCookie) header("Cookie", cookie) }
                .build()
            dlClient.newCall(probeReq).execute().use { resp ->
                val resolvedU = resp.request.url.toString()
                finalUrl = if (isYt) resolvedU.replace(Regex("([?&])range=[^&]*"), "$1").replace("&&", "&").trimEnd('&', '?') else resolvedU
                if (resp.code == 206) {
                    val cr = resp.header("Content-Range")
                    val parsedTotal = cr?.substringAfterLast("/")?.trim()?.toLongOrNull() ?: -1L
                    if (parsedTotal > 0L) {
                        totalBytes = parsedTotal
                        supportsRange = true
                    }
                } else if (resp.isSuccessful) {
                    if (isYt && totalBytes > 0L) {
                        supportsRange = true
                    } else {
                        val cl = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                        if (cl > 2L) totalBytes = cl
                    }
                } else {
                    lastDownloadErrDetail = "probeHTTP=${resp.code}"
                }
            }
        } catch (t: Throwable) {
            lastDownloadErrDetail = "probeErr=${t.javaClass.simpleName}:${t.message?.take(60)}"
        }

        // 2. MAX-SPEED Multi-thread parallel Range download
        // For YouTube (googlevideo.com): use native &range=start-end 4 MB micro-chunks across 4 parallel workers with per-chunk retry
        if (isYt && supportsRange && totalBytes > 0L) {
            try {
                val microSize = 4L * 1024L * 1024L
                val totalChunks = ((totalBytes + microSize - 1L) / microSize).toInt().coerceAtLeast(1)
                val nextChunkIdx = java.util.concurrent.atomic.AtomicInteger(0)
                val downloadedAtom = java.util.concurrent.atomic.AtomicLong(0L)
                val lastTickAtom = java.util.concurrent.atomic.AtomicLong(System.currentTimeMillis())
                val lastBytesAtom = java.util.concurrent.atomic.AtomicLong(0L)
                val failed = java.util.concurrent.atomic.AtomicBoolean(false)
                val workers = minOf(4, totalChunks)

                java.io.RandomAccessFile(outFile, "rw").use { it.setLength(totalBytes) }
                coroutineScope {
                    (0 until workers).map {
                        async(Dispatchers.IO) {
                            val buf = ByteArray(256 * 1024)
                            while (!failed.get()) {
                                val idx = nextChunkIdx.getAndIncrement()
                                if (idx >= totalChunks) break
                                val start = idx.toLong() * microSize
                                val end = minOf(totalBytes - 1L, start + microSize - 1L)
                                var curPos = start
                                var attempt = 0
                                var chunkDone = false
                                while (!chunkDone && attempt < 4 && !failed.get()) {
                                    attempt++
                                    try {
                                        val rReq = okhttp3.Request.Builder()
                                            .url(withYtRangeParam(finalUrl, curPos, end))
                                            .header("User-Agent", ua)
                                            .build()
                                        dlClient.newCall(rReq).execute().use { resp ->
                                            if (resp.code != 200 && resp.code != 206) throw IllegalStateException("HTTP ${resp.code}")
                                            val body = resp.body ?: throw IllegalStateException("Empty body")
                                            java.io.RandomAccessFile(outFile, "rw").use { raf ->
                                                raf.seek(curPos)
                                                body.byteStream().use { inp ->
                                                    while (!failed.get()) {
                                                        val n = inp.read(buf)
                                                        if (n <= 0) break
                                                        raf.write(buf, 0, n)
                                                        curPos += n.toLong()
                                                        val curDl = downloadedAtom.addAndGet(n.toLong())
                                                        if (reportUiProgress) {
                                                            val now = System.currentTimeMillis()
                                                            val prevTick = lastTickAtom.get()
                                                            if (now - prevTick >= 140L && lastTickAtom.compareAndSet(prevTick, now)) {
                                                                val prevBytes = lastBytesAtom.getAndSet(curDl)
                                                                val dtSec = ((now - prevTick) / 1000f).coerceAtLeast(0.05f)
                                                                val mbps = ((curDl - prevBytes) / (1024f * 1024f)) / dtSec
                                                                val pct = (curDl.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                                                                val speedLine = String.format(java.util.Locale.US, "%.1f / %.1f MB • %.2f MB/s (%d%%)", curDl / (1024f * 1024f), totalBytes / (1024f * 1024f), mbps, (pct * 100).toInt())
                                                                updateDownloadProgressNotification("Vexel • Đang tải ngầm", speedLine, (pct * 100).toInt())
                                                                withContext(Dispatchers.Main) {
                                                                    dlProgress = pct
                                                                    dlSpeedText = speedLine
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        if (curPos > end) chunkDone = true
                                    } catch (t: Throwable) {
                                        lastDownloadErrDetail = "ytChunk[$idx]=${t.javaClass.simpleName}:${t.message?.take(60)}"
                                        if (attempt >= 4) failed.set(true) else delay(250)
                                    }
                                }
                            }
                        }
                    }.forEach { it.await() }
                }
                if (!failed.get() && outFile.exists() && outFile.length() == totalBytes) {
                    return@withContext true
                }
            } catch (t: Throwable) {
                lastDownloadErrDetail = "ytMulti=${t.javaClass.simpleName}:${t.message?.take(60)}"
            }
        }

        if (!isYt && supportsRange && totalBytes >= 2L * 1024L * 1024L) {
            val parts = when {
                totalBytes >= 40L * 1024L * 1024L -> 12
                totalBytes >= 10L * 1024L * 1024L -> 8
                else -> 4
            }
            val chunkSize = (totalBytes + parts - 1) / parts
            val downloadedAtom = java.util.concurrent.atomic.AtomicLong(0L)
            val lastTickAtom = java.util.concurrent.atomic.AtomicLong(System.currentTimeMillis())
            val lastBytesAtom = java.util.concurrent.atomic.AtomicLong(0L)
            val failed = java.util.concurrent.atomic.AtomicBoolean(false)

            try {
                java.io.RandomAccessFile(outFile, "rw").use { it.setLength(totalBytes) }
                coroutineScope {
                    (0 until parts).map { partIdx ->
                        async(Dispatchers.IO) {
                            val start = partIdx * chunkSize
                            val end = minOf(totalBytes - 1L, start + chunkSize - 1L)
                            if (start > end) return@async
                            var curPos = start
                            var attempt = 0
                            var chunkDone = false
                            while (!chunkDone && attempt < 3 && !failed.get()) {
                                attempt++
                                try {
                                    val partReq = okhttp3.Request.Builder()
                                        .url(finalUrl)
                                        .header("User-Agent", ua)
                                        .apply { if (ref.isNotEmpty()) header("Referer", ref) }
                                        .header("Range", "bytes=$curPos-$end")
                                        .apply { if (sendCookie) header("Cookie", cookie) }
                                        .build()
                                    dlClient.newCall(partReq).execute().use { resp ->
                                        if (resp.code != 206 && resp.code != 200) throw IllegalStateException("HTTP ${resp.code}")
                                        val body = resp.body ?: throw IllegalStateException("Empty body")
                                        java.io.RandomAccessFile(outFile, "rw").use { raf ->
                                            raf.seek(curPos)
                                            val buf = ByteArray(256 * 1024)
                                            body.byteStream().use { inp ->
                                                while (!failed.get()) {
                                                    val n = inp.read(buf)
                                                    if (n <= 0) break
                                                    raf.write(buf, 0, n)
                                                    curPos += n.toLong()
                                                    val curDl = downloadedAtom.addAndGet(n.toLong())
                                                    if (reportUiProgress) {
                                                        val now = System.currentTimeMillis()
                                                        val prevTick = lastTickAtom.get()
                                                        if (now - prevTick >= 140L && lastTickAtom.compareAndSet(prevTick, now)) {
                                                            val prevBytes = lastBytesAtom.getAndSet(curDl)
                                                            val dtSec = ((now - prevTick) / 1000f).coerceAtLeast(0.05f)
                                                            val mbps = ((curDl - prevBytes) / (1024f * 1024f)) / dtSec
                                                            val pct = (curDl.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                                                            val dlMb = curDl / (1024f * 1024f)
                                                            val totMb = totalBytes / (1024f * 1024f)
                                                            val speedLine = String.format(java.util.Locale.US, "%.1f / %.1f MB • %.2f MB/s (%d%%)", dlMb, totMb, mbps, (pct * 100).toInt())
                                                            updateDownloadProgressNotification("Vexel • Đang tải ngầm", speedLine, (pct * 100).toInt())
                                                            withContext(Dispatchers.Main) {
                                                                dlProgress = pct
                                                                dlSpeedText = speedLine
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    if (curPos > end) chunkDone = true
                                } catch (_: Throwable) {
                                    if (attempt >= 3) failed.set(true) else delay(200)
                                }
                            }
                        }
                    }.forEach { it.await() }
                }
                if (!failed.get() && outFile.exists() && outFile.length() == totalBytes) {
                    return@withContext true
                }
            } catch (_: Throwable) {
                // Fall through to single-stream fallback
            }
        }

        // 3. Single-stream 256KB buffered OkHttp download (for YouTube, ALWAYS use chunked Range so ANDROID_VR/IOS never 403!)
        if (isYt && supportsRange && totalBytes > 0L) {
            try {
                val chunkStep = 4L * 1024L * 1024L
                var pos = 0L
                var lastTick = System.currentTimeMillis()
                var lastBytes = 0L
                val buf = ByteArray(256 * 1024)
                FileOutputStream(outFile).use { output ->
                    while (pos < totalBytes) {
                        val end = minOf(totalBytes - 1L, pos + chunkStep - 1L)
                        val rReq = okhttp3.Request.Builder()
                            .url(finalUrl)
                            .header("User-Agent", ua)
                            .header("Range", "bytes=$pos-$end")
                            .build()
                        dlClient.newCall(rReq).execute().use { resp ->
                            if (resp.code != 206 && resp.code != 200) return@withContext false
                            val body = resp.body ?: return@withContext false
                            body.byteStream().use { input ->
                                while (true) {
                                    val n = input.read(buf)
                                    if (n <= 0) break
                                    output.write(buf, 0, n)
                                    pos += n.toLong()
                                    if (reportUiProgress) {
                                        val now = System.currentTimeMillis()
                                        if (now - lastTick >= 140L) {
                                            val dtSec = ((now - lastTick) / 1000f).coerceAtLeast(0.05f)
                                            val mbps = ((pos - lastBytes) / (1024f * 1024f)) / dtSec
                                            val pct = (pos.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                                            val speedLine = String.format(java.util.Locale.US, "%.1f / %.1f MB • %.2f MB/s (%d%%)", pos / (1024f * 1024f), totalBytes / (1024f * 1024f), mbps, (pct * 100).toInt())
                                            updateDownloadProgressNotification("Vexel • Đang tải ngầm", speedLine, (pct * 100).toInt())
                                            withContext(Dispatchers.Main) {
                                                dlProgress = pct
                                                dlSpeedText = speedLine
                                            }
                                            lastTick = now; lastBytes = pos
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                return@withContext outFile.exists() && outFile.length() > 1024L
            } catch (_: Throwable) {
                return@withContext false
            }
        }

        val req = okhttp3.Request.Builder()
            .url(finalUrl)
            .header("User-Agent", ua)
            .apply { if (ref.isNotEmpty()) header("Referer", ref) }
            .apply { if (sendCookie) header("Cookie", cookie) }
            .build()
        dlClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@withContext false
            val body = resp.body ?: return@withContext false
            val total = body.contentLength().takeIf { it > 0L } ?: totalBytes
            var downloaded = 0L
            var lastTick = System.currentTimeMillis()
            var lastBytes = 0L
            val buf = ByteArray(256 * 1024)
            body.byteStream().use { input ->
                FileOutputStream(outFile).use { output ->
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        output.write(buf, 0, n)
                        downloaded += n
                        if (reportUiProgress) {
                            val now = System.currentTimeMillis()
                            if (now - lastTick >= 140L) {
                                val dtSec = ((now - lastTick) / 1000f).coerceAtLeast(0.05f)
                                val mbps = ((downloaded - lastBytes) / (1024f * 1024f)) / dtSec
                                val pct = if (total > 0) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0.5f
                                val dlMb = downloaded / (1024f * 1024f)
                                val totMb = if (total > 0) total / (1024f * 1024f) else 0f
                                val speedLine = if (totMb > 0f) {
                                    String.format(java.util.Locale.US, "%.1f / %.1f MB • %.2f MB/s (%d%%)", dlMb, totMb, mbps, (pct * 100).toInt())
                                } else {
                                    String.format(java.util.Locale.US, "%.1f MB • %.2f MB/s", dlMb, mbps)
                                }
                                updateDownloadProgressNotification("Vexel • Đang tải ngầm", speedLine, if (totMb > 0f) (pct * 100).toInt() else -1)
                                withContext(Dispatchers.Main) {
                                    dlProgress = pct
                                    dlSpeedText = speedLine
                                }
                                lastTick = now
                                lastBytes = downloaded
                            }
                        }
                    }
                }
            }
        }
        outFile.exists() && outFile.length() > 1024
    }

    fun saveToGalleryMediaStore(srcFile: File, displayName: String, isImage: Boolean): String {
        val mime = if (isImage) "image/jpeg" else "video/mp4"
        // If user granted a custom destination folder via System SAF Folder Picker, save directly there!
        if (extraPrefs.outputTreeUri.isNotBlank()) {
            try {
                val treeUri = Uri.parse(extraPrefs.outputTreeUri)
                val parentDocUri = android.provider.DocumentsContract.buildDocumentUriUsingTree(
                    treeUri,
                    android.provider.DocumentsContract.getTreeDocumentId(treeUri)
                )
                val docUri = android.provider.DocumentsContract.createDocument(ctx.contentResolver, parentDocUri, mime, displayName)
                if (docUri != null) {
                    ctx.contentResolver.openOutputStream(docUri)?.use { out ->
                        if (isImage) {
                            out.write(LivePhotoFormatPackager.ensureJpegBytes(srcFile.readBytes()))
                        } else {
                            srcFile.inputStream().use { inp -> inp.copyTo(out) }
                        }
                    }
                    return docUri.toString()
                }
            } catch (_: Throwable) {
                // Fall back to MediaStore if SAF permission was revoked
            }
        }
        val rawDir = extraPrefs.outputDir.trim('/').ifEmpty { "DCIM/Vexel" }
        val relPath = if (isImage) {
            if (rawDir.startsWith("DCIM", ignoreCase = true) || rawDir.startsWith("Pictures", ignoreCase = true)) rawDir else "DCIM/Vexel"
        } else {
            if (rawDir.startsWith("Movies", ignoreCase = true) || rawDir.startsWith("DCIM", ignoreCase = true)) rawDir else "Movies/Vexel"
        }
        val collection = if (isImage) MediaStore.Images.Media.EXTERNAL_CONTENT_URI else MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val cv = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
        }
        val uri = ctx.contentResolver.insert(collection, cv)
            ?: throw IllegalStateException("Không thể tạo mục MediaStore trong $relPath")
        ctx.contentResolver.openOutputStream(uri)?.use { out ->
            if (isImage) {
                val jpgBytes = LivePhotoFormatPackager.ensureJpegBytes(srcFile.readBytes())
                out.write(jpgBytes)
            } else {
                srcFile.inputStream().use { inp -> inp.copyTo(out) }
            }
        } ?: throw IllegalStateException("Không thể ghi dữ liệu vào MediaStore")
        return uri.toString()
    }

    suspend fun performDownloadForResult(
        sourceUrl: String,
        res: DouyinResolver.DirectMediaResult,
        chosenQuality: Int,
        selectedPhotoIndices: Set<Int>? = null,
        liveFormatMode: Int = extraPrefs.defaultLiveFormat, // 0 = Vivo v2200, 1 = Xiaomi MVIMG, 2 = Static JPG
        isBatchItem: Boolean = false,
        batchTag: String = ""
    ): Boolean = withContext(Dispatchers.IO) {
        if (!isBatchItem) {
            withContext(Dispatchers.Main) {
                isDownloading = true
                dlProgress = 0.05f
                dlSpeedText = "Đang kết nối máy chủ..."
            }
            updateDownloadProgressNotification("Vexel • Đang tải ngầm", res.title?.take(48) ?: "Đang kết nối máy chủ...", -1, force = true)
        }
        val cookie = CookieManager.getInstance().getCookie("https://www.douyin.com") ?: ""
        val tmpDir = File(ctx.cacheDir, "vexel_dl").apply { mkdirs() }
        val safeName = DouyinResolver.sanitizeFileName(res.title ?: "Vexel_${System.currentTimeMillis()}")
        try {
                // CASE A: Douyin / TikTok / Instagram Photo Album OR Ảnh động Gallery!
                val photos = res.photoUrls ?: emptyList()
                val liveClips = res.liveClipUrls ?: emptyList()
                if (chosenQuality != 4 && photos.isNotEmpty() && (res.masterVideoUrl.isNullOrEmpty() || liveClips.isNotEmpty())) {
                    val targetIndices = selectedPhotoIndices?.filter { it in photos.indices }?.sorted()
                        ?: photos.indices.toList()
                    val savedCountAtom = java.util.concurrent.atomic.AtomicInteger(0)
                    val firstSavedUriRef = java.util.concurrent.atomic.AtomicReference<String?>(null)
                    val dateStamp = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date())
                    val isLiveExport = liveClips.any { it.isNotBlank() } && liveFormatMode != 2
                    val brandLabel = if (liveFormatMode == 1) "Xiaomi MVIMG" else "Vivo v2200"
                    val sem = kotlinx.coroutines.sync.Semaphore(3)

                    coroutineScope {
                        targetIndices.map { idx ->
                            async(Dispatchers.IO) {
                                sem.acquire()
                                try {
                                    val imgUrl = photos[idx]
                                    val tmpImg = File(tmpDir, "dy_img_${idx}_${System.nanoTime()}.jpg")
                                    if (downloadStreamWithProgress(imgUrl, tmpImg, cookie, reportUiProgress = false)) {
                                        val clipUrl = if (isLiveExport) liveClips.getOrNull(idx) else null
                                        var savedUri: String? = null
                                        if (!clipUrl.isNullOrEmpty()) {
                                            val tmpMp4 = File(tmpDir, "dy_live_${idx}_${System.nanoTime()}.mp4")
                                            if (downloadStreamWithProgress(clipUrl, tmpMp4, cookie, reportUiProgress = targetIndices.size == 1)) {
                                                savedUri = if (liveFormatMode == 1) {
                                                    LivePhotoFormatPackager.saveXiaomiMvimgLivePhoto(
                                                        ctx = ctx,
                                                        rawJpeg = tmpImg.readBytes(),
                                                        mp4File = tmpMp4,
                                                        displayName = "MVIMG_${dateStamp}_${idx + 1}.jpg"
                                                    )
                                                } else {
                                                    LivePhotoFormatPackager.saveVivoV2200LivePhoto(
                                                        ctx = ctx,
                                                        rawJpeg = tmpImg.readBytes(),
                                                        mp4File = tmpMp4,
                                                        pairBase = "IMG_${dateStamp}_LIVE_${idx + 1}"
                                                    )
                                                }
                                                tmpMp4.delete()
                                            }
                                        }
                                        if (savedUri == null) {
                                            val fileName = "${safeName.take(36)}_${idx + 1}_${System.currentTimeMillis() % 10000}.jpg"
                                            savedUri = saveToGalleryMediaStore(tmpImg, fileName, isImage = true)
                                        }
                                        tmpImg.delete()
                                        if (savedUri != null) firstSavedUriRef.compareAndSet(null, savedUri)
                                        val done = savedCountAtom.incrementAndGet()
                                        val gPct = (done * 100) / targetIndices.size.coerceAtLeast(1)
                                        val gMsg = if (isLiveExport) "Đang đóng gói Ảnh động ($brandLabel) $done/${targetIndices.size}..." else "Đang tải ảnh $done/${targetIndices.size}..."
                                        updateDownloadProgressNotification("Vexel • Đang tải ngầm", gMsg, gPct, force = true)
                                        withContext(Dispatchers.Main) {
                                            dlProgress = done.toFloat() / targetIndices.size.coerceAtLeast(1).toFloat()
                                            dlSpeedText = "Đang tải song song $done/${targetIndices.size}..."
                                            statusMsg = gMsg
                                        }
                                    }
                                } finally {
                                    sem.release()
                                }
                            }
                        }.forEach { it.await() }
                    }
                    val savedCount = savedCountAtom.get()
                    val firstSavedUri = firstSavedUriRef.get()
                    if (savedCount > 0) {
                        val mType = if (isLiveExport) "live_photo" else "photo_album"
                        DownloadHistoryStore.record(ctx, res.itemId ?: "", sourceUrl, res.title ?: safeName, res.musicTitle ?: "", photos.first(), mType, firstSavedUri ?: "")
                        val updated = DownloadHistoryStore.getAll(ctx)
                        val vi = try { DouyinTranslator.translateToVietnamese(res.title ?: "", extraPrefs.geminiApiKey) } catch (_: Throwable) { null }
                        val savedFolder = if (isLiveExport) "DCIM/Camera" else if (extraPrefs.outputDir.startsWith("DCIM", true) || extraPrefs.outputDir.startsWith("Pictures", true)) extraPrefs.outputDir else "DCIM/Vexel"
                        withContext(Dispatchers.Main) {
                            if (!isBatchItem) { isDownloading = false; dlProgress = 1f; dlSpeedText = "" }
                            historyList = updated
                            lastDownloadedPath = null
                            lastDownloadedImageUri = firstSavedUri
                            lastDownloadedTitle = res.title ?: safeName
                            lastDownloadedSizeMb = if (isLiveExport) "$savedCount Ảnh động ($brandLabel)" else "$savedCount ảnh"
                            lastTranslatedVi = vi?.takeIf { it.isNotBlank() }
                            statusMsg = if (isLiveExport) "Đã lưu $savedCount Ảnh động chuẩn $brandLabel vào $savedFolder!" else "Đã lưu $savedCount ảnh vào $savedFolder!"
                            if (!isBatchItem) {
                                isDownloading = false; dlProgress = 1f; dlSpeedText = ""
                                postVexelNotification("Vexel • Tải xong", statusMsg ?: "")
                            }
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                        return@withContext true
                    }
                }

                // CASE A2: Audio-only lightweight download (chosenQuality == 4)
                if (chosenQuality == 4) {
                    val directAudio = res.audioUrl?.takeIf { it.startsWith("http") }
                    val outAudioTmp = File(tmpDir, "audio_${System.currentTimeMillis()}.mp3")
                    var isMp3 = true
                    var okAudio = false
                    if (DouyinResolver.isYouTubeUrl(sourceUrl)) {
                        withContext(Dispatchers.Main) { statusMsg = "Đang chuẩn bị tải âm thanh..." }
                        val (okYtAud, _) = YtDlpEngine.downloadYouTube(
                            ctx = ctx,
                            youtubeUrl = sourceUrl,
                            chosenQuality = 4,
                            outFile = outAudioTmp
                        ) { pct, msg ->
                            if (!isBatchItem) {
                                updateDownloadProgressNotification("Vexel • Đang tải ngầm", msg, (pct * 100).toInt())
                                scope.launch(Dispatchers.Main) {
                                    dlProgress = pct
                                    dlSpeedText = msg
                                    statusMsg = msg
                                }
                            }
                        }
                        if (okYtAud && outAudioTmp.exists() && outAudioTmp.length() > 1024L) {
                            okAudio = true
                            isMp3 = false
                        }
                    }
                    if (!okAudio && !directAudio.isNullOrEmpty()) {
                        withContext(Dispatchers.Main) { statusMsg = "Đang tải nhạc nền nhẹ..." }
                        okAudio = downloadStreamWithProgress(directAudio, outAudioTmp, cookie)
                        isMp3 = !directAudio.contains(".m4a", true)
                    }
                    if (!okAudio) {
                        // Extract compact 128kbps AAC audio from lightweight 720p stream
                        val lightVidUrl = res.fast720pUrl?.takeIf { it.isNotEmpty() } ?: res.fast1080pUrl ?: res.masterVideoUrl
                        if (!lightVidUrl.isNullOrEmpty()) {
                            val tmpLightVid = File(tmpDir, "light_audio_src_${System.currentTimeMillis()}.mp4")
                            withContext(Dispatchers.Main) { statusMsg = "Đang trích xuất âm thanh nhẹ (128kbps)..." }
                            if (downloadStreamWithProgress(lightVidUrl, tmpLightVid, cookie)) {
                                val outM4a = File(tmpDir, "audio_${System.currentTimeMillis()}.m4a")
                                val sess = com.arthenica.ffmpegkit.FFmpegKit.execute("-y -i \"${tmpLightVid.absolutePath}\" -vn -c:a aac -b:a 128k \"${outM4a.absolutePath}\"")
                                tmpLightVid.delete()
                                if (com.arthenica.ffmpegkit.ReturnCode.isSuccess(sess.returnCode) && outM4a.exists() && outM4a.length() > 1024) {
                                    outM4a.copyTo(outAudioTmp, overwrite = true)
                                    outM4a.delete()
                                    isMp3 = false
                                    okAudio = true
                                }
                            }
                        }
                    }
                    if (okAudio && outAudioTmp.exists()) {
                        val ext = if (isMp3) "mp3" else "m4a"
                        val fileName = "${safeName.take(44)}_${System.currentTimeMillis() % 10000}.$ext"
                        val savedUri = saveAudioToMediaStore(outAudioTmp, fileName, isMp3)
                        val sizeMb = String.format(java.util.Locale.US, "%.2f MB", outAudioTmp.length() / (1024f * 1024f))
                        outAudioTmp.delete()
                        val cover = res.coverUrl.ifEmpty { res.photoUrls.firstOrNull() ?: "" }
                        DownloadHistoryStore.record(ctx, res.itemId ?: "", sourceUrl, res.title ?: safeName, res.musicTitle, cover, "audio", savedUri)
                        val updated = DownloadHistoryStore.getAll(ctx)
                        withContext(Dispatchers.Main) {
                            if (!isBatchItem) {
                                isDownloading = false; dlProgress = 1f; dlSpeedText = ""
                                postVexelNotification("Vexel • Tải nhạc xong", "${res.title ?: safeName} ($sizeMb)")
                            }
                            historyList = updated
                            statusMsg = "Đã lưu nhạc nhẹ ($sizeMb) vào Music/Vexel!"
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                        return@withContext true
                    } else {
                        if (!isBatchItem) cancelDownloadProgressNotification()
                        withContext(Dispatchers.Main) {
                            if (!isBatchItem) { isDownloading = false; dlProgress = 0f; dlSpeedText = "" }
                            statusMsg = "Không thể tải âm thanh từ liên kết này."
                        }
                        return@withContext false
                    }
                }

                // CASE B: Standard 4K / 1080p / 720p Video
                val chosenUrl = when (chosenQuality) {
                    2 -> res.fast1080pUrl?.takeIf { it.isNotEmpty() } ?: res.masterVideoUrl
                    3 -> res.fast720pUrl?.takeIf { it.isNotEmpty() } ?: res.fast1080pUrl ?: res.masterVideoUrl
                    else -> res.masterVideoUrl?.takeIf { it.isNotEmpty() } ?: res.fast1080pUrl ?: res.fast720pUrl
                }
                if (chosenUrl.isNullOrEmpty()) {
                    if (!isBatchItem) cancelDownloadProgressNotification()
                    withContext(Dispatchers.Main) {
                        if (!isBatchItem) { isDownloading = false; dlProgress = 0f; dlSpeedText = "" }
                        statusMsg = "Không tìm thấy luồng tải. Hãy mở Xác minh trình duyệt rồi thử lại."
                    }
                    return@withContext false
                }
                val fileName = "${safeName.take(44)}_${System.currentTimeMillis() % 10000}_${(System.nanoTime() % 999)}.mp4"
                val tmpVideo = if (isBatchItem) File(tmpDir, "batch_vid_${System.nanoTime()}.mp4") else File(tmpDir, "preview_latest.mp4")
                var ytDlpDone = false
                var ytDlpErr = ""
                if (DouyinResolver.isYouTubeUrl(sourceUrl)) {
                    if (!isBatchItem) withContext(Dispatchers.Main) { statusMsg = "Đang chuẩn bị tải video..." }
                    val (okYt, errYt) = YtDlpEngine.downloadYouTube(
                        ctx = ctx,
                        youtubeUrl = sourceUrl,
                        chosenQuality = chosenQuality,
                        outFile = tmpVideo
                    ) { pct, msg ->
                        if (!isBatchItem) {
                            updateDownloadProgressNotification("Vexel • Đang tải ngầm", msg, (pct * 100).toInt())
                            scope.launch(Dispatchers.Main) {
                                dlProgress = pct
                                dlSpeedText = msg
                                statusMsg = msg
                            }
                        }
                    }
                    ytDlpDone = okYt && tmpVideo.exists() && tmpVideo.length() > 1024L
                    ytDlpErr = errYt
                }

                if (ytDlpDone) {
                    // Already downloaded & muxed cleanly by yt-dlp!
                } else if (res.needsAudioMux && !res.audioUrl.isNullOrBlank()) {
                    val tmpVidOnly = File(tmpDir, "yt_vid_${System.nanoTime()}.mp4")
                    val tmpAudOnly = File(tmpDir, "yt_aud_${System.nanoTime()}.m4a")
                    if (!isBatchItem) withContext(Dispatchers.Main) { statusMsg = "Đang tải video chất lượng cao..." }
                    val okV = downloadStreamWithProgress(chosenUrl, tmpVidOnly, cookie, reportUiProgress = !isBatchItem)
                    if (!isBatchItem) {
                        withContext(Dispatchers.Main) { statusMsg = "Đang tải âm thanh gốc..." }
                        updateDownloadProgressNotification("Vexel • Đang tải ngầm", "Đang tải âm thanh gốc...", 95, force = true)
                    }
                    val okA = if (okV) downloadStreamWithProgress(res.audioUrl, tmpAudOnly, cookie, reportUiProgress = false) else false
                    if (okV && okA) {
                        if (!isBatchItem) {
                            withContext(Dispatchers.Main) { statusMsg = "Đang ghép hình + tiếng không nén..." }
                            updateDownloadProgressNotification("Vexel • Đang xử lý", "Đang ghép hình + tiếng không nén...", 98, force = true)
                        }
                        val sess = com.arthenica.ffmpegkit.FFmpegKit.execute("-y -i \"${tmpVidOnly.absolutePath}\" -i \"${tmpAudOnly.absolutePath}\" -c copy -movflags +faststart \"${tmpVideo.absolutePath}\"")
                        if (!com.arthenica.ffmpegkit.ReturnCode.isSuccess(sess.returnCode) || !tmpVideo.exists() || tmpVideo.length() < 1024) {
                            tmpVidOnly.copyTo(tmpVideo, overwrite = true)
                        }
                    } else if (okV) {
                        tmpVidOnly.copyTo(tmpVideo, overwrite = true)
                    } else {
                        val extraErr = listOf(ytDlpErr, lastDownloadErrDetail).filter { it.isNotBlank() }.joinToString(" | ")
                        throw IllegalStateException("Không tải được luồng video${if (extraErr.isNotBlank()) " ($extraErr)" else ""}")
                    }
                    tmpVidOnly.delete()
                    tmpAudOnly.delete()
                } else {
                    if (!isBatchItem) withContext(Dispatchers.Main) { statusMsg = "Đang tải video chất lượng cao..." }
                    val okDl = downloadStreamWithProgress(chosenUrl, tmpVideo, cookie, reportUiProgress = !isBatchItem)
                    if (!okDl || !tmpVideo.exists() || tmpVideo.length() < 1024) {
                        tmpVideo.delete()
                        return@withContext false
                    }
                }
                val savedUri = saveToGalleryMediaStore(tmpVideo, fileName, isImage = false)
                val cover = res.coverUrl.ifEmpty { res.photoUrls?.firstOrNull() ?: "" }
                DownloadHistoryStore.record(ctx, res.itemId ?: "", sourceUrl, res.title ?: safeName, res.musicTitle ?: "", cover, "video", savedUri)
                val sizeMb = String.format("%.1f MB", tmpVideo.length() / (1024f * 1024f))
                if (isBatchItem) {
                    tmpVideo.delete()
                    return@withContext true
                }
                val viTrans = try { DouyinTranslator.translateToVietnamese(res.title ?: "", extraPrefs.geminiApiKey) } catch (_: Throwable) { null }
                val updated = DownloadHistoryStore.getAll(ctx)
                val savedFolder = if (extraPrefs.outputDir.startsWith("Movies", true) || extraPrefs.outputDir.startsWith("DCIM", true)) extraPrefs.outputDir else "Movies/Vexel"
                withContext(Dispatchers.Main) {
                    isDownloading = false; dlProgress = 1f; dlSpeedText = ""
                    historyList = updated
                    lastDownloadedImageUri = null
                    lastDownloadedPath = tmpVideo.absolutePath
                    lastDownloadedTitle = res.title ?: safeName
                    lastDownloadedMusic = res.musicTitle?.takeIf { it.isNotBlank() }
                    lastDownloadedSizeMb = sizeMb
                    lastTranslatedVi = viTrans?.takeIf { it.isNotBlank() }
                    statusMsg = "Đã lưu ($sizeMb) vào $savedFolder"
                    if (activeTab != 0) unreadCompletedCount++
                    postVexelNotification("Vexel • Tải video xong", "${res.title ?: safeName} ($sizeMb)")
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                }
                true
            } catch (ce: kotlinx.coroutines.CancellationException) {
                cancelDownloadProgressNotification()
                throw ce
            } catch (e: Throwable) {
                VexelErrorReporter.reportError(ctx, "DOWNLOAD_ERR", "q=$chosenQuality url=${sourceUrl.substringBefore("?").take(100)} err=${e.message}", e)
                if (!isBatchItem) cancelDownloadProgressNotification()
                withContext(Dispatchers.Main) {
                    if (!isBatchItem) { isDownloading = false; dlProgress = 0f; dlSpeedText = "" }
                    statusMsg = "Lỗi tải: ${e.message}"
                }
                false
            }
    }

    fun executeDownloadForResult(
        sourceUrl: String,
        res: DouyinResolver.DirectMediaResult,
        chosenQuality: Int,
        selectedPhotoIndices: Set<Int>? = null,
        liveFormatMode: Int = extraPrefs.defaultLiveFormat
    ) {
        activeDownloadJob?.cancel()
        activeDownloadJob = scope.launch(Dispatchers.IO) {
            performDownloadForResult(sourceUrl, res, chosenQuality, selectedPhotoIndices, liveFormatMode)
        }
    }

    fun startDownload(customLines: List<String>? = null) {
        val lines = customLines ?: inputUrl.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) {
            Toast.makeText(ctx, "Hãy dán 1 hoặc nhiều link Douyin, TikTok, Bilibili", Toast.LENGTH_SHORT).show()
            return
        }
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        hideFeedbackBtn = true
        isDownloading = true
        dlProgress = 0.08f
        statusMsg = "Đang phân tích liên kết..."

        activeDownloadJob?.cancel()
        activeDownloadJob = scope.launch(Dispatchers.IO) {
            val cookie = CookieManager.getInstance().getCookie("https://www.douyin.com") ?: ""
            val firstRaw = DouyinResolver.extractUrl(lines.first()) ?: lines.first()

            // Resolve short URL FIRST so https://v.douyin.com/4p0b8TK698k/ is properly recognized as a Profile URL!
            val finalFirst = try { DouyinProfileFetcher.resolveFinalUrl(firstRaw) } catch (_: Throwable) { firstRaw }
            if (lines.size == 1 && (DouyinProfileFetcher.isProfileUrl(finalFirst) || finalFirst.contains("sec_uid="))) {
                val isTkProf = DouyinProfileFetcher.isTikTokProfileUrl(finalFirst)
                withContext(Dispatchers.Main) {
                    isDownloading = false; dlProgress = 0f; dlSpeedText = ""; statusMsg = ""
                    if (!isTkProf) {
                        Toast.makeText(ctx, "Lưu ý: Cần đăng nhập tài khoản douyin để có thể quét trang cá nhân", Toast.LENGTH_LONG).show()
                    }
                    profileTargetUrl = finalFirst
                    profileTitle = if (isTkProf) "Trang cá nhân TikTok" else "Trang cá nhân Douyin"
                    profileVideos = emptyList()
                    profileLoading = true
                    showProfile = true
                }
                val prof = DouyinProfileFetcher.fetchCreatorPosts(finalFirst, cookie)
                withContext(Dispatchers.Main) {
                    if (prof != null && prof.posts.isNotEmpty()) {
                        profileLoading = false
                        profileTitle = prof.authorName ?: "Trang cá nhân"
                        profileVideos = prof.posts
                    }
                }
                return@launch
            }

            // Single link -> check "Luôn hỏi" (defaultQuality == 0)
            if (lines.size == 1) {
                val res = when {
                    DouyinResolver.isTikTokUrl(firstRaw) -> DouyinResolver.resolveTikTok(firstRaw)
                    DouyinResolver.isBilibiliUrl(firstRaw) -> DouyinResolver.resolveBilibili(firstRaw)
                    DouyinResolver.isFacebookUrl(firstRaw) -> DouyinResolver.resolveFacebook(firstRaw)
                    DouyinResolver.isYouTubeUrl(firstRaw) -> DouyinResolver.resolveYouTube(firstRaw)
                    DouyinResolver.isInstagramUrl(firstRaw) -> DouyinResolver.resolveInstagram(firstRaw)
                    DouyinResolver.isXiaohongshuUrl(firstRaw) -> DouyinResolver.resolveXiaohongshu(firstRaw)
                    DouyinResolver.isThreadsUrl(firstRaw) -> DouyinResolver.resolveThreads(firstRaw)
                    else -> {
                        val resolved = DouyinResolver.resolveShortUrl(finalFirst)
                        val itemId = resolved?.itemId
                        if (itemId.isNullOrEmpty()) null else DouyinResolver.fetchDirectMedia(itemId, cookie)
                    }
                }
                if (res == null) {
                    withContext(Dispatchers.Main) {
                        isDownloading = false; dlProgress = 0f
                        statusMsg = "Không lấy được dữ liệu từ link này. Thử mở Xác minh trình duyệt."
                    }
                    return@launch
                }
                val photos = res.photoUrls ?: emptyList()
                val liveClips = res.liveClipUrls ?: emptyList()
                val isGalleryItem = photos.isNotEmpty() && (res.masterVideoUrl.isNullOrEmpty() || liveClips.isNotEmpty())
                if (isGalleryItem) {
                    withContext(Dispatchers.Main) {
                        isDownloading = false; dlProgress = 0f; dlSpeedText = ""; statusMsg = ""
                        pendingGallery = firstRaw to res
                    }
                } else {
                    val hasMultiQuality = !res.masterVideoUrl.isNullOrEmpty()
                    if (extraPrefs.defaultQuality == 0 && hasMultiQuality) {
                        withContext(Dispatchers.Main) {
                            isDownloading = false; dlProgress = 0f; dlSpeedText = ""; statusMsg = ""
                            pendingChoice = firstRaw to res
                        }
                    } else {
                        performDownloadForResult(firstRaw, res, extraPrefs.defaultQuality.coerceAtLeast(1))
                    }
                }
                return@launch
            }

            // Multi-line batch queue: 3 concurrent videos in parallel + smart duplicate skip & retry tracking!
            val total = lines.size
            val doneAtom = java.util.concurrent.atomic.AtomicInteger(0)
            val okAtom = java.util.concurrent.atomic.AtomicInteger(0)
            val skipAtom = java.util.concurrent.atomic.AtomicInteger(0)
            val failedBag = java.util.Collections.synchronizedList(mutableListOf<String>())
            val sem = kotlinx.coroutines.sync.Semaphore(3)
            withContext(Dispatchers.Main) {
                failedRetryUrls = emptyList()
                failedRetryPosts = emptyList()
                isDownloading = true
                dlProgress = 0.05f
                dlSpeedText = "Tải song song 3 luồng • 0/$total xong"
                statusMsg = "Đang tải nhanh song song $total bài đăng..."
            }
            updateDownloadProgressNotification("Vexel • Tải hàng loạt (0/$total)", "Đang tải song song 3 luồng tốc độ cao...", 2, force = true)
            try {
                coroutineScope {
                    lines.mapIndexed { idx, line ->
                        async(Dispatchers.IO) {
                            sem.acquire()
                            try {
                                kotlinx.coroutines.yield()
                                val url = DouyinResolver.extractUrl(line) ?: line
                                if (DownloadHistoryStore.hasDownloaded(ctx, url, null)) {
                                    skipAtom.incrementAndGet()
                                } else {
                                    val res = DouyinResolver.resolveAnyUrl(url, cookie)
                                    if (res != null && DownloadHistoryStore.hasDownloaded(ctx, url, res.itemId)) {
                                        skipAtom.incrementAndGet()
                                    } else if (res != null) {
                                        val saved = performDownloadForResult(
                                            sourceUrl = url,
                                            res = res,
                                            chosenQuality = extraPrefs.defaultQuality.coerceAtLeast(1),
                                            isBatchItem = true,
                                            batchTag = "${idx + 1}/$total"
                                        )
                                        if (saved) okAtom.incrementAndGet() else failedBag.add(url)
                                    } else {
                                        failedBag.add(url)
                                    }
                                }
                                val done = doneAtom.incrementAndGet()
                                val okNow = okAtom.get()
                                val skipNow = skipAtom.get()
                                val pct = (done.toFloat() / total.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                                val skipNote = if (skipNow > 0) " (bỏ qua $skipNow trùng)" else ""
                                updateDownloadProgressNotification("Vexel • Tải hàng loạt ($done/$total)", "Đã lưu $okNow/$total$skipNote", (pct * 100).toInt(), force = true)
                                withContext(Dispatchers.Main) {
                                    dlProgress = pct
                                    dlSpeedText = "Tải song song 3 luồng • $done/$total xong"
                                    statusMsg = "Đang tải song song: đã lưu $okNow/$total$skipNote..."
                                }
                            } finally {
                                sem.release()
                            }
                        }
                    }.forEach { it.await() }
                }
                val okFinal = okAtom.get()
                val skipFinal = skipAtom.get()
                val failedList = failedBag.toList()
                val updated = DownloadHistoryStore.getAll(ctx)
                val summary = buildString {
                    append("Đã tải xong $okFinal/$total bài đăng")
                    if (skipFinal > 0) append(" • Bỏ qua $skipFinal trùng")
                    if (failedList.isNotEmpty()) append(" • ${failedList.size} lỗi")
                }
                withContext(Dispatchers.Main) {
                    isDownloading = false
                    dlProgress = 1f
                    dlSpeedText = ""
                    historyList = updated
                    failedRetryUrls = failedList
                    statusMsg = summary
                    postVexelNotification("Vexel • Tải hàng loạt xong", summary)
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                cancelDownloadProgressNotification()
                throw ce
            } catch (e: Throwable) {
                cancelDownloadProgressNotification()
                withContext(Dispatchers.Main) {
                    isDownloading = false; dlProgress = 0f; dlSpeedText = ""
                    statusMsg = "Đã tải ${okAtom.get()}/$total (lỗi: ${e.message})"
                }
            }
        }
    }

    /**
     * Ultra-fast parallel batch downloader directly from Profile Grid (Douyin & TikTok).
     * Reuses already-fetched Douyin videoUrlMaster/videoUrl in 0ms (zero redundant API re-resolving!)
     * and downloads 3 videos concurrently in parallel!
     */
    fun startProfileBatchDownload(chosenList: List<DouyinProfileFetcher.ProfilePost>) {
        if (chosenList.isEmpty()) return
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        hideFeedbackBtn = true
        isDownloading = true
        dlProgress = 0.05f
        val total = chosenList.size
        dlSpeedText = "Tải song song 3 luồng • 0/$total xong"
        statusMsg = "Đang tải siêu tốc $total bài đăng từ trang cá nhân..."
        updateDownloadProgressNotification("Vexel • Tải hàng loạt (0/$total)", "Đang tải song song 3 luồng tốc độ cao...", 2, force = true)

        activeDownloadJob?.cancel()
        failedRetryUrls = emptyList()
        failedRetryPosts = emptyList()
        activeDownloadJob = scope.launch(Dispatchers.IO) {
            val cookie = CookieManager.getInstance().getCookie("https://www.douyin.com") ?: ""
            val doneAtom = java.util.concurrent.atomic.AtomicInteger(0)
            val okAtom = java.util.concurrent.atomic.AtomicInteger(0)
            val skipAtom = java.util.concurrent.atomic.AtomicInteger(0)
            val failedBag = java.util.Collections.synchronizedList(mutableListOf<DouyinProfileFetcher.ProfilePost>())
            val sem = kotlinx.coroutines.sync.Semaphore(3)
            try {
                coroutineScope {
                    chosenList.mapIndexed { idx, post ->
                        async(Dispatchers.IO) {
                            sem.acquire()
                            try {
                                kotlinx.coroutines.yield()
                                val srcUrl = post.postUrl.ifBlank { "https://www.douyin.com/video/${post.awemeId}" }
                                if (DownloadHistoryStore.hasDownloaded(ctx, srcUrl, post.awemeId)) {
                                    skipAtom.incrementAndGet()
                                } else {
                                    // Zero-latency fast path: Douyin Profile videos already have direct play URLs!
                                    val directRes = if (post.mediaType == "video" && (!post.videoUrlMaster.isNullOrBlank() || !post.videoUrl.isNullOrBlank())) {
                                        val best = post.videoUrlMaster?.takeIf { it.startsWith("http") } ?: post.videoUrl!!
                                        val std = post.videoUrl?.takeIf { it.startsWith("http") } ?: best
                                        DouyinResolver.DirectMediaResult(
                                            itemId = post.awemeId,
                                            title = post.title?.ifBlank { "Douyin_${post.awemeId}" } ?: "Douyin_${post.awemeId}",
                                            masterVideoUrl = best,
                                            fast1080pUrl = std,
                                            fast720pUrl = std,
                                            coverUrl = post.coverUrl ?: ""
                                        )
                                    } else null

                                    var saved = false
                                    if (directRes != null) {
                                        saved = performDownloadForResult(
                                            sourceUrl = srcUrl,
                                            res = directRes,
                                            chosenQuality = extraPrefs.defaultQuality.coerceAtLeast(1),
                                            isBatchItem = true,
                                            batchTag = "${idx + 1}/$total"
                                        )
                                    }
                                    if (!saved) {
                                        val res = when {
                                            DouyinResolver.isTikTokUrl(srcUrl) -> DouyinResolver.resolveTikTok(srcUrl)
                                            else -> DouyinResolver.fetchDirectMedia(post.awemeId, cookie)
                                        }
                                        if (res != null) {
                                            saved = performDownloadForResult(
                                                sourceUrl = srcUrl,
                                                res = res,
                                                chosenQuality = extraPrefs.defaultQuality.coerceAtLeast(1),
                                                isBatchItem = true,
                                                batchTag = "${idx + 1}/$total"
                                            )
                                        }
                                    }
                                    if (saved) okAtom.incrementAndGet() else failedBag.add(post)
                                }
                                val done = doneAtom.incrementAndGet()
                                val okNow = okAtom.get()
                                val skipNow = skipAtom.get()
                                val pct = (done.toFloat() / total.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                                val skipNote = if (skipNow > 0) " (bỏ qua $skipNow trùng)" else ""
                                updateDownloadProgressNotification("Vexel • Tải hàng loạt ($done/$total)", "Đã lưu $okNow/$total$skipNote", (pct * 100).toInt(), force = true)
                                withContext(Dispatchers.Main) {
                                    dlProgress = pct
                                    dlSpeedText = "Tải song song 3 luồng • $done/$total xong"
                                    statusMsg = "Đang tải song song: đã lưu $okNow/$total$skipNote..."
                                }
                            } finally {
                                sem.release()
                            }
                        }
                    }.forEach { it.await() }
                }
                val okFinal = okAtom.get()
                val skipFinal = skipAtom.get()
                val failedList = failedBag.toList()
                val updated = DownloadHistoryStore.getAll(ctx)
                val summary = buildString {
                    append("Đã tải siêu tốc $okFinal/$total bài đăng")
                    if (skipFinal > 0) append(" • Bỏ qua $skipFinal trùng")
                    if (failedList.isNotEmpty()) append(" • ${failedList.size} lỗi")
                }
                withContext(Dispatchers.Main) {
                    isDownloading = false
                    dlProgress = 1f
                    dlSpeedText = ""
                    historyList = updated
                    failedRetryPosts = failedList
                    statusMsg = summary
                    postVexelNotification("Vexel • Tải hàng loạt xong", summary)
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                cancelDownloadProgressNotification()
                throw ce
            } catch (e: Throwable) {
                cancelDownloadProgressNotification()
                withContext(Dispatchers.Main) {
                    isDownloading = false; dlProgress = 0f; dlSpeedText = ""
                    statusMsg = "Đã tải ${okAtom.get()}/$total (lỗi: ${e.message})"
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        // Check OTA update FIRST on IO thread before heavy SDK init so update popup appears immediately!
        scope.launch(Dispatchers.IO) {
            val upd = VexelAutoUpdater.checkForUpdate(ctx)
            if (upd != null) {
                withContext(Dispatchers.Main) { pendingUpdate = upd }
            }
        }
        scope.launch(Dispatchers.IO) {
            while (true) {
                val (replies, unread) = VexelErrorReporter.fetchDevReplies(ctx, notifyIfNew = true)
                withContext(Dispatchers.Main) {
                    devReplies = replies
                    hasUnreadDevReply = unread
                }
                delay(35_000L)
            }
        }
        SupportAdManager.init(ctx)
        val loaded = withContext(Dispatchers.IO) { DownloadHistoryStore.getAll(ctx) }
        delay(160)
        historyList = loaded
        historyLoading = false
        if (extraPrefs.autoPaste && inputUrl.isBlank()) {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
            if (clip.contains("douyin.com") || clip.contains("tiktok.com") || clip.contains("bilibili.com") || clip.contains("b23.tv") || clip.contains("facebook.com") || clip.contains("fb.watch") || clip.contains("youtube.com") || clip.contains("youtu.be") || clip.contains("instagram.com") || clip.contains("instagr.am")) {
                inputUrl = clip
            }
        }
        // If launched via Share intent & silentShare is ON -> auto-start download!
        if (!initialSharedText.isNullOrBlank() && extraPrefs.silentShare) {
            startDownload(listOf(initialSharedText))
        }
    }

    LaunchedEffect(openFeedbackTrigger) {
        if (openFeedbackTrigger > 0) {
            showFeedbackDialog = true
            val (r, _) = VexelErrorReporter.fetchDevReplies(ctx, notifyIfNew = false)
            VexelErrorReporter.markDevRepliesRead(ctx, r)
            devReplies = r
            hasUnreadDevReply = false
        }
    }

    val cardRadius = themeConfig.cornerDp.dp
    val borderWidth = themeConfig.borderDp.dp

    Box(modifier = Modifier.fillMaxSize().background(palette.canvas)) {
        LiquidGlassBackdropHost(
            modifier = Modifier.fillMaxSize(),
            backdropContent = {
                when (activeTab) {
                    1 -> {
                        LivePhotoEditorScreen(
                            palette = palette,
                            initialVideoPath = lastDownloadedPath,
                            isPeerTab = true,
                            onHasVideoChange = { liveEditorHasVideo = it },
                            onOpenSettings = { showSettings = true },
                            onExportedMotionPhoto = {
                                scope.launch(Dispatchers.IO) {
                                    val updated = DownloadHistoryStore.getAll(ctx)
                                    withContext(Dispatchers.Main) { historyList = updated }
                                }
                            },
                            onBack = { activeTab = 0 }
                        )
                    }
                    2 -> {
                        VexelLibraryScreen(
                            palette = palette,
                            entries = historyList,
                            onOpenSettings = { showSettings = true },
                            onOpenCaptionCreator = { showCaptionSheet = true },
                            onDeleteHistoryTimestamps = { delSet ->
                                scope.launch(Dispatchers.IO) {
                                    DownloadHistoryStore.removeByTimestamps(ctx, delSet)
                                    val updated = DownloadHistoryStore.getAll(ctx)
                                    withContext(Dispatchers.Main) { historyList = updated }
                                }
                            }
                        )
                    }
                    3 -> {
                        HarmanKardonScreen(
                            palette = palette,
                            cardRadius = cardRadius,
                            onOpenSettings = { showSettings = true },
                            onOpenSupport = { showSupportDialog = true }
                        )
                    }
                    else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().background(palette.canvas).statusBarsPadding(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 126.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // HEADER: New crisp SVG wordmark + Top-Right Settings Gear!
                    item {
                        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (glassConfig.navMode == LiquidGlassManager.NAV_SIDEBAR) {
                                Box(
                                    modifier = Modifier.size(38.dp).clip(CircleShape).background(palette.secondaryFill).bouncyClick { showSidebar = true },
                                    contentAlignment = Alignment.Center
                                ) { Icon(Icons.Rounded.Menu, contentDescription = "Menu", tint = palette.label) }
                                Spacer(Modifier.width(10.dp))
                            }
                            Image(
                                painter = painterResource(id = if (palette.isDark) R.drawable.ic_vexel_logo_dark else R.drawable.ic_vexel_logo_light),
                                contentDescription = "Vexel",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.height(32.dp)
                            )
                            Spacer(Modifier.weight(1f))
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(palette.secondaryFill)
                                    .bouncyClick { showSettings = true },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.Settings, contentDescription = "Cài đặt", tint = palette.label, modifier = Modifier.size(20.dp))
                            }
                        }
                    }

                    // FEEDBACK / BUG REPORT BUTTON (hides on download start, reappears on clear or any error)
                    item {
                        val hasErrorStatus = statusMsg?.let { s ->
                            s.contains("lỗi", true) ||
                                s.contains("không tải được", true) ||
                                s.contains("không thể", true) ||
                                s.contains("không tìm thấy", true)
                        } == true
                        val showFeedbackBanner = !hideFeedbackBtn || hasErrorStatus || hasUnreadDevReply
                        AnimatedVisibility(visible = showFeedbackBanner) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(cardRadius))
                                    .background(if (hasUnreadDevReply) palette.accent.copy(alpha = 0.12f) else palette.card)
                                    .border(1.dp, if (hasUnreadDevReply) palette.accent.copy(alpha = 0.45f) else palette.border, RoundedCornerShape(cardRadius))
                                    .bouncyClick {
                                        showFeedbackDialog = true
                                        if (devReplies.isNotEmpty()) {
                                            VexelErrorReporter.markDevRepliesRead(ctx, devReplies)
                                            hasUnreadDevReply = false
                                        }
                                        scope.launch(Dispatchers.IO) {
                                            val (r, _) = VexelErrorReporter.fetchDevReplies(ctx)
                                            VexelErrorReporter.markDevRepliesRead(ctx, r)
                                            withContext(Dispatchers.Main) {
                                                devReplies = r
                                                hasUnreadDevReply = false
                                            }
                                        }
                                    }
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        when {
                                            hasUnreadDevReply -> "Phản hồi mới từ nhà phát triển"
                                            hasErrorStatus -> "Gặp lỗi khi tải? Gửi báo lỗi ngay"
                                            else -> "Góp ý & Báo lỗi"
                                        },
                                        color = if (hasUnreadDevReply || hasErrorStatus) palette.accent else palette.label,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        if (hasUnreadDevReply && devReplies.isNotEmpty()) {
                                            devReplies.first().message
                                        } else {
                                            "Mô tả chi tiết lỗi bạn gặp phải để cải thiện ứng dụng"
                                        },
                                        color = palette.secondaryLabel,
                                        fontSize = 11.5.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    if (hasUnreadDevReply) "Xem ngay" else "Góp ý",
                                    color = palette.accent,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    // CARD 1: Primary Smart Link Input + 3-tier HIG Buttons (Filled / Gray / Plain) + Subtle Logo Glitch Rim
                    item {
                        val btnRadius = 12.dp
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(cardRadius))
                                .background(palette.card)
                                .vexelGlitchBorder(isDark = palette.isDark, cornerRadius = cardRadius, strokeWidth = 1.1.dp)
                                .padding(16.dp)
                        ) {
                            Text("Dán liên kết", color = palette.label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(10.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(84.dp)
                                    .clip(RoundedCornerShape(btnRadius))
                                    .background(palette.inputFill)
                                    .padding(12.dp)
                            ) {
                                if (inputUrl.isEmpty()) {
                                    Text("Dán link Douyin, TikTok, Bilibili, Facebook, YouTube, Instagram...", color = palette.secondaryLabel, fontSize = 13.5.sp)
                                }
                                BasicTextField(
                                    value = inputUrl,
                                    onValueChange = {
                                        inputUrl = it
                                        if (it.isBlank()) hideFeedbackBtn = false
                                    },
                                    textStyle = TextStyle(color = palette.label, fontSize = 14.sp),
                                    cursorBrush = SolidColor(palette.accent),
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // 1. HIG Filled Primary Button
                                VexelActionButton(
                                    text = if (isDownloading) "Đang tải..." else "Tải xuống ngay",
                                    useGlass = glassConfig.enabled && glassConfig.btnDownload,
                                    glassConfig = glassConfig,
                                    cornerRadius = btnRadius,
                                    solidBg = palette.accent,
                                    solidTextColor = palette.onAccent,
                                    palette = palette,
                                    modifier = Modifier.weight(1.9f).height(46.dp)
                                ) { startDownload() }

                                // 2. HIG Gray Secondary Button
                                Box(
                                    modifier = Modifier
                                        .weight(0.9f)
                                        .height(46.dp)
                                        .clip(RoundedCornerShape(btnRadius))
                                        .background(palette.secondaryFill)
                                        .bouncyClick {
                                            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            val clip = cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
                                            if (clip.isNotEmpty()) inputUrl = clip
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("Dán", color = palette.label, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                }

                                // 3. HIG Plain Text Button (ONLY shown when input has content!)
                                if (inputUrl.isNotEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .height(46.dp)
                                            .clip(RoundedCornerShape(btnRadius))
                                            .bouncyClick {
                                                inputUrl = ""
                                                statusMsg = null
                                                hideFeedbackBtn = false
                                                dlProgress = 0f
                                                dlSpeedText = ""
                                                lastDownloadedPath = null
                                                lastDownloadedImageUri = null
                                                lastDownloadedTitle = null
                                                lastTranslatedVi = null
                                            }
                                            .padding(horizontal = 10.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text("Xóa", color = palette.secondaryLabel, fontSize = 14.sp, fontWeight = FontWeight.Normal)
                                    }
                                }
                            }
                            if (isDownloading || dlProgress > 0f && dlProgress < 1f) {
                                Spacer(Modifier.height(10.dp))
                                LinearProgressIndicator(
                                    progress = { dlProgress.coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(999.dp)),
                                    color = palette.accent,
                                    trackColor = palette.secondaryFill
                                )
                                Spacer(Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        dlSpeedText.ifEmpty { "Đang xử lý..." },
                                        color = palette.accent,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (isDownloading) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(Color(0xFFFF3B30).copy(alpha = 0.14f))
                                                .bouncyClick {
                                                    activeDownloadJob?.cancel()
                                                    activeDownloadJob = null
                                                    dlClient.dispatcher.cancelAll()
                                                    cancelDownloadProgressNotification()
                                                    isDownloading = false
                                                    dlProgress = 0f
                                                    dlSpeedText = ""
                                                    statusMsg = "Đã hủy tải xuống."
                                                }
                                                .padding(horizontal = 12.dp, vertical = 5.dp)
                                        ) {
                                            Text("Hủy tải", color = Color(0xFFFF3B30), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                            if (statusMsg != null) {
                                Spacer(Modifier.height(8.dp))
                                Text(statusMsg!!, color = palette.secondaryLabel, fontSize = 12.5.sp)
                            }
                            val retryCount = failedRetryUrls.size + failedRetryPosts.size
                            if (!isDownloading && retryCount > 0) {
                                Spacer(Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color(0xFFFF9F0A).copy(alpha = 0.16f))
                                            .bouncyClick {
                                                if (failedRetryPosts.isNotEmpty()) {
                                                    val toRetry = failedRetryPosts
                                                    failedRetryPosts = emptyList()
                                                    startProfileBatchDownload(toRetry)
                                                } else if (failedRetryUrls.isNotEmpty()) {
                                                    val toRetry = failedRetryUrls
                                                    failedRetryUrls = emptyList()
                                                    startDownload(toRetry)
                                                }
                                            }
                                            .padding(vertical = 10.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            "↻ Thử lại $retryCount mục lỗi",
                                            color = if (palette.isDark) Color(0xFFFFD60A) else Color(0xFFB45309),
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(palette.secondaryFill)
                                            .bouncyClick {
                                                failedRetryUrls = emptyList()
                                                failedRetryPosts = emptyList()
                                            }
                                            .padding(horizontal = 12.dp, vertical = 10.dp)
                                    ) {
                                        Text("Bỏ qua", color = palette.secondaryLabel, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }

                    // Contextual Verification Banner: ONLY shown when Douyin requests verification / fails to resolve!
                    if (statusMsg?.contains("Xác minh", ignoreCase = true) == true || statusMsg?.contains("Không lấy được", ignoreCase = true) == true) {
                        item {
                            EditorialCard(palette, cardRadius, borderWidth) {
                                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                        Text("Cần đăng nhập xác minh", color = palette.label, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                                        Spacer(Modifier.height(2.dp))
                                        Text("Mở trình duyệt để kéo thanh trượt hoặc đăng nhập Douyin", color = palette.secondaryLabel, fontSize = 12.5.sp)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(palette.secondaryFill)
                                            .bouncyClick { showCaptcha = true }
                                            .padding(horizontal = 14.dp, vertical = 9.dp)
                                    ) {
                                        Text("Mở", color = palette.accent, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }

                    // CARD 3: Full v13.1 Result Card (Video OR Photo/LivePhoto preview + Dịch lại, Caption, Sao chép!)
                    if (lastDownloadedPath != null || lastDownloadedImageUri != null) {
                        item {
                            EditorialCard(palette, cardRadius, borderWidth) {
                                Text("Tải xuống thành công (${lastDownloadedSizeMb ?: "4K"})", color = palette.label, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(6.dp))
                                Text(lastDownloadedTitle ?: "Nội dung vừa tải", color = palette.secondaryLabel, fontSize = 13.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                if (!lastDownloadedMusic.isNullOrBlank()) {
                                    Spacer(Modifier.height(3.dp))
                                    Text("♪ $lastDownloadedMusic", color = palette.secondaryLabel, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                if (!lastTranslatedVi.isNullOrBlank()) {
                                    Spacer(Modifier.height(8.dp))
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(palette.inputFill)
                                            .bouncyClick {
                                                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                cm.setPrimaryClip(ClipData.newPlainText("Vexel VI", lastTranslatedVi))
                                                Toast.makeText(ctx, "Đã sao chép bản dịch!", Toast.LENGTH_SHORT).show()
                                            }
                                            .padding(11.dp)
                                    ) { Text(lastTranslatedVi!!, color = palette.label, fontSize = 13.sp) }
                                }
                                Spacer(Modifier.height(10.dp))
                                if (lastDownloadedPath != null) {
                                    VexelExoPlayer(
                                        mediaPath = lastDownloadedPath!!,
                                        modifier = Modifier.fillMaxWidth().height(215.dp).clip(RoundedCornerShape(cardRadius.coerceAtLeast(10.dp))).bouncyClick { fullscreenVideoPath = lastDownloadedPath }
                                    )
                                } else if (lastDownloadedImageUri != null) {
                                    AsyncImage(
                                        model = Uri.parse(lastDownloadedImageUri!!),
                                        contentDescription = lastDownloadedTitle,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxWidth().height(235.dp).clip(RoundedCornerShape(cardRadius.coerceAtLeast(10.dp))).bouncyClick {
                                            try {
                                                val itn = Intent(Intent.ACTION_VIEW).apply {
                                                    setDataAndType(Uri.parse(lastDownloadedImageUri!!), "image/*")
                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                }
                                                ctx.startActivity(itn)
                                            } catch (_: Throwable) {}
                                        }
                                    )
                                }
                                Spacer(Modifier.height(10.dp))
                                // Row 1: Dịch lại • Caption • Sao chép
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    VexelActionButton("Dịch lại", false, glassConfig, cardRadius.coerceAtMost(10.dp), palette.secondaryFill, palette.label, palette, Modifier.weight(1f).height(38.dp)) {
                                        scope.launch(Dispatchers.IO) {
                                            val vi = try { DouyinTranslator.translateToVietnamese(lastDownloadedTitle ?: "", extraPrefs.geminiApiKey) } catch (_: Throwable) { null }
                                            withContext(Dispatchers.Main) { if (!vi.isNullOrBlank()) lastTranslatedVi = vi }
                                        }
                                    }
                                    VexelActionButton("Caption", false, glassConfig, cardRadius.coerceAtMost(10.dp), palette.secondaryFill, palette.label, palette, Modifier.weight(1f).height(38.dp)) {
                                        showCaptionSheet = true
                                    }
                                    VexelActionButton("Sao chép", false, glassConfig, cardRadius.coerceAtMost(10.dp), palette.secondaryFill, palette.label, palette, Modifier.weight(1f).height(38.dp)) {
                                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText("Vexel", lastTranslatedVi ?: lastDownloadedTitle ?: ""))
                                        Toast.makeText(ctx, "Đã sao chép tiêu đề!", Toast.LENGTH_SHORT).show()
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                // Row 2: Tách MP3 320k • Ảnh động • Chia sẻ
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    VexelActionButton("Tách MP3 320k", false, glassConfig, cardRadius.coerceAtMost(10.dp), palette.accent, palette.onAccent, palette, Modifier.weight(1.1f).height(40.dp)) {
                                        val mp3Out = lastDownloadedPath!!.replace(".mp4", ".mp3")
                                        statusMsg = "FFmpeg đang tách MP3 320kbps..."
                                        FfmpegProcessor.extractMp3320k(lastDownloadedPath!!, mp3Out) { ok, msg ->
                                            scope.launch(Dispatchers.Main) { statusMsg = if (ok) "Đã tách MP3 320k: ${File(mp3Out).name}" else msg }
                                        }
                                    }
                                    VexelActionButton("Ảnh động", false, glassConfig, cardRadius.coerceAtMost(10.dp), palette.secondaryFill, palette.label, palette, Modifier.weight(0.95f).height(40.dp)) {
                                        activeTab = 1
                                    }
                                    VexelActionButton("Chia sẻ", false, glassConfig, cardRadius.coerceAtMost(10.dp), palette.secondaryFill, palette.label, palette, Modifier.weight(0.8f).height(40.dp)) {
                                        try {
                                            val share = Intent(Intent.ACTION_SEND).apply {
                                                type = "video/mp4"
                                                putExtra(Intent.EXTRA_STREAM, Uri.fromFile(File(lastDownloadedPath!!)))
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            ctx.startActivity(Intent.createChooser(share, "Chia sẻ video"))
                                        } catch (_: Throwable) {}
                                    }
                                }
                            }
                        }
                    }

                    // CARD 4: Recent History ("Tải gần đây") occupying the main space below Card 1
                    if (historyLoading) {
                        items(2) {
                            Box(Modifier.fillMaxWidth().height(72.dp).clip(RoundedCornerShape(cardRadius)).shimmerEffect(palette.isDark))
                        }
                    } else if (historyList.isNotEmpty()) {
                        if (!historySelectMode) {
                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp, start = 4.dp, end = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "Tải gần đây",
                                        color = palette.label,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (historyList.size > 3) {
                                        Text(
                                            "Xem tất cả",
                                            color = palette.accent,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.bouncyClick { activeTab = 2 }
                                        )
                                    }
                                }
                            }
                        }
                        if (historySelectMode) {
                            item {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(cardRadius.coerceAtLeast(12.dp)))
                                        .background(palette.settingsCard)
                                        .border(1.dp, Color(0xFF0A84FF).copy(alpha = 0.45f), RoundedCornerShape(cardRadius.coerceAtLeast(12.dp)))
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        "Đã chọn ${selectedHistoryTs.size}/${historyList.size}",
                                        color = palette.label,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(palette.secondaryFill)
                                            .bouncyClick {
                                                selectedHistoryTs = if (selectedHistoryTs.size == historyList.size) emptySet()
                                                else historyList.map { it.timestampMs }.toSet()
                                            }
                                            .padding(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            if (selectedHistoryTs.size == historyList.size) "Bỏ chọn" else "Chọn tất cả",
                                            color = palette.label,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFFFF3B30).copy(alpha = 0.16f))
                                            .bouncyClick {
                                                val toDel = selectedHistoryTs
                                                selectedHistoryTs = emptySet()
                                                scope.launch(Dispatchers.IO) {
                                                    DownloadHistoryStore.removeByTimestamps(ctx, toDel)
                                                    val updated = DownloadHistoryStore.getAll(ctx)
                                                    withContext(Dispatchers.Main) {
                                                        historyList = updated
                                                        Toast.makeText(ctx, "Đã xóa ${toDel.size} mục lịch sử!", Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Xóa đã chọn", tint = Color(0xFFFF3B30), modifier = Modifier.size(18.dp))
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(CircleShape)
                                            .background(palette.secondaryFill)
                                            .bouncyClick { selectedHistoryTs = emptySet() },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text("✕", color = palette.label, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                        items(historyList.filterNot { it.mediaType == "caption" }.take(3), key = { it.timestampMs }) { entry ->
                            val isSelected = entry.timestampMs in selectedHistoryTs
                            EditorialCard(palette, cardRadius, if (isSelected) 1.5.dp else borderWidth) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .combinedClickable(
                                            onClick = {
                                                if (historySelectMode) {
                                                    selectedHistoryTs = if (isSelected) selectedHistoryTs - entry.timestampMs else selectedHistoryTs + entry.timestampMs
                                                } else {
                                                    openInSystemAlbum(entry)
                                                }
                                            },
                                            onLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                selectedHistoryTs = if (isSelected) selectedHistoryTs - entry.timestampMs else selectedHistoryTs + entry.timestampMs
                                            }
                                        ),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (historySelectMode) {
                                        Box(
                                            modifier = Modifier
                                                .padding(end = 10.dp)
                                                .size(22.dp)
                                                .clip(CircleShape)
                                                .background(if (isSelected) Color(0xFF0A84FF) else palette.secondaryFill)
                                                .border(1.5.dp, if (isSelected) Color(0xFF0A84FF) else palette.secondaryLabel, CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (isSelected) Text("✓", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    val thumbModel: Any? = when {
                                        !entry.coverUrl.isNullOrEmpty() -> entry.coverUrl
                                        !entry.savedUri.isNullOrEmpty() && entry.savedUri.startsWith("content://") -> Uri.parse(entry.savedUri)
                                        !entry.savedUri.isNullOrEmpty() && File(entry.savedUri).exists() -> File(entry.savedUri)
                                        else -> null
                                    }
                                    Box(
                                        modifier = Modifier.size(48.dp).clip(RoundedCornerShape(cardRadius)).background(palette.secondaryFill),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (thumbModel != null) {
                                            AsyncImage(model = thumbModel, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                        } else {
                                            Text(
                                                if (entry.mediaType == "audio") "MP3" else "4K",
                                                color = palette.label,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(entry.title?.takeIf { it.isNotBlank() } ?: "Douyin_Video", color = palette.label, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        val typeTag = when (entry.mediaType) {
                                            "live_photo" -> "Ảnh động"
                                            "photo_album" -> "Ảnh"
                                            "audio" -> "Nhạc MP3"
                                            else -> "Video"
                                        }
                                        Text("$typeTag • ${entry.formattedTime()}", color = palette.secondaryLabel, fontSize = 12.sp)
                                    }
                                    if (!historySelectMode) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .bouncyClick { openInSystemAlbum(entry) }
                                                .padding(horizontal = 6.dp, vertical = 6.dp)
                                        ) {
                                            Text("Mở ›", color = palette.label, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Support Yiang Coffee Card on Download tab
                    item {
                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(cardRadius))
                                .background(palette.card)
                                .border(1.dp, palette.border, RoundedCornerShape(cardRadius))
                                .bouncyClick { showSupportDialog = true }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Mời Yiang một ly cà phê",
                                    color = palette.label,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    "Quét mã QR hoặc xem quảng cáo ngắn ủng hộ",
                                    color = palette.secondaryLabel,
                                    fontSize = 12.sp
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Text(
                                "Ủng hộ",
                                color = palette.accent,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                    } // end else ->
                } // end when(activeTab)
            },
            overlayContent = {
                val hideOverlay = showSettings || showCaptcha || showProfile || fullscreenVideoPath != null || (activeTab == 1 && liveEditorHasVideo)
                if (glassConfig.navMode == LiquidGlassManager.NAV_DOCK && !hideOverlay) {
                    val showCap = themeConfig.showCaptionTab
                    val dlTabProgress = if (isDownloading) dlProgress else null
                    val dockTabs = if (showCap) {
                        listOf(
                            DockTabSpec("Tải về", Icons.Rounded.Download, badgeCount = unreadCompletedCount, progress = dlTabProgress),
                            DockTabSpec("Caption", Icons.Rounded.AutoAwesome),
                            DockTabSpec("Ảnh động", Icons.Rounded.MotionPhotosOn),
                            DockTabSpec("Thư viện", androidx.compose.material.icons.Icons.Rounded.VideoLibrary),
                            DockTabSpec("Harman", androidx.compose.material.icons.Icons.Rounded.GraphicEq)
                        )
                    } else {
                        listOf(
                            DockTabSpec("Tải về", Icons.Rounded.Download, badgeCount = unreadCompletedCount, progress = dlTabProgress),
                            DockTabSpec("Ảnh động", Icons.Rounded.MotionPhotosOn),
                            DockTabSpec("Thư viện", androidx.compose.material.icons.Icons.Rounded.VideoLibrary),
                            DockTabSpec("Harman", androidx.compose.material.icons.Icons.Rounded.GraphicEq)
                        )
                    }
                    val dockSelectedIndex = if (showCap) {
                        when (activeTab) {
                            0 -> 0
                            1 -> 2
                            2 -> 3
                            3 -> 4
                            else -> 0
                        }
                    } else {
                        activeTab.coerceIn(0, 3)
                    }
                    LiquidGlassDropletDock(
                        tabs = dockTabs,
                        selectedIndex = dockSelectedIndex,
                        glassConfig = glassConfig,
                        isDark = palette.isDark,
                        accentHighlight = palette.accent,
                        onSelectTab = { idx ->
                            if (showCap) {
                                when (idx) {
                                    0 -> activeTab = 0
                                    1 -> showCaptionSheet = true
                                    2 -> activeTab = 1
                                    3 -> activeTab = 2
                                    4 -> activeTab = 3
                                }
                            } else {
                                activeTab = idx.coerceIn(0, 3)
                            }
                        },
                        modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 18.dp, vertical = 6.dp).fillMaxWidth()
                    )
                }
            }
        )

        // SETTINGS OVERLAY: Smooth 120fps Slide-In from Left + Dim Scrim!
        AnimatedVisibility(
            visible = showSettings,
            enter = fadeIn(animationSpec = androidx.compose.animation.core.tween(180)),
            exit = fadeOut(animationSpec = androidx.compose.animation.core.tween(180))
        ) {
            Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (palette.isDark) 0.55f else 0.30f)))
        }
        AnimatedVisibility(
            visible = showSettings,
            enter = slideInHorizontally(
                initialOffsetX = { -it },
                animationSpec = spring(dampingRatio = 0.88f, stiffness = 420f)
            ),
            exit = slideOutHorizontally(
                targetOffsetX = { -it },
                animationSpec = spring(dampingRatio = 0.92f, stiffness = 460f)
            )
        ) {
            OriginOsSettingsScreen(
                palette = palette,
                themeConfig = themeConfig,
                glassConfig = glassConfig,
                extraPrefs = extraPrefs,
                onThemeChange = { themeConfig = it },
                onGlassChange = { glassConfig = it },
                onExtraPrefsChange = { extraPrefs = it },
                onOpenCaption = { showCaptionSheet = true },
                onOpenDouyinAccount = { showSettings = false; showCaptcha = true },
                onOpenSupport = { showSettings = false; showSupportDialog = true },
                onCheckUpdate = {
                    Toast.makeText(ctx, "Đang kiểm tra bản cập nhật mới...", Toast.LENGTH_SHORT).show()
                    scope.launch(Dispatchers.IO) {
                        val upd = VexelAutoUpdater.checkForUpdate(ctx)
                        withContext(Dispatchers.Main) {
                            if (upd != null) {
                                showSettings = false
                                pendingUpdate = upd
                            } else {
                                Toast.makeText(ctx, "Bạn đang dùng phiên bản mới nhất (Vexel ${VexelAutoUpdater.getCurrentVersionName(ctx)})!", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                },
                isPeerTab = false,
                onClose = { showSettings = false }
            )
        }

        // FULLSCREEN CAPTCHA WEBVIEW (Desktop Chrome UA)
        if (showCaptcha) {
            CaptchaWebViewScreen(palette = palette) {
                showCaptcha = false
                Toast.makeText(ctx, "Đã đồng bộ cookie trình duyệt!", Toast.LENGTH_SHORT).show()
            }
        }

        // FULLSCREEN PROFILE GRID (without AnimatedVisibility so embedded WebView never renders blank!)
        if (showProfile) {
            ProfileGridScreen(
                palette = palette,
                profileUrl = profileTargetUrl,
                title = profileTitle,
                loading = profileLoading,
                videos = profileVideos,
                onPostsIntercepted = { author, posts ->
                    profileLoading = false
                    if (!author.isNullOrBlank()) profileTitle = author
                    profileVideos = posts
                },
                onPickVideo = { v ->
                    showProfile = false
                    val link = v.postUrl.ifBlank { "https://www.douyin.com/video/${v.awemeId}" }
                    inputUrl = link
                    startDownload(listOf(link))
                },
                onDownloadBatch = { chosenList ->
                    showProfile = false
                    if (chosenList.isNotEmpty()) {
                        startProfileBatchDownload(chosenList)
                    }
                },
                onClose = { showProfile = false }
            )
        }

        // FULLSCREEN MEDIA VIEWER
        if (fullscreenVideoPath != null) {
            BackHandler { fullscreenVideoPath = null }
            Box(modifier = Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
                VexelExoPlayer(mediaPath = fullscreenVideoPath!!, modifier = Modifier.fillMaxSize())
                Box(
                    modifier = Modifier.align(Alignment.TopStart).padding(16.dp).size(40.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).bouncyClick { fullscreenVideoPath = null },
                    contentAlignment = Alignment.Center
                ) { Text("✕", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
            }
        }

        // SIDEBAR OVERLAY
        AnimatedVisibility(visible = showSidebar, enter = fadeIn(), exit = fadeOut()) {
            val sideBg = if (palette.isDark) Color(0xFF161514) else Color(0xFFFFFFFF)
            val sideBtnBg = if (palette.isDark) Color(0xFF24221F) else Color(0xFFF2EFE8)
            val sideBorder = if (palette.isDark) Color(0xFF2F2D29) else Color(0xFFE2DDD3)
            val sideTitleCol = if (palette.isDark) Color(0xFFF5F3EE) else Color(0xFF1C1917)
            val sideSubCol = if (palette.isDark) Color(0xFF9E9A92) else Color(0xFF78716C)

            Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (palette.isDark) 0.62f else 0.42f)).clickable { showSidebar = false }) {
                Row(modifier = Modifier.fillMaxSize()) {
                    Column(modifier = Modifier.width(276.dp).fillMaxSize().background(sideBg).statusBarsPadding().padding(18.dp).clickable(enabled = false) {}) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Vexel", color = sideTitleCol, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                                Text("15.9.0", color = sideSubCol, fontSize = 12.sp)
                            }
                            Box(modifier = Modifier.size(34.dp).clip(CircleShape).background(sideBtnBg).bouncyClick { showSidebar = false }, contentAlignment = Alignment.Center) {
                                Text("✕", color = sideTitleCol, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        Box(Modifier.fillMaxWidth().height(1.dp).background(sideBorder))
                        Spacer(Modifier.height(14.dp))
                        SidebarNavBtn("Tải video", sideBtnBg, sideTitleCol) { showSidebar = false; activeTab = 0 }
                        if (themeConfig.showCaptionTab) {
                            SidebarNavBtn("Caption tùy chỉnh", sideBtnBg, sideTitleCol) { showSidebar = false; showCaptionSheet = true }
                        }
                        SidebarNavBtn("Chỉnh sửa Ảnh động", sideBtnBg, sideTitleCol) { showSidebar = false; activeTab = 1 }
                        SidebarNavBtn("Thư viện Vexel", sideBtnBg, sideTitleCol) { showSidebar = false; activeTab = 2 }
                        SidebarNavBtn("Cài đặt", sideBtnBg, sideTitleCol) { showSidebar = false; showSettings = true }
                    }
                    Box(Modifier.width(1.dp).fillMaxSize().background(sideBorder))
                }
            }
        }
    }

    // QUALITY CHOICE SHEET ("Luôn hỏi" — with Cover Preview + Progressive Instant MB Sizes + Lightweight Audio!)
    pendingChoice?.let { (srcUrl, mediaRes) ->
        var size4k by remember(mediaRes) { mutableStateOf(mediaRes.masterFileSize) }
        var size1080 by remember(mediaRes) { mutableStateOf(mediaRes.fast1080pFileSize) }
        var size720 by remember(mediaRes) { mutableStateOf(mediaRes.fast720pFileSize) }
        var sizeAudio by remember(mediaRes) { mutableStateOf(mediaRes.audioFileSize) }
        var p4kDone by remember(mediaRes) { mutableStateOf(size4k > 0L) }
        var p1080Done by remember(mediaRes) { mutableStateOf(size1080 > 0L) }
        var p720Done by remember(mediaRes) { mutableStateOf(size720 > 0L) }
        var pAudioDone by remember(mediaRes) { mutableStateOf(sizeAudio > 0L) }

        LaunchedEffect(mediaRes) {
            val cookie = CookieManager.getInstance().getCookie("https://www.douyin.com") ?: ""
            // Launch 4 independent fast probes (3s timeout) so each row appears immediately when ready!
            launch(Dispatchers.IO) {
                if (size4k <= 0L) {
                    val r = DouyinResolver.probeExactSize(mediaRes.masterVideoUrl, cookie)
                    withContext(Dispatchers.Main) { size4k = r; p4kDone = true }
                } else p4kDone = true
            }
            launch(Dispatchers.IO) {
                if (size1080 <= 0L) {
                    val r = if (mediaRes.fast1080pUrl == mediaRes.masterVideoUrl) 0L
                    else DouyinResolver.probeExactSize(mediaRes.fast1080pUrl, cookie)
                    withContext(Dispatchers.Main) { size1080 = r; p1080Done = true }
                } else p1080Done = true
            }
            launch(Dispatchers.IO) {
                if (size720 <= 0L) {
                    val r = if (mediaRes.fast720pUrl == mediaRes.masterVideoUrl) 0L
                    else DouyinResolver.probeExactSize(mediaRes.fast720pUrl, cookie)
                    withContext(Dispatchers.Main) { size720 = r; p720Done = true }
                } else p720Done = true
            }
            launch(Dispatchers.IO) {
                if (sizeAudio <= 0L && !mediaRes.audioUrl.isNullOrBlank()) {
                    val r = DouyinResolver.probeExactSize(mediaRes.audioUrl, cookie)
                    withContext(Dispatchers.Main) { sizeAudio = r; pAudioDone = true }
                } else {
                    withContext(Dispatchers.Main) { pAudioDone = true }
                }
            }
        }

        fun fmtSize(bytes: Long, done: Boolean, fallbackLabel: String = "Tự động"): String = when {
            bytes > 1024 * 1024 -> String.format(java.util.Locale.US, "%.1f MB", bytes / (1024f * 1024f))
            bytes > 1024 -> String.format(java.util.Locale.US, "%d KB", bytes / 1024)
            !done -> "Đang đo..."
            else -> fallbackLabel
        }

        val previewCover = mediaRes.coverUrl.ifEmpty { mediaRes.photoUrls?.firstOrNull() ?: "" }
        val isDuplicateSingle = remember(srcUrl, mediaRes.itemId) {
            DownloadHistoryStore.hasDownloaded(ctx, srcUrl, mediaRes.itemId)
        }

        ModalBottomSheet(onDismissRequest = { pendingChoice = null }, containerColor = palette.settingsCard) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
                Text("Chọn chất lượng tải", color = palette.label, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                if (isDuplicateSingle) {
                    Spacer(Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFFFF9F0A).copy(alpha = 0.16f))
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            "⚠️ Video này đã tải trước đó — Bấm chọn bên dưới để tải lại",
                            color = if (palette.isDark) Color(0xFFFFD60A) else Color(0xFFB45309),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(width = 64.dp, height = 84.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.secondaryFill),
                        contentAlignment = Alignment.Center
                    ) {
                        if (previewCover.isNotEmpty()) {
                            AsyncImage(
                                model = previewCover,
                                contentDescription = mediaRes.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(Icons.Rounded.Download, contentDescription = null, tint = palette.secondaryLabel, modifier = Modifier.size(24.dp))
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(mediaRes.title ?: "Douyin_Video", color = palette.label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        if (mediaRes.musicTitle.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text("♪ ${mediaRes.musicTitle}", color = palette.secondaryLabel, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                val isYtChoice = DouyinResolver.isYouTubeUrl(srcUrl)
                val hasDistinct1080 = isYtChoice || (!mediaRes.fast1080pUrl.isNullOrBlank() && mediaRes.fast1080pUrl != mediaRes.masterVideoUrl)
                val hasDistinct720 = isYtChoice || (!mediaRes.fast720pUrl.isNullOrBlank() &&
                    mediaRes.fast720pUrl != mediaRes.masterVideoUrl &&
                    mediaRes.fast720pUrl != mediaRes.fast1080pUrl)
                buildList {
                    add(Triple(1, "Tải chất lượng cao nhất", fmtSize(size4k, p4kDone)))
                    if (hasDistinct1080) {
                        add(Triple(2, "Chất lượng 1080p Full HD", fmtSize(size1080, p1080Done, "1080p")))
                    }
                    if (hasDistinct720) {
                        add(Triple(3, "Chất lượng 720p HD (Nhẹ máy)", fmtSize(size720, p720Done, "720p")))
                    }
                    add(Triple(4, "Chỉ tải âm thanh (Nhạc nền nhẹ)", fmtSize(sizeAudio, pAudioDone, "Nhẹ ~1 MB")))
                }.forEach { (q, lbl, sz) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (q == 1) palette.accent else palette.secondaryFill)
                            .bouncyClick {
                                pendingChoice = null
                                executeDownloadForResult(srcUrl, mediaRes, q)
                            }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(lbl, color = if (q == 1) palette.onAccent else palette.label, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            if (q == 1) {
                                Text(
                                    "Độ phân giải cao nhất tùy thuộc vào bài đăng (tối đa 4K)",
                                    color = palette.onAccent.copy(alpha = 0.78f),
                                    fontSize = 11.sp
                                )
                            }
                        }
                        Text(
                            sz,
                            color = if (q == 1) palette.onAccent.copy(alpha = 0.90f) else palette.accent,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .bouncyClick {
                            pendingChoice = null
                            showSupportDialog = true
                        }
                        .padding(horizontal = 6.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "☕ Ủng hộ Yiang ly coffee",
                        color = palette.secondaryLabel,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Text("Mã QR / Xem QC ›", color = palette.accent, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    // GALLERY & LIVE PHOTO PICKER SHEET (Select individual photos + Vivo v2200 / Xiaomi MVIMG / Static JPG!)
    pendingGallery?.let { (srcUrl, mediaRes) ->
        val photos = mediaRes.photoUrls ?: emptyList()
        val liveClips = mediaRes.liveClipUrls ?: emptyList()
        val hasLive = liveClips.any { it.isNotBlank() }
        var selected by remember(mediaRes) { mutableStateOf(photos.indices.toSet()) }
        var formatMode by remember(mediaRes) { mutableStateOf(if (hasLive) extraPrefs.defaultLiveFormat else 2) }
        val isDuplicateGallery = remember(srcUrl, mediaRes.itemId) {
            DownloadHistoryStore.hasDownloaded(ctx, srcUrl, mediaRes.itemId)
        }

        ModalBottomSheet(
            onDismissRequest = { pendingGallery = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = palette.settingsCard
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp)) {
                if (isDuplicateGallery) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFFFF9F0A).copy(alpha = 0.16f))
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(
                            "⚠️ Album này đã tải trước đó — Chọn ảnh để tải lại nếu cần",
                            color = if (palette.isDark) Color(0xFFFFD60A) else Color(0xFFB45309),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (hasLive) "Chọn Ảnh động để tải (${selected.size}/${photos.size})" else "Chọn ảnh để tải (${selected.size}/${photos.size})",
                            color = palette.label,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(mediaRes.title ?: "Album ảnh", color = palette.secondaryLabel, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.secondaryFill)
                            .bouncyClick {
                                selected = if (selected.size == photos.size) emptySet() else photos.indices.toSet()
                            }
                            .padding(horizontal = 11.dp, vertical = 6.dp)
                    ) {
                        Text(
                            if (selected.size == photos.size) "Bỏ chọn" else "Chọn hết",
                            color = palette.label,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                if (hasLive) {
                    Spacer(Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            0 to "Vivo (v2200)",
                            1 to "Xiaomi (MVIMG)",
                            2 to "Chỉ ảnh tĩnh"
                        ).forEach { (mode, lbl) ->
                            val active = formatMode == mode
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (active) Color(0xFF0A84FF) else palette.secondaryFill)
                                    .bouncyClick { formatMode = mode }
                                    .padding(vertical = 9.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(lbl, color = if (active) Color.White else palette.label, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.fillMaxWidth().height(290.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(photos) { idx, imgUrl ->
                        val isSel = idx in selected
                        val isLiveItem = !liveClips.getOrNull(idx).isNullOrBlank()
                        Box(
                            modifier = Modifier
                                .aspectRatio(0.78f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.secondaryFill)
                                .border(
                                    width = if (isSel) 2.5.dp else 0.5.dp,
                                    color = if (isSel) Color(0xFF0A84FF) else palette.border,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .bouncyClick {
                                    selected = if (isSel) selected - idx else selected + idx
                                }
                        ) {
                            AsyncImage(
                                model = imgUrl,
                                contentDescription = "Ảnh ${idx + 1}",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            if (isLiveItem) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(5.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color.Black.copy(alpha = 0.65f))
                                        .padding(horizontal = 5.dp, vertical = 2.dp)
                                ) {
                                    Text("LIVE", color = Color(0xFFFFD60A), fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold)
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(if (isSel) Color(0xFF0A84FF) else Color.Black.copy(alpha = 0.42f))
                                    .border(1.2.dp, Color.White, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isSel) {
                                    Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected.isNotEmpty()) palette.accent else palette.secondaryFill)
                        .bouncyClick {
                            if (selected.isEmpty()) {
                                Toast.makeText(ctx, "Hãy chọn ít nhất 1 ảnh!", Toast.LENGTH_SHORT).show()
                            } else {
                                val chosenSet = selected
                                val chosenFmt = formatMode
                                pendingGallery = null
                                executeDownloadForResult(srcUrl, mediaRes, 1, selectedPhotoIndices = chosenSet, liveFormatMode = chosenFmt)
                            }
                        }
                        .padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val fmtTag = when {
                        !hasLive || formatMode == 2 -> "ảnh"
                        formatMode == 1 -> "Ảnh động Xiaomi"
                        else -> "Ảnh động Vivo"
                    }
                    Text(
                        "Tải xuống ${selected.size} $fmtTag đã chọn",
                        color = if (selected.isNotEmpty()) palette.onAccent else palette.secondaryLabel,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (!mediaRes.audioUrl.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.secondaryFill)
                            .bouncyClick {
                                pendingGallery = null
                                executeDownloadForResult(srcUrl, mediaRes, 4)
                            }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "♪ Chỉ tải nhạc nền MP3",
                            color = palette.label,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }

    // FULL CAPTION STUDIO SHEET (Presets + Save + Syntax Guide + Series Expansion!)
    if (showCaptionSheet) {
        ModalBottomSheet(
            onDismissRequest = { showCaptionSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = palette.card
        ) {
            var rawTitle by remember { mutableStateOf(lastTranslatedVi ?: lastDownloadedTitle ?: "Ốp lưng iPhone 17 Pro Max") }
            var template by remember { mutableStateOf(AffiliateCopyGenerator.getActiveTemplate(ctx)) }
            var autoExpand by remember { mutableStateOf(AffiliateCopyGenerator.isAutoExpandSeries(ctx)) }
            var showGuide by remember { mutableStateOf(false) }
            val result = remember(rawTitle, template, autoExpand) {
                AffiliateCopyGenerator.renderCustomTemplate(rawTitle, template, autoExpand)
            }
            val builtInPresets = remember {
                listOf(
                    "Ốp lưng gọn" to "Ốp lưng {models} {brand_tag} {model_tags}",
                    "Ốp lưng quốc tế" to "Ốp lưng {models} {model_tags} #phonecase #frostedphonecase #premiumphonecase",
                    "Chỉ hashtag" to "{brand_tag} {model_tags} #phonecase #frostedphonecase #premiumphonecase"
                )
            }

            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Caption tùy chỉnh", color = palette.label, fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Box(
                        modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(palette.secondaryFill).bouncyClick { showGuide = true }.padding(horizontal = 12.dp, vertical = 6.dp)
                    ) { Text("Hướng dẫn", color = palette.label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                }
                Spacer(Modifier.height(10.dp))
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(palette.inputFill).padding(12.dp)) {
                    BasicTextField(value = rawTitle, onValueChange = { rawTitle = it }, textStyle = TextStyle(color = palette.label, fontSize = 14.sp), modifier = Modifier.fillMaxWidth())
                }
                Spacer(Modifier.height(10.dp))
                Text("Khuôn caption (cú pháp biến)", color = palette.secondaryLabel, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(palette.inputFill).padding(12.dp)) {
                    BasicTextField(
                        value = template,
                        onValueChange = { template = it; AffiliateCopyGenerator.setActiveTemplate(ctx, it) },
                        textStyle = TextStyle(color = palette.label, fontSize = 13.5.sp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    builtInPresets.forEach { (name, pat) ->
                        Box(
                            modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(palette.secondaryFill).bouncyClick {
                                template = pat; AffiliateCopyGenerator.setActiveTemplate(ctx, pat)
                            }.padding(horizontal = 11.dp, vertical = 6.dp)
                        ) { Text(name, color = palette.label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Tự mở rộng các mẫu trong series", color = palette.label, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
                    OriginOsSwitch(checked = autoExpand, onCheckedChange = {
                        autoExpand = it; AffiliateCopyGenerator.setAutoExpandSeries(ctx, it)
                    }, isDark = palette.isDark)
                }
                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(palette.secondaryFill).bouncyClick {
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("Vexel Caption", result))
                        scope.launch(Dispatchers.IO) {
                            DownloadHistoryStore.recordCaption(ctx, result)
                            val updated = DownloadHistoryStore.getAll(ctx)
                            withContext(Dispatchers.Main) { historyList = updated }
                        }
                        Toast.makeText(ctx, "Đã sao chép & lưu vào Thư viện!", Toast.LENGTH_SHORT).show()
                    }.padding(14.dp)
                ) { Text(result, color = palette.label, fontSize = 14.sp) }
                Spacer(Modifier.height(22.dp))
            }

            if (showGuide) {
                AlertDialog(
                    onDismissRequest = { showGuide = false },
                    containerColor = palette.settingsCard,
                    title = { Text("Hướng dẫn cú pháp biến", color = palette.label, fontWeight = FontWeight.Bold) },
                    text = {
                        Text(
                            "{brand} : Tên hãng (iPhone, Samsung, Vivo, Xiaomi)\n" +
                                "{models} : Danh sách dòng máy (cách nhau dấu phẩy)\n" +
                                "{brand_tag} : Hashtag hãng (#iphone)\n" +
                                "{model_tags} : Chuỗi hashtag từng dòng máy\n" +
                                "{raw} : Giữ nguyên tiêu đề gốc",
                            color = palette.secondaryLabel,
                            fontSize = 13.sp
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = { showGuide = false }) { Text("Đã hiểu", color = Color(0xFF0A84FF), fontWeight = FontWeight.Bold) }
                    }
                )
            }
        }
    }

    // FULL HISTORY SHEET (Thumbnails + Open + Reload + Delete single + Clear all!)
    if (showHistorySheet) {
        ModalBottomSheet(onDismissRequest = { showHistorySheet = false }, containerColor = palette.card) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Lịch sử tải xuống (${historyList.size})", color = palette.label, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    if (historyList.isNotEmpty()) {
                        Text(
                            "Xóa tất cả",
                            color = Color(0xFFEF4444),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.bouncyClick {
                                DownloadHistoryStore.clearAll(ctx)
                                historyList = emptyList()
                            }.padding(6.dp)
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (historyList.isEmpty()) {
                    Text("Chưa có video hoặc ảnh nào được tải.", color = palette.secondaryLabel, fontSize = 14.sp)
                } else {
                    historyList.take(20).forEachIndexed { idx, item ->
                        val thumbModel: Any? = when {
                            !item.coverUrl.isNullOrEmpty() -> item.coverUrl
                            !item.savedUri.isNullOrEmpty() && File(item.savedUri).exists() -> File(item.savedUri)
                            else -> null
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(cardRadius)).background(palette.secondaryFill).bouncyClick {
                                    showHistorySheet = false
                                    if (!item.savedUri.isNullOrEmpty() && File(item.savedUri).exists()) {
                                        fullscreenVideoPath = item.savedUri
                                    }
                                },
                                contentAlignment = Alignment.Center
                            ) {
                                if (thumbModel != null) {
                                    AsyncImage(model = thumbModel, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                } else {
                                    Text("4K", color = palette.label, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f).bouncyClick {
                                showHistorySheet = false
                                if (!item.savedUri.isNullOrEmpty() && File(item.savedUri).exists()) {
                                    lastDownloadedPath = item.savedUri
                                    lastDownloadedTitle = item.title
                                } else {
                                    inputUrl = item.sourceUrl ?: ""
                                }
                            }) {
                                Text(item.title ?: "Douyin_Video", color = palette.label, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(item.formattedTime(), color = palette.secondaryLabel, fontSize = 11.5.sp)
                            }
                            Icon(
                                Icons.Rounded.Refresh,
                                contentDescription = "Tải lại",
                                tint = palette.secondaryLabel,
                                modifier = Modifier.size(22.dp).bouncyClick {
                                    showHistorySheet = false
                                    inputUrl = item.sourceUrl ?: ""
                                    startDownload(listOf(item.sourceUrl ?: ""))
                                }
                            )
                            Spacer(Modifier.width(10.dp))
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = "Xóa",
                                tint = Color(0xFFEF4444),
                                modifier = Modifier.size(22.dp).bouncyClick {
                                    DownloadHistoryStore.removeAt(ctx, idx)
                                    historyList = DownloadHistoryStore.getAll(ctx)
                                }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showFeedbackDialog) {
        AlertDialog(
            onDismissRequest = { if (!feedbackSending) showFeedbackDialog = false },
            containerColor = palette.settingsCard,
            title = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Góp ý & Báo lỗi", color = palette.label, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Mã hỗ trợ: $supportDeviceId",
                            color = palette.secondaryLabel,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            if (devRepliesLoading) "Đang kiểm tra..." else "Kiểm tra phản hồi",
                            color = palette.accent,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.bouncyClick {
                                if (!devRepliesLoading) {
                                    devRepliesLoading = true
                                    scope.launch(Dispatchers.IO) {
                                        val (r, _) = VexelErrorReporter.fetchDevReplies(ctx)
                                        VexelErrorReporter.markDevRepliesRead(ctx, r)
                                        withContext(Dispatchers.Main) {
                                            devReplies = r
                                            hasUnreadDevReply = false
                                            devRepliesLoading = false
                                            if (r.isEmpty()) {
                                                Toast.makeText(ctx, "Chưa có phản hồi mới.", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                }
                            }
                        )
                    }
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (devReplies.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 130.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.accent.copy(alpha = 0.10f))
                                .border(1.dp, palette.accent.copy(alpha = 0.30f), RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                "Phản hồi từ nhà phát triển",
                                color = palette.accent,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            val fmt = remember { java.text.SimpleDateFormat("HH:mm dd/MM", java.util.Locale.getDefault()) }
                            devReplies.forEach { r ->
                                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    Text(
                                        r.message,
                                        color = palette.label,
                                        fontSize = 12.5.sp,
                                        lineHeight = 17.sp
                                    )
                                    Text(
                                        fmt.format(java.util.Date(r.timestampSec * 1000L)),
                                        color = palette.secondaryLabel,
                                        fontSize = 10.5.sp
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        "Mô tả chi tiết lỗi bạn gặp phải (có thể đính kèm tối đa 5 ảnh và 1 video dưới 50 MB).",
                        color = palette.secondaryLabel,
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(110.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.inputFill)
                            .border(1.dp, palette.border, RoundedCornerShape(12.dp))
                            .padding(12.dp)
                    ) {
                        if (feedbackText.isEmpty()) {
                            Text(
                                "Nhập mô tả chi tiết tại đây...",
                                color = palette.secondaryLabel,
                                fontSize = 13.sp
                            )
                        }
                        BasicTextField(
                            value = feedbackText,
                            onValueChange = { feedbackText = it.take(1000) },
                            textStyle = TextStyle(color = palette.label, fontSize = 13.5.sp, lineHeight = 19.sp),
                            cursorBrush = SolidColor(palette.accent),
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.secondaryFill)
                                .border(1.dp, palette.border, RoundedCornerShape(10.dp))
                                .bouncyClick {
                                    if (!feedbackSending && feedbackPhotoUris.size < 5) {
                                        feedbackPhotosPicker.launch("image/*")
                                    } else if (feedbackPhotoUris.size >= 5) {
                                        Toast.makeText(ctx, "Tối đa 5 ảnh.", Toast.LENGTH_SHORT).show()
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "Thêm ảnh (${feedbackPhotoUris.size}/5)",
                                color = palette.label,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.secondaryFill)
                                .border(1.dp, palette.border, RoundedCornerShape(10.dp))
                                .bouncyClick {
                                    if (!feedbackSending) {
                                        feedbackVideoPicker.launch("video/*")
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                if (feedbackVideoUri != null) "Đổi video (1/1)" else "Thêm video (<50MB)",
                                color = palette.label,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    if (feedbackPhotoUris.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            feedbackPhotoUris.forEach { uri ->
                                Box(
                                    modifier = Modifier
                                        .size(52.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(palette.secondaryFill)
                                        .bouncyClick {
                                            if (!feedbackSending) feedbackPhotoUris = feedbackPhotoUris - uri
                                        }
                                ) {
                                    AsyncImage(
                                        model = uri,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(2.dp)
                                            .size(16.dp)
                                            .clip(CircleShape)
                                            .background(Color.Black.copy(alpha = 0.65f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text("×", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    if (feedbackVideoUri != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.secondaryFill)
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val szText = if (feedbackVideoSizeMb > 0f) String.format(java.util.Locale.US, " (%.1f MB)", feedbackVideoSizeMb) else ""
                            Text(
                                "Đã đính kèm 1 video$szText",
                                color = palette.label,
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                "Bỏ",
                                color = palette.accent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.bouncyClick {
                                    if (!feedbackSending) {
                                        feedbackVideoUri = null
                                        feedbackVideoSizeMb = 0f
                                    }
                                }
                            )
                        }
                    }

                    if (feedbackSending) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.secondaryFill)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    feedbackProgressText.ifEmpty { "Đang gửi..." },
                                    color = palette.label,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    "${(feedbackProgress * 100f).toInt()}%",
                                    color = palette.accent,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            LinearProgressIndicator(
                                progress = { feedbackProgress.coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp)),
                                color = palette.accent,
                                trackColor = palette.border
                            )
                        }
                    }
                }
            },
            confirmButton = {
                val canSend = !feedbackSending && (feedbackText.isNotBlank() || feedbackPhotoUris.isNotEmpty() || feedbackVideoUri != null)
                TextButton(
                    enabled = canSend,
                    onClick = {
                        feedbackSending = true
                        feedbackProgress = 0.02f
                        feedbackProgressText = "Đang chuẩn bị gửi..."
                        val msgToSend = feedbackText.trim()
                        val currentLink = inputUrl.trim()
                        val photosSnap = feedbackPhotoUris
                        val videoSnap = feedbackVideoUri
                        val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
                        scope.launch {
                            val ok = VexelErrorReporter.sendUserFeedback(
                                ctx = ctx,
                                feedbackText = msgToSend,
                                relatedUrl = currentLink,
                                photoUris = photosSnap,
                                videoUri = videoSnap,
                                onProgress = { p, label ->
                                    mainHandler.post {
                                        feedbackProgress = p
                                        feedbackProgressText = label
                                    }
                                }
                            )
                            feedbackSending = false
                            feedbackProgress = 0f
                            feedbackProgressText = ""
                            if (ok) {
                                feedbackText = ""
                                feedbackPhotoUris = emptyList()
                                feedbackVideoUri = null
                                feedbackVideoSizeMb = 0f
                                showFeedbackDialog = false
                                Toast.makeText(ctx, "Đã gửi góp ý, cảm ơn bạn!", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(ctx, "Không gửi được, kiểm tra lại mạng rồi thử lại.", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                ) {
                    Text(
                        if (feedbackSending) "Đang gửi..." else "Gửi ngay",
                        color = if (canSend) palette.accent else palette.secondaryLabel,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !feedbackSending,
                    onClick = { showFeedbackDialog = false }
                ) {
                    Text("Đóng", color = palette.secondaryLabel)
                }
            }
        )
    }

    // STARTUP SUPPORT DIALOG: "Ủng hộ Yiang một ly cà phê" + VietQR
    if (showSupportDialog) {
        androidx.compose.ui.window.Dialog(onDismissRequest = { showSupportDialog = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(palette.settingsCard)
                    .border(1.dp, palette.divider, RoundedCornerShape(24.dp))
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "Ủng hộ Yiang một ly cà phê ☕",
                    color = palette.label,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Cảm ơn bạn đã sử dụng Vexel! Bạn có thể quét mã QR hoặc xem 1 quảng cáo ngắn tự nguyện để tiếp thêm động lực cho Yiang nhé.",
                    color = palette.secondaryLabel,
                    fontSize = 12.5.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                var supportCups by remember { mutableStateOf(SupportAdManager.getTotalCups(ctx)) }
                LaunchedEffect(Unit) { SupportAdManager.preload(ctx) }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Bạn đã mời Yiang: $supportCups ly tinh thần ❤️",
                    color = Color(0xFFFF9F0A),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF0A84FF))
                        .bouncyClick {
                            val act = ctx as? android.app.Activity
                            SupportAdManager.showSupportAd(
                                activity = act,
                                onCompleted = { newTotal ->
                                    supportCups = newTotal
                                    Toast.makeText(ctx, "Cảm ơn bạn rất nhiều! Đã cộng 1 ly tinh thần ❤️", Toast.LENGTH_LONG).show()
                                },
                                onUnavailable = { msg ->
                                    Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
                                }
                            )
                        }
                        .padding(vertical = 12.dp, horizontal = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "🎬 Xem quảng cáo ủng hộ (Miễn phí)",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.height(12.dp))
                Image(
                    painter = painterResource(id = R.drawable.qr_support_yiang),
                    contentDescription = "Mã QR ủng hộ Yiang",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth(0.76f)
                        .clip(RoundedCornerShape(16.dp))
                )
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.secondaryFill)
                            .bouncyClick {
                                scope.launch(Dispatchers.IO) {
                                    try {
                                        val bmp = android.graphics.BitmapFactory.decodeResource(ctx.resources, R.drawable.qr_support_yiang)
                                        val cv = ContentValues().apply {
                                            put(MediaStore.Images.Media.DISPLAY_NAME, "QR_UngHo_Yiang_${System.currentTimeMillis() % 10000}.jpg")
                                            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                                            put(MediaStore.Images.Media.RELATIVE_PATH, "DCIM/Vexel")
                                        }
                                        val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv)
                                        if (uri != null && bmp != null) {
                                            ctx.contentResolver.openOutputStream(uri)?.use { out ->
                                                bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 96, out)
                                            }
                                            bmp.recycle()
                                        }
                                        withContext(Dispatchers.Main) {
                                            Toast.makeText(ctx, "Đã lưu mã QR vào DCIM/Vexel!", Toast.LENGTH_SHORT).show()
                                        }
                                    } catch (_: Throwable) {}
                                }
                            }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Lưu mã QR", color = palette.label, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.accent)
                            .bouncyClick { showSupportDialog = false }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Đóng", color = palette.onAccent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    // AUTO-UPDATE DIALOG (Checks vexel_update.json -> Downloads new APK with progress -> Launches Android Installer!)
    pendingUpdate?.let { upd ->
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { if (!updateDownloading && !upd.forceUpdate) pendingUpdate = null }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(palette.settingsCard)
                    .border(1.dp, palette.border, RoundedCornerShape(24.dp))
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xFF0A84FF).copy(alpha = 0.16f))
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text("Cập nhật mới • Vexel ${upd.versionName}", color = Color(0xFF0A84FF), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(10.dp))
                Text("Đã có phiên bản mới!", color = palette.label, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.secondaryFill.copy(alpha = 0.6f))
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        upd.changelog,
                        color = palette.label,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Start,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (updateDownloading || updateDetailText.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    LinearProgressIndicator(
                        progress = { updateProgress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(999.dp)),
                        color = Color(0xFF0A84FF),
                        trackColor = palette.secondaryFill
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(updateDetailText, color = Color(0xFF0A84FF), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(16.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!upd.forceUpdate && !updateDownloading) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.secondaryFill)
                                .bouncyClick {
                                    pendingUpdate = null
                                    updateDetailText = ""
                                }
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Để sau", color = palette.label, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .weight(1.4f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (updateDownloading) palette.secondaryFill else Color(0xFF0A84FF))
                            .bouncyClick {
                                if (updateDownloading) return@bouncyClick
                                val readyApk = downloadedUpdateFile
                                if (readyApk != null && readyApk.exists()) {
                                    VexelAutoUpdater.installApk(ctx, readyApk)
                                    return@bouncyClick
                                }
                                updateDownloading = true
                                updateProgress = 0.05f
                                updateDetailText = "Đang kết nối máy chủ cập nhật..."
                                scope.launch {
                                    val apkFile = VexelAutoUpdater.downloadApk(ctx, upd.apkUrl) { pct, txt ->
                                        updateProgress = pct
                                        updateDetailText = txt
                                    }
                                    updateDownloading = false
                                    if (apkFile != null) {
                                        downloadedUpdateFile = apkFile
                                        VexelAutoUpdater.installApk(ctx, apkFile)
                                    } else {
                                        updateDetailText = "Tải thất bại — kiểm tra mạng rồi thử lại!"
                                    }
                                }
                            }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            when {
                                updateDownloading -> "Đang tải..."
                                downloadedUpdateFile != null -> "Cài đặt ngay"
                                else -> "Tải & Cài đặt"
                            },
                            color = if (updateDownloading) palette.secondaryLabel else Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorialCard(palette: VexelPalette, cornerRadius: Dp, borderWidth: Dp, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(cornerRadius)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.card)
            .then(if (borderWidth > 0.dp) Modifier.border(borderWidth, palette.border, shape) else Modifier)
            .padding(16.dp)
    ) { content() }
}

@Composable
private fun VexelActionButton(
    text: String,
    useGlass: Boolean,
    glassConfig: GlassConfig,
    cornerRadius: Dp,
    solidBg: Color,
    solidTextColor: Color,
    palette: VexelPalette,
    modifier: Modifier = Modifier,
    horizontalPad: Dp = 10.dp,
    onClick: () -> Unit
) {
    if (useGlass) {
        LiquidGlassSurface(
            config = glassConfig,
            cornerRadius = cornerRadius,
            modifier = modifier.bouncyClick(onClick = onClick)
        ) {
            Box(modifier = Modifier.fillMaxSize().padding(horizontal = horizontalPad), contentAlignment = Alignment.Center) {
                Text(text, color = glassConfig.textColor(palette.label), fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
    } else {
        Box(
            modifier = modifier
                .bouncyClick(onClick = onClick)
                .clip(RoundedCornerShape(cornerRadius))
                .background(solidBg)
                .padding(horizontal = horizontalPad),
            contentAlignment = Alignment.Center
        ) {
            Text(text, color = solidTextColor, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

@Composable
private fun SidebarNavBtn(label: String, bgColor: Color, textColor: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
            .bouncyClick(onClick = onClick)
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .padding(horizontal = 14.dp, vertical = 14.dp)
    ) {
        Text(label, color = textColor, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
    }
}

