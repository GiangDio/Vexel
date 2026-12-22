package com.douyin.downloader.compose

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.Icon
import com.douyin.downloader.compose.VexelText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil3.compose.AsyncImage
import com.douyin.downloader.DownloadHistoryStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class LibraryFilter(val label: String) {
    ALL("Tất cả"),
    VIDEO("Video"),
    IMAGE("Ảnh"),
    MOTION("Ảnh động"),
    CAPTION("Caption"),
    FAVORITE("Yêu thích")
}

private data class LibraryItem(
    val id: String,
    val title: String,
    val mediaType: String, // "video", "image", "live_photo", "caption", "audio"
    val uri: Uri? = null,
    val companionVideoUri: Uri? = null,
    val durationMs: Long = 0L,
    val timestampMs: Long = 0L,
    val historyTs: Long? = null
) {
    fun formattedTime(): String = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(timestampMs))
    fun formattedDuration(): String {
        val totalSec = (durationMs / 1000L).coerceAtLeast(0L)
        return String.format(Locale.US, "%d:%02d", totalSec / 60L, totalSec % 60L)
    }
}

private object LibraryFavoritesStore {
    private const val PREF = "vexel_library_favs"
    private const val KEY = "fav_ids"

    fun load(ctx: Context): Set<String> =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getStringSet(KEY, emptySet())?.toSet() ?: emptySet()

    fun toggle(ctx: Context, id: String): Set<String> {
        val cur = load(ctx).toMutableSet()
        if (id in cur) cur.remove(id) else cur.add(id)
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putStringSet(KEY, cur).apply()
        return cur
    }
}

private fun hasMediaReadPermission(ctx: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED
    } else {
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }
}

