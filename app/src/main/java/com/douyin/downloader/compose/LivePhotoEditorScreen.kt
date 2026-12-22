@file:kotlin.OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.douyin.downloader.compose

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import com.douyin.downloader.compose.VexelText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import com.douyin.downloader.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt

private enum class EditorTool(val label: String, @DrawableRes val iconRes: Int) {
    DURATION("Độ dài", R.drawable.ic_ed_trim),
    SPEED("Tốc độ", R.drawable.ic_ed_speed),
    DELETE("Xóa", R.drawable.ic_ed_delete),
    CROP("Cắt xén", R.drawable.ic_ed_crop),
    VOLUME("Âm lượng", R.drawable.ic_ed_volume),
    FRAME("Khung", R.drawable.ic_ed_frame)
}

/** Per-video edit state preserved across Batch switching AND Undo/Redo! */
private data class VideoEditState(
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = 5000L,
    val coverMs: Long = 0L,
    val speed: Float = 1f,
    val rotationDeg: Float = 0f,
    val flipH: Boolean = false,
    val volume: Float = 1f,
    val muted: Boolean = false,
    val aspectRatio: String = "Gốc",
    val frameIsWhite: Boolean = false // false = Đen (#000000), true = Trắng (#FFFFFF)
)

@OptIn(UnstableApi::class)
@Composable
fun LivePhotoEditorScreen(
    palette: VexelPalette,
    initialVideoPath: String?,
    isPeerTab: Boolean = false,
    onHasVideoChange: (Boolean) -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onExportedMotionPhoto: () -> Unit = {},
    onBack: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    val initialUri = remember(initialVideoPath) {
        initialVideoPath?.takeIf { File(it).exists() }?.let { Uri.fromFile(File(it)) }
    }
    var selectedUris by remember { mutableStateOf(listOfNotNull(initialUri)) }
    var activeIndex by remember { mutableIntStateOf(0) }
    val activeUri = selectedUris.getOrNull(activeIndex)

    LaunchedEffect(activeUri != null) { onHasVideoChange(activeUri != null) }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { onHasVideoChange(false) }
    }
    BackHandler {
        if (isPeerTab && activeUri != null) {
            selectedUris = emptyList()
            activeIndex = 0
        } else {
            onBack()
        }
    }

    // Independent per-video saved states for Batch editing!
    val perVideoStates = remember { mutableStateMapOf<Uri, VideoEditState>() }
    val batchThumbs = remember { mutableStateMapOf<Uri, Bitmap>() }

    var editState by remember { mutableStateOf(VideoEditState()) }
    var undoStack by remember { mutableStateOf<List<VideoEditState>>(emptyList()) }
    var redoStack by remember { mutableStateOf<List<VideoEditState>>(emptyList()) }

    fun pushEdit(next: VideoEditState) {
        if (next == editState) return
        undoStack = (undoStack + editState).takeLast(30)
        redoStack = emptyList()
        editState = next
        activeUri?.let { perVideoStates[it] = next }
    }

    var activeTool by remember { mutableStateOf(EditorTool.DURATION) }
    var durationMs by remember { mutableLongStateOf(15000L) }
    var playheadMs by remember { mutableLongStateOf(0L) }
    var isPlaying by remember { mutableStateOf(false) }
    var exportStatus by remember { mutableStateOf<String?>(null) }
    var isExporting by remember { mutableStateOf(false) }
    var exportProgress by remember { mutableFloatStateOf(0f) }
    var showExportSettings by remember { mutableStateOf(false) }
    var showCoverPicker by remember { mutableStateOf(false) }
    var showLiveCaptureSheet by remember { mutableStateOf(false) }
    var exportCfg by remember { mutableStateOf(ExportConfig(liveFormat = AppExtraPrefs.load(ctx).defaultLiveFormat)) }

    var filmstripFrames by remember { mutableStateOf<List<Bitmap>>(emptyList()) }

    val pickSingle = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            selectedUris = listOf(uri)
            activeIndex = 0
            editState = VideoEditState()
            undoStack = emptyList(); redoStack = emptyList()
            playheadMs = 0L
        }
    }
    val pickBatch = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(12)) { uris ->
        if (uris.isNotEmpty()) {
            val merged = (selectedUris + uris).distinct()
            selectedUris = merged
            activeIndex = 0
            editState = perVideoStates[merged.first()] ?: VideoEditState()
            undoStack = emptyList(); redoStack = emptyList()
            playheadMs = 0L
        }
    }

    // Extract thumbnails for batch strip
    LaunchedEffect(selectedUris) {
        withContext(Dispatchers.IO) {
            selectedUris.forEach { u ->
                if (batchThumbs[u] == null) {
                    val mmr = MediaMetadataRetriever()
                    try {
                        mmr.setDataSource(ctx, u)
                        val bmp = mmr.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        if (bmp != null) {
                            val sc = Bitmap.createScaledBitmap(bmp, 96, 96, true)
                            if (sc != bmp) bmp.recycle()
                            withContext(Dispatchers.Main) { batchThumbs[u] = sc }
                        }
                    } catch (_: Throwable) {
                    } finally { try { mmr.release() } catch (_: Throwable) {} }
                }
            }
        }
    }

    // Extract filmstrip frames & restore saved state when switching active video
    LaunchedEffect(activeUri) {
        val u = activeUri ?: run {
            filmstripFrames = emptyList()
            return@LaunchedEffect
        }
        val (dur, frames) = withContext(Dispatchers.IO) {
            val list = mutableListOf<Bitmap>()
            var total = 15000L
            val mmr = MediaMetadataRetriever()
            try {
                mmr.setDataSource(ctx, u)
                total = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.coerceAtLeast(1000L) ?: 15000L
                val count = 8
                for (i in 0 until count) {
                    val tUs = (total * 1000L * i) / count
                    val bmp = mmr.getFrameAtTime(tUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    if (bmp != null) {
                        val scaled = Bitmap.createScaledBitmap(bmp, 96, 128, true)
                        if (scaled != bmp) bmp.recycle()
                        list.add(scaled)
                    }
                }
            } catch (_: Throwable) {
            } finally { try { mmr.release() } catch (_: Throwable) {} }
            total to list
        }
        durationMs = dur
        filmstripFrames = frames
        val saved = perVideoStates[u]
        editState = saved ?: VideoEditState(trimStartMs = 0L, trimEndMs = minOf(dur, 5000L))
        perVideoStates[u] = editState
        playheadMs = editState.trimStartMs
        undoStack = emptyList(); redoStack = emptyList()
    }

    val exoPlayer = remember(activeUri) {
        if (activeUri == null) null else ExoPlayer.Builder(ctx).build().apply {
            setMediaItem(MediaItem.fromUri(activeUri))
            repeatMode = Player.REPEAT_MODE_ONE
            prepare()
            playWhenReady = false
        }
    }
    DisposableEffect(exoPlayer) { onDispose { exoPlayer?.release() } }

    LaunchedEffect(exoPlayer, isPlaying, editState.trimStartMs, editState.trimEndMs) {
        while (exoPlayer != null && isPlaying) {
            val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
            if (pos >= editState.trimEndMs) {
                exoPlayer.seekTo(editState.trimStartMs)
                playheadMs = editState.trimStartMs
            } else {
                playheadMs = pos
            }
            delay(45)
        }
    }

    LaunchedEffect(exoPlayer, editState.speed, editState.volume, editState.muted) {
        exoPlayer?.playbackParameters = PlaybackParameters(editState.speed.coerceIn(0.25f, 4f))
        exoPlayer?.volume = if (editState.muted) 0f else editState.volume
    }

    // Effective output duration accounting for speed! (2.0x halves duration, 0.5x doubles it!)
    val rawSpanMs = (editState.trimEndMs - editState.trimStartMs).coerceAtLeast(500L)
    val effectiveDurationMs = (rawSpanMs / editState.speed.coerceIn(0.25f, 4f)).toLong().coerceAtLeast(300L)

    fun exportAll() {
        val targets = selectedUris
        if (targets.isEmpty()) {
            Toast.makeText(ctx, "Hãy chọn ít nhất 1 video trước", Toast.LENGTH_SHORT).show()
            return
        }
        isExporting = true
        exportProgress = 0.05f
        exportStatus = "Đang xuất ${targets.size} Ảnh động..."
        scope.launch(Dispatchers.IO) {
            var okCount = 0
            targets.forEachIndexed { idx, uri ->
                val st = perVideoStates[uri] ?: editState
                val ok = exportSingleLivePhoto(ctx, uri, st, exportCfg) { stepPct, stepLabel ->
                    val totalPct = ((idx + stepPct) / targets.size.coerceAtLeast(1).toFloat()).coerceIn(0.02f, 0.99f)
                    scope.launch(Dispatchers.Main) {
                        exportProgress = totalPct
                        exportStatus = "Ảnh động ${idx + 1}/${targets.size}: $stepLabel (${(totalPct * 100).toInt()}%)"
                    }
                }
                if (ok) {
                    okCount++
                    com.douyin.downloader.DownloadHistoryStore.record(
                        ctx = ctx,
                        id = "mp_${System.currentTimeMillis() % 100000}",
                        url = "",
                        title = "Ảnh động ${idx + 1} (${if (exportCfg.liveFormat == 1) "Xiaomi" else "Vivo"})",
                        author = "Vexel Studio",
                        cover = "",
                        type = "live_photo",
                        uri = uri.toString()
                    )
                }
            }
            withContext(Dispatchers.Main) {
                isExporting = false
                exportProgress = if (okCount > 0) 1f else 0f
                exportStatus = if (okCount > 0) "Đã xuất thành công $okCount/${targets.size} Ảnh động vào DCIM/Camera!" else "Xuất thất bại — thử lại với video MP4 chuẩn."
                if (okCount > 0) onExportedMotionPhoto()
                Toast.makeText(ctx, exportStatus, Toast.LENGTH_LONG).show()
            }
        }
    }

    val previewRatio: Float? = when (editState.aspectRatio) {
        "9:16" -> 9f / 16f
        "3:4" -> 3f / 4f
        "1:1" -> 1f
        "16:9" -> 16f / 9f
        else -> null
    }
    val frameBgCol = if (editState.aspectRatio == "Gốc") Color.Transparent else if (editState.frameIsWhite) Color.White else Color.Black

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.canvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(bottom = if (isPeerTab && activeUri == null) 88.dp else 0.dp)
    ) {
        // TOP BAR
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!isPeerTab || activeUri != null) {
                Box(
                    modifier = Modifier.size(38.dp).clip(CircleShape).background(palette.secondaryFill).bouncyClick {
                        if (isPeerTab && activeUri != null) {
                            selectedUris = emptyList()
                            activeIndex = 0
                        } else {
                            onBack()
                        }
                    },
                    contentAlignment = Alignment.Center
                ) {
                    Text("✕", color = palette.label, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                Text("Ảnh động", color = palette.label, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(palette.secondaryFill).bouncyClick { showExportSettings = true }.padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                val fmtTag = if (exportCfg.liveFormat == 1) "Xiaomi" else "Vivo"
                val qTag = if (exportCfg.originalQuality) "Gốc" else exportCfg.resolution
                Text("$fmtTag, $qTag", color = palette.label, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
            if (activeUri != null) {
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(palette.accent).bouncyClick { if (!isExporting) exportAll() }.padding(horizontal = 20.dp, vertical = 9.dp)
                ) {
                    Text(if (isExporting) "Đang xuất..." else "Xuất", color = palette.onAccent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            } else if (isPeerTab) {
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier.size(38.dp).clip(CircleShape).background(palette.secondaryFill).bouncyClick(onClick = onOpenSettings),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(androidx.compose.material.icons.Icons.Rounded.Settings, contentDescription = "Cài đặt", tint = palette.label, modifier = Modifier.size(20.dp))
                }
            }
        }

        // BATCH VIDEO THUMBNAIL SWITCHER STRIP (when 2+ videos selected!)
        if (selectedUris.size > 1) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                selectedUris.forEachIndexed { idx, uri ->
                    val sel = idx == activeIndex
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.secondaryFill)
                            .border(if (sel) 2.5.dp else 0.7.dp, if (sel) Color(0xFF0A84FF) else palette.border, RoundedCornerShape(10.dp))
                            .bouncyClick {
                                activeUri?.let { perVideoStates[it] = editState }
                                activeIndex = idx
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        val tb = batchThumbs[uri]
                        if (tb != null) {
                            Image(tb.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        } else {
                            Text("${idx + 1}", color = palette.label, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // VIDEO PREVIEW WITH LIVE ROTATION, FLIP, ASPECT RATIO & BLACK/WHITE FRAME!
        Box(
            modifier = Modifier.fillMaxWidth().weight(1f).padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            if (exoPlayer != null) {
                Box(
                    modifier = Modifier
                        .then(if (previewRatio != null) Modifier.aspectRatio(previewRatio) else Modifier.fillMaxSize())
                        .clip(RoundedCornerShape(14.dp))
                        .background(frameBgCol)
                        .padding(if (previewRatio != null) 6.dp else 0.dp),
                    contentAlignment = Alignment.Center
                ) {
                    AndroidView(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(10.dp))
                            .graphicsLayer {
                                rotationZ = editState.rotationDeg
                                scaleX = if (editState.flipH) -1f else 1f
                            },
                        factory = { c ->
                            PlayerView(c).apply {
                                player = exoPlayer
                                useController = false
                                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                                layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                            }
                        },
                        update = { it.player = exoPlayer }
                    )
                }
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(20.dp)) {
                    Icon(painterResource(R.drawable.ic_ed_livephoto), null, tint = palette.label, modifier = Modifier.size(48.dp))
                    Spacer(Modifier.height(12.dp))
                    Text("Chuyển đổi video thành Ảnh động", color = palette.label, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text("Chọn 1 hoặc nhiều video để cắt, chỉnh tốc độ, khung & xuất Ảnh động", color = palette.secondaryLabel, fontSize = 12.5.sp)
                    Spacer(Modifier.height(18.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(palette.accent).bouncyClick {
                                pickSingle.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                            }.padding(horizontal = 20.dp, vertical = 12.dp)
                        ) { Text("Chọn 1 Video", color = palette.onAccent, fontWeight = FontWeight.Bold, fontSize = 13.5.sp) }
                        Box(
                            modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(palette.secondaryFill).bouncyClick {
                                pickBatch.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                            }.padding(horizontal = 20.dp, vertical = 12.dp)
                        ) { Text("Chọn Hàng Loạt", color = palette.label, fontWeight = FontWeight.Bold, fontSize = 13.5.sp) }
                    }
                }
            }
        }

        if (isExporting) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp)) {
                androidx.compose.material3.LinearProgressIndicator(
                    progress = { exportProgress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(999.dp)),
                    color = palette.accent,
                    trackColor = palette.secondaryFill
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    exportStatus ?: "Đang xuất Ảnh động... ${(exportProgress * 100).toInt()}%",
                    color = palette.accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "Lưu ý: Nếu bạn đăng Ảnh động lên TikTok, TikTok sẽ chỉ nhận 4s và Ảnh động có tỉ lệ khung hình 9:16.",
                    color = palette.secondaryLabel,
                    fontSize = 11.5.sp
                )
            }
        } else if (exportStatus != null) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp)) {
                Text(exportStatus!!, color = palette.secondaryLabel, fontSize = 12.sp)
                Text(
                    "Lưu ý: Nếu bạn đăng Ảnh động lên TikTok, TikTok sẽ chỉ nhận 4s và Ảnh động có tỉ lệ khung hình 9:16.",
                    color = palette.secondaryLabel.copy(alpha = 0.85f),
                    fontSize = 11.5.sp
                )
            }
        }

        // ONLY show timeline, playback controls, duration chips & tool cards AFTER a video is chosen!
        if (activeUri != null) {
        // VIVO CONTROL ROW: Real Undo / Redo  |  Crisp Vector Play/Pause + Time  |  Ảnh động Capture + Cover
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painterResource(R.drawable.ic_ed_undo),
                contentDescription = "Hoàn tác",
                tint = if (undoStack.isNotEmpty()) palette.label else palette.secondaryLabel.copy(alpha = 0.35f),
                modifier = Modifier.size(22.dp).bouncyClick {
                    if (undoStack.isNotEmpty()) {
                        val prev = undoStack.last()
                        redoStack = redoStack + editState
                        undoStack = undoStack.dropLast(1)
                        editState = prev
                        activeUri?.let { perVideoStates[it] = prev }
                    }
                }
            )
            Spacer(Modifier.width(18.dp))
            Icon(
                painterResource(R.drawable.ic_ed_redo),
                contentDescription = "Làm lại",
                tint = if (redoStack.isNotEmpty()) palette.label else palette.secondaryLabel.copy(alpha = 0.35f),
                modifier = Modifier.size(22.dp).bouncyClick {
                    if (redoStack.isNotEmpty()) {
                        val next = redoStack.last()
                        undoStack = undoStack + editState
                        redoStack = redoStack.dropLast(1)
                        editState = next
                        activeUri?.let { perVideoStates[it] = next }
                    }
                }
            )
            Spacer(Modifier.weight(1f))
            // Crisp Vector Play/Pause pill
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.card)
                    .border(0.8.dp, palette.border, RoundedCornerShape(999.dp))
                    .bouncyClick {
                        if (exoPlayer != null) {
                            if (isPlaying) {
                                exoPlayer.pause(); isPlaying = false
                            } else {
                                exoPlayer.seekTo(playheadMs)
                                exoPlayer.play(); isPlaying = true
                            }
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = "Phát",
                    tint = palette.label,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text("${formatMs(playheadMs)} / ${formatMs(effectiveDurationMs)}", color = palette.label, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.weight(1f))
            // Ảnh động capture / clip & frame picker button!
            Icon(
                painterResource(R.drawable.ic_ed_livephoto),
                contentDescription = "Chụp Ảnh động",
                tint = palette.label,
                modifier = Modifier.size(22.dp).bouncyClick { showLiveCaptureSheet = true }
            )
            Spacer(Modifier.width(16.dp))
            Icon(
                painterResource(R.drawable.ic_ed_fit),
                contentDescription = "Chọn ảnh bìa",
                tint = palette.label,
                modifier = Modifier.size(22.dp).bouncyClick { showCoverPicker = true }
            )
        }

        // REAL VIVO FILMSTRIP WITH INDEPENDENT LEFT/RIGHT TRIM HANDLES + INDEPENDENT WHITE PLAYHEAD!
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(44.dp).bouncyClick { pushEdit(editState.copy(muted = !editState.muted)) }) {
                Icon(painterResource(if (editState.muted) R.drawable.ic_ed_audio_off else R.drawable.ic_ed_audio_on), "Âm gốc", tint = palette.label, modifier = Modifier.size(20.dp))
                Text("Âm gốc", color = palette.secondaryLabel, fontSize = 10.sp)
            }
            Spacer(Modifier.width(4.dp))
            // Cover thumbnail square WITH centered '+' overlay -> opens Cover Frame Picker!
            Box(
                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).background(palette.secondaryFill).bouncyClick { showCoverPicker = true },
                contentAlignment = Alignment.Center
            ) {
                if (filmstripFrames.isNotEmpty()) {
                    val coverIdx = ((editState.coverMs.toFloat() / durationMs.coerceAtLeast(1L)) * (filmstripFrames.size - 1)).roundToInt().coerceIn(0, filmstripFrames.lastIndex)
                    Image(filmstripFrames[coverIdx].asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
                Box(Modifier.size(20.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Add, contentDescription = "Ảnh bìa", tint = Color.White, modifier = Modifier.size(14.dp))
                }
            }
            Spacer(Modifier.width(8.dp))

            VivoFilmstripTrack(
                palette = palette,
                frames = filmstripFrames,
                durationMs = durationMs,
                trimStartMs = editState.trimStartMs,
                trimEndMs = editState.trimEndMs,
                effectiveDurationMs = effectiveDurationMs,
                playheadMs = playheadMs,
                onTrimStartChange = { s ->
                    val clamped = s.coerceIn(0L, (editState.trimEndMs - 500L).coerceAtLeast(0L))
                    pushEdit(editState.copy(trimStartMs = clamped))
                    playheadMs = clamped
                    exoPlayer?.seekTo(clamped)
                },
                onTrimEndChange = { e ->
                    val clamped = e.coerceIn((editState.trimStartMs + 500L).coerceAtMost(durationMs), durationMs)
                    pushEdit(editState.copy(trimEndMs = clamped))
                    exoPlayer?.seekTo(clamped)
                },
                onPlayheadChange = { ms ->
                    val clamped = ms.coerceIn(editState.trimStartMs, editState.trimEndMs)
                    playheadMs = clamped
                    exoPlayer?.seekTo(clamped)
                },
                modifier = Modifier.weight(1f)
            )

            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier.size(34.dp).clip(CircleShape).background(palette.secondaryFill).bouncyClick {
                    pickBatch.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                },
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Rounded.Add, contentDescription = "Thêm video", tint = palette.label, modifier = Modifier.size(18.dp)) }
        }

        // ACTIVE TOOL SUB-BAR
        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
            AnimatedContent(targetState = activeTool, label = "vivoSubBar") { tool ->
                when (tool) {
                    EditorTool.DURATION -> Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(5 to "5s", 15 to "15s", 30 to "30s", 60 to "60s", 0 to "Toàn bộ").forEach { (sec, label) ->
                            val curSec = (rawSpanMs / 1000L).toInt()
                            val sel = if (sec == 0) (editState.trimStartMs == 0L && editState.trimEndMs >= durationMs - 200L) else curSec == sec
                            Box(
                                modifier = Modifier.weight(1f).height(34.dp).clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) palette.accent else palette.secondaryFill)
                                    .bouncyClick {
                                        if (sec == 0) {
                                            pushEdit(editState.copy(trimStartMs = 0L, trimEndMs = durationMs))
                                        } else {
                                            val end = (editState.trimStartMs + sec * 1000L).coerceAtMost(durationMs)
                                            pushEdit(editState.copy(trimEndMs = end))
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) { Text(label, color = if (sel) palette.onAccent else palette.label, fontSize = 12.sp, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal) }
                        }
                    }

                    EditorTool.SPEED -> Column(modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("Tốc độ: ${String.format("%.2fx", editState.speed)}", color = palette.label, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text("Thời lượng sau chỉnh: ${String.format("%.1fs", effectiveDurationMs / 1000f)}", color = palette.accent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                        OriginOsSlider(
                            value = editState.speed,
                            valueRange = 0.25f..3.0f,
                            isDark = palette.isDark,
                            onValueChange = { pushEdit(editState.copy(speed = (it * 20f).roundToInt() / 20f)) }
                        )
                    }

                    EditorTool.CROP -> Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        DegreeRulerCanvas(
                            degrees = editState.rotationDeg,
                            palette = palette,
                            onDegreesChange = { pushEdit(editState.copy(rotationDeg = it)) },
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(10.dp))
                        Box(
                            modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(if (editState.flipH) palette.accent else palette.secondaryFill)
                                .bouncyClick { pushEdit(editState.copy(flipH = !editState.flipH)) }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) { Text("Lật", color = if (editState.flipH) palette.onAccent else palette.label, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                    }

                    EditorTool.VOLUME -> Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Âm lượng", color = palette.secondaryLabel, fontSize = 12.5.sp)
                        Spacer(Modifier.width(10.dp))
                        OriginOsSlider(
                            value = if (editState.muted) 0f else editState.volume,
                            valueRange = 0f..1f,
                            isDark = palette.isDark,
                            onValueChange = { pushEdit(editState.copy(volume = it, muted = it <= 0.01f)) },
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("${((if (editState.muted) 0f else editState.volume) * 100).toInt()}%", color = palette.label, fontSize = 12.5.sp)
                    }

                    // KHUNG: Aspect Ratios (Gốc / 9:16 / 3:4 / 1:1 / 16:9) + 2 Circular Color Swatches (Đen & Trắng)!
                    EditorTool.FRAME -> Column(modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            val ratios = listOf(
                                "Gốc" to R.drawable.ic_ratio_orig,
                                "9:16" to R.drawable.ic_ratio_9v16,
                                "3:4" to R.drawable.ic_ratio_3v4,
                                "1:1" to R.drawable.ic_ratio_1v1,
                                "16:9" to R.drawable.ic_ratio_16v9
                            )
                            ratios.forEach { (r, ic) ->
                                val sel = editState.aspectRatio == r
                                Row(
                                    modifier = Modifier.weight(1f).height(32.dp).clip(RoundedCornerShape(999.dp))
                                        .background(if (sel) palette.accent else palette.secondaryFill)
                                        .bouncyClick { pushEdit(editState.copy(aspectRatio = r)) },
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(painterResource(ic), null, tint = if (sel) palette.onAccent else palette.label, modifier = Modifier.size(13.dp))
                                    Spacer(Modifier.width(3.dp))
                                    Text(r, color = if (sel) palette.onAccent else palette.label, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                            Text("Màu khung:", color = palette.secondaryLabel, fontSize = 12.sp)
                            Spacer(Modifier.width(12.dp))
                            // Black circle swatch
                            Box(
                                modifier = Modifier.size(28.dp).clip(CircleShape).background(Color.Black)
                                    .border(if (!editState.frameIsWhite) 2.5.dp else 1.dp, if (!editState.frameIsWhite) Color(0xFF0A84FF) else palette.border, CircleShape)
                                    .bouncyClick { pushEdit(editState.copy(frameIsWhite = false)) }
                            )
                            Spacer(Modifier.width(14.dp))
                            // White circle swatch
                            Box(
                                modifier = Modifier.size(28.dp).clip(CircleShape).background(Color.White)
                                    .border(if (editState.frameIsWhite) 2.5.dp else 1.dp, if (editState.frameIsWhite) Color(0xFF0A84FF) else palette.border, CircleShape)
                                    .bouncyClick { pushEdit(editState.copy(frameIsWhite = true)) }
                            )
                        }
                    }

                    EditorTool.DELETE -> Box(
                        modifier = Modifier.fillMaxWidth().height(34.dp).clip(RoundedCornerShape(999.dp)).background(palette.secondaryFill).bouncyClick {
                            if (selectedUris.isNotEmpty()) {
                                val next = selectedUris.toMutableList().apply { removeAt(activeIndex) }
                                selectedUris = next
                                activeIndex = activeIndex.coerceAtMost((next.size - 1).coerceAtLeast(0))
                                isPlaying = false
                            }
                        },
                        contentAlignment = Alignment.Center
                    ) { Text("Xóa video hiện tại khỏi danh sách chỉnh sửa", color = palette.label, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold) }
                }
            }
        }

        // ORIGINAL VIVO TOOL CARDS ROW (6 tools, Màu sắc removed as requested!)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            EditorTool.entries.forEach { tool ->
                val sel = activeTool == tool
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.width(74.dp).height(64.dp).clip(RoundedCornerShape(12.dp))
                        .background(if (sel) palette.accent.copy(alpha = 0.16f) else palette.card)
                        .bouncyClick { activeTool = tool }
                ) {
                    Icon(painterResource(tool.iconRes), contentDescription = tool.label, tint = if (sel) palette.accent else palette.label, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.height(5.dp))
                    Text(tool.label, color = if (sel) palette.accent else palette.label, fontSize = 11.5.sp, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        } // end if (activeUri != null)
    }

    // EXPORT SETTINGS SHEET
    if (showExportSettings) {
        ExportSettingsSheet(palette = palette, config = exportCfg, onUpdate = { exportCfg = it }, onDismiss = { showExportSettings = false })
    }

    // COVER FRAME PICKER SHEET (opened from Cover '+' square or Fit icon!)
    if (showCoverPicker) {
        ModalBottomSheet(onDismissRequest = { showCoverPicker = false }, containerColor = palette.settingsCard) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
                Text("Vuốt để chọn ảnh bìa", color = palette.label, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                OriginOsSlider(
                    value = editState.coverMs.toFloat(),
                    valueRange = 0f..durationMs.coerceAtLeast(1000L).toFloat(),
                    isDark = palette.isDark,
                    onValueChange = { ms ->
                        pushEdit(editState.copy(coverMs = ms.toLong()))
                        exoPlayer?.seekTo(ms.toLong())
                    }
                )
                Text("Vị trí ảnh bìa: ${formatMs(editState.coverMs)}", color = palette.secondaryLabel, fontSize = 13.sp)
                Spacer(Modifier.height(12.dp))
                Box(
                    modifier = Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(12.dp)).background(palette.accent).bouncyClick {
                        showCoverPicker = false
                        Toast.makeText(ctx, "Đã đặt ảnh bìa tại ${formatMs(editState.coverMs)}", Toast.LENGTH_SHORT).show()
                    },
                    contentAlignment = Alignment.Center
                ) { Text("Đặt ảnh bìa", color = palette.onAccent, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
                Spacer(Modifier.height(22.dp))
            }
        }
    }

    // LIVE PHOTO CAPTURE MODAL (opened from Ảnh động icon next to Play button!)
    if (showLiveCaptureSheet) {
        var capTab by remember { mutableIntStateOf(0) } // 0 = Ảnh động, 1 = Ảnh
        ModalBottomSheet(onDismissRequest = { showLiveCaptureSheet = false }, containerColor = palette.settingsCard) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    listOf("Ảnh động", "Ảnh").forEachIndexed { idx, lbl ->
                        val sel = capTab == idx
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.bouncyClick { capTab = idx }) {
                            Text(lbl, color = if (sel) palette.label else palette.secondaryLabel, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(4.dp))
                            Box(Modifier.width(28.dp).height(2.5.dp).clip(RoundedCornerShape(99.dp)).background(if (sel) palette.label else Color.Transparent))
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    if (capTab == 0) "Trượt để chọn đoạn clip Ảnh động bạn muốn chụp" else "Trượt để chọn khung hình ảnh tĩnh bạn muốn lưu",
                    color = palette.secondaryLabel, fontSize = 12.5.sp
                )
                Spacer(Modifier.height(10.dp))
                OriginOsSlider(
                    value = editState.coverMs.toFloat(),
                    valueRange = 0f..durationMs.coerceAtLeast(1000L).toFloat(),
                    isDark = palette.isDark,
                    onValueChange = { ms ->
                        val start = ms.toLong()
                        val end = (start + 3000L).coerceAtMost(durationMs)
                        pushEdit(editState.copy(coverMs = start, trimStartMs = start, trimEndMs = end))
                        exoPlayer?.seekTo(start)
                    }
                )
                Spacer(Modifier.height(12.dp))
                Box(
                    modifier = Modifier.width(140.dp).height(42.dp).clip(RoundedCornerShape(999.dp)).background(palette.accent).bouncyClick {
                        showLiveCaptureSheet = false
                        exportAll()
                    },
                    contentAlignment = Alignment.Center
                ) { Text("Lưu", color = palette.onAccent, fontSize = 14.5.sp, fontWeight = FontWeight.Bold) }
                Spacer(Modifier.height(22.dp))
            }
        }
    }
}

