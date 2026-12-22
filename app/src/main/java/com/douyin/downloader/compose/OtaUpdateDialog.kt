package com.douyin.downloader.compose

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import com.douyin.downloader.compose.VexelText as Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.douyin.downloader.R
import java.io.File

@Composable
fun VexelOtaUpdateDialog(
    upd: VexelAutoUpdater.UpdateInfo,
    palette: VexelPalette,
    downloading: Boolean,
    progress: Float,
    detailText: String,
    downloadedFile: File?,
    onDismiss: () -> Unit,
    onActionClick: () -> Unit
) {
    Dialog(
        onDismissRequest = { if (!downloading && !upd.forceUpdate) onDismiss() },
        properties = DialogProperties(
            dismissOnClickOutside = !downloading && !upd.forceUpdate,
            dismissOnBackPress = !downloading && !upd.forceUpdate,
            usePlatformDefaultWidth = false
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .heightIn(max = 650.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(palette.settingsCard)
                .padding(horizontal = 12.dp, vertical = 12.dp)
        ) {
            // Compact edge-aligned header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Bản cập nhật mới",
                    color = palette.label,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xFF0A84FF).copy(alpha = 0.14f))
                        .padding(horizontal = 9.dp, vertical = 3.dp)
                ) {
                    Text(
                        "Vexel ${upd.versionName}",
                        color = Color(0xFF0A84FF),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            HorizontalDivider(thickness = 0.5.dp, color = palette.border.copy(alpha = 0.45f))
            Spacer(Modifier.height(8.dp))

            // Edge-to-edge scrollable feature sections with real app UI previews
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (upd.highlights.isNotEmpty()) {
                    upd.highlights.forEachIndexed { idx, hl ->
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = hl.title,
                                color = palette.label,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            if (hl.desc.isNotBlank()) {
                                Text(
                                    text = hl.desc,
                                    color = palette.secondaryLabel,
                                    fontSize = 12.5.sp,
                                    lineHeight = 18.sp
                                )
                            }
                            if (hl.preview.isNotBlank()) {
                                OtaRealUiPreview(previewKey = hl.preview, palette = palette)
                            }
                        }
                        if (idx < upd.highlights.lastIndex) {
                            HorizontalDivider(thickness = 0.5.dp, color = palette.border.copy(alpha = 0.35f))
                        }
                    }
                } else {
                    val blocks = upd.changelog
                        .split(Regex("\n\\s*\n"))
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                    blocks.forEachIndexed { idx, block ->
                        Text(
                            text = block,
                            color = palette.label,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (idx < blocks.lastIndex) {
                            HorizontalDivider(thickness = 0.5.dp, color = palette.border.copy(alpha = 0.35f))
                        }
                    }
                }
            }

            if (downloading || detailText.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = Color(0xFF0A84FF),
                    trackColor = palette.secondaryFill
                )
                Spacer(Modifier.height(5.dp))
                Text(
                    detailText,
                    color = Color(0xFF0A84FF),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!upd.forceUpdate && !downloading) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.secondaryFill)
                            .bouncyClick { onDismiss() }
                            .padding(vertical = 11.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Để sau", color = palette.label, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1.4f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (downloading) palette.secondaryFill else Color(0xFF0A84FF))
                        .bouncyClick { onActionClick() }
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        when {
                            downloading -> "Đang tải..."
                            downloadedFile != null -> "Cài đặt ngay"
                            else -> "Tải và cài đặt"
                        },
                        color = if (downloading) palette.secondaryLabel else Color.White,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

/**
 * Renders genuine in-app Compose UI previews using real app drawables and layout components.
 */
@Composable
private fun OtaRealUiPreview(previewKey: String, palette: VexelPalette) {
    val isDark = palette.canvas.red < 0.2f
    when (previewKey) {
        "brand_modes" -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.canvas)
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Chỉnh âm", color = palette.label, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Image(
                        painter = painterResource(id = R.drawable.ic_hires_audio_logo),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.height(16.dp).clip(RoundedCornerShape(2.dp))
                    )
                    Image(
                        painter = painterResource(id = R.drawable.ic_dolby_atmos_logo),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        colorFilter = ColorFilter.tint(palette.label),
                        modifier = Modifier.height(12.dp).widthIn(max = 62.dp)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFFFF5500))
                            .padding(horizontal = 8.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_jbl_logo),
                            contentDescription = "JBL",
                            contentScale = ContentScale.Fit,
                            colorFilter = ColorFilter.tint(Color.White),
                            modifier = Modifier.fillMaxHeight().fillMaxWidth(0.56f)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isDark) Color(0xFFE4E4E7) else Color(0xFF18181B))
                            .padding(horizontal = 8.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_bose_logo),
                            contentDescription = "BOSE",
                            contentScale = ContentScale.Fit,
                            colorFilter = ColorFilter.tint(if (isDark) Color(0xFF111114) else Color.White),
                            modifier = Modifier.fillMaxHeight().fillMaxWidth(0.84f)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1.16f)
                            .height(34.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF2B8CEE))
                            .padding(horizontal = 8.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_harman_kardon_logo),
                            contentDescription = "Harman Kardon",
                            contentScale = ContentScale.Fit,
                            colorFilter = ColorFilter.tint(Color.White),
                            modifier = Modifier.fillMaxHeight().fillMaxWidth(0.90f)
                        )
                    }
                }
            }
        }

        "music_player" -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.canvas)
                    .padding(horizontal = 8.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.QueueMusic, contentDescription = null, tint = Color(0xFF2B8CEE), modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        "Sơn Tùng M-TP - Supercar Vanxi Remix",
                        color = palette.label,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(6.dp))
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(palette.secondaryFill)
                            .padding(2.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text("Trước", color = palette.secondaryLabel, fontSize = 9.5.sp, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(0xFF2B8CEE))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text("Sau", color = Color.White, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(Icons.Rounded.SkipPrevious, contentDescription = null, tint = palette.label, modifier = Modifier.size(15.dp))
                    Box(
                        modifier = Modifier.size(22.dp).clip(CircleShape).background(Color(0xFF2B8CEE)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                    }
                    Icon(Icons.Rounded.SkipNext, contentDescription = null, tint = palette.label, modifier = Modifier.size(15.dp))
                    LinearProgressIndicator(
                        progress = { 0.42f },
                        modifier = Modifier.weight(1f).height(3.5.dp).clip(RoundedCornerShape(2.dp)),
                        color = Color(0xFF2B8CEE),
                        trackColor = palette.secondaryFill
                    )
                    Text("0:23 / 0:55", color = palette.secondaryLabel, fontSize = 9.5.sp)
                }
            }
        }

        "community" -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.canvas)
                    .padding(horizontal = 9.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0xFF2B8CEE).copy(alpha = 0.16f))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text("Ghim", color = Color(0xFF2B8CEE), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                    Text("Trầm sâu êm tai", color = palette.label, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    Text("Vivo · BOSE", color = palette.secondaryLabel, fontSize = 10.sp)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFFEF4444).copy(alpha = 0.14f))
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(Icons.Rounded.Favorite, contentDescription = null, tint = Color(0xFFEF4444), modifier = Modifier.size(12.dp))
                        Text("19", color = Color(0xFFEF4444), fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(palette.secondaryFill)
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(Icons.Rounded.ChatBubbleOutline, contentDescription = null, tint = palette.secondaryLabel, modifier = Modifier.size(12.dp))
                        Text("4", color = palette.label, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.weight(1f))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF2B8CEE))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text("Áp dụng", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        "shizuku_next" -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.canvas)
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        modifier = Modifier.weight(1f).height(28.dp).clip(RoundedCornerShape(14.dp)).background(palette.secondaryFill),
                        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.PlayArrow, null, tint = palette.secondaryLabel, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(2.dp))
                        Text("Bắt đầu", color = palette.secondaryLabel, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                    Row(
                        modifier = Modifier.weight(1f).height(28.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFFEF4444).copy(alpha = 0.16f)),
                        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Stop, null, tint = Color(0xFFEF4444), modifier = Modifier.size(12.dp))
                        Spacer(Modifier.width(2.dp))
                        Text("Dừng", color = Color(0xFFEF4444), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                    Row(
                        modifier = Modifier.weight(1f).height(28.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF2B8CEE)),
                        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Refresh, null, tint = Color.White, modifier = Modifier.size(12.dp))
                        Spacer(Modifier.width(2.dp))
                        Text("Chạy lại", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf(
                        Icons.Rounded.Code to "Nhà phát triển",
                        Icons.Rounded.Usb to "Gỡ lỗi USB",
                        Icons.Rounded.Wifi to "Không dây"
                    ).forEach { (ic, lbl) ->
                        Row(
                            modifier = Modifier.weight(1f).height(28.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF2B8CEE).copy(alpha = 0.18f)),
                            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(ic, null, tint = Color(0xFF2B8CEE), modifier = Modifier.size(12.dp))
                            Spacer(Modifier.width(3.dp))
                            Text(lbl, color = palette.label, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}
