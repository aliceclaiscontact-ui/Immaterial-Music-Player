package com.clais.imma3.ui.settings

import com.clais.imma3.R

import android.app.DatePickerDialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.clais.imma3.*
import com.clais.imma3.data.local.*
import com.clais.imma3.data.remote.*
import com.clais.imma3.domain.*
import com.clais.imma3.domain.model.*
import com.clais.imma3.ui.components.*
import com.clais.imma3.ui.dialogs.*
import com.clais.imma3.ui.home.*
import com.clais.imma3.ui.library.*
import com.clais.imma3.ui.onboarding.*
import com.clais.imma3.ui.online.*
import com.clais.imma3.ui.player.*
import com.clais.imma3.ui.settings.*
import com.clais.imma3.ui.theme.*
import java.text.Collator
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun SettingsCategoryItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    textColor: Color,
    primaryColor: Color,
    onClick: () -> Unit,
    compact: Boolean = false,
    shape: Shape = RoundedCornerShape(16.dp),
    visualStyle: LompeedVisualStyle = LompeedVisualStyle.EXPRESSIVE
) {
    val itemShape = shape
    val itemSurface = if (textColor.luminance() > 0.5f) Color(0xFF222A2D) else Color(0xFFE6ECEA)
    val itemMaterial = if (visualStyle == LompeedVisualStyle.LIQUID_GLASS) Modifier.liquidGlassSurface(itemShape, itemSurface, primaryColor, textColor.luminance() < 0.5f, 0.42f) else Modifier.clip(itemShape).background(itemSurface)
    if (compact) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 72.dp)
                .then(itemMaterial)
                .clickable { onClick() }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(42.dp).clip(RoundedCornerShape(16.dp))
                    .background(primaryColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = Color.Black, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
                horizontalAlignment = Alignment.Start
            ) {
                Text(title, color = textColor, fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, color = textColor.copy(0.62f), fontSize = 12.sp, lineHeight = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Filled.ChevronRight, null, tint = primaryColor.copy(alpha = 0.8f), modifier = Modifier.size(20.dp))
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth().then(itemMaterial)
                .clickable { onClick() }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(16.dp)).background(primaryColor), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = Color.Black, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp), horizontalAlignment = Alignment.Start) {
                Text(title, color = textColor, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Text(subtitle, color = textColor.copy(0.62f), fontSize = 12.sp, lineHeight = 16.sp, textAlign = TextAlign.Start)
            }
            Spacer(Modifier.width(6.dp))
            Icon(Icons.Filled.ChevronRight, null, tint = primaryColor.copy(alpha = 0.8f), modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
fun SettingsAndThemeEditor(
    allRawTracks: List<Track>,
    themeConfig: MMPThemeConfig,
    isBatteryIgnored: Boolean,
    minDurationSec: Int,
    excludedFolders: Set<String>,
    activeStreamingProvider: StreamingProvider,
    cardShape: Shape,
    expressiveShape: Shape,
    primaryColor: Color,
    textColor: Color,
    surfaceColor: Color,
    onMinDurationChange: (Int) -> Unit,
    onToggleFolderExclusion: (String) -> Unit,
    onStreamingProviderSelected: (StreamingProvider) -> Unit,
    onRestartAppClick: () -> Unit,
    onThemeChange: (MMPThemeConfig) -> Unit,
    onRequestBatteryIgnore: () -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
    listeningStatsContent: @Composable () -> Unit
) {
    var activeSettingsMenu by remember { mutableStateOf("MAIN") }
    var pendingRestartNeeded by remember { mutableStateOf(false) }
    var selectedStreamState by remember(activeStreamingProvider) { mutableStateOf(activeStreamingProvider) }
    var selectedAppearanceTab by remember { mutableIntStateOf(0) }

    val presets = listOf(
        "Mint" to 0xFF79D6C3,
        "Ocean" to 0xFF62B8D8,
        "Sky" to 0xFF83AEEB,
        "Teal" to 0xFF4EAA9A,
        "Coral" to 0xFFFF9278,
        "Rose" to 0xFFE88FA6
    )

    var showCustomColorPicker by remember { mutableStateOf(false) }
    var customRed by remember(themeConfig.primaryHex) { mutableFloatStateOf(((themeConfig.primaryHex shr 16) and 0xFF).toFloat()) }
    var customGreen by remember(themeConfig.primaryHex) { mutableFloatStateOf(((themeConfig.primaryHex shr 8) and 0xFF).toFloat()) }
    var customBlue by remember(themeConfig.primaryHex) { mutableFloatStateOf((themeConfig.primaryHex and 0xFF).toFloat()) }

    val foldersMap = remember(allRawTracks) { allRawTracks.groupBy { it.folderPath } }

    AnimatedContent(
        targetState = activeSettingsMenu,
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopStart,
        label = ""
    ) { menu ->
        when (menu) {
            "MAIN" -> {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().fillMaxHeight(),
                    contentPadding = PaddingValues(start = 0.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
                    horizontalAlignment = Alignment.Start
                ) {
                    item { Text(stringResource(R.string.settings_section_connections), color = textColor.copy(0.48f), fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.2.sp) }
                    item {
                        SettingsCategoryItem(Icons.Filled.CloudQueue, stringResource(R.string.settings_streaming), "Активно: ${selectedStreamState.title}", textColor, primaryColor, { activeSettingsMenu = "STREAMING" }, compact = true, shape = expressiveShape, visualStyle = themeConfig.visualStyle)
                    }
                    item { Text(stringResource(R.string.settings_section_appearance), color = textColor.copy(0.48f), fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.2.sp) }
                    item {
                        SettingsCategoryItem(Icons.Filled.ColorLens, stringResource(R.string.settings_interface_themes), stringResource(R.string.settings_colors_appearance), textColor, primaryColor, { activeSettingsMenu = "UI" }, compact = true, shape = expressiveShape)
                    }
                    item { Text(stringResource(R.string.settings_section_playback), color = textColor.copy(0.48f), fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.2.sp) }
                    item {
                        SettingsCategoryItem(Icons.Filled.GraphicEq, stringResource(R.string.settings_sound_equalizer), stringResource(R.string.settings_fade_eq_bass), textColor, primaryColor, { activeSettingsMenu = "SOUND" }, compact = true, shape = expressiveShape)
                    }
                    item {
                        SettingsCategoryItem(Icons.Filled.Animation, stringResource(R.string.settings_animations), stringResource(R.string.settings_wave_progress_text_focus), textColor, primaryColor, { activeSettingsMenu = "ANIMATIONS" }, compact = true, shape = expressiveShape)
                    }
                    item { Text("СТАТИСТИКА", color = textColor.copy(0.48f), fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.2.sp) }
                    item {
                        SettingsCategoryItem(Icons.Filled.BarChart, "Статистика прослушиваний", "Время, любимые артисты и активные дни", textColor, primaryColor, { activeSettingsMenu = "STATISTICS" }, compact = true, shape = expressiveShape)
                    }
                    item { Text(stringResource(R.string.settings_section_library), color = textColor.copy(0.48f), fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.2.sp) }
                    item {
                        SettingsCategoryItem(Icons.Filled.FolderSpecial, stringResource(R.string.settings_library_folders), stringResource(R.string.settings_music_folders_filter), textColor, primaryColor, { activeSettingsMenu = "LIBRARY" }, compact = true, shape = expressiveShape)
                    }
                    if (!isBatteryIgnored) {
                        item {
                            SettingsCategoryItem(Icons.Filled.BatteryChargingFull, stringResource(R.string.settings_background_operation), stringResource(R.string.settings_background_stability), textColor, primaryColor, { onRequestBatteryIgnore() }, compact = true, shape = expressiveShape)
                        }
                    }
                }
            }
            "STATISTICS" -> {
                BackHandler { activeSettingsMenu = "MAIN" }
                Column(Modifier.fillMaxSize().padding(start = 14.dp, end = 14.dp, top = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 10.dp)) {
                        IconButton(onClick = { activeSettingsMenu = "MAIN" }) {
                            Icon(Icons.Filled.ArrowBackIosNew, null, tint = textColor, modifier = Modifier.size(20.dp))
                        }
                        Text("Статистика прослушиваний", color = textColor, fontWeight = FontWeight.Black, fontSize = 20.sp)
                    }
                    listeningStatsContent()
                }
            }
            "STREAMING" -> {
                BackHandler { activeSettingsMenu = "MAIN" }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp), contentPadding = PaddingValues(top = 8.dp, bottom = 40.dp)) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                            IconButton(onClick = { activeSettingsMenu = "MAIN" }) { Icon(Icons.Filled.ArrowBackIosNew, null, tint = textColor, modifier = Modifier.size(20.dp)) }
                            Text(stringResource(R.string.settings_internet_streaming), color = textColor, fontWeight = FontWeight.Black, fontSize = 20.sp)
                        }
                    }
                    item {
                        Text(
                            "Выбери активную систему стриминга. Одновременно может работать только один сервис.",
                            color = textColor.copy(0.65f),
                            fontSize = 13.sp
                        )
                    }
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (themeConfig.visualStyle == LompeedVisualStyle.LIQUID_GLASS) {
                                        Modifier.liquidGlassSurface(cardShape, surfaceColor, primaryColor, textColor.luminance() < 0.5f, 0.55f)
                                    } else {
                                        Modifier.clip(cardShape).background(surfaceColor)
                                            .border(if (selectedStreamState == StreamingProvider.YOUTUBE_MUSIC) 1.5.dp else 1.dp, if (selectedStreamState == StreamingProvider.YOUTUBE_MUSIC) primaryColor else textColor.copy(0.12f), cardShape)
                                    }
                                )
                                .then(if (themeConfig.visualStyle == LompeedVisualStyle.LIQUID_GLASS && selectedStreamState == StreamingProvider.YOUTUBE_MUSIC) Modifier.border(1.5.dp, primaryColor.copy(0.72f), cardShape) else Modifier)
                                .clickable {
                                    selectedStreamState = StreamingProvider.YOUTUBE_MUSIC
                                    onStreamingProviderSelected(StreamingProvider.YOUTUBE_MUSIC)
                                    pendingRestartNeeded = true
                                }
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                YouTubeMusicLogoBadge(46)
                                Spacer(modifier = Modifier.width(14.dp))
                                Column {
                                    Text("YouTube Music", color = textColor, fontWeight = FontWeight.Medium, fontSize = 16.sp)
                                    Text(stringResource(R.string.settings_catalog_without_subscription), color = textColor.copy(0.6f), fontSize = 12.sp)
                                }
                            }
                            Switch(
                                checked = selectedStreamState == StreamingProvider.YOUTUBE_MUSIC,
                                onCheckedChange = { checked ->
                                    val next = if (checked) StreamingProvider.YOUTUBE_MUSIC else StreamingProvider.SOUNDCLOUD
                                    selectedStreamState = next
                                    onStreamingProviderSelected(next)
                                    pendingRestartNeeded = true
                                },
                                colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = primaryColor)
                            )
                        }
                    }
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (themeConfig.visualStyle == LompeedVisualStyle.LIQUID_GLASS) {
                                        Modifier.liquidGlassSurface(cardShape, surfaceColor, primaryColor, textColor.luminance() < 0.5f, 0.55f)
                                    } else {
                                        Modifier.clip(cardShape).background(surfaceColor)
                                            .border(if (selectedStreamState == StreamingProvider.SOUNDCLOUD) 1.5.dp else 1.dp, if (selectedStreamState == StreamingProvider.SOUNDCLOUD) primaryColor else textColor.copy(0.12f), cardShape)
                                    }
                                )
                                .then(if (themeConfig.visualStyle == LompeedVisualStyle.LIQUID_GLASS && selectedStreamState == StreamingProvider.SOUNDCLOUD) Modifier.border(1.5.dp, primaryColor.copy(0.72f), cardShape) else Modifier)
                                .clickable {
                                    selectedStreamState = StreamingProvider.SOUNDCLOUD
                                    onStreamingProviderSelected(StreamingProvider.SOUNDCLOUD)
                                    pendingRestartNeeded = true
                                }
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                SoundCloudLogoBadge(46)
                                Spacer(modifier = Modifier.width(14.dp))
                                Column {
                                    Text("SoundCloud", color = textColor, fontWeight = FontWeight.Medium, fontSize = 16.sp)
                                    Text(stringResource(R.string.settings_search_tracks_download_playlists), color = textColor.copy(0.6f), fontSize = 12.sp)
                                }
                            }
                            Switch(
                                checked = selectedStreamState == StreamingProvider.SOUNDCLOUD,
                                onCheckedChange = { checked ->
                                    val next = if (checked) StreamingProvider.SOUNDCLOUD else StreamingProvider.YOUTUBE_MUSIC
                                    selectedStreamState = next
                                    onStreamingProviderSelected(next)
                                    pendingRestartNeeded = true
                                },
                                colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = primaryColor)
                            )
                        }
                    }
                    if (pendingRestartNeeded) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(cardShape)
                                    .background(primaryColor.copy(0.18f))
                                    .border(1.dp, primaryColor, cardShape)
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    "Чтобы изменить систему стриминга, нужно перезапустить приложение.",
                                    color = textColor,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 14.sp
                                )
                                Button(
                                    onClick = onRestartAppClick,
                                    shape = RoundedCornerShape(50),
                                    colors = ButtonDefaults.buttonColors(containerColor = primaryColor),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Filled.Refresh, null, tint = Color.Black)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(stringResource(R.string.settings_restart_now), color = Color.Black, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                    }
                }
            }
            "LIBRARY" -> {
                BackHandler { activeSettingsMenu = "MAIN" }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp), contentPadding = PaddingValues(top = 8.dp, bottom = 40.dp)) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                            IconButton(onClick = { activeSettingsMenu = "MAIN" }) { Icon(Icons.Filled.ArrowBackIosNew, null, tint = textColor, modifier = Modifier.size(20.dp)) }
                            Text(stringResource(R.string.settings_library_and_folders), color = textColor, fontWeight = FontWeight.Black, fontSize = 20.sp)
                        }
                    }
                    item {
                        Column(modifier = Modifier.fillMaxWidth().then(if (themeConfig.visualStyle == LompeedVisualStyle.LIQUID_GLASS) Modifier.liquidGlassSurface(cardShape, surfaceColor, primaryColor, textColor.luminance() < 0.5f, 0.58f) else Modifier.clip(cardShape).background(surfaceColor)).padding(16.dp)) {
                            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(stringResource(R.string.settings_skip_short_audio), color = textColor, fontWeight = FontWeight.Medium, fontSize = 15.sp)
                                Text("Короче $minDurationSec сек", color = primaryColor, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(stringResource(R.string.settings_short_audio_filter_description), color = textColor.copy(0.6f), fontSize = 12.sp)
                            Slider(
                                value = minDurationSec.toFloat(),
                                onValueChange = { onMinDurationChange(it.toInt()) },
                                valueRange = 5f..60f,
                                colors = SliderDefaults.colors(thumbColor = primaryColor, activeTrackColor = primaryColor, inactiveTrackColor = textColor.copy(0.20f))
                            )
                        }
                    }
                    item {
                        Text("Папки с музыкой на устройстве (${foldersMap.size})", color = textColor, fontWeight = FontWeight.Medium, fontSize = 16.sp)
                        Text(stringResource(R.string.settings_disable_folders_hint), color = textColor.copy(0.6f), fontSize = 12.sp)
                    }
                    items(foldersMap.keys.toList()) { folderPath ->
                        val list = foldersMap[folderPath] ?: emptyList()
                        val folderName = list.firstOrNull()?.folderName ?: folderPath
                        val isEnabled = !excludedFolders.contains(folderPath)
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(cardShape).background(surfaceColor).clickable { onToggleFolderExclusion(folderPath) }.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(folderName, color = textColor, fontWeight = FontWeight.Medium, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("$folderPath • ${list.size} аудио", color = textColor.copy(0.55f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Switch(checked = isEnabled, onCheckedChange = { onToggleFolderExclusion(folderPath) }, colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = primaryColor))
                        }
                    }
                    item { Spacer(modifier = Modifier.height(40.dp)) }
                }
            }
            "UI" -> {
                BackHandler { activeSettingsMenu = "MAIN" }
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 28.dp)
                ) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { activeSettingsMenu = "MAIN" }) {
                                Icon(Icons.Filled.ArrowBackIosNew, null, tint = textColor, modifier = Modifier.size(20.dp))
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(stringResource(R.string.settings_interface_themes), color = textColor, fontWeight = FontWeight.Black, fontSize = 21.sp)
                                Text(stringResource(R.string.settings_customize_immaterial), color = textColor.copy(0.58f), fontSize = 12.sp)
                            }
                        }
                    }
                    item {
                        Row(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(surfaceColor)
                                .padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            listOf(stringResource(R.string.settings_color), stringResource(R.string.settings_style), stringResource(R.string.settings_theme_transfer)).forEachIndexed { index, label ->
                                val selected = selectedAppearanceTab == index
                                Box(
                                    Modifier.weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if (selected) primaryColor else Color.Transparent)
                                        .clickable { selectedAppearanceTab = index }
                                        .padding(vertical = 11.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        label,
                                        color = if (selected) { if (primaryColor.luminance() > 0.45f) Color.Black else Color.White } else textColor.copy(0.78f),
                                        fontSize = 13.sp,
                                        fontWeight = if (selected) FontWeight.Medium else FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                    if (selectedAppearanceTab == 0) {
                        item {
                        Column(
                            modifier = Modifier.fillMaxWidth().then(if (themeConfig.visualStyle == LompeedVisualStyle.LIQUID_GLASS) Modifier.liquidGlassSurface(RoundedCornerShape(26.dp), surfaceColor, primaryColor, textColor.luminance() < 0.5f, 0.62f) else Modifier.clip(RoundedCornerShape(24.dp)).background(surfaceColor).border(1.dp, textColor.copy(alpha = 0.08f), RoundedCornerShape(24.dp))).padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(11.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(stringResource(R.string.settings_color_scheme), color = textColor, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                                Text(stringResource(R.string.settings_theme_mode_accent_description), color = textColor.copy(0.58f), fontSize = 12.sp)
                            }
                            Text(stringResource(R.string.settings_theme_mode), color = textColor.copy(0.82f), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            val modes = listOf(
                                Triple(stringResource(R.string.theme_dark), ThemeMode.DARK, 0xFF15191D),
                                Triple(stringResource(R.string.theme_light), ThemeMode.LIGHT, 0xFFF4F6F5),
                                Triple("Adaptive", ThemeMode.ADAPTIVE, 0xFF15191D),
                                Triple("Adaptive светлая", ThemeMode.ADAPTIVE_LIGHT, 0xFFF4F6F5)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                modes.chunked(2).forEach { pair ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        pair.forEach { (label, mode, bg) ->
                                            val selected = themeConfig.themeMode == mode
                                            Row(
                                                modifier = Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                                                    .background(if (selected) primaryColor.copy(0.16f) else textColor.copy(0.035f))
                                                    .border(if (selected) 1.5.dp else 1.dp, if (selected) primaryColor else textColor.copy(0.08f), RoundedCornerShape(16.dp))
                                                    .clickable { onThemeChange(themeConfig.copy(themeMode = mode, bgHex = bg)) }
                                                    .padding(horizontal = 11.dp, vertical = 13.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Box(Modifier.size(15.dp).clip(CircleShape).background(if (mode == ThemeMode.LIGHT || mode == ThemeMode.ADAPTIVE_LIGHT) Color(0xFFE6ECEA) else Color(0xFF222A2D)).border(1.dp, textColor.copy(0.2f), CircleShape))
                                                Spacer(Modifier.width(8.dp))
                                                Text(label, color = if (selected) primaryColor else textColor, fontSize = 12.sp, fontWeight = if (selected) FontWeight.Medium else FontWeight.Medium, maxLines = 1)
                                                if (selected) {
                                                    Spacer(Modifier.weight(1f))
                                                    Icon(Icons.Filled.CheckCircle, null, tint = primaryColor, modifier = Modifier.size(20.dp))
                                                }
                                            }
                                        }
                                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(stringResource(R.string.settings_accent_color), color = textColor.copy(0.82f), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                items(presets) { (name, hex) ->
                                    val selected = themeConfig.primaryHex == hex
                                    Box(
                                        modifier = Modifier.size(46.dp).clip(RoundedCornerShape(16.dp))
                                            .background(Color(hex))
                                            .border(if (selected) 3.dp else 1.dp, if (selected) textColor else textColor.copy(0.18f), RoundedCornerShape(16.dp))
                                            .clickable { onThemeChange(themeConfig.copy(themeName = name, primaryHex = hex)) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (selected) Icon(Icons.Filled.Check, null, tint = Color.Black, modifier = Modifier.size(20.dp))
                                    }
                                }
                                item {
                                    Box(
                                        modifier = Modifier.size(46.dp).clip(RoundedCornerShape(16.dp))
                                            .background(textColor.copy(0.06f)).border(1.dp, textColor.copy(0.12f), RoundedCornerShape(16.dp))
                                            .clickable { showCustomColorPicker = !showCustomColorPicker },
                                        contentAlignment = Alignment.Center
                                    ) { Icon(Icons.Filled.Colorize, null, tint = primaryColor, modifier = Modifier.size(20.dp)) }
                                }
                            }
                            AnimatedVisibility(visible = showCustomColorPicker) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                                        .background(textColor.copy(0.045f)).padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(7.dp)
                                ) {
                                    val previewColor = Color(customRed.toInt(), customGreen.toInt(), customBlue.toInt())
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                        Text(stringResource(R.string.settings_custom_color), color = textColor, fontWeight = FontWeight.Medium)
                                        Box(Modifier.size(30.dp).clip(CircleShape).background(previewColor).border(1.dp, textColor.copy(0.2f), CircleShape))
                                    }
                                    Text(stringResource(R.string.color_red), color = textColor.copy(0.65f), fontSize = 12.sp)
                                    Slider(value = customRed, onValueChange = { customRed = it }, valueRange = 40f..255f, colors = SliderDefaults.colors(thumbColor = primaryColor, activeTrackColor = primaryColor))
                                    Text(stringResource(R.string.color_green), color = textColor.copy(0.65f), fontSize = 12.sp)
                                    Slider(value = customGreen, onValueChange = { customGreen = it }, valueRange = 40f..255f, colors = SliderDefaults.colors(thumbColor = primaryColor, activeTrackColor = primaryColor))
                                    Text(stringResource(R.string.color_blue), color = textColor.copy(0.65f), fontSize = 12.sp)
                                    Slider(value = customBlue, onValueChange = { customBlue = it }, valueRange = 40f..255f, colors = SliderDefaults.colors(thumbColor = primaryColor, activeTrackColor = primaryColor))
                                    Button(
                                        onClick = {
                                            val hex = (0xFFL shl 24) or (customRed.toLong() shl 16) or (customGreen.toLong() shl 8) or customBlue.toLong()
                                            onThemeChange(themeConfig.copy(themeName = "Custom RGB", primaryHex = hex))
                                        },
                                        shape = RoundedCornerShape(16.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = primaryColor),
                                        modifier = Modifier.fillMaxWidth()
                                    ) { Text(stringResource(R.string.settings_apply_color), color = Color.Black, fontWeight = FontWeight.Medium) }
                                }
                            }
                        }
                    }
                    } else if (selectedAppearanceTab == 1) {
                        item {
                            Column(
                                Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(surfaceColor)
                                    .border(1.dp, textColor.copy(alpha = 0.08f), RoundedCornerShape(24.dp))
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text("Стиль интерфейса", color = textColor, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "Стиль меняет навигацию, формы, поверхности и визуальный язык всего приложения.",
                                    color = textColor.copy(0.62f),
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp
                                )
                                LompeedVisualStyle.entries.forEach { style ->
                                    val selected = themeConfig.visualStyle == style
                                    val selectionScale by animateFloatAsState(
                                        targetValue = if (selected) 1.012f else 1f,
                                        animationSpec = spring(dampingRatio = 0.78f, stiffness = 620f),
                                        label = "theme-card-selection-${style.name}"
                                    )
                                    val previewShape = when (style) {
                                        LompeedVisualStyle.EXPRESSIVE -> RoundedCornerShape(22.dp)
                                        LompeedVisualStyle.LIQUID_GLASS -> RoundedCornerShape(22.dp)
                                        LompeedVisualStyle.MINIMALISM -> RoundedCornerShape(9.dp)
                                        LompeedVisualStyle.IOS_15 -> RoundedCornerShape(15.dp)
                                    }
                                    val previewBackground = when (style) {
                                        LompeedVisualStyle.EXPRESSIVE -> Brush.linearGradient(
                                            listOf(Color(0xFF241B35), Color(0xFF514078), Color(0xFF8B79C7))
                                        )
                                        LompeedVisualStyle.LIQUID_GLASS -> Brush.linearGradient(
                                            listOf(Color(0xFF14253C), Color(0xFF527B9D), Color(0xFFB4D7E9))
                                        )
                                        LompeedVisualStyle.MINIMALISM -> Brush.linearGradient(
                                            listOf(Color(0xFF171717), Color(0xFF303030))
                                        )
                                        LompeedVisualStyle.IOS_15 -> Brush.linearGradient(
                                            listOf(Color(0xFF20242C), Color(0xFF394B68))
                                        )
                                    }
                                    val previewAccent = when (style) {
                                        LompeedVisualStyle.EXPRESSIVE -> Color(0xFFC8B7FF)
                                        LompeedVisualStyle.LIQUID_GLASS -> Color(0xFFDDF5FF)
                                        LompeedVisualStyle.MINIMALISM -> Color(0xFFE8E8E8)
                                        LompeedVisualStyle.IOS_15 -> Color(0xFF6EA8FF)
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth()
                                            .graphicsLayer { scaleX = selectionScale; scaleY = selectionScale }
                                            .clip(RoundedCornerShape(20.dp))
                                            .background(if (selected) primaryColor.copy(0.12f) else textColor.copy(0.035f))
                                            .border(
                                                if (selected) 1.7.dp else 1.dp,
                                                if (selected) primaryColor else textColor.copy(0.09f),
                                                RoundedCornerShape(20.dp)
                                            )
                                            .clickable { onThemeChange(themeConfig.copy(visualStyle = style)) }
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(13.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier.size(104.dp)
                                                .clip(previewShape)
                                                .background(previewBackground)
                                                .border(1.dp, Color.White.copy(alpha = 0.16f), previewShape)
                                        ) {
                                            Column(
                                                Modifier.fillMaxSize().padding(9.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Row(
                                                    Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Box(Modifier.size(7.dp).clip(CircleShape).background(previewAccent))
                                                    Box(
                                                        Modifier.width(29.dp).height(4.dp).clip(CircleShape)
                                                            .background(Color.White.copy(alpha = 0.82f))
                                                    )
                                                    Spacer(Modifier.weight(1f))
                                                    Box(Modifier.size(9.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.26f)))
                                                }
                                                Text(
                                                    "~~~~~",
                                                    color = Color.White.copy(alpha = 0.88f),
                                                    fontSize = 15.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    letterSpacing = 1.3.sp,
                                                    maxLines = 1,
                                                    modifier = Modifier.blur(3.dp)
                                                )
                                                Box(
                                                    Modifier.fillMaxWidth().weight(1f)
                                                        .clip(if (style == LompeedVisualStyle.MINIMALISM) RoundedCornerShape(4.dp) else RoundedCornerShape(12.dp))
                                                        .background(
                                                            Brush.linearGradient(
                                                                listOf(previewAccent.copy(alpha = 0.72f), previewAccent.copy(alpha = 0.18f))
                                                            )
                                                        )
                                                )
                                                Row(
                                                    Modifier.fillMaxWidth().height(12.dp)
                                                        .clip(RoundedCornerShape(50.dp))
                                                        .background(Color.Black.copy(alpha = if (style == LompeedVisualStyle.LIQUID_GLASS) 0.20f else 0.28f))
                                                        .padding(horizontal = 7.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    repeat(4) { index ->
                                                        Box(
                                                            Modifier.width(if (style == LompeedVisualStyle.EXPRESSIVE && index == 1) 17.dp else 7.dp)
                                                                .height(4.dp)
                                                                .clip(RoundedCornerShape(50.dp))
                                                                .background(if (index == 1) previewAccent else Color.White.copy(alpha = 0.42f))
                                                        )
                                                    }
                                                }
                                            }
                                            if (style == LompeedVisualStyle.LIQUID_GLASS) {
                                                Box(
                                                    Modifier.fillMaxSize()
                                                        .background(
                                                            Brush.linearGradient(
                                                                listOf(Color.White.copy(alpha = 0.22f), Color.Transparent, Color.White.copy(alpha = 0.08f))
                                                            )
                                                        )
                                                )
                                            }
                                        }
                                        Column(
                                            Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Text(
                                                style.title,
                                                color = if (selected) primaryColor else textColor,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 14.sp
                                            )
                                            Text(
                                                style.description,
                                                color = textColor.copy(0.66f),
                                                fontSize = 11.sp,
                                                lineHeight = 15.sp
                                            )
                                            if (selected) {
                                                Text(
                                                    "Выбрано",
                                                    color = primaryColor,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    modifier = Modifier.padding(top = 2.dp)
                                                )
                                            }
                                        }
                                        if (selected) {
                                            Icon(
                                                Icons.Filled.CheckCircle,
                                                contentDescription = "Выбранный стиль",
                                                tint = primaryColor,
                                                modifier = Modifier.size(21.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (themeConfig.visualStyle == LompeedVisualStyle.LIQUID_GLASS) {
                            item {
                                Column(
                                    Modifier.fillMaxWidth().then(if (themeConfig.visualStyle == LompeedVisualStyle.LIQUID_GLASS) Modifier.liquidGlassSurface(RoundedCornerShape(26.dp), surfaceColor, primaryColor, textColor.luminance() < 0.5f, 0.62f) else Modifier.clip(RoundedCornerShape(24.dp)).background(surfaceColor).border(1.dp, textColor.copy(alpha = 0.08f), RoundedCornerShape(24.dp))).padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text("Настройки стекла", color = textColor, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                    Text("Параметры используются для настройки глубины, преломляющих бликов и стеклянной поверхности.", color = textColor.copy(0.60f), fontSize = 12.sp)
                                    Text("Плотность матового слоя", color = textColor, fontSize = 12.sp)
                                    Slider(
                                        value = themeConfig.blurIntensity,
                                        onValueChange = { onThemeChange(themeConfig.copy(blurIntensity = it)) },
                                        valueRange = 0f..32f
                                    )
                                    Text("Изгиб блика", color = textColor, fontSize = 12.sp)
                                    Slider(
                                        value = themeConfig.glassBend,
                                        onValueChange = { onThemeChange(themeConfig.copy(glassBend = it)) },
                                        valueRange = 0f..1f
                                    )
                                    Text("Глубина стекла", color = textColor, fontSize = 12.sp)
                                    Slider(
                                        value = themeConfig.glassDepth,
                                        onValueChange = { onThemeChange(themeConfig.copy(glassDepth = it)) },
                                        valueRange = 0f..1f
                                    )
                                    Text("Блики по краям", color = textColor, fontSize = 12.sp)
                                    Slider(
                                        value = themeConfig.rimShine,
                                        onValueChange = { onThemeChange(themeConfig.copy(rimShine = it)) },
                                        valueRange = 0f..1f
                                    )
                                    Text("Цветовая дисперсия", color = textColor, fontSize = 12.sp)
                                    Slider(
                                        value = themeConfig.glassDispersion,
                                        onValueChange = { onThemeChange(themeConfig.copy(glassDispersion = it)) },
                                        valueRange = 0f..0.2f
                                    )
                                    Text("Увеличение линзы", color = textColor, fontSize = 12.sp)
                                    Slider(
                                        value = themeConfig.glassZoom,
                                        onValueChange = { onThemeChange(themeConfig.copy(glassZoom = it)) },
                                        valueRange = 1f..1.2f
                                    )
                                }
                            }
                        }
                        item {
                            Column(
                                Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(surfaceColor)
                                    .border(1.dp, textColor.copy(alpha = 0.08f), RoundedCornerShape(24.dp))
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("Типографика и движение", color = textColor, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                Text("Эти параметры применяются ко всему интерфейсу и сохраняются вместе с темой.", color = textColor.copy(0.60f), fontSize = 12.sp)
                                Text("Масштаб текста · ${(themeConfig.typographyScale * 100).toInt()}%", color = textColor, fontSize = 12.sp)
                                Slider(
                                    value = themeConfig.typographyScale,
                                    onValueChange = { onThemeChange(themeConfig.copy(typographyScale = it)) },
                                    valueRange = 0.8f..1.3f
                                )
                                val expressiveMotionEnabled = themeConfig.visualStyle == LompeedVisualStyle.EXPRESSIVE
                                Text(
                                    if (expressiveMotionEnabled) {
                                        "Интенсивность Expressive-анимаций · ${(themeConfig.motionScale * 100).toInt()}%"
                                    } else {
                                        "Интенсивность Expressive-анимаций · Выключено для этой темы"
                                    },
                                    color = textColor.copy(alpha = if (expressiveMotionEnabled) 1f else 0.52f),
                                    fontSize = 12.sp
                                )
                                Slider(
                                    value = if (expressiveMotionEnabled) themeConfig.motionScale else 0f,
                                    onValueChange = { onThemeChange(themeConfig.copy(motionScale = it)) },
                                    valueRange = 0f..2f,
                                    enabled = expressiveMotionEnabled
                                )
                                Text("Длительность анимаций · ${themeConfig.motionDurationMs} мс", color = textColor, fontSize = 12.sp)
                                Slider(
                                    value = themeConfig.motionDurationMs.toFloat(),
                                    onValueChange = { onThemeChange(themeConfig.copy(motionDurationMs = it.toInt())) },
                                    valueRange = 100f..500f,
                                    steps = 15
                                )
                                Text("Скругление карточек · ${themeConfig.cornerRadiusDp.toInt()} dp", color = textColor, fontSize = 12.sp)
                                Slider(
                                    value = themeConfig.cornerRadiusDp,
                                    onValueChange = { onThemeChange(themeConfig.copy(cornerRadiusDp = it)) },
                                    valueRange = 8f..36f
                                )
                            }
                        }
                    } else {
                        item {
                            Column(
                                Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(surfaceColor)
                                    .border(1.dp, textColor.copy(alpha = 0.08f), RoundedCornerShape(24.dp))
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(stringResource(R.string.settings_theme_transfer), color = textColor, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                                Text(
                                    stringResource(R.string.settings_theme_transfer_description),
                                    color = textColor.copy(0.62f), fontSize = 12.sp, lineHeight = 17.sp
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                    OutlinedButton(onClick = onExport, modifier = Modifier.weight(1f), shape = RoundedCornerShape(16.dp)) {
                                        Icon(Icons.Filled.FileUpload, null, tint = primaryColor)
                                        Spacer(Modifier.width(7.dp))
                                        Text(stringResource(R.string.settings_export), color = textColor, fontWeight = FontWeight.Medium)
                                    }
                                    OutlinedButton(onClick = onImport, modifier = Modifier.weight(1f), shape = RoundedCornerShape(16.dp)) {
                                        Icon(Icons.Filled.FileDownload, null, tint = primaryColor)
                                        Spacer(Modifier.width(7.dp))
                                        Text(stringResource(R.string.settings_import), color = textColor, fontWeight = FontWeight.Medium)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            "SOUND" -> {
                BackHandler { activeSettingsMenu = "MAIN" }
                val ctx = LocalContext.current
                val prefs = remember { ctx.getSharedPreferences("mmp_prefs_v3", Context.MODE_PRIVATE) }
                var eqEnabled by remember { mutableStateOf(prefs.getBoolean("eq_enabled", false)) }
                var crossfadeSec by remember { mutableFloatStateOf(prefs.getInt("crossfade_sec", 0).toFloat()) }
                var bassBoostLevel by remember { mutableFloatStateOf(prefs.getInt("bass_boost_level", 0).toFloat()) }
                var band60 by remember { mutableFloatStateOf(prefs.getFloat("eq_b0", 0f)) }
                var band230 by remember { mutableFloatStateOf(prefs.getFloat("eq_b1", 0f)) }
                var band910 by remember { mutableFloatStateOf(prefs.getFloat("eq_b2", 0f)) }
                var band3600 by remember { mutableFloatStateOf(prefs.getFloat("eq_b3", 0f)) }
                var band14000 by remember { mutableFloatStateOf(prefs.getFloat("eq_b4", 0f)) }

                fun saveEqBands(b0: Float, b1: Float, b2: Float, b3: Float, b4: Float) {
                    band60 = b0; band230 = b1; band910 = b2; band3600 = b3; band14000 = b4
                    prefs.edit()
                        .putFloat("eq_b0", b0).putFloat("eq_b1", b1).putFloat("eq_b2", b2)
                        .putFloat("eq_b3", b3).putFloat("eq_b4", b4)
                        .putLong("eq_updated_ts", System.currentTimeMillis())
                        .apply()
                }

                val bands = listOf(
                    Triple("60 Гц", band60) { v: Float -> saveEqBands(v, band230, band910, band3600, band14000) },
                    Triple("230 Гц", band230) { v: Float -> saveEqBands(band60, v, band910, band3600, band14000) },
                    Triple("910 Гц", band910) { v: Float -> saveEqBands(band60, band230, v, band3600, band14000) },
                    Triple("3.6 кГц", band3600) { v: Float -> saveEqBands(band60, band230, band910, v, band14000) },
                    Triple("14 кГц", band14000) { v: Float -> saveEqBands(band60, band230, band910, band3600, v) }
                )

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp)
                ) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 2.dp)) {
                            IconButton(onClick = { activeSettingsMenu = "MAIN" }, modifier = Modifier.size(40.dp)) {
                                Icon(Icons.Filled.ArrowBackIosNew, null, tint = textColor, modifier = Modifier.size(20.dp))
                            }
                            Text(stringResource(R.string.settings_sound_and_equalizer), color = textColor, fontWeight = FontWeight.Black, fontSize = 21.sp, textAlign = TextAlign.Start)
                        }
                    }
                    item {
                        Column(
                            modifier = Modifier.fillMaxWidth().clip(cardShape).background(surfaceColor).padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(stringResource(R.string.settings_fade), color = textColor, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                                    Text(stringResource(R.string.settings_fade_description), color = textColor.copy(0.6f), fontSize = 12.sp)
                                }
                                Text(if (crossfadeSec.toInt() == 0) stringResource(R.string.common_off) else "${crossfadeSec.toInt()} сек", color = primaryColor, fontWeight = FontWeight.Medium, fontSize = 13.sp)
                            }
                            Slider(
                                value = crossfadeSec,
                                onValueChange = {
                                    crossfadeSec = it
                                    prefs.edit().putInt("crossfade_sec", it.toInt()).apply()
                                },
                                valueRange = 0f..12f,
                                steps = 11,
                                colors = SliderDefaults.colors(thumbColor = primaryColor, activeTrackColor = primaryColor)
                            )
                        }
                    }
                    item {
                        Column(
                            modifier = Modifier.fillMaxWidth().clip(cardShape).background(surfaceColor).padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("5-полосный эквалайзер", color = textColor, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                                    Text(stringResource(R.string.settings_audio_processing_realtime), color = textColor.copy(0.6f), fontSize = 12.sp)
                                }
                                Switch(
                                    checked = eqEnabled,
                                    onCheckedChange = {
                                        eqEnabled = it
                                        prefs.edit().putBoolean("eq_enabled", it).putLong("eq_updated_ts", System.currentTimeMillis()).apply()
                                    },
                                    colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = primaryColor)
                                )
                            }
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                                item { ExpressiveFilterPill("Flat", false, primaryColor, textColor) { saveEqBands(0f, 0f, 0f, 0f, 0f) } }
                                item { ExpressiveFilterPill("Bass Boost", false, primaryColor, textColor) { saveEqBands(8f, 5f, 0f, 1f, 2f) } }
                                item { ExpressiveFilterPill("Hyperpop", false, primaryColor, textColor) { saveEqBands(7f, 3f, -2f, 5f, 8f) } }
                                item { ExpressiveFilterPill("Vocal", false, primaryColor, textColor) { saveEqBands(-2f, 1f, 6f, 5f, 1f) } }
                            }
                            bands.chunked(2).forEach { pair ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    pair.forEach { (label, value, onChange) ->
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                Text(label, color = textColor.copy(0.8f), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                                Text("${if (value >= 0) "+" else ""}${value.toInt()} дБ", color = primaryColor, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                            }
                                            Slider(
                                                value = value,
                                                onValueChange = onChange,
                                                valueRange = -12f..12f,
                                                enabled = eqEnabled,
                                                colors = SliderDefaults.colors(thumbColor = primaryColor, activeTrackColor = primaryColor)
                                            )
                                        }
                                    }
                                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(stringResource(R.string.settings_bass_boost), color = textColor, fontWeight = FontWeight.Medium, fontSize = 13.sp)
                                    Text("${bassBoostLevel.toInt()}%", color = primaryColor, fontWeight = FontWeight.Medium, fontSize = 12.sp)
                                }
                                Slider(
                                    value = bassBoostLevel,
                                    onValueChange = {
                                        bassBoostLevel = it
                                        prefs.edit().putInt("bass_boost_level", it.toInt()).putLong("eq_updated_ts", System.currentTimeMillis()).apply()
                                    },
                                    valueRange = 0f..100f,
                                    enabled = eqEnabled,
                                    colors = SliderDefaults.colors(thumbColor = primaryColor, activeTrackColor = primaryColor)
                                )
                            }
                        }
                    }
                }
            }
            "ANIMATIONS" -> {
                BackHandler { activeSettingsMenu = "MAIN" }
                val ctx = LocalContext.current
                val prefs = remember { ctx.getSharedPreferences("mmp_prefs_v3", Context.MODE_PRIVATE) }
                var waveAnimEnabled by remember { mutableStateOf(prefs.getBoolean("anim_wave_enabled", true)) }
                var blurLyricsEnabled by remember { mutableStateOf(prefs.getBoolean("anim_lyrics_blur", true)) }
                var lyricsDatabase by remember { mutableStateOf(prefs.getString("lyrics_database", "AMLL_THEN_LRCLIB") ?: "AMLL_THEN_LRCLIB") }

                LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp), contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp)) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                            IconButton(onClick = { activeSettingsMenu = "MAIN" }) { Icon(Icons.Filled.ArrowBackIosNew, null, tint = textColor, modifier = Modifier.size(20.dp)) }
                            Text(stringResource(R.string.settings_animations), color = textColor, fontWeight = FontWeight.Black, fontSize = 20.sp)
                        }
                    }
                    item {
                        Column(modifier = Modifier.fillMaxWidth().clip(cardShape).background(surfaceColor).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("База данных текстов", color = textColor, fontWeight = FontWeight.Medium, fontSize = 15.sp)
                            Text("Выбери источник. Режим «Только AMLL» удобен для проверки word-by-word.", color = textColor.copy(0.6f), fontSize = 12.sp)
                            listOf(
                                "AMLL_THEN_LRCLIB" to "Автоматически (AMLL → LRCLIB)",
                                "AMLL" to "Только AMLL / TTML",
                                "LRCLIB" to "Только LRCLIB",
                                "CACHE" to "Только сохранённые тексты"
                            ).forEach { (value, label) ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        lyricsDatabase = value
                                        prefs.edit().putString("lyrics_database", value).apply()
                                    }.padding(vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    RadioButton(selected = lyricsDatabase == value, onClick = {
                                        lyricsDatabase = value
                                        prefs.edit().putString("lyrics_database", value).apply()
                                    }, colors = RadioButtonDefaults.colors(selectedColor = primaryColor))
                                    Text(label, color = textColor, fontSize = 14.sp)
                                }
                            }
                        }
                    }
                    item {
                        Column(modifier = Modifier.fillMaxWidth().clip(cardShape).background(surfaceColor).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(stringResource(R.string.settings_progress_wave), color = textColor, fontWeight = FontWeight.Medium, fontSize = 15.sp)
                                    Text(stringResource(R.string.settings_progress_wave_description), color = textColor.copy(0.6f), fontSize = 12.sp)
                                }
                                Switch(
                                    checked = waveAnimEnabled,
                                    onCheckedChange = {
                                        waveAnimEnabled = it
                                        prefs.edit().putBoolean("anim_wave_enabled", it).apply()
                                    },
                                    colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = primaryColor)
                                )
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(stringResource(R.string.settings_lyrics_text_effect), color = textColor, fontWeight = FontWeight.Medium, fontSize = 15.sp)
                                    Text("Motion Blur и плавная смена фокуса между строками, как в Apple Music", color = textColor.copy(0.6f), fontSize = 12.sp)
                                }
                                Switch(
                                    checked = blurLyricsEnabled,
                                    onCheckedChange = {
                                        blurLyricsEnabled = it
                                        prefs.edit().putBoolean("anim_lyrics_blur", it).apply()
                                    },
                                    colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = primaryColor)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
