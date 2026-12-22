package com.douyin.downloader.compose

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.webkit.CookieManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MotionPhotosOn
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.collectAsState
import com.douyin.downloader.compose.VexelText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.douyin.downloader.AppearanceManager
import com.douyin.downloader.LiquidGlassManager
import kotlin.math.roundToInt

enum class SettingsPage { HOME, APPEARANCE, ADVANCED_UI, LIQUID_GLASS }

@Composable
fun OriginOsSettingsScreen(
    palette: VexelPalette,
    themeConfig: ThemeConfig,
    glassConfig: GlassConfig,
    extraPrefs: AppExtraPrefs,
    onThemeChange: (ThemeConfig) -> Unit,
    onGlassChange: (GlassConfig) -> Unit,
    onExtraPrefsChange: (AppExtraPrefs) -> Unit,
    onOpenCaption: () -> Unit,
    onOpenDouyinAccount: () -> Unit,
    onOpenSupport: () -> Unit = {},
    onCheckUpdate: () -> Unit = {},
    isPeerTab: Boolean = false,
    onClose: () -> Unit
) {
    var page by remember { mutableStateOf(SettingsPage.HOME) }
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current

    // Android System Back Button: sub-page -> Settings Home -> previous tab (NEVER exits app!)
    BackHandler {
        if (page != SettingsPage.HOME) {
            page = SettingsPage.HOME
        } else {
            onClose()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.settingsBg)
            .statusBarsPadding()
    ) {
        AnimatedContent(
            targetState = page,
            transitionSpec = {
                val forward = targetState.ordinal > initialState.ordinal
                if (forward) {
                    (slideInHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { it / 3 } + fadeIn()) togetherWith
                        (slideOutHorizontally { -it / 4 } + fadeOut())
                } else {
                    (slideInHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { -it / 3 } + fadeIn()) togetherWith
                        (slideOutHorizontally { it / 4 } + fadeOut())
                }
            },
            label = "originSettingsNav"
        ) { current ->
            when (current) {
                SettingsPage.HOME -> SettingsHomePage(
                    palette = palette,
                    themeConfig = themeConfig,
                    glassConfig = glassConfig,
                    extraPrefs = extraPrefs,
                    onBack = onClose,
                    onOpenAppearance = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        page = SettingsPage.APPEARANCE
                    },
                    onOpenAdvancedUi = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        page = SettingsPage.ADVANCED_UI
                    },
                    onOpenGlass = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        page = SettingsPage.LIQUID_GLASS
                    },
                    onOpenCaption = onOpenCaption,
                    onOpenDouyinAccount = onOpenDouyinAccount,
                    onOpenSupport = onOpenSupport,
                    onCheckUpdate = onCheckUpdate,
                    isPeerTab = isPeerTab,
                    onExtraPrefsUpdate = { next ->
                        AppExtraPrefs.save(ctx, next)
                        onExtraPrefsChange(next)
                    }
                )

                SettingsPage.APPEARANCE -> AppearanceSubPage(
                    palette = palette,
                    themeConfig = themeConfig,
                    onBack = { page = SettingsPage.HOME },
                    onUpdate = { next ->
                        AppearanceManager.setThemeMode(ctx, next.themeMode)
                        onThemeChange(next)
                    }
                )

                SettingsPage.ADVANCED_UI -> AdvancedUiSubPage(
                    palette = palette,
                    themeConfig = themeConfig,
                    glassConfig = glassConfig,
                    onBack = { page = SettingsPage.HOME },
                    onUpdateTheme = { next ->
                        AppearanceManager.setAccentColor(ctx, next.accentArgb)
                        AppearanceManager.setCornerRadiusDp(ctx, next.cornerDp)
                        AppearanceManager.setBorderStep(ctx, next.borderStep)
                        AppearanceManager.setShowCaptionTab(ctx, next.showCaptionTab)
                        onThemeChange(next)
                    },
                    onToggleNavMode = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        val next = if (glassConfig.navMode == LiquidGlassManager.NAV_DOCK) {
                            LiquidGlassManager.NAV_SIDEBAR
                        } else {
                            LiquidGlassManager.NAV_DOCK
                        }
                        LiquidGlassManager.setNavMode(ctx, next)
                        onGlassChange(glassConfig.copy(navMode = next))
                    },
                    onOpenCaption = onOpenCaption
                )

                SettingsPage.LIQUID_GLASS -> LiquidGlassStudioSubPage(
                    palette = palette,
                    glassConfig = glassConfig,
                    onBack = { page = SettingsPage.HOME },
                    onUpdate = { next ->
                        LiquidGlassManager.setEnabled(ctx, next.enabled)
                        LiquidGlassManager.setRefract(ctx, next.refract)
                        LiquidGlassManager.setChroma(ctx, next.chroma)
                        LiquidGlassManager.setBlur(ctx, next.blur)
                        LiquidGlassManager.setAlpha(ctx, next.alpha)
                        LiquidGlassManager.setSpecular(ctx, next.specular)
                        LiquidGlassManager.setTintLum(ctx, next.tintLum)
                        LiquidGlassManager.setTintMode(ctx, next.tintMode)
                        LiquidGlassManager.setGradIndex(ctx, next.gradIndex)
                        val updatedExtra = extraPrefs.copy(
                            glassGradColorA = next.gradColorA,
                            glassGradColorB = next.gradColorB,
                            glassGradIntensity = next.gradIntensity
                        )
                        AppExtraPrefs.save(ctx, updatedExtra)
                        onExtraPrefsChange(updatedExtra)
                        LiquidGlassManager.setButtonGlass(ctx, LiquidGlassManager.BTN_DOCK, next.btnDock)
                        LiquidGlassManager.setButtonGlass(ctx, LiquidGlassManager.BTN_DOWNLOAD, next.btnDownload)
                        LiquidGlassManager.setButtonGlass(ctx, LiquidGlassManager.BTN_PASTE, next.btnPaste)
                        LiquidGlassManager.setButtonGlass(ctx, LiquidGlassManager.BTN_CLEAR, next.btnClear)
                        LiquidGlassManager.setButtonGlass(ctx, LiquidGlassManager.BTN_CAPTCHA, next.btnCaptcha)
                        LiquidGlassManager.setButtonGlass(ctx, LiquidGlassManager.BTN_HISTORY, next.btnHistory)
                        onGlassChange(next)
                    },
                    onReset = {
                        LiquidGlassManager.resetDefaults(ctx)
                        onGlassChange(GlassConfig.load(ctx))
                    }
                )
            }
        }
    }
}

