package com.douyin.downloader.compose

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import com.douyin.downloader.compose.VexelText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

class LiquidGlassBackdropState(val layer: GraphicsLayer) {
    var rootOffset by mutableStateOf(Offset.Zero)
}

val LocalLiquidBackdrop = compositionLocalOf<LiquidGlassBackdropState?> { null }

/**
 * REAL 120FPS GPU AGSL Shader for OriginOS / iOS 26 Liquid Glass:
 * - Rounded-rect SDF (sdRoundedBox)
 * - Optical convex magnification zoom (zoom >= 1.0 for swelling Liquid Glass Droplet!)
 * - Optical rim lens refraction + RGB chromatic prismatic halo (cyan/blue & warm orange/yellow edge!)
 * - 2-color Gradient / Black / White glass tint (tintColorA -> tintColorB)
 * - Directional Fresnel crystalline specular rim bevel
 */
private const val LIQUID_GLASS_AGSL = """
uniform shader content;
uniform float2 resolution;
uniform float cornerRadius;
uniform float refractPx;
uniform float chromaPx;
uniform float alphaTint;
uniform float4 tintColorA;
uniform float4 tintColorB;
uniform float specular;
uniform float rimThick;
uniform float zoom;

float sdRoundedBox(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + float2(r);
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
}

half4 main(float2 fragCoord) {
    float2 halfSize = resolution * 0.5;
    float r = min(cornerRadius, min(halfSize.x, halfSize.y));
    float2 p = fragCoord - halfSize;

    float sdf = sdRoundedBox(p, halfSize, r);
    if (sdf > 0.5) {
        return half4(0.0);
    }

    float edgeAlpha = clamp(0.5 - sdf, 0.0, 1.0);
    float distEdge = max(0.0, -sdf);

    // Outward unit normal at rounded-rect rim
    float2 q = abs(p) - (halfSize - float2(r));
    float2 n = float2(0.0);
    if (q.x > 0.0 && q.y > 0.0) {
        n = normalize(q) * sign(p);
    } else if (q.x > q.y) {
        n = float2(sign(p.x), 0.0);
    } else {
        n = float2(0.0, sign(p.y));
    }

    // Center magnification zoom (swollen droplet lens effect!)
    float2 zoomedCoord = halfSize + p / max(1.0, zoom);

    // Convex glass rim bend
    float bend = 0.0;
    float rim = max(1.0, rimThick);
    if (distEdge < rim && refractPx > 0.1) {
        float t = 1.0 - (distEdge / rim);
        bend = t * t * refractPx;
    }

    // Prismatic RGB chromatic dispersion (strongest near rim!)
    float rimChroma = chromaPx * (0.25 + 0.75 * clamp(1.0 - distEdge / rim, 0.0, 1.0));
    float2 uvR = clamp(zoomedCoord - n * (bend + rimChroma), float2(0.0), resolution - float2(1.0));
    float2 uvG = clamp(zoomedCoord - n * bend, float2(0.0), resolution - float2(1.0));
    float2 uvB = clamp(zoomedCoord - n * max(0.0, bend - rimChroma), float2(0.0), resolution - float2(1.0));

    half rC = content.eval(uvR).r;
    half gC = content.eval(uvG).g;
    half bC = content.eval(uvB).b;
    half3 refracted = half3(rC, gC, bC);

    // Diagonal 2-color Gradient / Black / White glass tint
    float gradT = clamp((fragCoord.x / max(1.0, resolution.x)) * 0.72 + (fragCoord.y / max(1.0, resolution.y)) * 0.28, 0.0, 1.0);
    half3 tint = mix(half3(tintColorA.rgb), half3(tintColorB.rgb), half(gradT));
    half3 col = mix(refracted, tint, half(alphaTint));

    // Directional Fresnel specular rim highlight (top-left bright gleam + subtle bottom-right bounce)
    float specBand = max(3.5, rim * 0.30);
    if (distEdge < specBand) {
        float rimF = 1.0 - (distEdge / specBand);
        float topLeft = max(0.0, dot(n, normalize(float2(-0.65, -0.75))));
        float botRight = max(0.0, dot(n, normalize(float2(0.65, 0.75))));
        float gleam = (0.30 + topLeft * 0.90 + botRight * 0.40) * rimF * rimF * specular;
        col = clamp(col + half3(gleam * 0.85), half3(0.0), half3(1.0));
    }

    // Crisp 1.6px outer crystalline glass bevel line
    if (distEdge < 1.8) {
        float rimLine = (1.0 - distEdge / 1.8) * specular * 0.72;
        col = clamp(col + half3(rimLine), half3(0.0), half3(1.0));
    }

    return half4(col, half(edgeAlpha));
}
"""

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun buildLiquidGlassRenderEffect(
    widthPx: Float,
    heightPx: Float,
    cornerRadiusPx: Float,
    density: Float,
    cfg: GlassConfig,
    zoom: Float = 1.0f,
    overrideBlurDp: Float? = null,
    overrideAlpha: Float? = null,
    overrideRefractBoost: Float = 1.0f,
    overrideChromaBoost: Float = 1.0f
): RenderEffect {
    val (cA, cB) = cfg.tintColors()
    val shader = RuntimeShader(LIQUID_GLASS_AGSL).apply {
        setFloatUniform("resolution", widthPx.coerceAtLeast(2f), heightPx.coerceAtLeast(2f))
        setFloatUniform("cornerRadius", cornerRadiusPx)
        setFloatUniform("refractPx", cfg.refract * density * 0.65f * overrideRefractBoost)
        setFloatUniform("chromaPx", cfg.chroma * density * 0.60f * overrideChromaBoost)
        setFloatUniform("alphaTint", (overrideAlpha ?: (cfg.alpha / 100f)).coerceIn(0f, 0.90f))
        setFloatUniform("tintColorA", cA.red, cA.green, cA.blue, 1f)
        setFloatUniform("tintColorB", cB.red, cB.green, cB.blue, 1f)
        setFloatUniform("specular", (cfg.specular / 100f).coerceIn(0f, 1f))
        setFloatUniform("rimThick", minOf(heightPx * 0.46f, 22f * density))
        setFloatUniform("zoom", zoom.coerceAtLeast(1f))
    }
    val refractEffect = RenderEffect.createRuntimeShaderEffect(shader, "content")
    val blurDp = overrideBlurDp ?: cfg.blur.toFloat()
    val blurPx = (blurDp * density * 0.55f).coerceAtLeast(0f)
    return if (blurPx >= 0.8f) {
        val blurEffect = RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
        RenderEffect.createChainEffect(refractEffect, blurEffect)
    } else {
        refractEffect
    }
}

