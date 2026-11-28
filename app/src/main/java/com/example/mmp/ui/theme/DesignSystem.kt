package com.example.mmp.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.example.mmp.domain.model.ShapeStyle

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
    val medium = 22.dp
    val large = 30.dp
}

fun ShapeStyle.toCardShape(): Shape = RoundedCornerShape(MMPShapeRadii.large)

fun ShapeStyle.toExpressiveShape(): Shape = RoundedCornerShape(MMPShapeRadii.medium)

@Composable
fun FrostedDockBar(selectedTab: Int, primaryColor: Color, textColor: Color, surfaceColor: Color, isLightMode: Boolean, onTabSelected: (Int) -> Unit) {
    val destinations = listOf(Icons.Filled.Home to "Главная", Icons.Filled.LibraryMusic to "Медиатека", Icons.Filled.CloudQueue to "Онлайн", Icons.Filled.Settings to "Настройки")
    Surface(modifier = Modifier.fillMaxWidth(), color = surfaceColor, contentColor = textColor,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp), tonalElevation = if (isLightMode) 2.dp else 0.dp, shadowElevation = 3.dp) {
        Row(Modifier.fillMaxWidth().height(68.dp).padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            destinations.forEachIndexed { index, destination ->
                val selected = selectedTab == index
                Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(18.dp)).clickable { onTabSelected(index) }, contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Box(Modifier.width(if (selected) 50.dp else 40.dp).height(28.dp).clip(RoundedCornerShape(50))
                            .background(if (selected) primaryColor.copy(alpha = 0.16f) else Color.Transparent), contentAlignment = Alignment.Center) {
                            androidx.compose.material3.Icon(destination.first, destination.second,
                                tint = if (selected) primaryColor else textColor.copy(alpha = 0.68f), modifier = Modifier.size(21.dp))
                        }
                        Text(destination.second, color = if (selected) primaryColor else textColor.copy(alpha = 0.68f),
                            fontSize = 10.sp, lineHeight = 12.sp, fontWeight = if (selected) androidx.compose.ui.text.font.FontWeight.SemiBold else androidx.compose.ui.text.font.FontWeight.Medium, maxLines = 1)
                    }
                }
            }
        }
    }
}