@Composable
private fun OriginHeader(title: String, palette: VexelPalette, onBack: () -> Unit, trailing: (@Composable () -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(palette.settingsCard)
                .clickable(onClick = onBack),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                contentDescription = "Quay lại",
                tint = palette.label,
                modifier = Modifier.size(26.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = title,
            color = palette.label,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f)
        )
        trailing?.invoke()
    }
}

@Composable
private fun OriginSectionLabel(text: String, palette: VexelPalette) {
    Text(
        text = text,
        color = palette.secondaryLabel,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 24.dp, top = 12.dp, bottom = 8.dp)
    )
}

@Composable
private fun OriginCard(palette: VexelPalette, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(palette.settingsCard),
        content = content
    )
}

@Composable
private fun OriginRow(
    title: String,
    summary: String? = null,
    palette: VexelPalette,
    showChevron: Boolean = true,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = palette.label,
            fontSize = 15.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (summary != null) {
            Spacer(Modifier.width(12.dp))
            Text(
                text = summary,
                color = palette.secondaryLabel,
                fontSize = 13.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
                modifier = Modifier.widthIn(max = 155.dp)
            )
            Spacer(Modifier.width(6.dp))
        }
        if (showChevron) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = palette.secondaryLabel.copy(alpha = 0.7f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun SettingsHomePage(
    palette: VexelPalette,
    themeConfig: ThemeConfig,
    glassConfig: GlassConfig,
    extraPrefs: AppExtraPrefs,
    onBack: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenAdvancedUi: () -> Unit,
    onOpenGlass: () -> Unit,
    onOpenCaption: () -> Unit,
    onOpenDouyinAccount: () -> Unit,
    onOpenSupport: () -> Unit,
    onCheckUpdate: () -> Unit,
    isPeerTab: Boolean = false,
    onExtraPrefsUpdate: (AppExtraPrefs) -> Unit
) {
    val ctx = LocalContext.current
    var showGeminiDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    val selectedLangPref by VexelI18n.selectedPref.collectAsState()
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
        try {
            val batt = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))
            ctx.startActivity(batt)
        } catch (_: Throwable) {
            try {
                ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (_: Throwable) {}
        }
    }
    val folderPickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { treeUri ->
        if (treeUri != null) {
            try {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                ctx.contentResolver.takePersistableUriPermission(treeUri, flags)
            } catch (_: Throwable) {}
            val docId = try {
                android.provider.DocumentsContract.getTreeDocumentId(treeUri)
            } catch (_: Throwable) {
                treeUri.lastPathSegment ?: "DCIM/Vexel"
            }
            val cleanDir = docId.substringAfter(":", docId).trim('/').ifBlank { "Bộ nhớ trong" }
            onExtraPrefsUpdate(extraPrefs.copy(outputDir = cleanDir, outputTreeUri = treeUri.toString()))
            android.widget.Toast.makeText(ctx, "Đã chọn thư mục lưu: $cleanDir", android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    val hasDouyinCookie = remember {
        val ck = CookieManager.getInstance().getCookie("https://www.douyin.com") ?: ""
        ck.contains("sessionid") || ck.contains("ttwid")
    }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        if (isPeerTab) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Cài đặt", color = palette.label, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            }
        } else {
            OriginHeader("Cài đặt", palette, onBack)
        }

        // NHÓM 1: HIỂN THỊ & GIAO DIỆN (Cơ bản: Sáng/Tối + Thủy tinh quang học + Tinh chỉnh sâu)
        OriginSectionLabel("Hiển thị và Giao diện", palette)
        OriginCard(palette) {
            val themeLabel = when (themeConfig.themeMode) {
                AppearanceManager.THEME_LIGHT -> "Sáng"
                AppearanceManager.THEME_DARK -> "Tối"
                else -> "Tự động"
            }
            OriginRow("Giao diện", themeLabel, palette, onClick = onOpenAppearance)
            HorizontalDivider(Modifier.padding(horizontal = 18.dp), thickness = 0.7.dp, color = palette.divider)
            OriginRow("Ngôn ngữ", VexelI18n.displayLabel(selectedLangPref), palette) {
                showLanguageDialog = true
            }
            HorizontalDivider(Modifier.padding(horizontal = 18.dp), thickness = 0.7.dp, color = palette.divider)
            OriginRow("Thủy tinh quang học", if (glassConfig.enabled) "Đang bật" else "Tắt", palette, onClick = onOpenGlass)
            HorizontalDivider(Modifier.padding(horizontal = 18.dp), thickness = 0.7.dp, color = palette.divider)
            OriginRow("Tinh chỉnh sâu", "Màu, bo góc, Dock", palette, onClick = onOpenAdvancedUi)
            if (!themeConfig.showCaptionTab) {
                HorizontalDivider(Modifier.padding(horizontal = 18.dp), thickness = 0.7.dp, color = palette.divider)
                OriginRow("Caption tùy chỉnh", "Mở", palette, onClick = onOpenCaption)
            }
        }

        // NHÓM 2: VIDEO TO (LIVE PHOTO) & TẢI XUỐNG (Đủ 1:1 bản v13.1.0!)
        OriginSectionLabel("Ảnh động và Tải xuống", palette)
        OriginCard(palette) {
            OriginRow("Chất lượng tải", extraPrefs.qualityLabel(), palette) {
                val next = (extraPrefs.defaultQuality + 1) % 4
                onExtraPrefsUpdate(extraPrefs.copy(defaultQuality = next))
            }
            HorizontalDivider(Modifier.padding(horizontal = 18.dp), thickness = 0.7.dp, color = palette.divider)
            OriginRow("Định dạng mặc định", extraPrefs.liveFormatLabel(), palette) {
                val next = if (extraPrefs.defaultLiveFormat == 0) 1 else 0
                onExtraPrefsUpdate(extraPrefs.copy(defaultLiveFormat = next))
            }
            HorizontalDivider(Modifier.padding(horizontal = 18.dp), thickness = 0.7.dp, color = palette.divider)
            OriginRow(
                "Độ dài ảnh động",
                if (extraPrefs.defaultLiveDuration == 0) "Toàn bộ" else "${extraPrefs.defaultLiveDuration} giây",
                palette
            ) {
                val opts = listOf(5, 15, 30, 60, 0)
                val next = opts[(opts.indexOf(extraPrefs.defaultLiveDuration) + 1) % opts.size]
                onExtraPrefsUpdate(extraPrefs.copy(defaultLiveDuration = next))
            }
            HorizontalDivider(Modifier.padding(horizontal = 18.dp), thickness = 0.7.dp, color = palette.divider)
            GlassToggleRow("Ưu tiên cắt gốc không nén", extraPrefs.losslessCut, palette) {
                onExtraPrefsUpdate(extraPrefs.copy(losslessCut = it))
            }
            HorizontalDivider(Modifier.padding(horizontal = 18.dp), thickness = 0.7.dp, color = palette.divider)
            GlassToggleRow("Tự nhận diện link clipboard", extraPrefs.autoPaste, palette) {
                onExtraPrefsUpdate(extraPrefs.copy(autoPaste = it))
            }
            HorizontalDivider(Modifier.padding(horizontal = 18.dp), thickness = 0.7.dp, color = palette.divider)
            GlassToggleRow("Tải ngầm khi chia sẻ video", extraPrefs.silentShare, palette) {
                onExtraPrefsUpdate(extraPrefs.copy(silentShare = it))
            }
            HorizontalDivider(Modifier.padding(horizontal = 18.dp), thickness = 0.7.dp, color = palette.divider)
            OriginRow(
                "Khóa dịch Gemini",
                if (extraPrefs.geminiApiKey.isBlank()) "Mặc định" else "Đã cấu hình",
                palette
            ) { showGeminiDialog = true }
        }

        // NHÓM 3: HỆ THỐNG & TÀI KHOẢN
        OriginSectionLabel("Hệ thống và Tài khoản", palette)
        OriginCard(palette) {
            OriginRow("Chạy nền và Thông báo", "Cấp quyền", palette) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    try {
                        ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")))
                    } catch (_: Throwable) {}
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = 18.dp), thickness = 0.7.dp, color = palette.divider)
            OriginRow("Tài khoản Douyin", if (hasDouyinCookie) "Đã kết nối" else "Đăng nhập", palette, onClick = onOpenDouyinAccount)
            HorizontalDivider(Modifier.padding(horizontal = 18.dp), thickness = 0.7.dp, color = palette.divider)
            OriginRow("Thư mục lưu đầu ra", extraPrefs.outputDir, palette) {
                try {
                    folderPickerLauncher.launch(null)
                } catch (_: Throwable) {
                    android.widget.Toast.makeText(ctx, "Thiết bị không hỗ trợ chọn thư mục hệ thống", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = 18.dp), thickness = 0.7.dp, color = palette.divider)
            OriginRow("Ủng hộ Yiang", "Mã QR, quảng cáo", palette, onClick = onOpenSupport)
            HorizontalDivider(Modifier.padding(horizontal = 18.dp), thickness = 0.7.dp, color = palette.divider)
            OriginRow("Kiểm tra cập nhật", "Tự động kiểm tra", palette, onClick = onCheckUpdate)
            HorizontalDivider(Modifier.padding(horizontal = 18.dp), thickness = 0.7.dp, color = palette.divider)
            OriginRow("Phiên bản", "Vexel ${VexelAutoUpdater.getCurrentVersionName(ctx)}", palette, showChevron = false) {}
        }

        Spacer(Modifier.height(110.dp))
    }

    if (showLanguageDialog) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showLanguageDialog = false },
            containerColor = palette.settingsCard,
            shape = RoundedCornerShape(14.dp),
            title = { Text("Ngôn ngữ", color = palette.label, fontWeight = FontWeight.Bold, fontSize = 17.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    VexelLang.entries.forEach { lang ->
                        val selected = selectedLangPref == lang
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) palette.accent.copy(alpha = 0.12f) else Color.Transparent)
                                .clickable {
                                    VexelI18n.setLanguage(ctx, lang)
                                    showLanguageDialog = false
                                }
                                .padding(horizontal = 12.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = VexelI18n.displayLabel(lang),
                                color = if (selected) palette.accent else palette.label,
                                fontSize = 14.5.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier.weight(1f)
                            )
                            if (selected) {
                                Text("✓", color = palette.accent, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLanguageDialog = false }) {
                    Text("Đóng", color = palette.accent, fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    if (showGeminiDialog) {
        var keyDraft by remember { mutableStateOf(extraPrefs.geminiApiKey) }
        AlertDialog(
            onDismissRequest = { showGeminiDialog = false },
            shape = RoundedCornerShape(14.dp),
            containerColor = palette.settingsCard,
            title = { Text("Gemini API Key", color = palette.label, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = keyDraft,
                    onValueChange = { keyDraft = it },
                    placeholder = { Text("Để trống để dùng dịch miễn phí") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onExtraPrefsUpdate(extraPrefs.copy(geminiApiKey = keyDraft.trim()))
                    showGeminiDialog = false
                }) { Text("Lưu", color = Color(0xFF0A84FF), fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showGeminiDialog = false }) { Text("Hủy", color = palette.secondaryLabel) }
            }
        )
    }
}

@Composable
private fun AppearanceSubPage(
    palette: VexelPalette,
    themeConfig: ThemeConfig,
    onBack: () -> Unit,
    onUpdate: (ThemeConfig) -> Unit
) {
    val haptic = LocalHapticFeedback.current

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        OriginHeader("Giao diện (Sáng / Tối)", palette, onBack)

        OriginSectionLabel("Chế độ hiển thị", palette)
        OriginCard(palette) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 18.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                OriginThemePreviewCard(
                    title = "Chế độ sáng",
                    isDarkPreview = false,
                    selected = !palette.isDark && themeConfig.themeMode != AppearanceManager.THEME_SYSTEM,
                    palette = palette,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onUpdate(themeConfig.copy(themeMode = AppearanceManager.THEME_LIGHT))
                    }
                )
                OriginThemePreviewCard(
                    title = "Chế độ tối",
                    isDarkPreview = true,
                    selected = palette.isDark && themeConfig.themeMode != AppearanceManager.THEME_SYSTEM,
                    palette = palette,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onUpdate(themeConfig.copy(themeMode = AppearanceManager.THEME_DARK))
                    }
                )
            }
            HorizontalDivider(modifier = Modifier.padding(horizontal = 18.dp), thickness = 0.7.dp, color = palette.divider)
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Tự động theo hệ thống", color = palette.label, fontSize = 15.5.sp, modifier = Modifier.weight(1f))
                OriginOsSwitch(
                    checked = themeConfig.themeMode == AppearanceManager.THEME_SYSTEM,
                    isDark = palette.isDark,
                    onCheckedChange = { on ->
                        val mode = if (on) AppearanceManager.THEME_SYSTEM else if (palette.isDark) AppearanceManager.THEME_DARK else AppearanceManager.THEME_LIGHT
                        onUpdate(themeConfig.copy(themeMode = mode))
                    }
                )
            }
        }

        Spacer(Modifier.height(110.dp))
    }
}