/**
 * REAL VIVO FILMSTRIP WITH 3 INDEPENDENT DRAGGABLE TARGETS:
 * 1) Left Trim Handle -> adjusts trimStartMs independently
 * 2) Right Trim Handle -> adjusts trimEndMs independently
 * 3) White Playhead / Track Body -> scrubs playheadMs independently!
 */
@Composable
private fun VivoFilmstripTrack(
    palette: VexelPalette,
    frames: List<Bitmap>,
    durationMs: Long,
    trimStartMs: Long,
    trimEndMs: Long,
    effectiveDurationMs: Long,
    playheadMs: Long,
    onTrimStartChange: (Long) -> Unit,
    onTrimEndChange: (Long) -> Unit,
    onPlayheadChange: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current.density
    var trackW by remember { mutableFloatStateOf(1f) }
    val safeDur = durationMs.coerceAtLeast(1000L).toFloat()
    val startFrac = (trimStartMs / safeDur).coerceIn(0f, 0.95f)
    val endFrac = (trimEndMs / safeDur).coerceIn(startFrac + 0.05f, 1f)
    val headFrac = (playheadMs / safeDur).coerceIn(0f, 1f)

    val latestStart by rememberUpdatedState(trimStartMs)
    val latestEnd by rememberUpdatedState(trimEndMs)
    val latestOnStart by rememberUpdatedState(onTrimStartChange)
    val latestOnEnd by rememberUpdatedState(onTrimEndChange)
    val latestOnHead by rememberUpdatedState(onPlayheadChange)
    val latestHead by rememberUpdatedState(playheadMs)
    val latestSafeDur by rememberUpdatedState(safeDur)

    Column(modifier = modifier) {
        Row(modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            for (i in 0..4) {
                Text(formatMs((durationMs * i) / 4), color = palette.secondaryLabel, fontSize = 10.sp)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .onSizeChanged { trackW = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(Unit) {
                    detectTapGestures { off ->
                        val ms = ((off.x / trackW).coerceIn(0f, 1f) * latestSafeDur).toLong()
                        latestOnHead(ms)
                    }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { ch, dx ->
                        ch.consume()
                        val deltaMs = ((dx / trackW) * latestSafeDur).toLong()
                        latestOnHead(latestHead + deltaMs)
                    }
                }
        ) {
            // Thumbnails strip
            Row(
                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp))
                    .background(if (palette.isDark) Color(0xFF1F1E1C) else Color(0xFFE7E2D8))
            ) {
                if (frames.isNotEmpty()) {
                    frames.forEach { bmp ->
                        Image(bmp.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.weight(1f).fillMaxHeight())
                    }
                }
            }

            val selLeftPx = (startFrac * trackW).roundToInt()
            val selRightPx = (endFrac * trackW).roundToInt()
            val selWidthDp = (((selRightPx - selLeftPx).coerceAtLeast((36f * density).roundToInt())) / density).dp
            val handleCol = if (palette.isDark) Color.White else Color(0xFF1C1917)

            // Selected trim bracket
            Box(
                modifier = Modifier
                    .offset { IntOffset(selLeftPx, 0) }
                    .width(selWidthDp)
                    .fillMaxHeight()
                    .border(2.5.dp, handleCol, RoundedCornerShape(10.dp))
            ) {
                // LEFT HANDLE — independent drag!
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .width(18.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(topStart = 10.dp, bottomStart = 10.dp))
                        .background(handleCol)
                        .pointerInput(Unit) {
                            detectHorizontalDragGestures { ch, dx ->
                                ch.consume()
                                val deltaMs = ((dx / trackW) * latestSafeDur).toLong()
                                latestOnStart(latestStart + deltaMs)
                            }
                        }
                )
                // RIGHT HANDLE — independent drag!
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .width(18.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(topEnd = 10.dp, bottomEnd = 10.dp))
                        .background(handleCol)
                        .pointerInput(Unit) {
                            detectHorizontalDragGestures { ch, dx ->
                                ch.consume()
                                val deltaMs = ((dx / trackW) * latestSafeDur).toLong()
                                latestOnEnd(latestEnd + deltaMs)
                            }
                        }
                )
                // Effective duration badge (updates dynamically with Speed!)
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 20.dp, bottom = 4.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.Black.copy(alpha = 0.65f))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                ) {
                    Text(String.format("%.1fs", effectiveDurationMs / 1000f).replace('.', ','), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }

            // INDEPENDENT DRAGGABLE WHITE PLAYHEAD! (Live state + wide 32dp touch area)
            val headX = (headFrac * trackW).roundToInt()
            Box(
                modifier = Modifier
                    .offset { IntOffset(headX - (16f * density).roundToInt(), -4) }
                    .width(32.dp)
                    .height(56.dp)
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures { ch, dx ->
                            ch.consume()
                            val deltaMs = ((dx / trackW) * latestSafeDur).toLong()
                            latestOnHead(latestHead + deltaMs)
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier
                        .width(4.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(99.dp))
                        .background(Color.White)
                        .border(0.6.dp, Color.Black.copy(alpha = 0.45f), RoundedCornerShape(99.dp))
                )
            }
        }
    }
}

