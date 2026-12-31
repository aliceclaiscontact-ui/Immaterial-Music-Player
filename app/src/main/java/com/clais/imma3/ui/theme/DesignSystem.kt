package com.clais.imma3.ui.theme

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import com.styropyr0.prismal.PrismalBackdrop
import com.styropyr0.prismal.drawPrismalGlass
import com.styropyr0.prismal.effects.colorControls
import com.styropyr0.prismal.effects.prismalAGSLShaderEffect
import com.styropyr0.prismal.effects.prismalBlur
import com.styropyr0.prismal.shapes.PrismalRoundedRectangle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.clais.imma3.domain.model.LompeedVisualStyle


/** Live backdrop shared by floating glass controls. */
val LocalLompeedGlassBackdrop = staticCompositionLocalOf<PrismalBackdrop?> { null }

/**
 * Snell-law liquid lens for floating controls and sheets.
 *
 * The backdrop is sampled only inside the rounded glass shape. The custom AGSL
 * pass bends the sample around a shallow convex edge and computes R/G/B rays
 * with slightly different refractive indices. UI content is drawn afterwards,
 * so labels and icons remain crisp.
 */
private val LompeedSnellGlassShader = """
uniform shader content;
uniform float2 size;
uniform float2 offset;
uniform float cornerRadius;
uniform float refractionHeightPx;
uniform float lensDepthPx;
uniform float lensPathPx;
uniform float refractiveIndex;
uniform float dispersionIndex;
uniform float rimStrength;

const float PI = 3.14159265;

float lompeedRoundedRectDistance(float2 p, float2 halfSize, float radius) {
    float2 q = abs(p) - (halfSize - float2(radius));
    float outside = length(max(q, 0.0)) - radius;
    float inside = min(max(q.x, q.y), 0.0);
    return outside + inside;
}

float2 lompeedRoundedRectNormal(float2 p, float2 halfSize, float radius) {
    float2 q = abs(p) - (halfSize - float2(radius));
    if (q.x > 0.0 || q.y > 0.0) {
        float2 radial = max(q, 0.0);
        return sign(p) * normalize(radial + float2(0.00001));
    }
    float useX = step(q.y, q.x);
    return sign(p) * float2(useX, 1.0 - useX);
}

/*
 * Snell's law in vector form:
 * n1 * sin(alpha) = n2 * sin(beta).
 * Incident light travels from air (n1 = 1.0) into glass (n2 ~= 1.46).
 * The returned XY direction is projected back onto the screen plane.
 */
float2 lompeedSnellOffset(float2 edgeNormal, float edgeProfile, float glassIndex) {
    float slope = (lensDepthPx / max(refractionHeightPx, 1.0)) * sin(PI * edgeProfile);
    float3 surfaceNormal = normalize(float3(-edgeNormal * slope, 1.0));
    float3 incidentDirection = float3(0.0, 0.0, -1.0);

    float eta = 1.0 / max(glassIndex, 1.0001);
    float cosAlpha = clamp(dot(-incidentDirection, surfaceNormal), 0.0, 1.0);
    float discriminant = max(1.0 - eta * eta * (1.0 - cosAlpha * cosAlpha), 0.0);
    float3 transmittedDirection =
        eta * incidentDirection +
        (eta * cosAlpha - sqrt(discriminant)) * surfaceNormal;

    return (transmittedDirection.xy / max(abs(transmittedDirection.z), 0.25)) * lensPathPx;
}

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 centered = (coord + offset) - halfSize;
    float radius = min(cornerRadius, min(halfSize.x, halfSize.y));
    float signedDistance = lompeedRoundedRectDistance(centered, halfSize, radius);

    if (signedDistance > 0.0) {
        return content.eval(coord);
    }

    float insideDistance = max(-signedDistance, 0.0);
    if (insideDistance >= refractionHeightPx) {
        return content.eval(coord);
    }

    float edgeProfile = clamp(insideDistance / max(refractionHeightPx, 1.0), 0.0, 1.0);
    float2 edgeNormal = lompeedRoundedRectNormal(centered, halfSize, radius);

    // Shorter wavelengths have a slightly higher refractive index in glass.
    float2 redOffset = lompeedSnellOffset(edgeNormal, edgeProfile, refractiveIndex - dispersionIndex);
    float2 greenOffset = lompeedSnellOffset(edgeNormal, edgeProfile, refractiveIndex);
    float2 blueOffset = lompeedSnellOffset(edgeNormal, edgeProfile, refractiveIndex + dispersionIndex);

    half4 redSample = content.eval(coord + redOffset);
    half4 greenSample = content.eval(coord + greenOffset);
    half4 blueSample = content.eval(coord + blueOffset);

    // A low-energy Fresnel-like inner rim: soft all around, never a broad white band.
    float rimDistance = (insideDistance - 2.4) / 3.8;
    float rimHighlight = rimStrength * exp(-(rimDistance * rimDistance));
    half3 refractedColor = half3(redSample.r, greenSample.g, blueSample.b);
    refractedColor = clamp(refractedColor + half3(rimHighlight), half3(0.0), half3(1.0));

    return half4(refractedColor, greenSample.a);
}
"""