@Composable
private fun AdvancedUiSubPage(
    palette: VexelPalette,
    themeConfig: ThemeConfig,
    glassConfig: GlassConfig,
    onBack: () -> Unit,
    onUpdateTheme: (ThemeConfig) -> Unit,
    onToggleNavMode: () -> Unit,
    onOpenCaption: () -> Unit
) {
    val presets = listOf(
        0xFF1C1917.toInt(), // Editorial Ink
        0xFF0A84FF.toInt(), // OriginOS Blue
        0xFFFE2C55.toInt(), // Douyin Crimson
        0xFF10B981.toInt(), // Emerald
        0xFFF59E0B.toInt(), // Amber
        0xFF8B5CF6.toInt(), // Violet
        0xFFEC4899.toInt()  // Rose
    )

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        OriginHeader("Tinh chỉnh sâu", palette, onBack)

        OriginSectionLabel("Điều hướng & Bố cục", palette)
        OriginCard(palette) {
            val navLabel = if (glassConfig.navMode == LiquidGlassManager.NAV_DOCK) "Thanh Dock nổi" else "Thanh bên"
            OriginRow("Kiểu điều hướng", navLabel, palette, onClick = onToggleNavMode)
            HorizontalDivider(Modifier.padding(horizontal = 18.dp), thickness = 0.7.dp, color = palette.divider)
            GlassToggleRow("Hiện Caption tùy chỉnh trên Dock", themeConfig.showCaptionTab, palette) { show ->
                onUpdateTheme(themeConfig.copy(showCaptionTab = show))
            }
            if (!themeConfig.showCaptionTab) {
                HorizontalDivider(Modifier.padding(horizontal = 18.dp), thickness = 0.7.dp, color = palette.divider)
                OriginRow("Mở Caption tùy chỉnh", "Mở", palette, onClick = onOpenCaption)
            }
        }

        OriginSectionLabel("Màu nhấn & Hình khối", palette)
        OriginCard(palette) {
            Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
                Text("Màu nhấn chủ đạo", color = palette.label, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    presets.forEach { argb ->
                        val active = themeConfig.accentArgb == argb
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .border(
                                    width = if (active) 3.dp else 1.dp,
                                    color = if (active) Color(0xFF0A84FF) else palette.divider,
                                    shape = CircleShape
                                )
                                .bouncyClick { onUpdateTheme(themeConfig.copy(accentArgb = argb)) }
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                OriginRainbowColorBar(
                    selectedArgb = themeConfig.accentArgb,
                    onColorSelected = { onUpdateTheme(themeConfig.copy(accentArgb = it)) }
                )
            }
            HorizontalDivider(modifier = Modifier.padding(horizontal = 18.dp), thickness = 0.7.dp, color = palette.divider)
            OriginSliderRow(
                label = "Độ bo góc thẻ & nút",
                valueText = "${themeConfig.cornerDp}dp",
                value = themeConfig.cornerDp.toFloat(),
                range = 0f..24f,
                palette = palette
            ) { onUpdateTheme(themeConfig.copy(cornerDp = it.roundToInt())) }

            HorizontalDivider(modifier = Modifier.padding(horizontal = 18.dp), thickness = 0.7.dp, color = palette.divider)
            OriginSliderRow(
                label = "Độ dày viền thẻ",
                valueText = if (themeConfig.borderStep == 0) "Tắt viền" else "${themeConfig.borderDp}dp",
                value = themeConfig.borderStep.toFloat(),
                range = 0f..6f,
                palette = palette
            ) { onUpdateTheme(themeConfig.copy(borderStep = it.roundToInt())) }
        }

        Spacer(Modifier.height(110.dp))
    }
}

