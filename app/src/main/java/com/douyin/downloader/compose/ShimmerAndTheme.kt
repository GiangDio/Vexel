package com.douyin.downloader.compose

import android.content.Context
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.douyin.downloader.AppearanceManager
import com.douyin.downloader.LiquidGlassManager

val LIQUID_GLASS_GRADIENTS: List<Pair<Color, Color>> = listOf(
    Color(0xFF00F2EA) to Color(0xFFFF0050), // 0: TikTok/Douyin Cyan -> Crimson
    Color(0xFF38BDF8) to Color(0xFF8B5CF6), // 1: Sky Blue -> Violet
    Color(0xFFFF7A18) to Color(0xFFEC4899), // 2: Sunset Orange -> Rose
    Color(0xFF10B981) to Color(0xFF06B6D4), // 3: Emerald -> Teal
    Color(0xFFFBBF24) to Color(0xFFF97316), // 4: Gold -> Amber
    Color(0xFFA855F7) to Color(0xFF3B82F6)  // 5: Aurora Purple -> Blue
)

/**
 * Reactive immutable snapshot of Vexel's Liquid Glass & OriginOS Appearance preferences.
 */
data class GlassConfig(
    val enabled: Boolean = true,
    val refract: Int = 23,
    val chroma: Int = 2,
    val blur: Int = 0,
    val alpha: Int = 30,
    val specular: Int = 50,
    val tintLum: Int = 96,
    val tintMode: Int = LiquidGlassManager.TINT_BLACK, // 0=Trắng, 1=Đen, 2=Gradient
    val gradIndex: Int = 0,
    val gradColorA: Int = 0xFF00F2EA.toInt(),
    val gradColorB: Int = 0xFFFF0050.toInt(),
    val gradIntensity: Int = 55,
    val btnDock: Boolean = true,
    val btnDownload: Boolean = false,
    val btnPaste: Boolean = false,
    val btnClear: Boolean = false,
    val btnCaptcha: Boolean = false,
    val btnHistory: Boolean = false,
    val navMode: Int = LiquidGlassManager.NAV_DOCK
) {
    companion object {
        fun load(ctx: Context): GlassConfig {
            val ep = AppExtraPrefs.load(ctx)
            return GlassConfig(
                enabled = LiquidGlassManager.isEnabled(ctx),
                refract = LiquidGlassManager.getRefract(ctx),
                chroma = LiquidGlassManager.getChroma(ctx),
                blur = LiquidGlassManager.getBlur(ctx),
                alpha = LiquidGlassManager.getAlpha(ctx),
                specular = LiquidGlassManager.getSpecular(ctx),
                tintLum = LiquidGlassManager.getTintLum(ctx),
                tintMode = LiquidGlassManager.getTintMode(ctx),
                gradIndex = LiquidGlassManager.getGradIndex(ctx),
                gradColorA = ep.glassGradColorA,
                gradColorB = ep.glassGradColorB,
                gradIntensity = ep.glassGradIntensity,
                btnDock = LiquidGlassManager.isButtonGlass(ctx, LiquidGlassManager.BTN_DOCK),
                btnDownload = LiquidGlassManager.isButtonGlass(ctx, LiquidGlassManager.BTN_DOWNLOAD),
                btnPaste = LiquidGlassManager.isButtonGlass(ctx, LiquidGlassManager.BTN_PASTE),
                btnClear = LiquidGlassManager.isButtonGlass(ctx, LiquidGlassManager.BTN_CLEAR),
                btnCaptcha = LiquidGlassManager.isButtonGlass(ctx, LiquidGlassManager.BTN_CAPTCHA),
                btnHistory = LiquidGlassManager.isButtonGlass(ctx, LiquidGlassManager.BTN_HISTORY),
                navMode = LiquidGlassManager.getNavMode(ctx)
            )
        }
    }

    fun tintColors(): Pair<Color, Color> = when (tintMode) {
        LiquidGlassManager.TINT_BLACK -> Color.Black to Color.Black
        LiquidGlassManager.TINT_GRADIENT -> {
            val strength = (gradIntensity / 100f).coerceIn(0.05f, 1f)
            val a = Color(gradColorA)
            val b = Color(gradColorB)
            // Blend toward neutral white based on intensity so user controls vividness/depth!
            Color(
                red = 1f - (1f - a.red) * strength,
                green = 1f - (1f - a.green) * strength,
                blue = 1f - (1f - a.blue) * strength,
                alpha = 1f
            ) to Color(
                red = 1f - (1f - b.red) * strength,
                green = 1f - (1f - b.green) * strength,
                blue = 1f - (1f - b.blue) * strength,
                alpha = 1f
            )
        }
        else -> {
            val l = (tintLum / 100f).coerceIn(0f, 1f)
            Color(l, l, l, 1f) to Color(l, l, l, 1f)
        }
    }

    fun textColor(fallbackLabel: Color): Color {
        if (alpha < 30) return fallbackLabel
        return when (tintMode) {
            LiquidGlassManager.TINT_BLACK -> Color(0xFFF8F6F1)
            LiquidGlassManager.TINT_GRADIENT -> Color.White
            else -> if (tintLum >= 55) Color(0xFF1C1917) else Color(0xFFF8F6F1)
        }
    }
}