private fun formatMs(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    return String.format("%02d:%02d", totalSec / 60, totalSec % 60)
}

private fun exportSingleLivePhoto(
    ctx: Context,
    uri: Uri,
    st: VideoEditState,
    cfg: ExportConfig,
    onProgress: (Float, String) -> Unit = { _, _ -> }
): Boolean {
    return try {
        onProgress(0.12f, "Đang đọc video gốc...")
        val cacheDir = File(ctx.cacheDir, "live_export").apply { mkdirs() }
        val srcFile = File(cacheDir, "src_${System.currentTimeMillis()}.mp4")
        ctx.contentResolver.openInputStream(uri)?.use { inp ->
            FileOutputStream(srcFile).use { out -> inp.copyTo(out) }
        } ?: return false
        onProgress(0.32f, "Đang xử lý & cắt đoạn video...")

        val clipFile = File(cacheDir, "clip_${System.currentTimeMillis()}.mp4")
        val jpgFile = File(cacheDir, "cover_${System.currentTimeMillis()}.jpg")

        val startSec = String.format(java.util.Locale.US, "%.3f", (st.trimStartMs / 1000f).coerceAtLeast(0f))
        val rawLenSec = String.format(java.util.Locale.US, "%.3f", ((st.trimEndMs - st.trimStartMs) / 1000f).coerceAtLeast(0.5f))
        val spd = st.speed.coerceIn(0.25f, 4f)

        val vfParts = mutableListOf<String>()
        val coverVfParts = mutableListOf<String>()
        if (spd != 1f) {
            vfParts.add("setpts=${String.format(java.util.Locale.US, "%.4f", 1f / spd)}*PTS")
        }
        if (st.flipH) {
            vfParts.add("hflip")
            coverVfParts.add("hflip")
        }
        if (kotlin.math.abs(st.rotationDeg) > 0.5f) {
            val rad = String.format(java.util.Locale.US, "%.4f", Math.toRadians(st.rotationDeg.toDouble()))
            val rot = "rotate=$rad:fillcolor=${if (st.frameIsWhite) "white" else "black"}"
            vfParts.add(rot)
            coverVfParts.add(rot)
        }
        val frameCol = if (st.frameIsWhite) "white" else "black"
        val aspectFilter = when (st.aspectRatio) {
            "9:16" -> "scale=1080:1920:force_original_aspect_ratio=decrease,pad=1080:1920:(ow-iw)/2:(oh-ih)/2:$frameCol"
            "3:4" -> "scale=1080:1440:force_original_aspect_ratio=decrease,pad=1080:1440:(ow-iw)/2:(oh-ih)/2:$frameCol"
            "1:1" -> "scale=1080:1080:force_original_aspect_ratio=decrease,pad=1080:1080:(ow-iw)/2:(oh-ih)/2:$frameCol"
            "16:9" -> "scale=1920:1080:force_original_aspect_ratio=decrease,pad=1920:1080:(ow-iw)/2:(oh-ih)/2:$frameCol"
            else -> null
        }
        if (aspectFilter != null) {
            vfParts.add(aspectFilter)
            coverVfParts.add(aspectFilter)
        }
        val needsVideoEncode = vfParts.isNotEmpty() || !cfg.originalQuality
        if (needsVideoEncode) {
            // Hardware MediaCodec requires even width & height
            vfParts.add("scale=trunc(iw/2)*2:trunc(ih/2)*2")
        }
        val vfArg = if (vfParts.isNotEmpty()) "-vf \"${vfParts.joinToString(",")}\"" else ""

        val afArg = if (st.muted || st.volume <= 0.01f) {
            "-an"
        } else if (spd == 1f && st.volume >= 0.99f && !needsVideoEncode) {
            "-c:a copy"
        } else {
            val atempoStr = String.format(java.util.Locale.US, "%.3f", spd.coerceIn(0.5f, 2.0f))
            val volStr = String.format(java.util.Locale.US, "%.3f", st.volume.coerceIn(0.05f, 1f))
            "-af \"atempo=$atempoStr,volume=$volStr\" -c:a aac -b:a 128k"
        }
        val fpsArg = if (cfg.originalQuality) "" else "-r ${cfg.fps}"

        var clipOk = false
        // 1. Fast stream-copy if no visual edits
        if (!needsVideoEncode) {
            val copyCmd = "-y -ss $startSec -i \"${srcFile.absolutePath}\" -t $rawLenSec -c:v copy $afArg -movflags +faststart \"${clipFile.absolutePath}\""
            val sc = FFmpegKit.execute(copyCmd)
            clipOk = ReturnCode.isSuccess(sc.returnCode) && clipFile.exists() && clipFile.length() > 1024
        }
        // 2. Android hardware encoder (h264_mediacodec / hevc_mediacodec) — works in LGPL ffmpeg-kit-16kb!
        if (!clipOk) {
            val hwCodec = if (cfg.useHevc) "hevc_mediacodec" else "h264_mediacodec"
            val hwCmd = "-y -ss $startSec -i \"${srcFile.absolutePath}\" -t $rawLenSec $vfArg -c:v $hwCodec -b:v 8M -pix_fmt yuv420p $fpsArg $afArg -movflags +faststart \"${clipFile.absolutePath}\""
            val sHw = FFmpegKit.execute(hwCmd)
            clipOk = ReturnCode.isSuccess(sHw.returnCode) && clipFile.exists() && clipFile.length() > 1024
        }
        // 3. Universal LGPL software fallback (mpeg4)
        if (!clipOk) {
            val swCmd = "-y -ss $startSec -i \"${srcFile.absolutePath}\" -t $rawLenSec $vfArg -c:v mpeg4 -q:v 3 -pix_fmt yuv420p $fpsArg $afArg -movflags +faststart \"${clipFile.absolutePath}\""
            val sSw = FFmpegKit.execute(swCmd)
            clipOk = ReturnCode.isSuccess(sSw.returnCode) && clipFile.exists() && clipFile.length() > 1024
        }
        // 4. 100% Native Android MediaExtractor + MediaMuxer fallback (NEVER fails!)
        if (!clipOk) {
            clipOk = LivePhotoFormatPackager.trimMp4NativeMediaMuxer(
                srcFile = srcFile,
                outFile = clipFile,
                startMs = st.trimStartMs,
                endMs = st.trimEndMs,
                muteAudio = st.muted || st.volume <= 0.01f
            )
        }
        if (!clipOk) return false
        onProgress(0.75f, "Đang trích xuất ảnh bìa...")

        val coverSecVal = (st.coverMs / 1000f).coerceAtLeast(st.trimStartMs / 1000f)
        val coverSec = String.format(java.util.Locale.US, "%.3f", coverSecVal)
        val coverVfArg = if (coverVfParts.isNotEmpty()) "-vf \"${coverVfParts.joinToString(",")}\"" else ""
        val coverCmd = "-y -ss $coverSec -i \"${srcFile.absolutePath}\" $coverVfArg -vframes 1 -q:v 2 \"${jpgFile.absolutePath}\""
        val s2 = FFmpegKit.execute(coverCmd)
        val coverBytes: ByteArray = if (ReturnCode.isSuccess(s2.returnCode) && jpgFile.exists() && jpgFile.length() > 512) {
            jpgFile.readBytes()
        } else {
            LivePhotoFormatPackager.extractCoverJpegNative(clipFile, 0L)
                ?: LivePhotoFormatPackager.extractCoverJpegNative(srcFile, st.coverMs)
                ?: return false
        }

        onProgress(0.92f, "Đang đóng gói Ảnh động chuẩn máy...")

        val dateStamp = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date())
        val durTag = ((st.trimEndMs - st.trimStartMs) / 1000L).coerceAtLeast(1L)
        val savedUri = if (cfg.liveFormat == 1) {
            // Authentic Xiaomi HyperOS/MIUI MVIMG (Exif 0x8897=1 + MicroVideo XMP)
            LivePhotoFormatPackager.saveXiaomiMvimgLivePhoto(
                ctx = ctx,
                rawJpeg = coverBytes,
                mp4File = clipFile,
                displayName = "MVIMG_${dateStamp}_Edit${durTag}s.jpg"
            )
        } else {
            // Authentic Vivo OriginOS v2200 Ảnh động pair (IMG_*.jpg + IMG_*.mp4 + vivoMediaExtInfo uuid + OEM live_photo)
            LivePhotoFormatPackager.saveVivoV2200LivePhoto(
                ctx = ctx,
                rawJpeg = coverBytes,
                mp4File = clipFile,
                pairBase = "IMG_${dateStamp}_LIVE${durTag}s"
            )
        }

        srcFile.delete(); clipFile.delete(); jpgFile.delete()
        if (savedUri == null) {
            VexelErrorReporter.reportError(ctx, "LIVEPHOTO_ERR", "savedUri null format=${cfg.liveFormat}")
        }
        savedUri != null
    } catch (e: Throwable) {
        VexelErrorReporter.reportError(ctx, "LIVEPHOTO_ERR", "export crash format=${cfg.liveFormat}: ${e.message}", e)
        false
    }
}