@Composable
private fun OriginThemePreviewCard(
    title: String,
    isDarkPreview: Boolean,
    selected: Boolean,
    palette: VexelPalette,
    onClick: () -> Unit
) {
    val bgBrush = if (isDarkPreview) {
        Brush.verticalGradient(listOf(Color(0xFF8E243B), Color(0xFF5A1D38), Color(0xFF28162A)))
    } else {
        Brush.verticalGradient(listOf(Color(0xFFFF6B4A), Color(0xFFFF9A8B), Color(0xFFD946EF)))
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable(onClick = onClick)) {
        Box(
            modifier = Modifier
                .width(104.dp)
                .height(144.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(bgBrush)
                .padding(10.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(8.dp))
                Text("09:40", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(14.dp))
                val barCol = if (isDarkPreview) Color.Black.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.42f)
                Box(Modifier.fillMaxWidth().height(20.dp).clip(RoundedCornerShape(6.dp)).background(barCol))
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth().height(20.dp).clip(RoundedCornerShape(6.dp)).background(barCol))
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(title, color = palette.label, fontSize = 13.5.sp)
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .border(
                    width = if (selected) 6.dp else 1.8.dp,
                    color = if (selected) Color(0xFF0A84FF) else palette.secondaryLabel.copy(alpha = 0.5f),
                    shape = CircleShape
                )
        )
    }
}