@Composable
fun Modifier.prismalDynamicGlassSurface(
    shape: androidx.compose.ui.graphics.Shape,
    cornerRadius: Dp = 22.dp,
    surfaceColor: Color,
    primaryColor: Color,
    isLightMode: Boolean,
    depth: Float = 1f,
    bend: Float = 0.55f,
    dispersion: Float = 0.012f,
    rimShine: Float = 0.72f,
    blurIntensity: Float = 18f
): Modifier {
    val backdrop = LocalLompeedGlassBackdrop.current ?: return liquidGlassSurface(
        shape, surfaceColor, primaryColor, isLightMode, depth
    )
    val density = LocalDensity.current
    val radiusPx = with(density) { cornerRadius.toPx() }
    val normalizedDepth = depth.coerceIn(0f, 1.5f) / 1.5f
    val normalizedBend = bend.coerceIn(0f, 1f)
    val normalizedRim = rimShine.coerceIn(0f, 1f)
    // Small dock buttons are shallow lenses: the edge refraction must reach
    // across most of their height or it becomes invisible at normal phone scale.
    val refractionHeightPx = with(density) { (36f + normalizedBend * 16f).dp.toPx() }
    val lensDepthPx = with(density) { (5.8f + normalizedDepth * 1.8f + normalizedBend * 2.8f).dp.toPx() }
    val lensPathPx = with(density) { (15f + normalizedBend * 12f + normalizedDepth * 2f).dp.toPx() }
    val lensPaddingPx = with(density) { 10.dp.toPx() }
    // Keep blur in a modest range: visibly frosted without turning the dock into
    // a large, continuously expensive full-screen blur.
    val blurRadiusPx = with(density) { (2.8f + blurIntensity.coerceIn(0f, 32f) / 32f * 1.5f).dp.toPx() }
    val rimStrength = (0.075f + normalizedRim * 0.105f) * if (isLightMode) 1.08f else 1f
    val dispersionValue = 0.006f + dispersion.coerceIn(0f, 0.08f) * 0.24f

    return this
        .shadow((6f + depth.coerceIn(0f, 1.5f) * 5f).dp, shape)
        .drawPrismalGlass(
            backdrop = backdrop,
            shape = { PrismalRoundedRectangle(cornerRadius) },
            effects = {
                colorControls(
                    saturation = 1.035f,
                    contrast = 1.008f
                )
                prismalBlur(blurRadiusPx)
                padding = maxOf(padding, lensPaddingPx)

                val sampleSize = size
                val sampleOffset = padding
                prismalAGSLShaderEffect(
                    key = "LompeedSnellLiquidGlassV1",
                    shaderString = LompeedSnellGlassShader,
                    uniformShaderName = "content"
                ) {
                    setFloatUniform("size", sampleSize.width, sampleSize.height)
                    setFloatUniform("offset", -sampleOffset, -sampleOffset)
                    setFloatUniform("cornerRadius", radiusPx)
                    setFloatUniform("refractionHeightPx", refractionHeightPx)
                    setFloatUniform("lensDepthPx", lensDepthPx)
                    setFloatUniform("lensPathPx", lensPathPx)
                    setFloatUniform("refractiveIndex", 1.46f)
                    setFloatUniform("dispersionIndex", dispersionValue)
                    setFloatUniform("rimStrength", rimStrength)
                }
            },
            specular = null,
            depthShadow = null,
            depthInset = null,
            onDrawSurface = {
                // A flat, low-opacity veil keeps contrast without creating light-theme bands.
                drawRect(
                    if (isLightMode) Color.White.copy(alpha = 0.14f)
                    else surfaceColor.copy(alpha = 0.24f)
                )
                drawRect(
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = if (isLightMode) 0.24f else 0.18f),
                            Color.White.copy(alpha = 0.045f),
                            Color.Transparent,
                            surfaceColor.copy(alpha = 0.14f)
                        )
                    )
                )
                drawLine(
                    brush = Brush.horizontalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.08f),
                            Color.White.copy(alpha = if (isLightMode) 0.72f else 0.58f),
                            primaryColor.copy(alpha = 0.28f),
                            Color.White.copy(alpha = 0.10f)
                        )
                    ),
                    start = androidx.compose.ui.geometry.Offset(0f, 1.2f),
                    end = androidx.compose.ui.geometry.Offset(size.width, 1.2f),
                    strokeWidth = 1.2f
                )
                drawRect(primaryColor.copy(alpha = if (isLightMode) 0.032f else 0.045f))
            }
        )
        .border(
            0.8.dp,
            Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = if (isLightMode) 0.60f else 0.42f),
                    Color.White.copy(alpha = 0.10f),
                    primaryColor.copy(alpha = 0.18f),
                    Color.White.copy(alpha = if (isLightMode) 0.32f else 0.24f)
                )
            ),
            shape
        )
}