data class ThemeConfig(
    val themeMode: Int = AppearanceManager.THEME_SYSTEM, // 0=System, 1=Light, 2=Dark
    val accentArgb: Int = 0xFF1C1917.toInt(),
    val cornerDp: Int = 10,
    val borderStep: Int = 0, // 0 = Tắt viền mặc định
    val showCaptionTab: Boolean = false
) {
    val borderDp: Float get() = borderStep * 0.5f

    companion object {
        fun load(ctx: Context) = ThemeConfig(
            themeMode = AppearanceManager.getThemeMode(ctx),
            accentArgb = AppearanceManager.getRawAccentColor(ctx),
            cornerDp = AppearanceManager.getCornerRadiusDp(ctx),
            borderStep = AppearanceManager.getBorderStep(ctx),
            showCaptionTab = AppearanceManager.isShowCaptionTab(ctx)
        )
    }
}

/**
 * Swiss Editorial Paper (Bộ 5) + OriginOS Settings Palette.
 */
data class VexelPalette(
    val isDark: Boolean,
    val canvas: Color,
    val card: Color,
    val secondaryFill: Color,
    val inputFill: Color,
    val label: Color,
    val secondaryLabel: Color,
    val border: Color,
    val accent: Color,
    val onAccent: Color,
    val settingsBg: Color,
    val settingsCard: Color,
    val divider: Color
)

@Composable
fun rememberVexelPalette(theme: ThemeConfig): VexelPalette {
    val sysDark = isSystemInDarkTheme()
    val isDark = when (theme.themeMode) {
        AppearanceManager.THEME_LIGHT -> false
        AppearanceManager.THEME_DARK -> true
        else -> sysDark
    }
    val isDefaultAccent = theme.accentArgb == 0 ||
        theme.accentArgb == 0xFF1C1917.toInt() ||
        theme.accentArgb == 0xFF0A84FF.toInt() ||
        theme.accentArgb == 0xFF007AFF.toInt()
    val accent = if (isDefaultAccent) {
        if (isDark) Color(0xFF0A84FF) else Color(0xFF007AFF)
    } else {
        val rawAccent = Color(theme.accentArgb or 0xFF000000.toInt())
        val rawLum = (rawAccent.red * 0.299f + rawAccent.green * 0.587f + rawAccent.blue * 0.114f)
        when {
            isDark && rawLum < 0.22f -> Color(0xFF0A84FF)
            !isDark && rawLum > 0.85f -> Color(0xFF007AFF)
            else -> rawAccent
        }
    }
    val lum = (accent.red * 0.299f + accent.green * 0.587f + accent.blue * 0.114f)
    val onAccent = if (lum > 0.62f) Color(0xFF000000) else Color(0xFFFFFFFF)

    return if (isDark) {
        VexelPalette(
            isDark = true,
            canvas = Color(0xFF000000),
            card = Color(0xFF1C1C1E),
            secondaryFill = Color(0xFF2C2C2E),
            inputFill = Color(0xFF2C2C2E),
            label = Color(0xFFFFFFFF),
            secondaryLabel = Color(0xFF98989F),
            border = Color(0xFF2C2C2E),
            accent = accent,
            onAccent = onAccent,
            settingsBg = Color(0xFF000000),
            settingsCard = Color(0xFF1C1C1E),
            divider = Color(0xFF2C2C2E)
        )
    } else {
        VexelPalette(
            isDark = false,
            canvas = Color(0xFFF2F2F7),
            card = Color(0xFFFFFFFF),
            secondaryFill = Color(0xFFE5E5EA),
            inputFill = Color(0xFFF2F2F7),
            label = Color(0xFF000000),
            secondaryLabel = Color(0xFF6E6E73),
            border = Color(0xFFE5E5EA),
            accent = accent,
            onAccent = onAccent,
            settingsBg = Color(0xFFF2F2F7),
            settingsCard = Color(0xFFFFFFFF),
            divider = Color(0xFFE5E5EA)
        )
    }
}