private fun scanDeviceMediaStore(ctx: Context): List<LibraryItem> {
    val videos = mutableListOf<LibraryItem>()
    val videoPairMap = HashMap<String, Pair<Uri, Long>>() // "folder/basename" -> (uri, durationMs)
    val cr = ctx.contentResolver

    // 1. Scan Device Videos
    try {
        val proj = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DATE_MODIFIED,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.RELATIVE_PATH
        )
        cr.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            proj,
            null,
            null,
            "${MediaStore.Video.Media.DATE_MODIFIED} DESC"
        )?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val nameCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
            val dateCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_MODIFIED)
            val durCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
            val pathCol = c.getColumnIndex(MediaStore.Video.Media.RELATIVE_PATH)
            var count = 0
            while (c.moveToNext() && count < 220) {
                val id = c.getLong(idCol)
                val name = c.getString(nameCol) ?: "Video_$id"
                val ts = c.getLong(dateCol) * 1000L
                val dur = c.getLong(durCol)
                val rel = if (pathCol >= 0) (c.getString(pathCol) ?: "") else ""
                val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                val baseKey = "${rel.lowercase(Locale.ROOT)}/${name.substringBeforeLast('.').lowercase(Locale.ROOT)}"
                videoPairMap[baseKey] = uri to dur
                videos.add(
                    LibraryItem(
                        id = uri.toString(),
                        title = name.substringBeforeLast('.'),
                        mediaType = "video",
                        uri = uri,
                        durationMs = dur,
                        timestampMs = ts
                    )
                )
                count++
            }
        }
    } catch (_: Throwable) {}

    // 2. Scan Device Images & Auto-Detect Vivo (IMG_*.jpg+mp4) and Xiaomi (MVIMG_*) Live Photos!
    val images = mutableListOf<LibraryItem>()
    val consumedVideoUris = HashSet<String>()
    try {
        val proj = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.DATE_MODIFIED,
            MediaStore.Images.Media.RELATIVE_PATH
        )
        cr.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            proj,
            null,
            null,
            "${MediaStore.Images.Media.DATE_MODIFIED} DESC"
        )?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val nameCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
            val dateCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_MODIFIED)
            val pathCol = c.getColumnIndex(MediaStore.Images.Media.RELATIVE_PATH)
            var count = 0
            while (c.moveToNext() && count < 220) {
                val id = c.getLong(idCol)
                val name = c.getString(nameCol) ?: "Image_$id"
                val ts = c.getLong(dateCol) * 1000L
                val rel = if (pathCol >= 0) (c.getString(pathCol) ?: "") else ""
                val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                val baseKey = "${rel.lowercase(Locale.ROOT)}/${name.substringBeforeLast('.').lowercase(Locale.ROOT)}"
                val companion = videoPairMap[baseKey]
                val isXiaomiLive = name.startsWith("MVIMG_", ignoreCase = true) ||
                    name.contains("_LIVE", ignoreCase = true) ||
                    name.contains("MotionPhoto", ignoreCase = true)
                val isLivePhoto = companion != null || isXiaomiLive
                if (companion != null) {
                    consumedVideoUris.add(companion.first.toString())
                }
                images.add(
                    LibraryItem(
                        id = uri.toString(),
                        title = name.substringBeforeLast('.'),
                        mediaType = if (isLivePhoto) "live_photo" else "image",
                        uri = uri,
                        companionVideoUri = companion?.first,
                        durationMs = companion?.second ?: 0L,
                        timestampMs = ts
                    )
                )
                count++
            }
        }
    } catch (_: Throwable) {}

    val cleanVideos = videos.filterNot { it.id in consumedVideoUris }
    return (cleanVideos + images).sortedByDescending { it.timestampMs }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VexelLibraryScreen(
    palette: VexelPalette,
    entries: List<DownloadHistoryStore.Entry>,
    onOpenSettings: () -> Unit,
    onOpenCaptionCreator: () -> Unit,
    onDeleteHistoryTimestamps: (Set<Long>) -> Unit
) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var filter by remember { mutableStateOf(LibraryFilter.ALL) }
    var gridMode by remember { mutableStateOf(true) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val selectMode = selectedIds.isNotEmpty()

    var hasPerm by remember { mutableStateOf(hasMediaReadPermission(ctx)) }
    var deviceMedia by remember { mutableStateOf<List<LibraryItem>>(emptyList()) }
    var favIds by remember { mutableStateOf(LibraryFavoritesStore.load(ctx)) }
    var scanTrigger by remember { mutableIntStateOf(0) }
    var pendingDeleteHistoryTs by remember { mutableStateOf<Set<Long>>(emptySet()) }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { res ->
        hasPerm = res.values.any { it } || hasMediaReadPermission(ctx)
        if (hasPerm) scanTrigger++
    }

    // Android 11+ (API 30+) native MediaStore system delete confirmation launcher!
    val deleteRequestLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            if (pendingDeleteHistoryTs.isNotEmpty()) {
                onDeleteHistoryTimestamps(pendingDeleteHistoryTs)
                pendingDeleteHistoryTs = emptySet()
            }
            selectedIds = emptySet()
            scanTrigger++
            Toast.makeText(ctx, "Đã xóa vĩnh viễn tệp khỏi máy!", Toast.LENGTH_SHORT).show()
        } else {
            pendingDeleteHistoryTs = emptySet()
            Toast.makeText(ctx, "Đã hủy xóa tệp.", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(Unit) {
        if (!hasPerm) {
            val req = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
            } else {
                arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
            permLauncher.launch(req)
        }
    }

    LaunchedEffect(hasPerm, scanTrigger, entries.size) {
        if (hasPerm) {
            deviceMedia = withContext(Dispatchers.IO) { scanDeviceMediaStore(ctx) }
        }
    }

    // Merge Device MediaStore items + Saved Captions from Vexel history
    val allItems = remember(deviceMedia, entries) {
        val captions = entries.filter { it.mediaType == "caption" }.map { e ->
            LibraryItem(
                id = "cap_${e.timestampMs}",
                title = e.title.orEmpty(),
                mediaType = "caption",
                timestampMs = e.timestampMs,
                historyTs = e.timestampMs
            )
        }
        val historyByUri = entries.filter { !it.savedUri.isNullOrBlank() }.associateBy { it.savedUri!! }
        val enrichedDevice = deviceMedia.map { item ->
            val h = historyByUri[item.id]
            if (h != null) item.copy(historyTs = h.timestampMs) else item
        }
        (enrichedDevice + captions).sortedByDescending { it.timestampMs }
    }

    val filtered = remember(allItems, filter, favIds) {
        when (filter) {
            LibraryFilter.ALL -> allItems
            LibraryFilter.VIDEO -> allItems.filter { it.mediaType == "video" }
            LibraryFilter.IMAGE -> allItems.filter { it.mediaType == "image" }
            LibraryFilter.MOTION -> allItems.filter { it.mediaType == "live_photo" }
            LibraryFilter.CAPTION -> allItems.filter { it.mediaType == "caption" }
            LibraryFilter.FAVORITE -> allItems.filter { it.id in favIds }
        }
    }

    fun openLibraryItem(item: LibraryItem) {
        if (item.mediaType == "caption") {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Vexel Caption", item.title))
            Toast.makeText(ctx, "Đã sao chép caption!", Toast.LENGTH_SHORT).show()
            return
        }
        val uri = item.uri ?: return
        val mime = when (item.mediaType) {
            "video" -> "video/*"
            else -> "image/*"
        }
        try {
            val itn = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(itn)
        } catch (_: Throwable) {
            Toast.makeText(ctx, "Không mở được tệp này trong Album", Toast.LENGTH_SHORT).show()
        }
    }

    fun deleteSelectedRealFiles() {
        val targets = filtered.filter { it.id in selectedIds }
        if (targets.isEmpty()) return

        val urisToDelete = mutableListOf<Uri>()
        val capHistoryTs = mutableSetOf<Long>()
        val mediaHistoryTs = mutableSetOf<Long>()

        targets.forEach { item ->
            if (item.mediaType == "caption") {
                item.historyTs?.let { capHistoryTs.add(it) }
            } else {
                item.uri?.let { urisToDelete.add(it) }
                // Also delete companion .mp4 for Vivo Live Photos!
                item.companionVideoUri?.let { urisToDelete.add(it) }
                item.historyTs?.let { mediaHistoryTs.add(it) }
            }
        }

        // Delete captions immediately from Vexel store
        if (capHistoryTs.isNotEmpty()) {
            onDeleteHistoryTimestamps(capHistoryTs)
        }

        if (urisToDelete.isEmpty()) {
            selectedIds = emptySet()
            Toast.makeText(ctx, "Đã xóa ${capHistoryTs.size} caption!", Toast.LENGTH_SHORT).show()
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                pendingDeleteHistoryTs = mediaHistoryTs
                val pi = MediaStore.createDeleteRequest(ctx.contentResolver, urisToDelete)
                deleteRequestLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
            } catch (t: Throwable) {
                Toast.makeText(ctx, "Không thể yêu cầu xóa tệp: ${t.message}", Toast.LENGTH_SHORT).show()
            }
        } else {
            scope.launch(Dispatchers.IO) {
                var delOk = 0
                urisToDelete.forEach { u ->
                    try {
                        if (ctx.contentResolver.delete(u, null, null) > 0) delOk++
                    } catch (_: Throwable) {}
                }
                if (mediaHistoryTs.isNotEmpty()) onDeleteHistoryTimestamps(mediaHistoryTs)
                withContext(Dispatchers.Main) {
                    selectedIds = emptySet()
                    scanTrigger++
                    Toast.makeText(ctx, "Đã xóa $delOk tệp khỏi máy!", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val useGrid = gridMode && filter != LibraryFilter.CAPTION

    LazyVerticalGrid(
        columns = GridCells.Fixed(if (useGrid) 3 else 1),
        modifier = Modifier
            .fillMaxSize()
            .background(palette.canvas)
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 126.dp),
        verticalArrangement = Arrangement.spacedBy(if (useGrid) 6.dp else 10.dp),
        horizontalArrangement = Arrangement.spacedBy(if (useGrid) 6.dp else 0.dp)
    ) {
        // HEADER: Title + Grid/List toggle + Top-Right Settings Gear
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Thư viện",
                    color = palette.label,
                    fontSize = 25.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(palette.secondaryFill)
                        .bouncyClick { gridMode = !gridMode },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (gridMode) Icons.Rounded.ViewAgenda else Icons.Rounded.GridView,
                        contentDescription = "Đổi kiểu xem",
                        tint = palette.label,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(palette.secondaryFill)
                        .bouncyClick(onClick = onOpenSettings),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Settings, contentDescription = "Cài đặt", tint = palette.label, modifier = Modifier.size(20.dp))
                }
            }
        }

        // 6 FILTER CHIPS: Tất cả • Video • Ảnh • Ảnh động • Caption • Yêu thích
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LibraryFilter.entries.forEach { f ->
                    val sel = filter == f
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (sel) palette.accent else palette.secondaryFill)
                            .bouncyClick {
                                filter = f
                                selectedIds = emptySet()
                            }
                            .padding(horizontal = 13.dp, vertical = 8.dp)
                    ) {
                        Text(
                            f.label,
                            color = if (sel) palette.onAccent else palette.label,
                            fontSize = 13.sp,
                            fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
            }
        }

        // Permission banner if MediaStore permission not granted yet
        if (!hasPerm && filter != LibraryFilter.CAPTION) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.card)
                        .vexelGlitchBorder(isDark = palette.isDark, cornerRadius = 16.dp)
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("Cấp quyền đọc Ảnh & Video trên máy", color = palette.label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Cho phép Vexel hiển thị toàn bộ ảnh, video và Ảnh động có sẵn trong máy và hỗ trợ xóa trực tiếp.",
                        color = palette.secondaryLabel,
                        fontSize = 12.5.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                    Spacer(Modifier.height(12.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.accent)
                            .bouncyClick {
                                val req = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
                                } else {
                                    arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
                                }
                                permLauncher.launch(req)
                            }
                            .padding(horizontal = 18.dp, vertical = 10.dp)
                    ) {
                        Text("Cấp quyền ngay", color = palette.onAccent, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Quick "+ Tạo caption" row when viewing Caption filter
        if (filter == LibraryFilter.CAPTION) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.card)
                        .bouncyClick(onClick = onOpenCaptionCreator)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("Tạo caption mới", color = palette.label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text("+ Tạo", color = palette.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Multi-select bar with REAL system file delete!
        if (selectMode) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.card)
                        .vexelGlitchBorder(isDark = palette.isDark, cornerRadius = 14.dp)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "Đã chọn ${selectedIds.size}/${filtered.size}",
                        color = palette.label,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.secondaryFill)
                            .bouncyClick {
                                selectedIds = if (selectedIds.size == filtered.size) emptySet()
                                else filtered.map { it.id }.toSet()
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            if (selectedIds.size == filtered.size) "Bỏ chọn" else "Chọn tất cả",
                            color = palette.label,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFF3B30).copy(alpha = 0.16f))
                            .bouncyClick { deleteSelectedRealFiles() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Xóa khỏi máy", tint = Color(0xFFFF3B30), modifier = Modifier.size(18.dp))
                    }
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(palette.secondaryFill)
                            .bouncyClick { selectedIds = emptySet() },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("✕", color = palette.label, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp, horizontal = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        when (filter) {
                            LibraryFilter.FAVORITE -> "Chưa có mục yêu thích nào"
                            LibraryFilter.CAPTION -> "Chưa có caption nào được lưu"
                            LibraryFilter.MOTION -> "Chưa có Ảnh động nào trên máy"
                            LibraryFilter.IMAGE -> "Chưa có hình ảnh nào"
                            LibraryFilter.VIDEO -> "Chưa có video nào"
                            LibraryFilter.ALL -> "Thư viện đang trống"
                        },
                        color = palette.label,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Giữ nhấn vào bất kỳ ảnh hoặc video nào để chọn nhiều và xóa trực tiếp khỏi máy.",
                        color = palette.secondaryLabel,
                        fontSize = 12.5.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
        } else if (useGrid) {
            items(filtered, key = { it.id }) { item ->
                val isSelected = item.id in selectedIds
                val isFav = item.id in favIds
                val isCaption = item.mediaType == "caption"
                Box(
                    modifier = Modifier
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.card)
                        .then(if (isSelected) Modifier.vexelGlitchBorder(palette.isDark, 12.dp, 2.dp) else Modifier)
                        .combinedClickable(
                            onClick = {
                                if (selectMode) {
                                    selectedIds = if (isSelected) selectedIds - item.id else selectedIds + item.id
                                } else {
                                    openLibraryItem(item)
                                }
                            },
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                selectedIds = if (isSelected) selectedIds - item.id else selectedIds + item.id
                            }
                        )
                ) {
                    if (isCaption) {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(8.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, null, tint = palette.accent, modifier = Modifier.size(18.dp))
                            Text(item.title, color = palette.label, fontSize = 11.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                        }
                    } else {
                        AsyncImage(
                            model = item.uri,
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    // LIVE badge for Motion Photos (top-left)
                    if (item.mediaType == "live_photo") {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(5.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color.Black.copy(alpha = 0.65f))
                                .padding(horizontal = 5.dp, vertical = 2.dp)
                        ) {
                            Text("LIVE", color = Color.White, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    // Duration badge for Videos (bottom-right)
                    if (item.mediaType == "video" && item.durationMs > 0L) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(5.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color.Black.copy(alpha = 0.65f))
                                .padding(horizontal = 5.dp, vertical = 2.dp)
                        ) {
                            Text(item.formattedDuration(), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                        }
                    }

                    // Favorite heart (top-right when not selecting) or Selection check
                    if (selectMode) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(6.dp)
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(if (isSelected) palette.accent else Color.Black.copy(alpha = 0.45f))
                                .border(1.5.dp, Color.White, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) Text("✓", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(4.dp)
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = if (isFav) 0.55f else 0.28f))
                                .bouncyClick {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    favIds = LibraryFavoritesStore.toggle(ctx, item.id)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                contentDescription = "Yêu thích",
                                tint = if (isFav) Color(0xFFFF3B30) else Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
        } else {
            items(filtered, key = { it.id }) { item ->
                val isSelected = item.id in selectedIds
                val isFav = item.id in favIds
                val isCaption = item.mediaType == "caption"
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (isSelected) palette.accent.copy(alpha = 0.14f) else palette.card)
                        .then(if (isSelected) Modifier.vexelGlitchBorder(palette.isDark, 16.dp, 1.5.dp) else Modifier)
                        .combinedClickable(
                            onClick = {
                                if (selectMode) {
                                    selectedIds = if (isSelected) selectedIds - item.id else selectedIds + item.id
                                } else {
                                    openLibraryItem(item)
                                }
                            },
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                selectedIds = if (isSelected) selectedIds - item.id else selectedIds + item.id
                            }
                        )
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (selectMode) {
                        Box(
                            modifier = Modifier
                                .padding(end = 10.dp)
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(if (isSelected) palette.accent else palette.secondaryFill)
                                .border(1.5.dp, if (isSelected) palette.accent else palette.secondaryLabel, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) Text("✓", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Box(
                        modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(palette.secondaryFill),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isCaption) {
                            Icon(Icons.Rounded.AutoAwesome, null, tint = palette.accent, modifier = Modifier.size(22.dp))
                        } else {
                            AsyncImage(model = item.uri, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            item.title.ifBlank { "Nội dung Vexel" },
                            color = palette.label,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = if (isCaption) 2 else 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(2.dp))
                        val tag = when (item.mediaType) {
                            "live_photo" -> "Ảnh động"
                            "image" -> "Hình ảnh"
                            "caption" -> "Caption • Chạm để chép"
                            else -> "Video ${if (item.durationMs > 0L) "• ${item.formattedDuration()}" else ""}"
                        }
                        Text("$tag • ${item.formattedTime()}", color = palette.secondaryLabel, fontSize = 12.sp)
                    }
                    if (!selectMode) {
                        Box(
                            modifier = Modifier.size(36.dp).clip(CircleShape).bouncyClick {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                favIds = LibraryFavoritesStore.toggle(ctx, item.id)
                            },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                contentDescription = "Yêu thích",
                                tint = if (isFav) Color(0xFFFF3B30) else palette.secondaryLabel,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