fun buildMotionPhotoBytesPublic(jpeg: ByteArray, mp4: ByteArray): ByteArray {
    val xmp = """
        <x:xmpmeta xmlns:x="adobe:ns:meta/">
         <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
          <rdf:Description rdf:about=""
           xmlns:GCamera="http://ns.google.com/photos/1.0/camera/"
           GCamera:MotionPhoto="1"
           GCamera:MotionPhotoVersion="1"
           GCamera:MotionPhotoPresentationTimestampUs="0"
           xmlns:Container="http://ns.google.com/photos/1.0/container/"
           xmlns:Item="http://ns.google.com/photos/1.0/container/item/">
           <Container:Directory>
            <rdf:Seq>
             <rdf:li rdf:parseType="Resource">
              <Container:Item Item:Semantic="Primary" Item:Mime="image/jpeg"/>
             </rdf:li>
             <rdf:li rdf:parseType="Resource">
              <Container:Item Item:Semantic="MotionPhoto" Item:Mime="video/mp4" Item:Length="${mp4.size}"/>
             </rdf:li>
            </rdf:Seq>
           </Container:Directory>
          </rdf:Description>
         </rdf:RDF>
        </x:xmpmeta>
    """.trimIndent().toByteArray(Charsets.UTF_8)

    val header = "http://ns.adobe.com/xap/1.0/\u0000".toByteArray(Charsets.UTF_8)
    val payloadLen = header.size + xmp.size + 2
    val out = ByteArrayOutputStream(jpeg.size + mp4.size + payloadLen + 16)
    if (jpeg.size > 2 && jpeg[0] == 0xFF.toByte() && jpeg[1] == 0xD8.toByte()) {
        out.write(jpeg, 0, 2)
        out.write(0xFF)
        out.write(0xE1)
        out.write((payloadLen shr 8) and 0xFF)
        out.write(payloadLen and 0xFF)
        out.write(header)
        out.write(xmp)
        out.write(jpeg, 2, jpeg.size - 2)
    } else {
        out.write(jpeg)
    }
    out.write(mp4)
    return out.toByteArray()
}

