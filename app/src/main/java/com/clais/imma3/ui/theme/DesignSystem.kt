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
import androidx.compose.ui.graphics.drawscope.drawRect
import com.styropyr0.prismal.PrismalBackdrop
import com.styropyr0.prismal.drawPrismalGlass
import com.styropyr0.prismal.prismalGlassEffects
import com.styropyr0.prismal.effects.colorControls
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
 * AGSL-backed liquid glass for floating surfaces. On Android 13+ Prismal samples
 * the live screen layer and refracts it with an edge lens and chromatic dispersion.
 * Older Android versions automatically fall back to blur/frost.
 */
@Composable
fun Modifier.prismalDynamicGlassSurface(
    shape: androidx.compose.ui.graphics.Shape,
    cornerRadius: Dp = 22.dp,
    surfaceColor: Color,
    primaryColor: Color,
    isLightMode: Boolean,
    depth: Float = 1f
): Modifier {
    val backdrop = LocalLompeedGlassBackdrop.current
    if (backdrop == null) {
        return liquidGlassSurface(shape, surfaceColor, primaryColor, isLightMode, depth)
    }
    val density = LocalDensity.current
    return this
        .shadow((9f + depth.coerceIn(0f, 1.5f) * 12f).dp, shape)
        .clip(shape)
        .drawPrismalGlass(
            backdrop = backdrop,
            shape = { PrismalRoundedRectangle(cornerRadius) },
            effects = prismalGlassEffects(
                density = density,
                adaptiveLuminance = false
            ) {
                colorControls(saturation = 1.65f, contrast = 1.04f)
            },
            onDrawSurface = {
                drawRect(
                    if (isLightMode) Color.White.copy(alpha = 0.16f)
                    else surfaceColor.copy(alpha = 0.22f)
                )
                drawRect(primaryColor.copy(alpha = if (isLightMode) 0.035f else 0.07f))
            }
        )
        .border(
            1.dp,
            Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = if (isLightMode) 0.82f else 0.48f),
                    Color.White.copy(alpha = 0.10f),
                    primaryColor.copy(alpha = 0.30f),
                    Color.White.copy(alpha = 0.36f)
                )
            ),
            shape
        )
}

object Material3ExpressivePalette {
    const val Accent: Long = 0xFF6750A4L
    const val Secondary: Long = 0xFF625B71L
    const val Background: Long = 0xFF141218L
    const val Surface: Long = 0xFF211F26L
    const val LightBackground: Long = 0xFFF7F4FAL
    const val LightSurface: Long = 0xFFF0ECF4L
    const val DarkText: Long = 0xFFE6E1E9L
}

object MMPShapeRadii {
    val small = 12.dp
    val medium = 16.dp
    val large = 24.dp
}