@Composable
fun LiquidGlassBackdropHost(
    modifier: Modifier = Modifier,
    overlayContent: @Composable BoxScope.() -> Unit,
    backdropContent: @Composable BoxScope.() -> Unit
) {
    val backdropLayer = rememberGraphicsLayer()
    val state = remember(backdropLayer) { LiquidGlassBackdropState(backdropLayer) }

    Box(
        modifier = modifier.onGloballyPositioned { coords ->
            state.rootOffset = coords.positionInRoot()
        }
    ) {
        // IMPORTANT: backdropContent must NOT see LocalLiquidBackdrop (prevents recursive GraphicsLayer draw crash
        // when inline buttons inside backdropContent have Liquid Glass turned ON!).
        CompositionLocalProvider(LocalLiquidBackdrop provides null) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .drawWithContent {
                        backdropLayer.record {
                            this@drawWithContent.drawContent()
                        }
                        drawLayer(backdropLayer)
                    },
                content = backdropContent
            )
        }
        // Only overlayContent (Floating Bottom Dock & Interactive Preview) samples the live recorded backdropLayer!
        CompositionLocalProvider(LocalLiquidBackdrop provides state) {
            overlayContent()
        }
    }
}

@Composable
fun LiquidGlassSurface(
    config: GlassConfig,
    cornerRadius: Dp,
    modifier: Modifier = Modifier,
    backdropState: LiquidGlassBackdropState? = LocalLiquidBackdrop.current,
    zoom: Float = 1.0f,
    overrideBlurDp: Float? = null,
    overrideAlpha: Float? = null,
    overrideRefractBoost: Float = 1.0f,
    overrideChromaBoost: Float = 1.0f,
    content: @Composable BoxScope.() -> Unit = {}
) {
    val density = LocalDensity.current.density
    val cornerPx = cornerRadius.value * density
    var myPos by remember { mutableStateOf(Offset.Zero) }
    var mySize by remember { mutableStateOf(Size.Zero) }

    val shape = RoundedCornerShape(cornerRadius)
    val rimAlpha = ((config.specular / 100f) * 0.55f).coerceIn(0.10f, 0.75f)
    val (cA, cB) = config.tintColors()

    Box(
        modifier = modifier
            .onGloballyPositioned { coords ->
                myPos = coords.positionInRoot()
                mySize = Size(coords.size.width.toFloat(), coords.size.height.toFloat())
            }
            .clip(shape)
    ) {
        if (backdropState != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && mySize.width > 2f && mySize.height > 2f) {
            val relX = myPos.x - backdropState.rootOffset.x
            val relY = myPos.y - backdropState.rootOffset.y
            val renderEffect = remember(
                mySize.width, mySize.height, cornerPx, zoom, overrideBlurDp, overrideAlpha,
                overrideRefractBoost, overrideChromaBoost,
                config.refract, config.chroma, config.blur, config.alpha, config.specular,
                config.tintLum, config.tintMode, config.gradIndex,
                config.gradColorA, config.gradColorB, config.gradIntensity
            ) {
                buildLiquidGlassRenderEffect(
                    mySize.width, mySize.height, cornerPx, density, config,
                    zoom, overrideBlurDp, overrideAlpha, overrideRefractBoost, overrideChromaBoost
                ).asComposeRenderEffect()
            }
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        this.renderEffect = renderEffect
                        clip = true
                        this.shape = shape
                    }
                    .drawWithContent {
                        withTransform({
                            translate(left = -relX, top = -relY)
                        }) {
                            drawLayer(backdropState.layer)
                        }
                    }
            )
        } else {
            // Safe crisp translucent glass surface for inline buttons (zero recursive GraphicsLayer crash!)
            val a = (overrideAlpha ?: (config.alpha / 100f)).coerceIn(0.14f, 0.88f)
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(Brush.linearGradient(listOf(cA.copy(alpha = a), cB.copy(alpha = (a * 0.85f).coerceAtLeast(0.10f)))), shape)
                    .border(
                        width = 1.2.dp,
                        brush = Brush.linearGradient(
                            listOf(
                                Color.White.copy(alpha = rimAlpha),
                                Color.White.copy(alpha = rimAlpha * 0.25f),
                                Color.White.copy(alpha = rimAlpha * 0.55f)
                            )
                        ),
                        shape = shape
                    )
            )
        }
        content()
    }
}

