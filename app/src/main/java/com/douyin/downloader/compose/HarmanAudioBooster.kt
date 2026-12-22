package com.douyin.downloader.compose

import android.content.ContentValues
import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import com.douyin.downloader.compose.VexelText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class AudioBoostPreset(
    val title: String,
    val desc: String,
    val primaryFilter: String,
    val fallbackFilter: String,
    val fileTag: String
) {
    VOICE_CLEAR(
        title = "Làm rõ giọng nói & Lọc ồn",
        desc = "Cắt tiếng ù quạt/gió nền, lọc nhiễu FFT và làm sáng lời bài giảng hoặc cuộc họp.",
        primaryFilter = "highpass=f=90,afftdn=nf=-25,equalizer=f=2600:t=q:w=1.2:g=3.2,loudnorm=I=-14:TP=-1.5:LRA=9",
        fallbackFilter = "highpass=f=90,equalizer=f=2600:t=q:w=1.2:g=3.2,dynaudnorm=p=0.9:m=12:s=5",
        fileTag = "VoiceClean"
    ),
    LOUD_MAX(
        title = "Kích âm lượng tối đa",
        desc = "Nâng đều âm lượng cho file ghi âm hoặc bản nhạc bị thu quá nhỏ mà không méo tiếng.",
        primaryFilter = "loudnorm=I=-12:TP=-1.0:LRA=7,alimiter=limit=0.95",
        fallbackFilter = "dynaudnorm=p=0.94:m=18:s=4,volume=1.35",
        fileTag = "LoudMax"
    ),
    PODCAST_WARM(
        title = "Lọc ồn & Ấm dày (Podcast / Nhạc)",
        desc = "Giảm tạp âm nhẹ, thêm độ ấm trầm 120 Hz và chuẩn hóa độ lớn êm tai.",
        primaryFilter = "highpass=f=55,afftdn=nf=-20,equalizer=f=120:t=q:w=1.0:g=3.0,loudnorm=I=-14:TP=-1.5:LRA=11",
        fallbackFilter = "highpass=f=55,equalizer=f=120:t=q:w=1.0:g=3.0,dynaudnorm=p=0.9:m=10:s=6",
        fileTag = "WarmBoost"
    )
}

object HarmanAudioBoosterEngine {
    data class BoostResult(
        val success: Boolean,
        val message: String,
        val previewFile: File? = null,
        val savedName: String? = null
    )

