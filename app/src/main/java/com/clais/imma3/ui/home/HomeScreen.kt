package com.clais.imma3.ui.home

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.clais.imma3.*
import com.clais.imma3.domain.model.*
import com.clais.imma3.ui.components.*
import com.clais.imma3.ui.settings.*
import com.clais.imma3.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sin

@Composable
fun HomeScreen(
    allRawTracks: List<Track>,
    deviceTracks: List<Track>,
    trackPlaysAllTime: Map<Long, Int>,
    artistSecondsAllTime: Map<String, Int>,
    dailyStats: Map<String, DailyStatRecord>,
    listenedMinutesTotal: Int,
    firstLaunchDate: String,
    hasPermission: Boolean,
    isBatteryIgnored: Boolean,
    minDurationSec: Int,
    excludedFolders: Set<String>,
    activeStreamingProvider: StreamingProvider,
    cardShape: Shape,
    expressiveShape: Shape,
    themeConfig: MMPThemeConfig,
    primaryColor: Color,
    textColor: Color,
    surfaceColor: Color,
    onRequestPermission: () -> Unit,
    onRequestBatteryIgnore: () -> Unit,
    onMinDurationChange: (Int) -> Unit,
    onToggleFolderExclusion: (String) -> Unit,
    onStreamingProviderSelected: (StreamingProvider) -> Unit,
    onRestartAppClick: () -> Unit,
    onThemeChange: (MMPThemeConfig) -> Unit,
    onTrackClick: (Track) -> Unit,
    onAddTrackToPlaylistClick: (Track) -> Unit,
    onStartMyWaveClick: (String) -> Unit,
    onExportTheme: () -> Unit,
    onImportTheme: () -> Unit,
    settingsOnly: Boolean = false
) {
    val activeSubTab = if (settingsOnly) 1 else 0
    val secondaryColor = Color(themeConfig.secondaryHex)
    var selectedWaveMood by remember { mutableStateOf("Любое") }
    val recentTracks = remember(deviceTracks) {
        deviceTracks.sortedByDescending { it.dateAdded }.take(5)
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.Start
    ) {
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            if (settingsOnly) "Настройки" else "Главная",
            fontSize = when (themeConfig.visualStyle) {
                LompeedVisualStyle.MINIMALISM -> 30.sp
                LompeedVisualStyle.IOS_15 -> 34.sp
                LompeedVisualStyle.LIQUID_GLASS -> 29.sp
                LompeedVisualStyle.EXPRESSIVE -> 26.sp
            },
            fontWeight = when (themeConfig.visualStyle) {
                LompeedVisualStyle.MINIMALISM -> FontWeight.SemiBold
                LompeedVisualStyle.IOS_15 -> FontWeight.Bold
                else -> FontWeight.Black
            },
            letterSpacing = if (themeConfig.visualStyle == LompeedVisualStyle.EXPRESSIVE) (-0.55).sp else 0.sp,
            color = textColor
        )
        Spacer(modifier = Modifier.height(16.dp))

        AnimatedContent(
            targetState = activeSubTab,
            modifier = Modifier.fillMaxWidth().weight(1f),
            transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(180)) },
            label = "home-settings-switch"
        ) { subTab ->
            if (subTab == 0) {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(22.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    if (!hasPermission) {
                        item {
                            Button(
                                onClick = onRequestPermission,
                                shape = cardShape,
                                colors = ButtonDefaults.buttonColors(containerColor = primaryColor),
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) {
                                Text("Разрешить доступ к музыке", color = Color.Black, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                    item {
                        MyWaveHeroCard(
                            activeStreamingProvider = activeStreamingProvider,
                            selectedMood = selectedWaveMood,
                            onMoodSelect = { selectedWaveMood = it },
                            themeConfig = themeConfig,
                            primaryColor = primaryColor,
                            secondaryColor = secondaryColor,
                            textColor = textColor,
                            surfaceColor = surfaceColor,
                            onStart = { onStartMyWaveClick(selectedWaveMood) }
                        )
                    }
                    if (recentTracks.isNotEmpty()) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(
                                    "Недавно добавлено",
                                    color = textColor,
                                    fontSize = if (themeConfig.visualStyle == LompeedVisualStyle.EXPRESSIVE) 20.sp else 19.sp,
                                    fontWeight = if (themeConfig.visualStyle == LompeedVisualStyle.EXPRESSIVE) FontWeight.Black else FontWeight.Bold,
                                    letterSpacing = if (themeConfig.visualStyle == LompeedVisualStyle.EXPRESSIVE) (-0.3).sp else 0.sp
                                )
                                recentTracks.forEach { track ->
                                    TrackListItem(
                                        track = track,
                                        cardShape = cardShape,
                                        expressiveShape = expressiveShape,
                                        primaryColor = primaryColor,
                                        textColor = textColor,
                                        surfaceColor = surfaceColor,
                                        showCoverThumb = true,
                                        isSelected = false,
                                        isSelectionMode = false,
                                        visualStyle = themeConfig.visualStyle,
                                        onAddToPlaylist = { onAddTrackToPlaylistClick(track) },
                                        onLongClick = {},
                                        onClick = { onTrackClick(track) }
                                    )
                                }
                            }
                        }
                    } else {
                        item {
                            Text(
                                "Добавь музыку в медиатеку — здесь появятся последние треки.",
                                color = textColor.copy(alpha = 0.62f),
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            } else {
                SettingsAndThemeEditor(
                    allRawTracks = allRawTracks,
                    themeConfig = themeConfig,
                    isBatteryIgnored = isBatteryIgnored,
                    minDurationSec = minDurationSec,
                    excludedFolders = excludedFolders,
                    activeStreamingProvider = activeStreamingProvider,
                    cardShape = cardShape,
                    expressiveShape = expressiveShape,
                    primaryColor = primaryColor,
                    textColor = textColor,
                    surfaceColor = surfaceColor,
                    onMinDurationChange = onMinDurationChange,
                    onToggleFolderExclusion = onToggleFolderExclusion,
                    onStreamingProviderSelected = onStreamingProviderSelected,
                    onRestartAppClick = onRestartAppClick,
                    onThemeChange = onThemeChange,
                    onRequestBatteryIgnore = onRequestBatteryIgnore,
                    onExport = onExportTheme,
                    onImport = onImportTheme,
                    listeningStatsContent = {
                        ListeningStatisticsContent(
                            allTracks = deviceTracks,
                            trackPlaysAllTime = trackPlaysAllTime,
                            artistSecondsAllTime = artistSecondsAllTime,
                            dailyStats = dailyStats,
                            listenedMinutesTotal = listenedMinutesTotal,
                            primaryColor = primaryColor,
                            textColor = textColor,
                            surfaceColor = surfaceColor,
                            cardShape = cardShape
                        )
                    }
                )
            }
        }
    }
}

@Composable
fun ListeningStatisticsContent(
    allTracks: List<Track>,
    trackPlaysAllTime: Map<Long, Int>,
    artistSecondsAllTime: Map<String, Int>,
    dailyStats: Map<String, DailyStatRecord>,
    listenedMinutesTotal: Int,
    primaryColor: Color,
    textColor: Color,
    surfaceColor: Color,
    cardShape: Shape,
    visualStyle: LompeedVisualStyle = LompeedVisualStyle.EXPRESSIVE
) {
    val statsShape = when (visualStyle) {
        LompeedVisualStyle.EXPRESSIVE -> RoundedCornerShape(24.dp)
        LompeedVisualStyle.LIQUID_GLASS -> RoundedCornerShape(28.dp)
        LompeedVisualStyle.MINIMALISM -> RoundedCornerShape(10.dp)
        LompeedVisualStyle.IOS_15 -> RoundedCornerShape(16.dp)
    }
    val statsBackground = if (visualStyle == LompeedVisualStyle.EXPRESSIVE) {
        Brush.verticalGradient(listOf(surfaceColor.copy(alpha = 0.98f), surfaceColor.copy(alpha = 0.86f)))
    } else {
        Brush.verticalGradient(listOf(surfaceColor, surfaceColor))
    }
    val statsBorder = if (visualStyle == LompeedVisualStyle.EXPRESSIVE) {
        textColor.copy(alpha = 0.07f)
    } else Color.Transparent
    val weekdays = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")
    val secondsByWeekday = remember(dailyStats) {
        val totals = IntArray(7)
        val parser = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).apply { isLenient = false }
        dailyStats.forEach { (date, record) ->
            val parsed = runCatching { parser.parse(date) }.getOrNull() ?: return@forEach
            val calendar = Calendar.getInstance().apply { time = parsed }
            val mondayIndex = (calendar.get(Calendar.DAY_OF_WEEK) + 5) % 7
            val fallback = record.artistSeconds.values.maxOrNull() ?: 0
            totals[mondayIndex] += record.totalListenedSeconds.takeIf { it > 0 } ?: fallback
        }
        totals.toList()
    }
    val maxDaySeconds = secondsByWeekday.maxOrNull() ?: 0
    val bestDay = secondsByWeekday.indices.maxByOrNull { secondsByWeekday[it] }
    val topArtists = artistSecondsAllTime.entries.sortedByDescending { it.value }.take(5)
    val trackLookup = remember(allTracks) { allTracks.associateBy { it.id } }
    val topTracks = trackPlaysAllTime.entries.sortedByDescending { it.value }
        .mapNotNull { entry -> trackLookup[entry.key]?.let { it to entry.value } }
        .take(5)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        item {
            Column(
                modifier = Modifier.fillMaxWidth()
                    .then(
                        if (visualStyle == LompeedVisualStyle.LIQUID_GLASS) {
                            Modifier.liquidGlassSurface(
                                statsShape, surfaceColor, primaryColor,
                                isLightMode = textColor.luminance() < 0.5f,
                                depth = 0.62f
                            )
                        } else {
                            Modifier.clip(statsShape).background(statsBackground).border(1.dp, statsBorder, statsShape)
                        }
                    )
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("ВСЕГО ПРОСЛУШАНО", color = primaryColor, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                Text(listenedMinutesTotal.toString() + " минут", color = textColor, fontSize = 30.sp, fontWeight = FontWeight.Black)
                Text("Время, проведённое с музыкой в приложении", color = textColor.copy(alpha = 0.60f), fontSize = 12.sp)
            }
        }
        item {
            Column(
                modifier = Modifier.fillMaxWidth()
                    .then(
                        if (visualStyle == LompeedVisualStyle.LIQUID_GLASS) {
                            Modifier.liquidGlassSurface(
                                statsShape, surfaceColor, primaryColor,
                                isLightMode = textColor.luminance() < 0.5f,
                                depth = 0.62f
                            )
                        } else {
                            Modifier.clip(statsShape).background(statsBackground).border(1.dp, statsBorder, statsShape)
                        }
                    )
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("По дням недели", color = textColor, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (maxDaySeconds > 0 && bestDay != null) "Чаще всего ты слушаешь музыку: " + weekdays[bestDay]
                    else "Здесь появится статистика после прослушивания",
                    color = textColor.copy(alpha = 0.62f),
                    fontSize = 12.sp
                )
                Canvas(Modifier.fillMaxWidth().height(132.dp)) {
                    val segment = size.width / 7f
                    val barWidth = segment * 0.48f
                    secondsByWeekday.forEachIndexed { index, seconds ->
                        val fraction = if (maxDaySeconds > 0) seconds.toFloat() / maxDaySeconds else 0f
                        val barHeight = (size.height - 8.dp.toPx()) * fraction
                        val x = segment * index + (segment - barWidth) / 2f
                        drawRoundRect(
                            color = if (index == bestDay) primaryColor else primaryColor.copy(alpha = 0.34f),
                            topLeft = Offset(x, size.height - barHeight),
                            size = Size(barWidth, barHeight.coerceAtLeast(3.dp.toPx())),
                            cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    weekdays.forEach { day ->
                        Text(day, color = textColor.copy(alpha = 0.60f), fontSize = 10.sp, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
                    }
                }
            }
        }
        if (topArtists.isNotEmpty()) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth()
                    .then(
                        if (visualStyle == LompeedVisualStyle.LIQUID_GLASS) {
                            Modifier.liquidGlassSurface(
                                statsShape, surfaceColor, primaryColor,
                                isLightMode = textColor.luminance() < 0.5f,
                                depth = 0.62f
                            )
                        } else {
                            Modifier.clip(statsShape).background(statsBackground).border(1.dp, statsBorder, statsShape)
                        }
                    )
                    .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Любимые артисты", color = textColor, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    topArtists.forEachIndexed { index, entry ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text((index + 1).toString(), color = primaryColor, fontWeight = FontWeight.Bold, modifier = Modifier.width(24.dp))
                            Text(entry.key, color = textColor, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text((entry.value / 60).toString() + " мин", color = textColor.copy(alpha = 0.65f), fontSize = 12.sp)
                        }
                    }
                }
            }
        }
        if (topTracks.isNotEmpty()) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth()
                    .then(
                        if (visualStyle == LompeedVisualStyle.LIQUID_GLASS) {
                            Modifier.liquidGlassSurface(
                                statsShape, surfaceColor, primaryColor,
                                isLightMode = textColor.luminance() < 0.5f,
                                depth = 0.62f
                            )
                        } else {
                            Modifier.clip(statsShape).background(statsBackground).border(1.dp, statsBorder, statsShape)
                        }
                    )
                    .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Часто включаемые треки", color = textColor, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    topTracks.forEachIndexed { index, entry ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text((index + 1).toString(), color = primaryColor, fontWeight = FontWeight.Bold, modifier = Modifier.width(24.dp))
                            Column(Modifier.weight(1f)) {
                                Text(entry.first.title, color = textColor, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp)
                                Text(entry.first.artist, color = textColor.copy(alpha = 0.58f), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 11.sp)
                            }
                            Text(entry.second.toString() + "×", color = primaryColor, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val minutes = totalSec / 60
    val seconds = totalSec % 60
    return String.format("%d:%02d", minutes, seconds)
}


@Composable
private fun MyWaveHeroCard(
    activeStreamingProvider: StreamingProvider,
    selectedMood: String,
    onMoodSelect: (String) -> Unit,
    themeConfig: MMPThemeConfig,
    primaryColor: Color,
    secondaryColor: Color,
    textColor: Color,
    surfaceColor: Color,
    onStart: () -> Unit
) {
    val shape = when (themeConfig.visualStyle) {
        LompeedVisualStyle.EXPRESSIVE -> RoundedCornerShape(34.dp)
        LompeedVisualStyle.LIQUID_GLASS -> RoundedCornerShape(38.dp)
        LompeedVisualStyle.MINIMALISM -> RoundedCornerShape(20.dp)
        LompeedVisualStyle.IOS_15 -> RoundedCornerShape(24.dp)
    }
    val transition = rememberInfiniteTransition(label = "my-wave-equalizer")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 6.28318f,
        animationSpec = infiniteRepeatable(
            animation = tween(2600, easing = LinearEasing),
            repeatMode = androidx.compose.animation.core.RepeatMode.Restart
        ),
        label = "my-wave-phase"
    )
    val moods = listOf("Любое", "Грустное", "Энергичное", "Спокойное", "Необычное")
    val cardBackground = when (themeConfig.visualStyle) {
        LompeedVisualStyle.EXPRESSIVE -> Brush.linearGradient(
            listOf(Color(0xFF090B12), primaryColor.copy(alpha = 0.55f), Color(0xFF21152D))
        )
        LompeedVisualStyle.LIQUID_GLASS -> Brush.linearGradient(
            listOf(Color(0xFF23364B), primaryColor.copy(alpha = 0.26f), Color(0xFF101824))
        )
        LompeedVisualStyle.MINIMALISM -> Brush.verticalGradient(listOf(surfaceColor, surfaceColor))
        LompeedVisualStyle.IOS_15 -> Brush.linearGradient(listOf(Color(0xFF3478F6), Color(0xFF183E9C)))
    }

    Box(
        modifier = Modifier.fillMaxWidth().height(322.dp)
            .clip(shape)
            .background(cardBackground)
            .then(
                if (themeConfig.visualStyle == LompeedVisualStyle.LIQUID_GLASS) {
                    Modifier.border(
                        1.dp,
                        Brush.linearGradient(
                            listOf(
                                Color.White.copy(alpha = 0.42f * themeConfig.rimShine),
                                Color.White.copy(alpha = 0.07f),
                                primaryColor.copy(alpha = 0.42f)
                            )
                        ),
                        shape
                    )
                } else Modifier
            )
            .padding(horizontal = 19.dp, vertical = 17.dp)
    ) {
        if (themeConfig.visualStyle == LompeedVisualStyle.EXPRESSIVE ||
            themeConfig.visualStyle == LompeedVisualStyle.LIQUID_GLASS
        ) {
            Box(
                Modifier.align(Alignment.TopEnd).offset(x = 55.dp, y = (-88).dp)
                    .size(220.dp).clip(CircleShape)
                    .background(Brush.radialGradient(listOf(primaryColor.copy(alpha = 0.38f), Color.Transparent)))
                    .blur(34.dp)
            )
            Box(
                Modifier.align(Alignment.BottomStart).offset(x = (-72).dp, y = 66.dp)
                    .size(190.dp).clip(CircleShape)
                    .background(Brush.radialGradient(listOf(secondaryColor.copy(alpha = 0.32f), Color.Transparent)))
                    .blur(32.dp)
            )
        }

        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Icon(Icons.Filled.GraphicEq, null, tint = primaryColor, modifier = Modifier.size(17.dp))
                    Text(
                        "ПЕРСОНАЛЬНОЕ РАДИО",
                        color = Color.White.copy(alpha = 0.62f),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.15.sp
                    )
                }
                Text(
                    "Моя волна",
                    color = if (themeConfig.visualStyle == LompeedVisualStyle.MINIMALISM) textColor else Color.White,
                    fontSize = 31.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = (-0.8).sp
                )
                Text(
                    "Непрерывная музыка, которая подстраивается под тебя.",
                    color = if (themeConfig.visualStyle == LompeedVisualStyle.MINIMALISM) textColor.copy(0.62f) else Color.White.copy(0.72f),
                    fontSize = 12.sp,
                    maxLines = 2
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Какое сейчас настроение?",
                    color = if (themeConfig.visualStyle == LompeedVisualStyle.MINIMALISM) textColor else Color.White.copy(0.82f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
                    moods.forEach { mood ->
                        val selected = selectedMood == mood
                        Box(
                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(50))
                                .background(
                                    if (selected) primaryColor
                                    else Color.White.copy(if (themeConfig.visualStyle == LompeedVisualStyle.MINIMALISM) 0.07f else 0.12f)
                                )
                                .clickable { onMoodSelect(mood) }
                                .padding(vertical = 9.dp, horizontal = 2.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                when (mood) {
                                    "Энергичное" -> "Энергия"
                                    "Спокойное" -> "Спокойно"
                                    "Необычное" -> "Необычное"
                                    else -> mood
                                },
                                color = if (selected) Color.Black else if (themeConfig.visualStyle == LompeedVisualStyle.MINIMALISM) textColor else Color.White,
                                fontSize = 9.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            Canvas(modifier = Modifier.fillMaxWidth().height(43.dp)) {
                val bars = 56
                val step = size.width / bars
                for (index in 0 until bars) {
                    val pulse = abs(sin(phase + index * 0.31f)).toFloat()
                    val envelope = 0.22f + 0.78f * pulse
                    val barHeight = size.height * (0.18f + 0.78f * envelope)
                    val barWidth = (step * 0.42f).coerceAtLeast(1f)
                    drawRoundRect(
                        color = if (index % 4 == 0) secondaryColor.copy(alpha = 0.95f) else primaryColor.copy(alpha = 0.92f),
                        topLeft = Offset(index * step + (step - barWidth) / 2f, (size.height - barHeight) / 2f),
                        size = Size(barWidth, barHeight),
                        cornerRadius = CornerRadius(barWidth, barWidth)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        activeStreamingProvider.title,
                        color = if (themeConfig.visualStyle == LompeedVisualStyle.MINIMALISM) textColor.copy(0.65f) else Color.White.copy(0.58f),
                        fontSize = 10.sp
                    )
                    Text(
                        "Без повторного поиска после каждой песни",
                        color = if (themeConfig.visualStyle == LompeedVisualStyle.MINIMALISM) textColor.copy(0.55f) else Color.White.copy(0.58f),
                        fontSize = 9.sp
                    )
                }
                Button(
                    onClick = onStart,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (themeConfig.visualStyle == LompeedVisualStyle.MINIMALISM) primaryColor else Color.White
                    ),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Filled.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Слушать", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
        }
    }
}