object MMPShapeRadii {
    val small = 12.dp
    val medium = 16.dp
    val large = 24.dp
}

/**
 * Compatibility surface retained for existing call sites while old Glass
 * layouts are migrated. Apple uses a restrained, opaque-enough material:
 * no lens refraction, chromatic dispersion, or heavy blur.
 */
fun Modifier.liquidGlassSurface(
    shape: androidx.compose.ui.graphics.Shape,
    surfaceColor: Color,
    primaryColor: Color,
    isLightMode: Boolean,
    depth: Float = 1f
): Modifier {
    val topTint = if (isLightMode) Color.White.copy(alpha = 0.66f) else Color(0xFFB9D9F5).copy(alpha = 0.20f)
    val midTint = if (isLightMode) Color(0xFFEAF3FC).copy(alpha = 0.56f) else Color(0xFF243B56).copy(alpha = 0.54f)
    val baseTint = if (isLightMode) Color(0xFFDCE8F4).copy(alpha = 0.72f) else Color(0xFF101B2A).copy(alpha = 0.78f)
    val rim = Brush.linearGradient(
        listOf(
            Color.White.copy(alpha = if (isLightMode) 0.88f else 0.56f),
            Color.White.copy(alpha = 0.10f),
            primaryColor.copy(alpha = 0.34f),
            Color.White.copy(alpha = 0.42f)
        )
    )
    return this
        .shadow((8f + depth.coerceIn(0f, 1.5f) * 10f).dp, shape)
        .clip(shape)
        .background(Brush.verticalGradient(listOf(topTint, midTint, surfaceColor.copy(alpha = 0.24f), baseTint)))
        .border(1.15.dp, rim, shape)
}

private data class NavDestination(
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val label: String
)

