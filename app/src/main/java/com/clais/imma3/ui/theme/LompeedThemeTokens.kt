package com.clais.imma3.ui.theme

import androidx.compose.ui.graphics.Color
import com.clais.imma3.domain.model.MMPThemeConfig
import com.clais.imma3.domain.model.LompeedVisualStyle
import com.clais.imma3.domain.model.ThemeMode

/**
 * Shared design tokens used by the app shell and screen-level components.
 * Values are resolved from one profile so visual styles stay consistent.
 */
data class LompeedThemeTokens(
    val backgroundHex: Long,
    val textColor: Color,
    val surfaceColor: Color,
    val cardCornerRadiusDp: Float,
    val innerCornerRadiusDp: Float,
    val usesGroupedSettings: Boolean,
    val usesGlassSurfaces: Boolean
) {
    companion object {
        fun resolve(config: MMPThemeConfig, isLightMode: Boolean): LompeedThemeTokens {
            val background = when (config.visualStyle) {
                LompeedVisualStyle.EXPRESSIVE -> when (config.themeMode) {
                    ThemeMode.ADAPTIVE -> 0xFF141218
                    ThemeMode.ADAPTIVE_LIGHT -> 0xFFF7F4FA
                    else -> config.bgHex
                }
                LompeedVisualStyle.LIQUID_GLASS -> if (isLightMode) 0xFFF0F4F9 else 0xFF0B111B
                LompeedVisualStyle.MINIMALISM -> if (isLightMode) 0xFFFAFAFA else 0xFF101010
                LompeedVisualStyle.IOS_15 -> if (isLightMode) 0xFFF2F2F7 else 0xFF000000
            }
            val text = when (config.visualStyle) {
                LompeedVisualStyle.EXPRESSIVE -> if (isLightMode) Color(0xFF1D1B20) else Color(0xFFE6E1E9)
                LompeedVisualStyle.LIQUID_GLASS -> if (isLightMode) Color(0xFF17202B) else Color(0xFFF0F5FC)
                LompeedVisualStyle.MINIMALISM -> if (isLightMode) Color(0xFF171717) else Color(0xFFF0F0F0)
                LompeedVisualStyle.IOS_15 -> if (isLightMode) Color(0xFF000000) else Color(0xFFF5F5F7)
            }
            val surface = when (config.visualStyle) {
                LompeedVisualStyle.EXPRESSIVE -> if (isLightMode) Color(0xFFF0ECF4) else Color(0xFF211F26)
                LompeedVisualStyle.LIQUID_GLASS -> {
                    val frostDensity = (0.44f + config.blurIntensity.coerceIn(0f, 32f) / 32f * 0.42f)
                    if (isLightMode) Color.White.copy(alpha = frostDensity)
                    else Color(0xFF243246).copy(alpha = frostDensity)
                }
                LompeedVisualStyle.MINIMALISM -> if (isLightMode) Color(0xFFF0F0F0) else Color(0xFF202020)
                LompeedVisualStyle.IOS_15 -> if (isLightMode) Color(0xFFFFFFFF) else Color(0xFF1C1C1E)
            }
            val radius = when (config.visualStyle) {
                LompeedVisualStyle.EXPRESSIVE -> 24f
                LompeedVisualStyle.LIQUID_GLASS -> config.cornerRadiusDp.coerceIn(20f, 34f)
                LompeedVisualStyle.MINIMALISM -> 12f
                LompeedVisualStyle.IOS_15 -> 13f
            }
            return LompeedThemeTokens(
                backgroundHex = background,
                textColor = text,
                surfaceColor = surface,
                cardCornerRadiusDp = radius,
                innerCornerRadiusDp = radius * 0.72f,
                usesGroupedSettings = config.visualStyle == LompeedVisualStyle.IOS_15,
                usesGlassSurfaces = config.visualStyle == LompeedVisualStyle.LIQUID_GLASS
            )
        }
    }
}