    fun queryDisplayName(ctx: Context, uri: Uri): Pair<String, Long> {
        var name = "audio_input"
        var size = -1L
        try {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    name = c.getString(0)?.takeIf { it.isNotBlank() } ?: name
                    size = c.getLong(1)
                }
            }
        } catch (_: Throwable) {}
        return name to size
    }

    suspend fun processAudioFile(
        ctx: Context,
        sourceUri: Uri,
        preset: AudioBoostPreset
    ): BoostResult = withContext(Dispatchers.IO) {
        val appCtx = ctx.applicationContext
        val workDir = File(appCtx.cacheDir, "vexel_audio_boost").apply { mkdirs() }
        val (origName, _) = queryDisplayName(appCtx, sourceUri)
        val ext = origName.substringAfterLast('.', "m4a").lowercase().take(6).ifBlank { "m4a" }
        val baseClean = origName.substringBeforeLast('.')
            .replace("[^a-zA-Z0-9_\\- ]".toRegex(), "_")
            .trim()
            .take(28)
            .ifEmpty { "VexelAudio" }
        val stamp = SimpleDateFormat("HHmmss", Locale.US).format(Date())
        val finalDisplayName = "${baseClean}_${preset.fileTag}_$stamp.m4a"

        val inFile = File(workDir, "in_$stamp.$ext")
        val outFile = File(workDir, "out_$stamp.m4a")
        try {
            appCtx.contentResolver.openInputStream(sourceUri)?.use { inp ->
                FileOutputStream(inFile).use { out -> inp.copyTo(out) }
            } ?: return@withContext BoostResult(false, "Không đọc được file đã chọn")

            if (!inFile.exists() || inFile.length() == 0L) {
                return@withContext BoostResult(false, "File đầu vào trống hoặc không hợp lệ")
            }

            // Primary studio FFmpeg filter chain (with automatic safe fallback)
            val cmd1 = "-y -i \"${inFile.absolutePath}\" -vn -af \"${preset.primaryFilter}\" -c:a aac -b:a 192k -ar 48000 \"${outFile.absolutePath}\""
            var session = FFmpegKit.execute(cmd1)
            if (!ReturnCode.isSuccess(session.returnCode) || !outFile.exists() || outFile.length() < 1024L) {
                val cmd2 = "-y -i \"${inFile.absolutePath}\" -vn -af \"${preset.fallbackFilter}\" -c:a aac -b:a 192k -ar 48000 \"${outFile.absolutePath}\""
                session = FFmpegKit.execute(cmd2)
            }

            if (!ReturnCode.isSuccess(session.returnCode) || !outFile.exists() || outFile.length() < 1024L) {
                try { inFile.delete() } catch (_: Throwable) {}
                return@withContext BoostResult(false, "Không xử lý được định dạng file này")
            }

            val savedLocation = saveToMusicVexel(appCtx, outFile, finalDisplayName)
            try { inFile.delete() } catch (_: Throwable) {}

            if (savedLocation != null) {
                BoostResult(
                    success = true,
                    message = "Đã lưu vào $savedLocation",
                    previewFile = outFile,
                    savedName = finalDisplayName
                )
            } else {
                BoostResult(
                    success = true,
                    message = "Đã xử lý xong (lưu tạm trong ứng dụng)",
                    previewFile = outFile,
                    savedName = finalDisplayName
                )
            }
        } catch (t: Throwable) {
            try { inFile.delete() } catch (_: Throwable) {}
            BoostResult(false, "Lỗi xử lý: ${t.message ?: "không xác định"}")
        }
    }

    private fun saveToMusicVexel(ctx: Context, srcFile: File, displayName: String): String? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, displayName)
                    put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
                    put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/Vexel")
                    put(MediaStore.Audio.Media.IS_PENDING, 1)
                }
                val uri = ctx.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return null
                ctx.contentResolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(srcFile).use { inp -> inp.copyTo(out) }
                }
                values.clear()
                values.put(MediaStore.Audio.Media.IS_PENDING, 0)
                ctx.contentResolver.update(uri, values, null, null)
                "Music/Vexel/$displayName"
            } else {
                @Suppress("DEPRECATION")
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "Vexel").apply { mkdirs() }
                val dest = File(dir, displayName)
                srcFile.copyTo(dest, overwrite = true)
                "Music/Vexel/$displayName"
            }
        } catch (_: Throwable) {
            null
        }
    }
}