@Composable
fun ExpressiveNavigationBar(
    selectedTab: Int,
    primaryColor: Color,
    textColor: Color,
    surfaceColor: Color,
    isLightMode: Boolean,
    visualStyle: LompeedVisualStyle = LompeedVisualStyle.EXPRESSIVE,
    glassBend: Float = 0.18f,
    glassDepth: Float = 0.22f,
    glassDispersion: Float = 0.035f,
    rimShine: Float = 0.55f,
    glassZoom: Float = 1.025f,
    blurIntensity: Float = 18f,
    motionScale: Float = 1f,
    motionDurationMs: Int = 220,
    onTabSelected: (Int) -> Unit
) {
    val destinations = listOf(
        NavDestination(Icons.Filled.Home, "Главная"),
        NavDestination(Icons.Filled.LibraryMusic, "Медиатека"),
        NavDestination(Icons.Filled.CloudQueue, "Стриминг"),
        NavDestination(Icons.Filled.Settings, "Настройки")
    )

    when (visualStyle) {
        LompeedVisualStyle.EXPRESSIVE -> ExpandingNavigationDock(
            destinations, selectedTab, primaryColor, textColor, surfaceColor,
            motionScale, motionDurationMs, onTabSelected
        )
        LompeedVisualStyle.APPLE -> LiquidGlassNavigationDock(
            destinations, selectedTab, primaryColor, textColor, surfaceColor,
            isLightMode, glassBend, glassDepth, glassDispersion, rimShine,
            glassZoom, blurIntensity, motionScale, motionDurationMs, onTabSelected
        )
        LompeedVisualStyle.MINIMALISM -> MinimalNavigationDock(
            destinations, selectedTab, primaryColor, textColor, onTabSelected
        )
        LompeedVisualStyle.IOS_15 -> IOS15NavigationBar(
            destinations, selectedTab, primaryColor, textColor, surfaceColor, onTabSelected
        )
    }
}