data class DockTabSpec(
    val label: String,
    val icon: ImageVector,
    val badgeCount: Int = 0,
    val progress: Float? = null
)

/**
 * ORIGINOS / iOS 26 INTERACTIVE SWELLING LIQUID GLASS DROPLET DOCK!
 * Matches the user's screen recording 1:1:
 * - Outer frosted translucent pill (blurring the live scrolling screen behind it)
 * - Icon + Label tabs inside
 * - Press, hold, drag horizontally, or tap any tab -> the Liquid Glass Droplet SWELLS UP
 *   (bulging above & below the dock!), stretches with velocity jelly physics, turns into a
 *   crystal-clear GPU magnifying lens with prismatic RGB rim dispersion, glides right over
 *   the icons & labels bending/magnifying them in real time, and springs back smoothly on release!
 */
@Composable
fun LiquidGlassDropletDock(
    tabs: List<DockTabSpec>,
    selectedIndex: Int,
    glassConfig: GlassConfig,
    isDark: Boolean,
    accentHighlight: Color,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier,
    outerBackdrop: LiquidGlassBackdropState? = LocalLiquidBackdrop.current
) {
    val density = LocalDensity.current.density
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var dockWidthPx by remember { mutableFloatStateOf(0f) }
    val dockHeightDp = 64.dp
    val tabCount = tabs.size.coerceAtLeast(1)

    // Continuous droplet center fraction [0 .. tabCount - 1]
    val dropletIndex = remember { Animatable(selectedIndex.toFloat()) }
    var isInteracting by remember { mutableStateOf(false) }
    var dragVelocity by remember { mutableFloatStateOf(0f) }
    var lastHapticTab by remember { mutableIntStateOf(selectedIndex) }

    LaunchedEffect(selectedIndex) {
        if (!isInteracting) {
            dropletIndex.animateTo(
                targetValue = selectedIndex.toFloat(),
                animationSpec = spring(
                    dampingRatio = 0.86f,
                    stiffness = 620f
                )
            )
        }
    }

    // Crisp, taut swelling spring (no overly floppy bounce!)
    val swell by animateFloatAsState(
        targetValue = if (isInteracting) 1f else 0f,
        animationSpec = spring(
            dampingRatio = 0.84f,
            stiffness = 580f
        ),
        label = "dropletSwell"
    )
    // Subtle restrained horizontal stretch while gliding fast
    val jellyStretch by animateFloatAsState(
        targetValue = (abs(dragVelocity) / 3600f).coerceIn(0f, 0.05f),
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 620f),
        label = "jellyStretch"
    )

    val dockLayer = rememberGraphicsLayer()
    val dockBackdropState = remember(dockLayer) { LiquidGlassBackdropState(dockLayer) }
    val txtCol = if (glassConfig.enabled && glassConfig.btnDock) {
        glassConfig.textColor(if (isDark) Color(0xFFF5F3EE) else Color(0xFF1C1917))
    } else {
        if (isDark) Color(0xFFF5F3EE) else Color(0xFF1C1917)
    }

    // Outer wrapper gives 14dp vertical breathing room so the swollen droplet can visibly bulge above & below the dock!
    Box(
        modifier = modifier
            .height(dockHeightDp + 24.dp)
            .onGloballyPositioned { coords ->
                dockBackdropState.rootOffset = coords.positionInRoot()
            }
            .pointerInput(tabCount, dockWidthPx) {
                if (dockWidthPx <= 1f) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    isInteracting = true
                    dragVelocity = 0f
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)

                    val segW = dockWidthPx / tabCount
                    val downIdx = ((down.position.x / segW) - 0.5f).coerceIn(0f, (tabCount - 1).toFloat())
                    scope.launch {
                        dropletIndex.animateTo(downIdx, spring(dampingRatio = 0.86f, stiffness = 650f))
                    }

                    var lastX = down.position.x
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull() ?: break
                        if (!change.pressed) {
                            change.consume()
                            val targetTab = ((lastX / segW) - 0.5f).roundToInt().coerceIn(0, tabCount - 1)
                            dragVelocity = 0f
                            scope.launch {
                                dropletIndex.animateTo(
                                    targetTab.toFloat(),
                                    spring(dampingRatio = 0.86f, stiffness = 620f)
                                )
                                delay(70)
                                isInteracting = false
                            }
                            onSelectTab(targetTab)
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            break
                        }
                        val dx = change.position.x - lastX
                        lastX = change.position.x
                        dragVelocity = dx * 28f
                        val newIdx = ((change.position.x / segW) - 0.5f).coerceIn(0f, (tabCount - 1).toFloat())
                        val nearest = newIdx.roundToInt().coerceIn(0, tabCount - 1)
                        if (nearest != lastHapticTab) {
                            lastHapticTab = nearest
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        scope.launch { dropletIndex.snapTo(newIdx) }
                        change.consume()
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        // LAYER 1: Outer Frosted Glass Dock Pill + Tab Icons/Labels (recorded into dockLayer for the droplet to refract!)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(dockHeightDp)
                .onSizeChanged { dockWidthPx = it.width.toFloat() }
                .drawWithContent {
                    dockLayer.record {
                        this@drawWithContent.drawContent()
                    }
                    drawLayer(dockLayer)
                }
        ) {
            if (glassConfig.enabled && glassConfig.btnDock) {
                LiquidGlassSurface(
                    config = glassConfig,
                    cornerRadius = 999.dp,
                    backdropState = outerBackdrop,
                    modifier = Modifier
                        .fillMaxSize()
                        .vexelGlitchBorder(isDark = isDark, cornerRadius = 999.dp, strokeWidth = 1.15.dp)
                ) {}
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (isDark) Color(0xFF1C1C1E) else Color.White)
                        .vexelGlitchBorder(isDark = isDark, cornerRadius = 999.dp, strokeWidth = 1.15.dp)
                )
            }

            // Calm idle active pill (fades out smoothly when the swollen Liquid Glass Droplet takes over!)
            if (dockWidthPx > 1f) {
                val segW = dockWidthPx / tabCount
                val pillW = (segW - 10f * density).coerceAtLeast(48f * density)
                val pillLeft = (dropletIndex.value * segW + (segW - pillW) * 0.5f).roundToInt()
                val idleAlpha = (1f - swell).coerceIn(0f, 1f)
                if (idleAlpha > 0.02f) {
                    val idleFill = if (isDark) Color.White.copy(alpha = 0.14f * idleAlpha) else Color.Black.copy(alpha = 0.07f * idleAlpha)
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .offset { IntOffset(pillLeft, 0) }
                            .width((pillW / density).dp)
                            .height(dockHeightDp - 10.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(idleFill)
                    )
                }
            }

            // Tab Icons + Labels
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val currentNearest = dropletIndex.value.roundToInt().coerceIn(0, tabCount - 1)
                tabs.forEachIndexed { idx, tab ->
                    val isUnderDroplet = idx == currentNearest
                    val itemColor by animateColorAsState(
                        targetValue = if (isUnderDroplet) accentHighlight else txtCol.copy(alpha = 0.72f),
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "tabColor$idx"
                    )
                    Column(
                        modifier = Modifier.weight(1f).fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (tab.progress != null) {
                                androidx.compose.material3.CircularProgressIndicator(
                                    progress = { tab.progress.coerceIn(0.05f, 1f) },
                                    modifier = Modifier.size(30.dp),
                                    strokeWidth = 2.dp,
                                    color = accentHighlight,
                                    trackColor = txtCol.copy(alpha = 0.18f)
                                )
                            }
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                                tint = itemColor,
                                modifier = Modifier.size(if (tab.progress != null) 18.dp else 22.dp)
                            )
                            if (tab.progress == null && tab.badgeCount > 0) {
                                if (tab.badgeCount == 1) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .offset(x = 4.dp, y = (-2).dp)
                                            .size(8.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(Color(0xFF30D158))
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .offset(x = 8.dp, y = (-4).dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(Color(0xFF30D158))
                                            .padding(horizontal = 4.5.dp, vertical = 0.5.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = if (tab.badgeCount > 9) "9+" else "${tab.badgeCount}",
                                            color = Color.White,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = if (tab.progress != null) "${(tab.progress * 100).toInt().coerceIn(0, 100)}%" else tab.label,
                            color = if (tab.progress != null) accentHighlight else itemColor,
                            fontSize = 11.sp,
                            fontWeight = if (isUnderDroplet || tab.progress != null) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // LAYER 2: THE SWELLING CRYSTAL-CLEAR MAGNIFYING LIQUID GLASS DROPLET!
        // Visible whenever pressed / dragging / switching tabs (exactly like 00:00-00:02 & 00:07 in the video!)
        if (dockWidthPx > 1f && swell > 0.02f) {
            val segW = dockWidthPx / tabCount
            val baseW = (segW + 6f * density).coerceAtLeast(68f * density)
            val swollenW = baseW * (1f + 0.05f * swell + jellyStretch)
            val swollenH = (dockHeightDp.value * (1f + 0.13f * swell - jellyStretch * 0.20f)).dp
            val centerX = (dropletIndex.value + 0.5f) * segW
            val leftPx = (centerX - swollenW * 0.5f).coerceIn(0f, (dockWidthPx - swollenW).coerceAtLeast(0f))

            LiquidGlassSurface(
                config = glassConfig,
                cornerRadius = 999.dp,
                backdropState = dockBackdropState,
                zoom = 1f + 0.07f * swell,
                overrideBlurDp = 0f,
                overrideAlpha = (glassConfig.alpha / 100f) * 0.25f,
                overrideRefractBoost = 1.35f,
                overrideChromaBoost = 1.55f,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .offset { IntOffset(leftPx.roundToInt(), 0) }
                    .width((swollenW / density).dp)
                    .height(swollenH)
                    .graphicsLayer { alpha = swell.coerceIn(0f, 1f) }
                    .border(
                        width = 1.4.dp,
                        color = Color.White.copy(alpha = 0.72f * swell),
                        shape = RoundedCornerShape(999.dp)
                    )
            ) {}
        }
    }
}