@Composable
fun AudioBoosterDialog(
    palette: VexelPalette,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var pickedUri by remember { mutableStateOf<Uri?>(null) }
    var pickedName by remember { mutableStateOf("") }
    var pickedSizeLabel by remember { mutableStateOf("") }
    var selectedPreset by remember { mutableStateOf(AudioBoostPreset.VOICE_CLEAR) }
    var processing by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<HarmanAudioBoosterEngine.BoostResult?>(null) }
    var playingPreview by remember { mutableStateOf(false) }
    var previewPlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    fun stopPreview() {
        try {
            previewPlayer?.let { mp ->
                if (mp.isPlaying) mp.stop()
                mp.release()
            }
        } catch (_: Throwable) {}
        previewPlayer = null
        playingPreview = false
    }

    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            stopPreview()
            result = null
            pickedUri = uri
            val (name, bytes) = HarmanAudioBoosterEngine.queryDisplayName(ctx, uri)
            pickedName = name
            pickedSizeLabel = if (bytes > 0) {
                String.format(Locale.US, "%.2f MB", bytes / (1024f * 1024f))
            } else ""
        }
    }

    DisposableEffect(Unit) {
        onDispose { stopPreview() }
    }

    Dialog(
        onDismissRequest = {
            if (!processing) {
                stopPreview()
                onDismiss()
            }
        },
        properties = DialogProperties(dismissOnClickOutside = false, dismissOnBackPress = !processing)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(palette.card)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Lọc ồn và kích tiếng file ghi âm",
                color = palette.label,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Chọn file ghi âm, nhạc hoặc video có sẵn trên máy để lọc ù nền, chuẩn hóa âm lượng và xuất ra file mới rõ nét trong Music/Vexel.",
                color = palette.secondaryLabel,
                fontSize = 12.5.sp,
                lineHeight = 17.5.sp
            )

            // File picker box
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.secondaryFill.copy(alpha = 0.6f))
                    .bouncyClick {
                        if (!processing) {
                            filePicker.launch(arrayOf("audio/*", "video/*"))
                        }
                    }
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (pickedName.isNotEmpty()) pickedName else "Chưa chọn file",
                        color = palette.label,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                    Text(
                        text = if (pickedSizeLabel.isNotEmpty()) pickedSizeLabel else "Hỗ trợ MP3, M4A, WAV, AMR, MP4...",
                        color = palette.secondaryLabel,
                        fontSize = 11.5.sp
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (pickedUri != null) "Đổi file" else "Chọn file",
                    color = palette.accent,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            // 3 processing presets
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                AudioBoostPreset.entries.forEach { preset ->
                    val active = selectedPreset == preset
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (active) palette.accent.copy(alpha = 0.13f) else palette.secondaryFill.copy(alpha = 0.45f))
                            .border(
                                width = if (active) 1.5.dp else 0.8.dp,
                                color = if (active) palette.accent else palette.border.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(10.dp)
                            )
                            .bouncyClick {
                                if (!processing) selectedPreset = preset
                            }
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = preset.title,
                            color = if (active) palette.accent else palette.label,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = preset.desc,
                            color = palette.secondaryLabel,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp
                        )
                    }
                }
            }

            // Result + preview box
            result?.let { res ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (res.success) Color(0xFF22C55E).copy(alpha = 0.14f)
                            else Color(0xFFEF4444).copy(alpha = 0.14f)
                        )
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (res.success) "Xử lý thành công" else "Xử lý thất bại",
                            color = if (res.success) Color(0xFF16A34A) else Color(0xFFEF4444),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = res.message,
                            color = palette.label,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp
                        )
                    }
                    if (res.success && res.previewFile != null && res.previewFile.exists()) {
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(palette.accent)
                                .bouncyClick {
                                    if (playingPreview) {
                                        stopPreview()
                                    } else {
                                        try {
                                            stopPreview()
                                            val mp = MediaPlayer().apply {
                                                setAudioAttributes(
                                                    AudioAttributes.Builder()
                                                        .setUsage(AudioAttributes.USAGE_MEDIA)
                                                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                                        .build()
                                                )
                                                setDataSource(res.previewFile.absolutePath)
                                                setOnCompletionListener { playingPreview = false }
                                                prepare()
                                                start()
                                            }
                                            previewPlayer = mp
                                            playingPreview = true
                                        } catch (e: Throwable) {
                                            Toast.makeText(ctx, "Không phát được file: ${e.message}", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (playingPreview) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = "Nghe thử kết quả",
                                tint = palette.onAccent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            // Action button
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (pickedUri != null && !processing) palette.accent else palette.secondaryFill)
                    .bouncyClick {
                        val uri = pickedUri ?: return@bouncyClick
                        if (processing) return@bouncyClick
                        stopPreview()
                        processing = true
                        result = null
                        scope.launch {
                            val res = HarmanAudioBoosterEngine.processAudioFile(ctx, uri, selectedPreset)
                            processing = false
                            result = res
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                if (processing) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = palette.accent, strokeWidth = 2.dp)
                        Text("Đang lọc ồn và chuẩn hóa...", color = palette.label, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                    }
                } else {
                    Text(
                        text = "Xử lý và lưu file mới",
                        color = if (pickedUri != null) palette.onAccent else palette.secondaryLabel,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.secondaryFill)
                    .bouncyClick {
                        if (!processing) {
                            stopPreview()
                            onDismiss()
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Text("Quay lại", color = palette.label, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