@Composable
private fun AppleMusicNavigationDock(
    destinations: List<NavDestination>,
    selectedTab: Int,
    primaryColor: Color,
    textColor: Color,
    surfaceColor: Color,
    onTabSelected: (Int) -> Unit
) {
    val shape = RoundedCornerShape(50.dp)
    Row(
        modifier = Modifier.fillMaxWidth()
            .shadow(10.dp, shape)
            .clip(shape)
            .background(surfaceColor.copy(alpha = 0.96f))
            .border(1.dp, textColor.copy(alpha = 0.13f), shape)
            .padding(horizontal = 4.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        destinations.forEachIndexed { index, destination ->
            val selected = selectedTab == index
            androidx.compose.foundation.layout.Column(
                modifier = Modifier.weight(1f).heightIn(min = 54.dp)
                    .clip(RoundedCornerShape(50.dp))
                    .clickable(role = Role.Tab) { onTabSelected(index) }
                    .semantics { this.selected = selected }
                    .padding(horizontal = 2.dp, vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Icon(
                    destination.icon,
                    contentDescription = destination.label,
                    tint = if (selected) primaryColor else textColor.copy(alpha = 0.72f),
                    modifier = Modifier.size(23.dp)
                )
                Text(
                    destination.label,
                    color = if (selected) primaryColor else textColor.copy(alpha = 0.72f),
                    fontSize = 10.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
private fun ExpandingNavigationDock(
    destinations: List<NavDestination>,
    selectedTab: Int,
    primaryColor: Color,
    textColor: Color,
    surfaceColor: Color,
    motionScale: Float,
    motionDurationMs: Int,
    onTabSelected: (Int) -> Unit
) {
    val transitionDuration = (motionDurationMs * motionScale.coerceIn(0f, 2f)).toInt().coerceIn(0, 1000)
    val dockShape = RoundedCornerShape(50.dp)
    Row(
        modifier = Modifier.fillMaxWidth()
            .shadow(8.dp, dockShape)
            .clip(dockShape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        surfaceColor.copy(alpha = 0.98f),
                        surfaceColor.copy(alpha = 0.90f)
                    )
                )
            )
            .border(1.dp, textColor.copy(alpha = 0.07f), dockShape)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        destinations.forEachIndexed { index, destination ->
            val selected = selectedTab == index
            val weight by animateFloatAsState(
                targetValue = if (selected) 1.55f else 0.95f,
                animationSpec = if (motionScale <= 0f) androidx.compose.animation.core.snap() else spring(
                    dampingRatio = 0.82f,
                    stiffness = 520f / motionScale.coerceIn(0.5f, 2f)
                ),
                label = "lompeed-dock-weight-$index"
            )
            val selectedContainerColor by animateColorAsState(
                targetValue = if (selected) primaryColor else Color.Transparent,
                animationSpec = tween(transitionDuration),
                label = "lompeed-dock-container-$index"
            )
            val contentColor by animateColorAsState(
                targetValue = if (selected) contentOn(primaryColor) else textColor,
                animationSpec = tween(transitionDuration),
                label = "lompeed-dock-content-$index"
            )
            val interactionSource = remember(index) { MutableInteractionSource() }
            val pressed by interactionSource.collectIsPressedAsState()
            val pressScale by animateFloatAsState(
                targetValue = if (pressed) 0.965f else 1f,
                animationSpec = spring(dampingRatio = 0.78f, stiffness = 620f),
                label = "lompeed-dock-press-$index"
            )
            val iconScale by animateFloatAsState(
                targetValue = if (selected) 1.08f else 1f,
                animationSpec = spring(
                    dampingRatio = 0.72f,
                    stiffness = 620f / motionScale.coerceIn(0.5f, 2f)
                ),
                label = "lompeed-dock-icon-$index"
            )
            Row(
                modifier = Modifier.weight(weight).height(56.dp)
                    .graphicsLayer { scaleX = pressScale; scaleY = pressScale }
                    .shadow(if (selected) 5.dp else 0.dp, RoundedCornerShape(50.dp))
                    .clip(RoundedCornerShape(50.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                selectedContainerColor,
                                selectedContainerColor.copy(alpha = selectedContainerColor.alpha * 0.88f)
                            )
                        )
                    )
                    .semantics { this.selected = selected }
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Tab,
                        onClick = { onTabSelected(index) }
                    )
                    .padding(horizontal = if (selected) 12.dp else 4.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    destination.icon,
                    contentDescription = destination.label,
                    tint = contentColor,
                    modifier = Modifier.size(21.dp).graphicsLayer {
                        scaleX = iconScale
                        scaleY = iconScale
                    }
                )
                AnimatedVisibility(
                    visible = selected,
                    enter = fadeIn(tween(180)) + expandHorizontally(tween(220)),
                    exit = fadeOut(tween(120)) + shrinkHorizontally(tween(160))
                ) {
                    Text(
                        destination.label,
                        color = contentColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun LiquidGlassNavigationDock(
    destinations: List<NavDestination>,
    selectedTab: Int,
    primaryColor: Color,
    textColor: Color,
    surfaceColor: Color,
    isLightMode: Boolean,
    glassBend: Float,
    glassDepth: Float,
    glassDispersion: Float,
    rimShine: Float,
    glassZoom: Float,
    blurIntensity: Float,
    motionScale: Float,
    motionDurationMs: Int,
    onTabSelected: (Int) -> Unit
) {
    val shape = RoundedCornerShape(50.dp)
    val transitionDuration = (motionDurationMs * motionScale.coerceIn(0f, 2f)).toInt().coerceIn(0, 1000)
    val materialDepth = (
        0.78f +
            glassDepth.coerceIn(0f, 1f) * 0.32f +
            glassBend.coerceIn(0f, 1f) * 0.10f +
            glassDispersion.coerceIn(0f, 0.2f) * 0.25f +
            rimShine.coerceIn(0f, 1f) * 0.06f +
            blurIntensity.coerceIn(0f, 32f) / 180f
        ).coerceIn(0.65f, 1.45f)

    Row(
        modifier = Modifier.fillMaxWidth()
            .prismalDynamicGlassSurface(
                shape = shape,
                cornerRadius = 28.dp,
                surfaceColor = surfaceColor,
                primaryColor = primaryColor,
                isLightMode = isLightMode,
                depth = materialDepth,
                bend = glassBend,
                dispersion = glassDispersion,
                rimShine = rimShine,
                blurIntensity = blurIntensity
            )
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        destinations.forEachIndexed { index, destination ->
            val selected = selectedTab == index
            val tint = if (selected) contentOn(primaryColor) else textColor.copy(alpha = 0.88f)
            val selectedFill by animateColorAsState(
                targetValue = if (selected) primaryColor.copy(alpha = 0.48f) else Color.Transparent,
                animationSpec = tween(transitionDuration),
                label = "glass-dock-selected-fill-$index"
            )
            Row(
                modifier = Modifier.weight(1f).height(54.dp)
                    .clip(RoundedCornerShape(50.dp))
                    .background(selectedFill)
                    .border(
                        if (selected) 1.dp else 0.dp,
                        if (selected) Color.White.copy(alpha = 0.34f) else Color.Transparent,
                        RoundedCornerShape(50.dp)
                    )
                    .clickable { onTabSelected(index) }
                    .padding(horizontal = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(destination.icon, destination.label, tint = tint, modifier = Modifier.size(21.dp))
                AnimatedVisibility(
                    visible = selected,
                    enter = fadeIn(tween(transitionDuration)),
                    exit = fadeOut(tween((transitionDuration * 0.72f).toInt()))
                ) {
                    Text(
                        destination.label,
                        color = tint,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(start = 5.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MinimalNavigationDock(
    destinations: List<NavDestination>,
    selectedTab: Int,
    primaryColor: Color,
    textColor: Color,
    onTabSelected: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().height(52.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        destinations.forEachIndexed { index, destination ->
            val selected = selectedTab == index
            val scale by animateFloatAsState(
                if (selected) 1.08f else 1f,
                spring(dampingRatio = 0.78f, stiffness = 600f),
                label = "minimal-nav-scale-$index"
            )
            Box(
                modifier = Modifier.weight(1f).height(48.dp)
                    .graphicsLayer { scaleX = scale; scaleY = scale }
                    .clickable { onTabSelected(index) },
                contentAlignment = Alignment.Center
            ) {
                androidx.compose.foundation.layout.Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        destination.icon,
                        contentDescription = destination.label,
                        tint = if (selected) primaryColor else textColor.copy(alpha = 0.60f),
                        modifier = Modifier.size(22.dp)
                    )
                    Box(Modifier.width(if (selected) 16.dp else 4.dp).height(3.dp)
                        .clip(RoundedCornerShape(50.dp))
                        .background(if (selected) primaryColor else Color.Transparent))
                }
            }
        }
    }
}

@Composable
private fun IOS15NavigationBar(
    destinations: List<NavDestination>,
    selectedTab: Int,
    primaryColor: Color,
    textColor: Color,
    surfaceColor: Color,
    onTabSelected: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().height(62.dp)
            .background(surfaceColor),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        destinations.forEachIndexed { index, destination ->
            val selected = selectedTab == index
            androidx.compose.foundation.layout.Column(
                modifier = Modifier.weight(1f).clickable { onTabSelected(index) }.padding(vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Icon(
                    destination.icon,
                    contentDescription = destination.label,
                    tint = if (selected) primaryColor else textColor.copy(alpha = 0.58f),
                    modifier = Modifier.size(23.dp)
                )
                Text(
                    destination.label,
                    color = if (selected) primaryColor else textColor.copy(alpha = 0.58f),
                    fontSize = 10.sp,
                    maxLines = 1
                )
            }
        }
    }
}

private fun contentOn(color: Color): Color =
    if (color.luminance() > 0.45f) Color.Black else Color.White