/**
 * Smooth iOS/OriginOS Spring bouncy press modifier with Haptic Feedback.
 */
fun Modifier.bouncyClick(
    pressedScale: Float = 0.97f,
    hapticEnabled: Boolean = true,
    onClick: () -> Unit
): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = 0.82f,
            stiffness = 620f
        ),
        label = "bouncyScale"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interaction,
            indication = null
        ) {
            if (hapticEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        }
}

/**
 * Smooth Shimmer Loading effect for History & Profile cards.
 */
fun Modifier.shimmerEffect(isDark: Boolean): Modifier = composed {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val x by transition.animateFloat(
        initialValue = -300f,
        targetValue = 900f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmerX"
    )
    val base = if (isDark) Color(0xFF1C1C1E) else Color(0xFFE5E5EA)
    val highlight = if (isDark) Color(0xFF2C2C2E) else Color(0xFFF2F2F7)
    background(
        Brush.linearGradient(
            colors = listOf(base, highlight, base),
            start = Offset(x, 0f),
            end = Offset(x + 300f, 180f)
        )
    )
}

/**
 * Signature Vexel Chromatic Glitch Rim matching the Vexel SVG Logo:
 * - Dark mode: Purple (#BF5AF2) <-> subtle neutral <-> Coral (#FF453A)
 * - Light mode: Purple (#AF52DE) <-> subtle neutral <-> Red (#FF3B30)
 * Produces a refined, low-alpha chromatic glint that subtly pulses along the hairline edge.
 */
fun Modifier.vexelGlitchBorder(
    isDark: Boolean,
    cornerRadius: androidx.compose.ui.unit.Dp = androidx.compose.ui.unit.Dp(16f),
    strokeWidth: androidx.compose.ui.unit.Dp = androidx.compose.ui.unit.Dp(1.1f)
): Modifier = composed {
    val transition = rememberInfiniteTransition(label = "vexelGlitch")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glitchPhase"
    )
    // Subtle micro-glitch intensity spike near 0.45..0.55 while staying calm the rest of the cycle
    val glitchBoost = if (phase in 0.46f..0.52f) 0.16f else 0f
    val leftCol = if (isDark) Color(0xFFBF5AF2) else Color(0xFFAF52DE)
    val rightCol = if (isDark) Color(0xFFFF453A) else Color(0xFFFF3B30)
    val midCol = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f)
    val edgeAlpha = (if (isDark) 0.40f else 0.28f) + glitchBoost
    val shift = (phase - 0.5f) * 240f
    val brush = Brush.linearGradient(
        colors = listOf(
            leftCol.copy(alpha = edgeAlpha),
            midCol,
            rightCol.copy(alpha = edgeAlpha)
        ),
        start = Offset(shift, 0f),
        end = Offset(900f + shift, 260f)
    )
    this.border(
        width = strokeWidth,
        brush = brush,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(cornerRadius)
    )
}