/**
 * Layered Liquid Glass material used by cards and floating controls.
 * The translucent tint, specular top edge and cool rim keep the surface
 * readable while letting the screen's color field show through.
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
    val depthFactor = depth.coerceIn(0f, 1.5f) / 1.5f
    val innerGlow = Brush.radialGradient(
        colors = listOf(
            primaryColor.copy(alpha = if (isLightMode) 0.16f else 0.22f),
            Color.Transparent
        )
    )
    val specularSweep = Brush.linearGradient(
        colorStops = arrayOf(
            0.00f to Color.White.copy(alpha = if (isLightMode) 0.74f else 0.34f),
            0.16f to Color.White.copy(alpha = if (isLightMode) 0.30f else 0.14f),
            0.42f to Color.Transparent,
            0.78f to primaryColor.copy(alpha = 0.045f + depthFactor * 0.07f),
            1.00f to Color.White.copy(alpha = if (isLightMode) 0.16f else 0.10f)
        )
    )
    return this
        .shadow((9f + depth.coerceIn(0f, 1.5f) * 12f).dp, shape)
        .clip(shape)
        .background(Brush.verticalGradient(listOf(topTint, midTint, surfaceColor.copy(alpha = 0.20f), baseTint)), shape)
        .background(innerGlow, shape)
        .background(specularSweep, shape)
        .border(1.2.dp, rim, shape)
        .border(0.55.dp, Color.White.copy(alpha = if (isLightMode) 0.50f else 0.20f), shape)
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
        LompeedVisualStyle.LIQUID_GLASS -> LiquidGlassNavigationDock(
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
    val frost = (blurIntensity / 32f).coerceIn(0f, 1f)
    val glassTop = if (isLightMode) Color.White.copy(alpha = 0.48f + frost * 0.36f) else Color(0xFF344154).copy(alpha = 0.50f + frost * 0.36f)
    val glassBottom = if (isLightMode) Color(0xFFDDE7F2).copy(alpha = 0.42f + frost * 0.42f) else Color(0xFF111A28).copy(alpha = 0.48f + frost * 0.42f)
    val rim = (0.12f + rimShine.coerceIn(0f, 1f) * 0.36f).coerceIn(0.12f, 0.48f)
    val dispersion = glassDispersion.coerceIn(0f, 0.2f)
    val gloss = Brush.linearGradient(
        listOf(
            Color.White.copy(alpha = rim),
            primaryColor.copy(alpha = dispersion + glassBend.coerceIn(0f, 1f) * 0.12f),
            Color(0xFFB9E8FF).copy(alpha = dispersion + 0.06f),
            Color.White.copy(alpha = rim * 0.36f)
        )
    )

    Row(
        modifier = Modifier.fillMaxWidth()
            .prismalDynamicGlassSurface(
                shape = shape,
                cornerRadius = 28.dp,
                surfaceColor = glassBottom,
                primaryColor = primaryColor,
                isLightMode = isLightMode,
                depth = 0.85f + glassDepth.coerceIn(0f, 1f) * 0.55f
            )
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = if (isLightMode) 0.18f else 0.12f),
                        glassTop.copy(alpha = 0.10f),
                        Color.Transparent,
                        glassBottom.copy(alpha = 0.16f)
                    )
                ),
                shape
            )
            .border(0.8.dp, gloss, shape)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        destinations.forEachIndexed { index, destination ->
            val selected = selectedTab == index
            val itemWeight by animateFloatAsState(
                if (selected) 1.42f else 1f,
                spring(dampingRatio = 0.86f, stiffness = 430f / motionScale.coerceIn(0.65f, 1.6f)),
                label = "glass-dock-weight-$index"
            )
            val tint = if (selected) contentOn(primaryColor) else textColor.copy(alpha = 0.84f)
            Row(
                modifier = Modifier.weight(itemWeight).height(54.dp)
                    .graphicsLayer {
                        val zoom = if (selected) glassZoom.coerceIn(1f, 1.12f) else 1f
                        scaleX = zoom
                        scaleY = zoom
                    }
                    .clip(RoundedCornerShape(50.dp))
                    .background(
                        if (selected) Brush.verticalGradient(
                            listOf(primaryColor.copy(alpha = 0.52f), primaryColor.copy(alpha = 0.24f))
                        ) else Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent))
                    )
                    .border(if (selected) 1.dp else 0.dp, if (selected) Color.White.copy(alpha = 0.30f) else Color.Transparent, RoundedCornerShape(50.dp))
                    .clickable { onTabSelected(index) }
                    .padding(horizontal = if (selected) 12.dp else 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(destination.icon, destination.label, tint = tint, modifier = Modifier.size(22.dp))
                AnimatedVisibility(
                    visible = selected,
                    enter = fadeIn(tween(transitionDuration)),
                    exit = fadeOut(tween((transitionDuration * 0.72f).toInt()))
                ) {
                    Text(destination.label, color = tint, fontSize = 12.sp, maxLines = 1, modifier = Modifier.padding(start = 7.dp))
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