@Composable
private fun LiquidGlassStudioSubPage(
    palette: VexelPalette,
    glassConfig: GlassConfig,
    onBack: () -> Unit,
    onUpdate: (GlassConfig) -> Unit,
    onReset: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var previewTab by remember { mutableStateOf(0) }
    val previewTabs = remember {
        listOf(
            DockTabSpec("Tải về", Icons.Rounded.Download),
            DockTabSpec("Caption", Icons.Rounded.AutoAwesome),
            DockTabSpec("Live", Icons.Rounded.MotionPhotosOn),
            DockTabSpec("Cài đặt", Icons.Rounded.Settings)
        )
    }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        OriginHeader("Thủy tinh quang học", palette, onBack) {
            Text(
                text = "Mặc định",
                color = Color(0xFF0A84FF),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .bouncyClick { onReset() }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }

        // REAL INTERACTIVE GPU LIQUID GLASS DROPLET PREVIEW (Press & drag droplet across tabs!)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .height(216.dp)
                .clip(RoundedCornerShape(20.dp))
        ) {
            LiquidGlassBackdropHost(
                modifier = Modifier.fillMaxSize(),
                backdropContent = {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.linearGradient(
                                    listOf(Color(0xFF0F172A), Color(0xFF1E1B4B), Color(0xFF09090B))
                                )
                            )
                    ) {
                        Column(modifier = Modifier.fillMaxSize().padding(14.dp)) {
                            Text("Xem trước hiệu ứng thủy tinh (chạm hoặc vuốt)", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                            Text("Giữ và kéo ngang thanh Dock để xem hiệu ứng giọt kính", color = Color.White.copy(alpha = 0.75f), fontSize = 11.sp)
                            Spacer(Modifier.height(14.dp))
                            Row(modifier = Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(Color(0xFF00F2EA), Color(0xFFFF0050), Color(0xFFFBBF24), Color(0xFF34D399)).forEach { col ->
                                    Box(Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(12.dp)).background(col))
                                }
                            }
                        }
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val step = 22.dp.toPx()
                            var x = 0f
                            while (x < size.width) {
                                drawLine(Color.White.copy(alpha = 0.24f), Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.dp.toPx())
                                x += step
                            }
                            var y = 0f
                            while (y < size.height) {
                                drawLine(Color.White.copy(alpha = 0.24f), Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
                                y += step
                            }
                        }
                    }
                },
                overlayContent = {
                    LiquidGlassDropletDock(
                        tabs = previewTabs,
                        selectedIndex = previewTab,
                        glassConfig = glassConfig,
                        isDark = true,
                        accentHighlight = Color(0xFFFBBF24),
                        onSelectTab = { previewTab = it },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .fillMaxWidth()
                    )
                }
            )
        }

        Spacer(Modifier.height(14.dp))
        OriginCard(palette) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Bật hiệu ứng Thủy tinh quang học (GPU)", color = palette.label, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                OriginOsSwitch(
                    checked = glassConfig.enabled,
                    isDark = palette.isDark,
                    onCheckedChange = { onUpdate(glassConfig.copy(enabled = it)) }
                )
            }
        }

        OriginSectionLabel("Thông số quang học chi tiết", palette)
        OriginCard(palette) {
            OriginSliderRow("Độ khúc xạ viền", "${glassConfig.refract}", glassConfig.refract.toFloat(), 0f..60f, palette) {
                onUpdate(glassConfig.copy(refract = it.roundToInt()))
            }
            HorizontalDivider(Modifier.padding(horizontal = 18.dp), thickness = 0.7.dp, color = palette.divider)
            OriginSliderRow("Tán sắc quang phổ RGB", "${glassConfig.chroma}", glassConfig.chroma.toFloat(), 0f..14f, palette) {
                onUpdate(glassConfig.copy(chroma = it.roundToInt()))
            }
            HorizontalDivider(Modifier.padding(horizontal = 18.dp), thickness = 0.7.dp, color = palette.divider)
            OriginSliderRow("Độ mờ nền (Blur)", "${glassConfig.blur}dp", glassConfig.blur.toFloat(), 0f..32f, palette) {
                onUpdate(glassConfig.copy(blur = it.roundToInt()))
            }
            HorizontalDivider(Modifier.padding(horizontal = 18.dp), thickness = 0.7.dp, color = palette.divider)
            OriginSliderRow("Độ đục kính", "${glassConfig.alpha}%", glassConfig.alpha.toFloat(), 0f..90f, palette) {
                onUpdate(glassConfig.copy(alpha = it.roundToInt()))
            }
            HorizontalDivider(Modifier.padding(horizontal = 18.dp), thickness = 0.7.dp, color = palette.divider)
            OriginSliderRow("Độ bóng viền gương (Specular)", "${glassConfig.specular}%", glassConfig.specular.toFloat(), 0f..100f, palette) {
                onUpdate(glassConfig.copy(specular = it.roundToInt()))
            }
            HorizontalDivider(Modifier.padding(horizontal = 18.dp), thickness = 0.7.dp, color = palette.divider)
            // Glass Tint Color selector: Trắng / Đen / Gradient + Brightness bar!
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp)) {
                Text("Màu thủy tinh quang học (Trắng / Đen / Gradient)", color = palette.label, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val modes = listOf(
                        LiquidGlassManager.TINT_WHITE to "Trắng",
                        LiquidGlassManager.TINT_BLACK to "Đen",
                        LiquidGlassManager.TINT_GRADIENT to "Gradient"
                    )
                    modes.forEach { (mode, label) ->
                        val active = glassConfig.tintMode == mode
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (active) Color(0xFF0A84FF) else palette.secondaryFill)
                                .bouncyClick { onUpdate(glassConfig.copy(tintMode = mode)) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                color = if (active) Color.White else palette.label,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                if (glassConfig.tintMode == LiquidGlassManager.TINT_GRADIENT) {
                    Spacer(Modifier.height(14.dp))
                    Text("Màu Gradient 1 (Trượt chọn màu)", color = palette.secondaryLabel, fontSize = 12.5.sp)
                    Spacer(Modifier.height(4.dp))
                    OriginRainbowColorBar(
                        selectedArgb = glassConfig.gradColorA,
                        onColorSelected = { onUpdate(glassConfig.copy(gradColorA = it)) }
                    )
                    Spacer(Modifier.height(10.dp))
                    Text("Màu Gradient 2 (Trượt chọn màu)", color = palette.secondaryLabel, fontSize = 12.5.sp)
                    Spacer(Modifier.height(4.dp))
                    OriginRainbowColorBar(
                        selectedArgb = glassConfig.gradColorB,
                        onColorSelected = { onUpdate(glassConfig.copy(gradColorB = it)) }
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Độ đậm nhạt màu kính Gradient", color = palette.secondaryLabel, fontSize = 12.5.sp, modifier = Modifier.weight(1f))
                        Text("${glassConfig.gradIntensity}%", color = palette.secondaryLabel, fontSize = 12.5.sp)
                    }
                    OriginOsSlider(
                        value = glassConfig.gradIntensity.toFloat(),
                        valueRange = 5f..100f,
                        isDark = palette.isDark,
                        onValueChange = { onUpdate(glassConfig.copy(gradIntensity = it.roundToInt())) }
                    )
                } else if (glassConfig.tintMode == LiquidGlassManager.TINT_WHITE) {
                    Spacer(Modifier.height(12.dp))
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Độ sáng nền kính (Từ tối đến sáng)", color = palette.secondaryLabel, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Text("${glassConfig.tintLum}%", color = palette.secondaryLabel, fontSize = 13.sp)
                    }
                    Spacer(Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Brush.horizontalGradient(listOf(Color.Black, Color.Gray, Color.White)))
                            .border(0.7.dp, palette.divider, RoundedCornerShape(999.dp))
                    )
                    OriginOsSlider(
                        value = glassConfig.tintLum.toFloat(),
                        valueRange = 0f..100f,
                        isDark = palette.isDark,
                        onValueChange = { onUpdate(glassConfig.copy(tintLum = it.roundToInt())) }
                    )
                }
            }
        }

        OriginSectionLabel("Áp dụng Thủy tinh quang học cho từng nút", palette)
        OriginCard(palette) {
            GlassToggleRow("Thanh điều hướng Dock", glassConfig.btnDock, palette) { onUpdate(glassConfig.copy(btnDock = it)) }
            HorizontalDivider(Modifier.padding(horizontal = 18.dp), thickness = 0.7.dp, color = palette.divider)
            GlassToggleRow("Nút Tải xuống ngay", glassConfig.btnDownload, palette) { onUpdate(glassConfig.copy(btnDownload = it)) }
            HorizontalDivider(Modifier.padding(horizontal = 18.dp), thickness = 0.7.dp, color = palette.divider)
            GlassToggleRow("Nút Dán", glassConfig.btnPaste, palette) { onUpdate(glassConfig.copy(btnPaste = it)) }
            HorizontalDivider(Modifier.padding(horizontal = 18.dp), thickness = 0.7.dp, color = palette.divider)
            GlassToggleRow("Nút Xóa", glassConfig.btnClear, palette) { onUpdate(glassConfig.copy(btnClear = it)) }
            HorizontalDivider(Modifier.padding(horizontal = 18.dp), thickness = 0.7.dp, color = palette.divider)
            GlassToggleRow("Nút Mở (Xác minh)", glassConfig.btnCaptcha, palette) { onUpdate(glassConfig.copy(btnCaptcha = it)) }
            HorizontalDivider(Modifier.padding(horizontal = 18.dp), thickness = 0.7.dp, color = palette.divider)
            GlassToggleRow("Nút Lịch sử", glassConfig.btnHistory, palette) { onUpdate(glassConfig.copy(btnHistory = it)) }
        }

        Spacer(Modifier.height(110.dp))
    }
}

@Composable
private fun OriginSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    palette: VexelPalette,
    onChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = palette.label, fontSize = 14.5.sp, modifier = Modifier.weight(1f))
            Text(valueText, color = palette.secondaryLabel, fontSize = 13.5.sp)
        }
        Spacer(Modifier.height(4.dp))
        OriginOsSlider(
            value = value,
            valueRange = range,
            isDark = palette.isDark,
            onValueChange = onChange
        )
    }
}

@Composable
private fun GlassToggleRow(title: String, checked: Boolean, palette: VexelPalette, onChecked: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = palette.label, fontSize = 15.sp, modifier = Modifier.weight(1f))
        OriginOsSwitch(
            checked = checked,
            isDark = palette.isDark,
            onCheckedChange = onChecked
        )
    }
}

