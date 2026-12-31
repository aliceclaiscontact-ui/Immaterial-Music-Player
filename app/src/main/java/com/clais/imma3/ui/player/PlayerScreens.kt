package com.clais.imma3.ui.player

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
import androidx.compose.ui.platform.LocalDensity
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
import com.clais.imma3.domain.model.RepeatMode
import com.clais.imma3.ui.components.*
import com.clais.imma3.ui.dialogs.*
import com.clais.imma3.ui.home.*
import com.clais.imma3.ui.library.*
import com.clais.imma3.ui.onboarding.*
import com.clais.imma3.ui.online.*
import com.clais.imma3.ui.player.*
import com.clais.imma3.ui.settings.*
import com.clais.imma3.ui.theme.*
import com.styropyr0.prismal.sources.prismalGlassLayer
import com.styropyr0.prismal.sources.rememberPrismalGlassLayer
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

private fun accentContentColor(accent: Color): Color =
    if (accent.luminance() > 0.179f) Color(0xFF18181B) else Color.White

@Composable
private fun PlaybackStateIcon(
    isPlaying: Boolean,
    tint: Color,
    modifier: Modifier = Modifier
) {
    AnimatedContent(
        targetState = isPlaying,
        transitionSpec = {
            (fadeIn(tween(150)) + scaleIn(initialScale = 0.78f))
                .togetherWith(fadeOut(tween(110)) + scaleOut(targetScale = 0.78f))
        },
        label = "lompeed-play-pause-icon"
    ) { playing ->
        Icon(
            if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
            contentDescription = if (playing) "Пауза" else "Воспроизвести",
            tint = tint,
            modifier = modifier
        )
    }
}

@Composable
fun MiniPlayerBar(
    track: Track?,
    metadata: DetailedMetadata,
    isPlaying: Boolean,
    currentPosMs: Long,
    cardShape: Shape,
    expressiveShape: Shape,
    primaryColor: Color,
    textColor: Color,
    surfaceColor: Color,
    visualStyle: LompeedVisualStyle = LompeedVisualStyle.EXPRESSIVE,
    onBarClick: () -> Unit,
    onPlayPause: () -> Unit,
    onSwipeNext: () -> Unit,
    onSwipePrev: () -> Unit
) {
    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }
    val expressiveMiniPlayer = visualStyle == LompeedVisualStyle.EXPRESSIVE
    val minimalMiniPlayer = visualStyle == LompeedVisualStyle.MINIMALISM
    val miniPlayerShape = when (visualStyle) {
        LompeedVisualStyle.EXPRESSIVE -> RoundedCornerShape(25.dp)
        LompeedVisualStyle.MINIMALISM -> RoundedCornerShape(10.dp)
        LompeedVisualStyle.APPLE -> RoundedCornerShape(28.dp)
        LompeedVisualStyle.IOS_15 -> RoundedCornerShape(13.dp)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (visualStyle == LompeedVisualStyle.APPLE) {
                    Modifier.prismalDynamicGlassSurface(
                        shape = miniPlayerShape,
                        cornerRadius = 28.dp,
                        surfaceColor = surfaceColor,
                        primaryColor = primaryColor,
                        isLightMode = textColor.luminance() < 0.5f,
                        depth = 0.72f
                    )
                } else {
                    Modifier.clip(miniPlayerShape).background(
                        when (visualStyle) {
                            LompeedVisualStyle.EXPRESSIVE -> Brush.linearGradient(
                                listOf(surfaceColor, surfaceColor.copy(alpha = 0.96f), primaryColor.copy(alpha = 0.075f))
                            )
                            LompeedVisualStyle.MINIMALISM -> Brush.verticalGradient(listOf(surfaceColor, surfaceColor))
                            LompeedVisualStyle.IOS_15 -> Brush.verticalGradient(listOf(surfaceColor.copy(0.96f), surfaceColor.copy(0.96f)))
                            LompeedVisualStyle.APPLE -> Brush.verticalGradient(listOf(surfaceColor, surfaceColor))
                        }
                    )
                }
            )
            .then(if (minimalMiniPlayer || visualStyle == LompeedVisualStyle.APPLE) Modifier else Modifier.border(
                1.dp,
                if (visualStyle == LompeedVisualStyle.EXPRESSIVE) primaryColor.copy(0.17f) else textColor.copy(0.12f),
                miniPlayerShape
            ))
            .pointerInput(track?.id) {
                detectDragGestures(
                    onDragStart = { dragX = 0f; dragY = 0f },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        dragX += dragAmount.x
                        dragY += dragAmount.y
                    },
                    onDragEnd = {
                        if (dragY < -55f && abs(dragY) > abs(dragX)) {
                            onBarClick()
                        } else if (abs(dragX) > 65f && abs(dragX) > abs(dragY)) {
                            if (dragX < 0) onSwipeNext() else onSwipePrev()
                        }
                    }
                )
            }
            .clickable { onBarClick() }
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(48.dp).clip(if (expressiveMiniPlayer) RoundedCornerShape(15.dp) else RoundedCornerShape(MMPShapeRadii.small)).background(primaryColor.copy(0.22f)), contentAlignment = Alignment.Center) {
            val validArt = metadata.coverArt?.takeIf { !it.isRecycled }
            if (validArt != null) Image(validArt.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else Icon(Icons.Filled.MusicNote, null, tint = primaryColor)
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = track?.title ?: "Выбери трек", color = textColor, fontWeight = FontWeight.Medium, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (track != null) "${track.artist} • ${metadata.formatName} • ${formatMillis(currentPosMs)}" else "Свайп вверх — плеер, влево/вправо — трек",
                color = textColor.copy(0.65f),
                style = TextStyle(fontFeatureSettings = "tnum"),
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onPlayPause, modifier = Modifier.size(48.dp).clip(if (minimalMiniPlayer || visualStyle == LompeedVisualStyle.IOS_15) CircleShape else if (expressiveMiniPlayer) RoundedCornerShape(16.dp) else expressiveShape).background(primaryColor)) {
            PlaybackStateIcon(isPlaying, accentContentColor(primaryColor))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FullScreenPlayerOverlay(
    track: Track,
    playbackSource: String,
    metadata: DetailedMetadata,
    isPlaying: Boolean,
    isStreamLoading: Boolean = false,
    streamErrorMessage: String? = null,
    onRetryStream: () -> Unit = {},
    currentPosMs: Long,
    queueIndex: Int,
    queueSize: Int,
    playbackSpeed: Float,
    playbackPitch: Float,
    volume: Float,
    onSpeedPitchChange: (Float, Float) -> Unit,
    onVolumeChange: (Float) -> Unit,
    isShuffleEnabled: Boolean,
    repeatMode: RepeatMode,
    sleepTimerRemainingSec: Int,
    stopAfterCurrentTrack: Boolean,
    isSearchingOnlineLyrics: Boolean,
    loopPointAMs: Long?,
    loopPointBMs: Long?,
    onSetLoopPointA: (Long?) -> Unit,
    onSetLoopPointB: (Long?) -> Unit,
    cardShape: Shape,
    expressiveShape: Shape,
    primaryColor: Color,
    secondaryColor: Color,
    bgColor: Color,
    textColor: Color,
    surfaceColor: Color,
    visualStyle: LompeedVisualStyle = LompeedVisualStyle.EXPRESSIVE,
    onDismiss: () -> Unit,
    onAddToPlaylistClick: () -> Unit,
    onEditTagsClick: () -> Unit,
    onOpenSleepTimerClick: () -> Unit,
    onDownloadCurrentScTrack: () -> Unit = {},
    onSearchOnlineLyricsClick: (String?) -> Unit,
    onOpenQueueClick: () -> Unit,
    onToggleShuffle: () -> Unit,
    onToggleRepeat: () -> Unit,
    onPlayPause: () -> Unit,
    onSeek: (Long) -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val expressivePlayer = visualStyle == LompeedVisualStyle.EXPRESSIVE
    val minimalPlayer = visualStyle == LompeedVisualStyle.MINIMALISM
    val liquidGlassPlayer = visualStyle == LompeedVisualStyle.APPLE
    val ios15Player = visualStyle == LompeedVisualStyle.IOS_15
    val transportShape = when (visualStyle) {
        LompeedVisualStyle.EXPRESSIVE -> RoundedCornerShape(18.dp)
        LompeedVisualStyle.APPLE -> RoundedCornerShape(22.dp)
        LompeedVisualStyle.MINIMALISM -> RoundedCornerShape(10.dp)
        LompeedVisualStyle.IOS_15 -> CircleShape
    }

    var showFullLyricsOverlay by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showSpeedPitchPopup by remember { mutableStateOf(false) }
    var showAbLooperBar by remember { mutableStateOf(loopPointAMs != null || loopPointBMs != null) }
    var doubleTapFeedback by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(doubleTapFeedback) {
        if (doubleTapFeedback != null) {
            delay(850L)
            doubleTapFeedback = null
        }
    }

    BackHandler {
        when {
            showSpeedPitchPopup -> showSpeedPitchPopup = false
            showFullLyricsOverlay -> showFullLyricsOverlay = false
            else -> onDismiss()
        }
    }

    val validArt = metadata.coverArt?.takeIf { !it.isRecycled }
    // Capture only the artwork atmosphere, never the foreground controls themselves.
    // This prevents recursive sampling and makes player glass refract the current track artwork.
    val playerGlassBackdrop = rememberPrismalGlassLayer()
    val latestCurrentPosMs by rememberUpdatedState(currentPosMs)
    val latestTrackDurationMs by rememberUpdatedState(track.durationMs)
    val latestIsPlaying by rememberUpdatedState(isPlaying)
    val latestOnSeek by rememberUpdatedState(onSeek)
    val latestOnPlayPause by rememberUpdatedState(onPlayPause)

    Box(modifier = Modifier.fillMaxSize().background(bgColor).clickable(enabled = true, onClick = {})) {
        when (visualStyle) {
            LompeedVisualStyle.APPLE -> {
                Box(Modifier.fillMaxSize().prismalGlassLayer(playerGlassBackdrop)) {
                    if (validArt != null) {
                        Image(validArt.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    } else {
                        Box(Modifier.fillMaxSize().background(bgColor))
                    }
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Black.copy(alpha = 0.16f),
                                    Color.Black.copy(alpha = 0.08f),
                                    Color.Black.copy(alpha = 0.36f),
                                    Color.Black.copy(alpha = 0.78f)
                                )
                            )
                        )
                    )
                }
            }
            LompeedVisualStyle.IOS_15 -> {
                Box(Modifier.fillMaxSize().prismalGlassLayer(playerGlassBackdrop)) {
                    if (validArt != null) {
                        Image(
                            validArt.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = 1.18f; scaleY = 1.18f }.blur(34.dp)
                        )
                    }
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.verticalGradient(listOf(Color(0xCC17192A), Color(0xAA24213B), Color(0xD91B2033)))
                        )
                    )
                }
            }
            else -> ArtworkAtmosphere(
                bitmap = validArt,
                accentColor = primaryColor,
                backgroundColor = bgColor,
                modifier = Modifier.fillMaxSize().prismalGlassLayer(playerGlassBackdrop),
                overlayAlpha = 0.78f
            )
        }

        CompositionLocalProvider(LocalLompeedGlassBackdrop provides playerGlassBackdrop) {
        if (liquidGlassPlayer) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(0.54f)
                    .prismalDynamicGlassSurface(
                        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
                        cornerRadius = 32.dp,
                        surfaceColor = Color(0xB51A2B39),
                        primaryColor = primaryColor,
                        isLightMode = false,
                        depth = 1.38f,
                        bend = 0.82f,
                        dispersion = 0.022f,
                        rimShine = 0.94f,
                        blurIntensity = 24f
                    )
            ) {
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.00f to Color.White.copy(alpha = 0.14f),
                                0.07f to Color.White.copy(alpha = 0.045f),
                                0.34f to Color(0xFF1A2B39).copy(alpha = 0.10f),
                                1.00f to Color(0xFF07111C).copy(alpha = 0.28f)
                            )
                        )
                    )
                )
                Box(
                    Modifier.align(Alignment.TopCenter).fillMaxWidth().height(1.2.dp)
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    Color.White.copy(alpha = 0.08f),
                                    Color.White.copy(alpha = 0.56f),
                                    primaryColor.copy(alpha = 0.32f),
                                    Color.White.copy(alpha = 0.12f)
                                )
                            )
                        )
                )
            }
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(
                    horizontal = when (visualStyle) {
                        LompeedVisualStyle.APPLE -> 24.dp
                        LompeedVisualStyle.MINIMALISM -> 22.dp
                        else -> 24.dp
                    },
                    vertical = if (liquidGlassPlayer) 12.dp else 10.dp
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = if (liquidGlassPlayer) Arrangement.Top else Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.KeyboardArrowDown, "Свернуть", tint = textColor, modifier = Modifier.size(32.dp))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                    Text(
                        text = playbackSource.ifBlank { "Моя Медиатека" },
                        color = textColor,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (queueSize > 0 && queueIndex >= 0) {
                        Text(
                            text = "Трек ${queueIndex + 1} из $queueSize",
                            color = textColor.copy(0.55f),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    if (sleepTimerRemainingSec > 0 || stopAfterCurrentTrack) {
                        val timerText = if (stopAfterCurrentTrack) "Таймер: до конца трека" else "Сон: ${sleepTimerRemainingSec / 60}м ${sleepTimerRemainingSec % 60}с"
                        Text(timerText, color = primaryColor, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
                Box {
                    IconButton(onClick = { showMoreMenu = true }) {
                        Icon(Icons.Filled.MoreVert, "Меню", tint = textColor, modifier = Modifier.size(24.dp))
                    }
                    val isOnlineStream = track.folderName == "SoundCloud" || track.folderName == "YouTube Music" || track.uri.scheme == "http" || track.uri.scheme == "https"
                    DropdownMenu(
                        expanded = showMoreMenu,
                        onDismissRequest = { showMoreMenu = false },
                        containerColor = Color.Transparent,
                        modifier = Modifier.clip(RoundedCornerShape(20.dp))
                            .background(surfaceColor)
                            .border(1.dp, textColor.copy(alpha = 0.12f), RoundedCornerShape(20.dp))
                    ) {
                        DropdownMenuItem(
                            text = { Text("Повтор фрагмента", color = textColor, fontWeight = FontWeight.Medium) },
                            leadingIcon = { Icon(Icons.Filled.Loop, null, tint = primaryColor) },
                            onClick = { showMoreMenu = false; showAbLooperBar = !showAbLooperBar }
                        )
                        DropdownMenuItem(
                            text = { Text("Поделиться карточкой трека", color = textColor, fontWeight = FontWeight.Medium) },
                            leadingIcon = { Icon(Icons.Filled.Share, null, tint = primaryColor) },
                            onClick = {
                                showMoreMenu = false
                                scope.launch { shareTrackCardImage(context, track, metadata, primaryColor.toArgb()) }
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Таймер сна", color = textColor, fontWeight = FontWeight.Medium) },
                            leadingIcon = { Icon(Icons.Filled.Bedtime, null, tint = primaryColor) },
                            onClick = { showMoreMenu = false; onOpenSleepTimerClick() }
                        )
                        DropdownMenuItem(
                            text = { Text(if (isShuffleEnabled) "Выключить перемешивание" else "Перемешать", color = textColor, fontWeight = FontWeight.Medium) },
                            leadingIcon = { Icon(Icons.Filled.Shuffle, null, tint = if (isShuffleEnabled) primaryColor else textColor) },
                            onClick = { showMoreMenu = false; onToggleShuffle() }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    when (repeatMode) {
                                        RepeatMode.OFF -> "Повтор: выключен"
                                        RepeatMode.ALL -> "Повтор: весь список"
                                        RepeatMode.ONE -> "Повтор: один трек"
                                    },
                                    color = textColor,
                                    fontWeight = FontWeight.Medium
                                )
                            },
                            leadingIcon = { Icon(if (repeatMode == RepeatMode.ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat, null, tint = if (repeatMode == RepeatMode.OFF) textColor else primaryColor) },
                            onClick = { showMoreMenu = false; onToggleRepeat() }
                        )
                        DropdownMenuItem(
                            text = { Text("Скорость и питч", color = textColor, fontWeight = FontWeight.Medium) },
                            leadingIcon = { Icon(Icons.Filled.Tune, null, tint = primaryColor) },
                            onClick = { showMoreMenu = false; showSpeedPitchPopup = true }
                        )
                        DropdownMenuItem(
                            text = { Text("Синхронный текст", color = textColor, fontWeight = FontWeight.Medium) },
                            leadingIcon = { Icon(Icons.Filled.CloudDownload, null, tint = primaryColor) },
                            onClick = {
                                showMoreMenu = false
                                onSearchOnlineLyricsClick(null)
                                showFullLyricsOverlay = true
                            }
                        )
                        if (isOnlineStream) {
                            DropdownMenuItem(
                                text = { Text("Скачать трек в память", color = textColor, fontWeight = FontWeight.Medium) },
                                leadingIcon = { Icon(Icons.Filled.Download, null, tint = primaryColor) },
                                onClick = { showMoreMenu = false; onDownloadCurrentScTrack() }
                            )
                        } else {
                            DropdownMenuItem(
                                text = { Text("Изменить сведения о треке", color = textColor, fontWeight = FontWeight.Medium) },
                                leadingIcon = { Icon(Icons.Filled.Edit, null, tint = primaryColor) },
                                onClick = { showMoreMenu = false; onEditTagsClick() }
                            )
                        }
                    }
                }
            }

            if (liquidGlassPlayer) {
                // Keep the cover visually dominant, with the metadata lower on the glass panel.
                Spacer(Modifier.weight(1.42f))
            }

            val targetScale = if (isPlaying) 1f else 0.94f
            val coverScale by animateFloatAsState(targetValue = targetScale, animationSpec = tween(250), label = "coverScale")
            var coverWidthPx by remember { mutableFloatStateOf(1f) }
            var swipeDownY by remember { mutableFloatStateOf(0f) }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .padding((1f - coverScale).dp * 70)
                    .clip(
                        RoundedCornerShape(
                            when (visualStyle) {
                                LompeedVisualStyle.EXPRESSIVE -> 24.dp
                                LompeedVisualStyle.APPLE -> 34.dp
                                LompeedVisualStyle.MINIMALISM -> 8.dp
                                LompeedVisualStyle.IOS_15 -> 13.dp
                            }
                        )
                    )
                    .background(
                        if (visualStyle == LompeedVisualStyle.APPLE) {
                            Brush.linearGradient(
                                listOf(Color.White.copy(alpha = 0.18f), surfaceColor, primaryColor.copy(alpha = 0.10f))
                            )
                        } else Brush.verticalGradient(listOf(surfaceColor, surfaceColor))
                    )
                    .then(
                        if (visualStyle == LompeedVisualStyle.APPLE) {
                            Modifier.border(
                                1.dp,
                                Brush.linearGradient(listOf(Color.White.copy(alpha = 0.62f), Color.White.copy(alpha = 0.08f), primaryColor.copy(alpha = 0.30f))),
                                RoundedCornerShape(34.dp)
                            )
                        } else Modifier
                    )
                    .onGloballyPositioned { coverWidthPx = it.size.width.toFloat().coerceAtLeast(1f) }
                    .pointerInput(track.id) {
                        detectDragGestures(
                            onDragStart = { swipeDownY = 0f },
                            onDrag = { change, drag ->
                                change.consume()
                                swipeDownY += drag.y
                            },
                            onDragEnd = {
                                if (swipeDownY > 110f) onDismiss()
                            }
                        )
                    }
                    .pointerInput(track.id) {
                        detectTapGestures(
                            onTap = { showFullLyricsOverlay = true },
                            onDoubleTap = { offset ->
                                val relX = offset.x / coverWidthPx
                                when {
                                    relX < 0.35f -> {
                                        latestOnSeek((latestCurrentPosMs - 10000L).coerceAtLeast(0L))
                                        doubleTapFeedback = "-10 сек"
                                    }
                                    relX > 0.65f -> {
                                        latestOnSeek((latestCurrentPosMs + 10000L).coerceAtMost(latestTrackDurationMs.coerceAtLeast(1L)))
                                        doubleTapFeedback = "+10 сек"
                                    }
                                    else -> {
                                        latestOnPlayPause()
                                        doubleTapFeedback = if (latestIsPlaying) "Пауза" else "Играет"
                                    }
                                }
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                if (validArt != null) Image(validArt.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                else Icon(Icons.Filled.Album, null, tint = primaryColor, modifier = Modifier.size(105.dp))

                androidx.compose.animation.AnimatedVisibility(
                    visible = doubleTapFeedback != null,
                    enter = fadeIn(tween(150)) + scaleIn(initialScale = 0.8f),
                    exit = fadeOut(tween(200))
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color.Black.copy(0.68f))
                            .padding(horizontal = 20.dp, vertical = 10.dp)
                    ) {
                        Text(doubleTapFeedback ?: "", color = Color.White, fontWeight = FontWeight.Medium, fontSize = 18.sp)
                    }
                }
            }

            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            track.title,
                            color = textColor,
                            fontSize = when (visualStyle) {
                                LompeedVisualStyle.EXPRESSIVE -> 24.sp
                                LompeedVisualStyle.APPLE -> 23.sp
                                LompeedVisualStyle.MINIMALISM -> 22.sp
                                LompeedVisualStyle.IOS_15 -> 23.sp
                            },
                            fontWeight = when (visualStyle) {
                                LompeedVisualStyle.EXPRESSIVE -> FontWeight.Black
                                LompeedVisualStyle.APPLE -> FontWeight.SemiBold
                                LompeedVisualStyle.MINIMALISM -> FontWeight.Medium
                                LompeedVisualStyle.IOS_15 -> FontWeight.SemiBold
                            },
                            maxLines = 1,
                            modifier = Modifier.basicMarquee()
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            track.artist,
                            color = textColor.copy(0.62f),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    IconButton(
                        onClick = onAddToPlaylistClick,
                        modifier = Modifier.size(48.dp)
                            .clip(if (expressivePlayer) RoundedCornerShape(15.dp) else CircleShape)
                            .background(if (ios15Player || minimalPlayer) Color.Transparent else primaryColor.copy(0.14f))
                    ) {
                        Icon(
                            Icons.Filled.Add,
                            "Добавить в плейлист",
                            tint = if (ios15Player) Color.White else if (minimalPlayer) textColor else primaryColor,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                AnimatedVisibility(visible = showAbLooperBar || loopPointAMs != null || loopPointBMs != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .clip(if (expressivePlayer) RoundedCornerShape(17.dp) else RoundedCornerShape(50))
                            .background(primaryColor.copy(0.16f))
                            .border(
                                if (minimalPlayer) 0.dp else 1.dp,
                                if (minimalPlayer) Color.Transparent else primaryColor.copy(0.35f),
                                if (expressivePlayer) RoundedCornerShape(17.dp) else RoundedCornerShape(50)
                            )
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = { onSetLoopPointA(currentPosMs) }) {
                            Text(
                                if (loopPointAMs != null) "A: ${formatMillis(loopPointAMs)}" else "Точка A",
                                color = if (loopPointAMs != null) primaryColor else textColor,
                                fontWeight = FontWeight.Medium,
                                fontSize = 12.sp
                            )
                        }
                        TextButton(onClick = { onSetLoopPointB(currentPosMs) }) {
                            Text(
                                if (loopPointBMs != null) "B: ${formatMillis(loopPointBMs)}" else "Точка B",
                                color = if (loopPointBMs != null) primaryColor else textColor,
                                fontWeight = FontWeight.Medium,
                                fontSize = 12.sp
                            )
                        }
                        IconButton(
                            onClick = {
                                onSetLoopPointA(null)
                                onSetLoopPointB(null)
                                showAbLooperBar = false
                            },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Filled.Close, "Сброс", tint = textColor.copy(0.7f), modifier = Modifier.size(16.dp))
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                val safeDur = track.durationMs.coerceAtLeast(1L)
                if (expressivePlayer) {
                    WavySlider(
                        trackKey = track.id,
                        durationMs = safeDur,
                        value = (currentPosMs.toFloat() / safeDur.toFloat()).coerceIn(0f, 1f),
                        onSeekCommit = { frac -> onSeek((frac * safeDur).toLong()) },
                        isPlaying = isPlaying,
                        waveColor = primaryColor,
                        trackColor = primaryColor.copy(alpha = 0.25f),
                        thumbColor = primaryColor,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    val actualProgress = (currentPosMs.toFloat() / safeDur.toFloat()).coerceIn(0f, 1f)
                    var scrubProgress by remember(track.id) { mutableFloatStateOf(actualProgress) }
                    var isScrubbing by remember(track.id) { mutableStateOf(false) }
                    LaunchedEffect(actualProgress, isScrubbing) {
                        if (!isScrubbing) scrubProgress = actualProgress
                    }
                    Slider(
                        value = if (isScrubbing) scrubProgress else actualProgress,
                        onValueChange = {
                            scrubProgress = it
                            isScrubbing = true
                        },
                        onValueChangeFinished = {
                            onSeek((scrubProgress * safeDur).toLong())
                            isScrubbing = false
                        },
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = if (ios15Player) Color.White else textColor,
                            activeTrackColor = if (ios15Player) Color.White else textColor,
                            inactiveTrackColor = (if (ios15Player) Color.White else textColor).copy(alpha = 0.30f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(formatMillis(currentPosMs), color = textColor.copy(0.55f), fontSize = 12.sp, style = TextStyle(fontFeatureSettings = "tnum"))
                    Text(formatMillis(safeDur), color = textColor.copy(0.55f), fontSize = 12.sp, style = TextStyle(fontFeatureSettings = "tnum"))
                }
            }

            if (liquidGlassPlayer) Spacer(Modifier.weight(0.46f))

            val playCornerDp by animateDpAsState(
                targetValue = when (visualStyle) {
                    LompeedVisualStyle.EXPRESSIVE -> if (isPlaying) 26.dp else 34.dp
                    LompeedVisualStyle.APPLE -> if (isPlaying) 28.dp else 38.dp
                    LompeedVisualStyle.MINIMALISM -> 10.dp
                    LompeedVisualStyle.IOS_15 -> if (isPlaying) 24.dp else 44.dp
                },
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 420f),
                label = "playMorph"
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = if (expressivePlayer) 0.dp else 8.dp),
                horizontalArrangement = Arrangement.spacedBy(0.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (expressivePlayer) {
                    Box(Modifier.weight(1f).height(76.dp), contentAlignment = Alignment.Center) {
                        IconButton(
                            onClick = onToggleShuffle,
                            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(14.dp))
                                .background(if (isShuffleEnabled) primaryColor.copy(0.18f) else Color.Transparent)
                        ) {
                            Icon(Icons.Filled.Shuffle, "Перемешать", tint = if (isShuffleEnabled) primaryColor else textColor.copy(0.65f), modifier = Modifier.size(22.dp))
                        }
                    }
                }
                Box(Modifier.weight(1f).height(76.dp), contentAlignment = Alignment.Center) {
                    IconButton(
                        onClick = onPrev,
                        modifier = Modifier.size(if (ios15Player) 52.dp else 48.dp)
                            .clip(if (expressivePlayer) transportShape else CircleShape)
                            .background(if (expressivePlayer) primaryColor.copy(0.18f) else Color.Transparent)
                    ) {
                        Icon(
                            Icons.Filled.SkipPrevious,
                            "Назад",
                            tint = if (ios15Player) Color.White else textColor,
                            modifier = Modifier.size(if (ios15Player) 34.dp else 30.dp)
                        )
                    }
                }
                Box(Modifier.weight(1f).height(82.dp), contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier.size(if (expressivePlayer) 76.dp else 68.dp)
                            .clip(
                                when {
                                    minimalPlayer || ios15Player -> CircleShape
                                    else -> RoundedCornerShape(playCornerDp)
                                }
                            )
                            .background(if (minimalPlayer || ios15Player) Color.White else primaryColor)
                            .clickable { onPlayPause() },
                        contentAlignment = Alignment.Center
                    ) {
                        PlaybackStateIcon(
                            isPlaying,
                            accentContentColor(primaryColor),
                            Modifier.size(34.dp)
                        )
                    }
                }
                Box(Modifier.weight(1f).height(76.dp), contentAlignment = Alignment.Center) {
                    IconButton(
                        onClick = onNext,
                        modifier = Modifier.size(if (ios15Player) 52.dp else 48.dp)
                            .clip(if (expressivePlayer) RoundedCornerShape(18.dp) else CircleShape)
                            .background(if (expressivePlayer) primaryColor.copy(0.18f) else Color.Transparent)
                    ) {
                        Icon(
                            Icons.Filled.SkipNext,
                            "Вперёд",
                            tint = if (ios15Player) Color.White else textColor,
                            modifier = Modifier.size(if (ios15Player) 34.dp else 30.dp)
                        )
                    }
                }
                if (expressivePlayer) {
                    Box(Modifier.weight(1f).height(76.dp), contentAlignment = Alignment.Center) {
                        val repeatTint = if (repeatMode == RepeatMode.OFF) textColor.copy(0.65f) else primaryColor
                        IconButton(
                            onClick = onToggleRepeat,
                            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(14.dp))
                                .background(if (repeatMode != RepeatMode.OFF) primaryColor.copy(0.18f) else Color.Transparent)
                        ) {
                            Icon(
                                if (repeatMode == RepeatMode.ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                                "Повтор",
                                tint = repeatTint,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }

            if (liquidGlassPlayer) Spacer(Modifier.weight(0.28f))

            val speedText = if (abs(playbackSpeed - 1.0f) < 0.05f && abs(playbackPitch - 1.0f) < 0.05f) "1x" else String.format(Locale.US, "%.1fx", playbackSpeed)
            if (expressivePlayer) {
                Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val speedText = if (abs(playbackSpeed - 1.0f) < 0.05f && abs(playbackPitch - 1.0f) < 0.05f) "1x" else String.format(Locale.US, "%.1fx", playbackSpeed)
                                Box(
                                    modifier = Modifier
                                        .height(44.dp)
                                        .widthIn(min = 68.dp)
                                        .clip(RoundedCornerShape(50))
                                        .border(1.dp, textColor.copy(0.28f), RoundedCornerShape(50))
                                        .clickable { showSpeedPitchPopup = true }
                                        .padding(horizontal = 16.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(speedText, color = textColor, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                                }
                
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    val lyricsButtonShape = RoundedCornerShape(22.dp)
                                    Box(
                                        modifier = Modifier
                                            .height(48.dp)
                                            .width(64.dp)
                                            .then(
                                                Modifier.clip(if (expressivePlayer) RoundedCornerShape(17.dp) else RoundedCornerShape(16.dp))
                                                    .background(if (showFullLyricsOverlay) primaryColor else surfaceColor)
                                                    .then(if (expressivePlayer) Modifier.border(1.dp, textColor.copy(0.08f), RoundedCornerShape(17.dp)) else Modifier)
                                            )
.clickable { showFullLyricsOverlay = true },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Filled.FormatQuote,
                                            "Текст песни",
                                            tint = if (showFullLyricsOverlay) Color.White else textColor,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .height(48.dp)
                                            .width(64.dp)
                                            .then(
                                                Modifier.clip(if (expressivePlayer) RoundedCornerShape(17.dp) else RoundedCornerShape(16.dp))
                                                    .background(surfaceColor)
                                                    .then(if (expressivePlayer) Modifier.border(1.dp, textColor.copy(0.08f), RoundedCornerShape(17.dp)) else Modifier)
                                            )
                                            .clickable { onOpenQueueClick() },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Filled.QueueMusic,
                                            "Очередь",
                                            tint = textColor,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                }
                            }
            } else {
                when (visualStyle) {
                    LompeedVisualStyle.APPLE -> {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Icon(Icons.Filled.VolumeDown, "Тише", tint = Color.White.copy(alpha = 0.72f), modifier = Modifier.size(19.dp))
                                Slider(
                                    value = volume.coerceIn(0f, 1f), onValueChange = onVolumeChange, valueRange = 0f..1f,
                                    colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color.White.copy(alpha = 0.30f)),
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(Icons.Filled.VolumeUp, "Громче", tint = Color.White.copy(alpha = 0.72f), modifier = Modifier.size(19.dp))
                            }
                            Row(
                                Modifier.fillMaxWidth().height(52.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(onClick = { showFullLyricsOverlay = true }, modifier = Modifier.size(48.dp)) { Icon(Icons.Filled.FormatQuote, "Текст песни", tint = Color.White.copy(alpha = 0.90f), modifier = Modifier.size(23.dp)) }
                                IconButton(onClick = onOpenSleepTimerClick) { Icon(Icons.Filled.Bedtime, "Таймер сна", tint = Color.White.copy(alpha = 0.90f), modifier = Modifier.size(22.dp)) }
                                IconButton(onClick = onOpenQueueClick) { Icon(Icons.Filled.QueueMusic, "Очередь", tint = Color.White.copy(alpha = 0.90f), modifier = Modifier.size(23.dp)) }
                                IconButton(onClick = onAddToPlaylistClick) { Icon(Icons.Filled.PlaylistAdd, "Добавить в плейлист", tint = Color.White.copy(alpha = 0.90f), modifier = Modifier.size(23.dp)) }
                            }
                            Row(
                                Modifier.fillMaxWidth().height(52.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(onClick = onToggleShuffle, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Filled.Shuffle, "Перемешать", tint = if (isShuffleEnabled) primaryColor else Color.White.copy(alpha = 0.68f), modifier = Modifier.size(22.dp))
                                }
                                IconButton(onClick = onToggleRepeat, modifier = Modifier.size(48.dp)) {
                                    Icon(
                                        if (repeatMode == RepeatMode.ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                                        "Повтор",
                                        tint = if (repeatMode == RepeatMode.OFF) Color.White.copy(alpha = 0.68f) else primaryColor,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                IconButton(onClick = { showSpeedPitchPopup = true }, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Filled.Tune, "Скорость и питч", tint = Color.White.copy(alpha = 0.90f), modifier = Modifier.size(22.dp))
                                }
                            }
                        }
                    }
                    LompeedVisualStyle.MINIMALISM -> {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = onToggleRepeat, modifier = Modifier.size(48.dp)) {
                                Icon(if (repeatMode == RepeatMode.ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                                    "Повтор", tint = if (repeatMode == RepeatMode.OFF) textColor.copy(alpha = 0.60f) else textColor, modifier = Modifier.size(21.dp))
                            }
                            TextButton(onClick = { showSpeedPitchPopup = true }) { Text(speedText, color = textColor.copy(alpha = 0.78f), fontWeight = FontWeight.Medium, fontSize = 13.sp) }
                            IconButton(onClick = { showFullLyricsOverlay = true }, modifier = Modifier.size(48.dp)) { Icon(Icons.Filled.FormatQuote, "Текст песни", tint = textColor, modifier = Modifier.size(22.dp)) }
                            IconButton(onClick = onOpenSleepTimerClick, modifier = Modifier.size(48.dp)) { Icon(Icons.Filled.Bedtime, "Таймер сна", tint = textColor.copy(alpha = 0.78f), modifier = Modifier.size(21.dp)) }
                            IconButton(onClick = onToggleShuffle, modifier = Modifier.size(48.dp)) { Icon(Icons.Filled.Shuffle, "Перемешать", tint = if (isShuffleEnabled) primaryColor else textColor.copy(alpha = 0.65f), modifier = Modifier.size(21.dp)) }
                            IconButton(onClick = onOpenQueueClick, modifier = Modifier.size(48.dp)) { Icon(Icons.Filled.QueueMusic, "Очередь", tint = textColor, modifier = Modifier.size(22.dp)) }
                        }
                    }
                    LompeedVisualStyle.IOS_15 -> {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Icon(Icons.Filled.VolumeDown, "Тише", tint = Color.White.copy(alpha = 0.76f), modifier = Modifier.size(19.dp))
                                Slider(
                                    value = volume.coerceIn(0f, 1f), onValueChange = onVolumeChange, valueRange = 0f..1f,
                                    colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color.White.copy(alpha = 0.28f)),
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(Icons.Filled.VolumeUp, "Громче", tint = Color.White.copy(alpha = 0.76f), modifier = Modifier.size(19.dp))
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = onAddToPlaylistClick) { Icon(Icons.Filled.PlaylistAdd, "Добавить в плейлист", tint = Color.White.copy(alpha = 0.88f), modifier = Modifier.size(22.dp)) }
                                IconButton(onClick = { showFullLyricsOverlay = true }) { Icon(Icons.Filled.FormatQuote, "Текст песни", tint = Color.White.copy(alpha = 0.88f), modifier = Modifier.size(22.dp)) }
                                IconButton(onClick = onOpenSleepTimerClick) { Icon(Icons.Filled.Bedtime, "Таймер сна", tint = Color.White.copy(alpha = 0.88f), modifier = Modifier.size(21.dp)) }
                                IconButton(onClick = onOpenQueueClick) { Icon(Icons.Filled.QueueMusic, "Очередь", tint = Color.White.copy(alpha = 0.88f), modifier = Modifier.size(22.dp)) }
                            }
                            Row(
                                Modifier.fillMaxWidth().height(52.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(onClick = onToggleShuffle, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Filled.Shuffle, "Перемешать", tint = if (isShuffleEnabled) primaryColor else Color.White.copy(alpha = 0.68f), modifier = Modifier.size(22.dp))
                                }
                                IconButton(onClick = onToggleRepeat, modifier = Modifier.size(48.dp)) {
                                    Icon(
                                        if (repeatMode == RepeatMode.ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                                        "Повтор",
                                        tint = if (repeatMode == RepeatMode.OFF) Color.White.copy(alpha = 0.68f) else primaryColor,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                IconButton(onClick = { showSpeedPitchPopup = true }, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Filled.Tune, "Скорость и питч", tint = Color.White.copy(alpha = 0.88f), modifier = Modifier.size(22.dp))
                                }
                            }
                        }
                    }
                    LompeedVisualStyle.EXPRESSIVE -> Unit
                }
            }
        }

        if (isStreamLoading || !streamErrorMessage.isNullOrBlank()) {
            Box(
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 28.dp)
                    .then(
                        Modifier.clip(RoundedCornerShape(22.dp))
                            .background(surfaceColor.copy(alpha = 0.96f))
                            .border(1.dp, textColor.copy(alpha = 0.12f), RoundedCornerShape(22.dp))
                    )
                    .padding(horizontal = 22.dp, vertical = 18.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (isStreamLoading) CircularProgressIndicator(color = primaryColor, modifier = Modifier.size(30.dp), strokeWidth = 3.dp)
                    Text(
                        text = streamErrorMessage ?: "Подключаемся к аудиосервису…",
                        color = textColor,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center
                    )
                    if (!streamErrorMessage.isNullOrBlank()) {
                        Button(onClick = onRetryStream, colors = ButtonDefaults.buttonColors(containerColor = primaryColor)) {
                            Text("Повторить", color = if (primaryColor.luminance() > 0.179f) Color.Black else Color.White)
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = showSpeedPitchPopup,
            enter = fadeIn(tween(180)) + slideInVertically(initialOffsetY = { it / 2 }),
            exit = fadeOut(tween(150)) + slideOutVertically(targetOffsetY = { it / 2 })
        ) {
            SpeedPitchSheet(
                speed = playbackSpeed,
                pitch = playbackPitch,
                cardShape = if (visualStyle == LompeedVisualStyle.EXPRESSIVE) expressiveShape else cardShape,
                visualStyle = visualStyle,
                primaryColor = primaryColor,
                textColor = textColor,
                surfaceColor = surfaceColor,
                onDismiss = { showSpeedPitchPopup = false },
                onSpeedPitchChange = onSpeedPitchChange
            )
        }

        AnimatedVisibility(
            visible = showFullLyricsOverlay,
            modifier = Modifier.fillMaxSize(),
            enter = fadeIn(tween(260)) + slideInVertically(
                initialOffsetY = { it },
                animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
            ),
            exit = fadeOut(tween(220)) + slideOutVertically(targetOffsetY = { it }, animationSpec = tween(250))
        ) {
            FullScreenLyricsOverlayWithMiniPlayer(
                track = track,
                metadata = metadata,
                isPlaying = isPlaying,
                currentPosMs = currentPosMs,
                isSearchingOnlineLyrics = isSearchingOnlineLyrics,
                loopPointAMs = loopPointAMs,
                loopPointBMs = loopPointBMs,
                onSetLoopRange = { a, b ->
                    onSetLoopPointA(a)
                    onSetLoopPointB(b)
                },
                primaryColor = primaryColor,
                secondaryColor = secondaryColor,
                bgColor = bgColor,
                surfaceColor = surfaceColor,
                onClose = { showFullLyricsOverlay = false },
                onPlayPause = onPlayPause,
                onNext = onNext,
                onPrev = onPrev,
                onSeek = onSeek,
                onSearchLyricsByQuery = { query -> onSearchOnlineLyricsClick(query) },
                visualStyle = visualStyle
            )
        }
        }
    }
}

@Composable
fun SpeedPitchSheet(
    speed: Float,
    pitch: Float,
    cardShape: Shape,
    primaryColor: Color,
    textColor: Color,
    surfaceColor: Color,
    visualStyle: LompeedVisualStyle = LompeedVisualStyle.EXPRESSIVE,
    onDismiss: () -> Unit,
    onSpeedPitchChange: (Float, Float) -> Unit
) {
    fun round1(v: Float): Float = (v * 10f).roundToInt() / 10f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(0.55f))
            .clickable { onDismiss() },
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .navigationBarsPadding()
                .then(
                    Modifier.clip(cardShape)
                        .background(surfaceColor)
                        .border(1.dp, textColor.copy(0.14f), cardShape)
                )
                .clickable(onClick = {})
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Скорость и Питч", color = textColor, fontWeight = FontWeight.Black, fontSize = 18.sp)
                TextButton(onClick = { onSpeedPitchChange(1.0f, 1.0f) }) {
                    Text("Сбросить", color = primaryColor, fontWeight = FontWeight.Medium)
                }
            }

            // Пресеты (перенесены сюда из троеточия)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                ExpressiveFilterPill("Обычный", abs(speed - 1.0f) < 0.05f && abs(pitch - 1.0f) < 0.05f, primaryColor, textColor) {
                    onSpeedPitchChange(1.0f, 1.0f)
                }
                ExpressiveFilterPill("Slowed", abs(speed - 0.8f) < 0.05f && abs(pitch - 0.8f) < 0.05f, primaryColor, textColor) {
                    onSpeedPitchChange(0.8f, 0.8f)
                }
                ExpressiveFilterPill("Nightcore", abs(speed - 1.2f) < 0.05f && abs(pitch - 1.2f) < 0.05f, primaryColor, textColor) {
                    onSpeedPitchChange(1.2f, 1.2f)
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Скорость", color = textColor.copy(0.8f), fontWeight = FontWeight.Medium, fontSize = 14.sp)
                    Text(String.format(Locale.US, "%.1fx", speed), color = primaryColor, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconButton(
                        onClick = { onSpeedPitchChange(round1((speed - 0.1f).coerceIn(0.5f, 3.0f)), pitch) },
                        modifier = Modifier.size(48.dp).clip(CircleShape).background(primaryColor.copy(0.18f))
                    ) {
                        Icon(Icons.Filled.Remove, "-0.1", tint = primaryColor)
                    }
                    Slider(
                        value = speed.coerceIn(0.5f, 3.0f),
                        onValueChange = { onSpeedPitchChange(round1(it), pitch) },
                        valueRange = 0.5f..3.0f,
                        colors = SliderDefaults.colors(thumbColor = primaryColor, activeTrackColor = primaryColor),
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { onSpeedPitchChange(round1((speed + 0.1f).coerceIn(0.5f, 3.0f)), pitch) },
                        modifier = Modifier.size(48.dp).clip(CircleShape).background(primaryColor.copy(0.18f))
                    ) {
                        Icon(Icons.Filled.Add, "+0.1", tint = primaryColor)
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Питч", color = textColor.copy(0.8f), fontWeight = FontWeight.Medium, fontSize = 14.sp)
                    Text(String.format(Locale.US, "%.1fx", pitch), color = primaryColor, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconButton(
                        onClick = { onSpeedPitchChange(speed, round1((pitch - 0.1f).coerceIn(0.1f, 5.0f))) },
                        modifier = Modifier.size(48.dp).clip(CircleShape).background(primaryColor.copy(0.18f))
                    ) {
                        Icon(Icons.Filled.Remove, "-0.1", tint = primaryColor)
                    }
                    Slider(
                        value = pitch.coerceIn(0.1f, 5.0f),
                        onValueChange = { onSpeedPitchChange(speed, round1(it)) },
                        valueRange = 0.1f..5.0f,
                        colors = SliderDefaults.colors(thumbColor = primaryColor, activeTrackColor = primaryColor),
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { onSpeedPitchChange(speed, round1((pitch + 0.1f).coerceIn(0.1f, 5.0f))) },
                        modifier = Modifier.size(48.dp).clip(CircleShape).background(primaryColor.copy(0.18f))
                    ) {
                        Icon(Icons.Filled.Add, "+0.1", tint = primaryColor)
                    }
                }
            }
        }
    }
}

@Composable
private fun LyricsEllipsis(primaryColor: Color, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "lyrics-ellipsis")
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(3) { index ->
            val progress by transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(620, easing = FastOutSlowInEasing),
                    repeatMode = androidx.compose.animation.core.RepeatMode.Reverse,
                    initialStartOffset = StartOffset(index * 170)
                ),
                label = "lyrics-dot-$index"
            )
            Text(
                "•",
                color = primaryColor.copy(alpha = 0.28f + 0.72f * progress),
                fontSize = 24.sp,
                modifier = Modifier.graphicsLayer {
                    translationY = -7f * progress
                    scaleX = 0.88f + 0.12f * progress
                    scaleY = 0.88f + 0.12f * progress
                }
            )
        }
    }
}

@OptIn(ExperimentalAnimationApi::class)
@Composable
fun FullScreenLyricsOverlayWithMiniPlayer(
    track: Track,
    metadata: DetailedMetadata,
    isPlaying: Boolean,
    currentPosMs: Long,
    isSearchingOnlineLyrics: Boolean,
    loopPointAMs: Long?,
    loopPointBMs: Long?,
    onSetLoopRange: (Long?, Long?) -> Unit,
    primaryColor: Color,
    secondaryColor: Color,
    bgColor: Color,
    surfaceColor: Color,
    onClose: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onSeek: (Long) -> Unit,
    onSearchLyricsByQuery: (String?) -> Unit,
    visualStyle: LompeedVisualStyle = LompeedVisualStyle.EXPRESSIVE
) {
    val lyricsList = metadata.lyrics
    val syncedPosMs = currentPosMs + 220L
    val lyricsPositionState = rememberUpdatedState(syncedPosMs)
    val hasSynchronizedLyrics = remember(lyricsList) {
        lyricsList.any { it.timeMs != UNSYNCED_LYRICS_TIMESTAMP_MS }
    }
    val activeLyricIndex by remember(lyricsList, hasSynchronizedLyrics) {
        derivedStateOf {
            if (lyricsList.isEmpty() || !hasSynchronizedLyrics) -1
            else lyricsList.indexOfLast { it.timeMs <= lyricsPositionState.value }
        }
    }
    // The animated ellipsis is shown only before the first lyric line of a track.
    // Long gaps between lines are represented by the previous line fading out.
    val lyricListState = rememberLazyListState()
    var showLyricsMenu by remember { mutableStateOf(false) }
    var isLyricsExpanded by remember { mutableStateOf(true) }
    var isLyricLoopSelectionMode by remember { mutableStateOf(false) }
    var loopStartLineIdx by remember { mutableStateOf<Int?>(null) }
    var loopEndLineIdx by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(track.id) {
        isLyricsExpanded = true
    }

    LaunchedEffect(activeLyricIndex) {
        if (activeLyricIndex >= 0 && lyricsList.isNotEmpty() && !isLyricLoopSelectionMode) {
            try {
                // Keep one preceding lyric above the active line.
                lyricListState.animateScrollToItem(
                    index = (activeLyricIndex - 1).coerceAtLeast(0),
                    scrollOffset = 0
                )
            } catch (error: Throwable) {
                android.util.Log.w("MMP", "Could not scroll lyrics to the previous line", error)
            }
        }
    }

    val validArt = metadata.coverArt?.takeIf { !it.isRecycled }
    val isLiquidGlass = visualStyle == LompeedVisualStyle.APPLE
    val lyricsMenuContentColor =
        if (surfaceColor.luminance() > 0.5f) Color(0xFF202027) else Color.White

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.28f))
            .clickable(enabled = true, onClick = {})
    ) {
        val lyricBottomPadding = maxHeight * 0.90f
        val panelWidth by animateDpAsState(
            targetValue = if (isLyricsExpanded) maxWidth else (maxWidth - 32.dp).coerceAtLeast(280.dp),
            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
            label = "lyricsPanelWidth"
        )
        val panelHeight by animateDpAsState(
            targetValue = if (isLyricsExpanded) maxHeight else 250.dp.coerceAtMost(maxHeight - 48.dp),
            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
            label = "lyricsPanelHeight"
        )
        val panelCorner by animateDpAsState(
            targetValue = if (isLyricsExpanded) 0.dp else 28.dp,
            animationSpec = tween(520),
            label = "lyricsPanelCorner"
        )

        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .width(panelWidth)
                .height(panelHeight)
                .clip(RoundedCornerShape(panelCorner))
                .then(
                    if (isLiquidGlass) {
                        Modifier.prismalDynamicGlassSurface(
                            shape = RoundedCornerShape(panelCorner),
                            cornerRadius = panelCorner,
                            surfaceColor = bgColor,
                            primaryColor = primaryColor,
                            isLightMode = bgColor.luminance() > 0.5f,
                            depth = 1.05f
                        )
                    } else Modifier.background(bgColor)
                )
                .animateContentSize(animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow))
        ) {
            if (!isLyricsExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable { isLyricsExpanded = true }
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.MusicNote, null, tint = primaryColor, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("ТЕКСТ ПЕСНИ", color = Color.White.copy(alpha = 0.62f), fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.2.sp)
                            Text(track.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Filled.Close, "Закрыть", tint = Color.White.copy(alpha = 0.8f))
                        }
                    }
                    Text(
                        text = when {
                            isSearchingOnlineLyrics -> "Загружаем текст…"
                            lyricsList.isEmpty() -> "Текст песни пока не загружен"
                            activeLyricIndex >= 0 -> lyricsList[activeLyricIndex].text
                            else -> lyricsList.first().text
                        },
                        color = Color.White,
                        fontSize = 21.sp,
                        lineHeight = 28.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(track.artist, color = Color.White.copy(alpha = 0.62f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text("Открывается…", color = primaryColor, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            } else {
                Box(modifier = Modifier.fillMaxSize()) {
                    ArtworkAtmosphere(
                        bitmap = validArt,
                        accentColor = primaryColor,
                        backgroundColor = bgColor,
                        modifier = Modifier.fillMaxSize(),
                        overlayAlpha = 0.74f
                    )
        Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(0.45f)))

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.size(48.dp).clip(CircleShape).background(Color.White.copy(0.14f))
                ) {
                    Icon(Icons.Filled.KeyboardArrowDown, "Закрыть", tint = Color.White, modifier = Modifier.size(24.dp))
                }

                Text("Текст песни", color = Color.White.copy(0.92f), fontWeight = FontWeight.Black, fontSize = 16.sp)

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { isLyricsExpanded = false },
                        modifier = Modifier.size(48.dp).clip(CircleShape).background(Color.White.copy(0.14f))
                    ) {
                        Icon(Icons.Filled.ExpandMore, "Свернуть текст", tint = Color.White, modifier = Modifier.size(24.dp))
                    }
                }
                Box {
                    IconButton(
                        onClick = { showLyricsMenu = true },
                        modifier = Modifier.size(48.dp).clip(CircleShape).background(Color.White.copy(0.14f))
                    ) {
                        Icon(Icons.Filled.MoreVert, "Меню текста", tint = Color.White, modifier = Modifier.size(24.dp))
                    }
                    DropdownMenu(
                        expanded = showLyricsMenu,
                        onDismissRequest = { showLyricsMenu = false },
                        modifier = Modifier.background(surfaceColor)
                    ) {
                        DropdownMenuItem(
                            enabled = hasSynchronizedLyrics,
                            text = {
                                Text(
                                    "Лупер по тексту",
                                    color = if (hasSynchronizedLyrics) lyricsMenuContentColor else lyricsMenuContentColor.copy(alpha = 0.38f),
                                    fontWeight = FontWeight.Medium
                                )
                            },
                            leadingIcon = { Icon(Icons.Filled.Loop, null, tint = primaryColor.copy(alpha = if (hasSynchronizedLyrics) 1f else 0.38f)) },
                            onClick = {
                                showLyricsMenu = false
                                isLyricLoopSelectionMode = true
                                loopStartLineIdx = null
                                loopEndLineIdx = null
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Обновить текст", color = lyricsMenuContentColor, fontWeight = FontWeight.Medium) },
                            leadingIcon = { Icon(Icons.Filled.CloudDownload, null, tint = primaryColor) },
                            onClick = {
                                showLyricsMenu = false
                                onSearchLyricsByQuery(null)
                            }
                        )
                    }
                }
            }

            // Баннер выбора строк для A-B лупера по тексту
            AnimatedVisibility(visible = isLyricLoopSelectionMode || (loopPointAMs != null && loopPointBMs != null)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(primaryColor.copy(0.24f))
                        .border(1.dp, primaryColor, RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val hintText = when {
                        loopPointAMs != null && loopPointBMs != null -> "Цикл: ${formatMillis(loopPointAMs)} – ${formatMillis(loopPointBMs)}"
                        loopStartLineIdx == null -> "Нажми на начальную строку фрагмента"
                        else -> "Теперь нажми на конечную строку"
                    }
                    Text(hintText, color = Color.White, fontWeight = FontWeight.Medium, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    TextButton(
                        onClick = {
                            isLyricLoopSelectionMode = false
                            loopStartLineIdx = null
                            loopEndLineIdx = null
                            onSetLoopRange(null, null)
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text("Сбросить", color = primaryColor, fontWeight = FontWeight.Medium, fontSize = 12.sp)
                    }
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                val ambientMotion = rememberInfiniteTransition(label = "lyrics-ambient-accent")
                val ambientDensity = LocalDensity.current
                val ambientRadius = with(ambientDensity) { 520.dp.toPx() }
                val ambientPhase by ambientMotion.animateFloat(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(6500, easing = LinearEasing),
                        repeatMode = androidx.compose.animation.core.RepeatMode.Reverse
                    ),
                    label = "lyrics-ambient-phase"
                )
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier.offset(x = 126.dp * (ambientPhase - 0.5f), y = 66.dp * (0.5f - ambientPhase))
                            .size(240.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    listOf(primaryColor.copy(alpha = 0.62f), primaryColor.copy(alpha = 0.22f), Color.Transparent)
                                )
                            )
                            .blur(62.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
                    )
                    Box(
                        Modifier.offset(x = 118.dp * (0.5f - ambientPhase), y = 78.dp * (ambientPhase - 0.5f))
                            .size(205.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    listOf(secondaryColor.copy(alpha = 0.46f), secondaryColor.copy(alpha = 0.16f), Color.Transparent)
                                )
                            )
                            .blur(58.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
                    )
                }
                if (isSearchingOnlineLyrics) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LyricsEllipsis(primaryColor)
                        Text("Загружаем текст...", color = Color.White, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                    }
                } else if (lyricsList.isEmpty()) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                        Icon(Icons.Filled.QueueMusic, null, tint = primaryColor, modifier = Modifier.size(54.dp))
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("Текст для «${track.title}» пока не загружен", color = Color.White, fontWeight = FontWeight.Medium, fontSize = 18.sp, textAlign = TextAlign.Center)
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = { onSearchLyricsByQuery(null) },
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                        ) {
                            Icon(Icons.Filled.CloudDownload, null, tint = accentContentColor(primaryColor), modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Найти текст", color = accentContentColor(primaryColor), fontWeight = FontWeight.Medium)
                        }
                    }
                } else {
                    LazyColumn(
                        state = lyricListState,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(top = 18.dp, bottom = lyricBottomPadding),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        itemsIndexed(lyricsList, key = { idx, item -> "${idx}_${item.timeMs}" }) { idx, line ->
                            val isCurrent = hasSynchronizedLyrics && idx == activeLyricIndex
                            val distance = if (hasSynchronizedLyrics) abs(idx - activeLyricIndex) else 0
                            val ctx = LocalContext.current
                            val prefs = remember { ctx.getSharedPreferences("mmp_prefs_v3", Context.MODE_PRIVATE) }
                            val blurLyricsEnabled = remember { prefs.getBoolean("anim_lyrics_blur", true) }

                            val isInSelectedLoop = (loopStartLineIdx != null && loopEndLineIdx != null && idx in loopStartLineIdx!!..loopEndLineIdx!!) ||
                                (loopStartLineIdx == idx)

                            val rawAlpha = when {
                                !hasSynchronizedLyrics -> 0.92f
                                isInSelectedLoop -> 1f
                                isCurrent -> 1f
                                idx == activeLyricIndex - 1 -> 0.6f
                                else -> (0.45f - distance * 0.08f).coerceIn(0.2f, 0.45f)
                            }
                            val animatedAlpha by animateFloatAsState(
                                targetValue = rawAlpha,
                                animationSpec = tween(600, easing = FastOutSlowInEasing),
                                label = "lyrics-line-alpha"
                            )
                            val animatedScale by animateFloatAsState(
                                targetValue = if (isCurrent || !hasSynchronizedLyrics) 1f else 0.94f,
                                animationSpec = tween(600, easing = FastOutSlowInEasing),
                                label = "lyrics-line-scale"
                            )

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(MMPShapeRadii.small))
                                    .background(if (isInSelectedLoop) primaryColor.copy(0.28f) else Color.Transparent)
                                    .clickable(enabled = hasSynchronizedLyrics) {
                                        if (isLyricLoopSelectionMode) {
                                            val startIdx = loopStartLineIdx
                                            if (startIdx == null) {
                                                loopStartLineIdx = idx
                                                loopEndLineIdx = null
                                            } else {
                                                val fromIdx = minOf(startIdx, idx)
                                                val toIdx = maxOf(startIdx, idx)
                                                loopStartLineIdx = fromIdx
                                                loopEndLineIdx = toIdx
                                                val startTime = lyricsList[fromIdx].timeMs
                                                val endTime = if (toIdx + 1 < lyricsList.size) {
                                                    lyricsList[toIdx + 1].timeMs
                                                } else {
                                                    track.durationMs.coerceAtLeast(startTime + 2000L)
                                                }
                                                onSetLoopRange(startTime, endTime)
                                                onSeek(startTime)
                                                isLyricLoopSelectionMode = false
                                            }
                                        } else {
                                            onSeek(line.timeMs)
                                        }
                                    }
                                    .padding(vertical = 6.dp, horizontal = 10.dp)
                            ) {
                                AnimatedContent(
                                    targetState = isCurrent && !isLyricLoopSelectionMode,
                                    transitionSpec = {
                                        (fadeIn(tween(600, easing = FastOutSlowInEasing)) +
                                            slideInVertically(tween(600, easing = FastOutSlowInEasing)) { it / 10 })
                                            .togetherWith(
                                                fadeOut(tween(420, easing = FastOutSlowInEasing)) +
                                                    slideOutVertically(tween(520, easing = FastOutSlowInEasing)) { -it / 12 }
                                            )
                                    },
                                    label = "lyrics-motion-blur"
                                ) { activeLine ->
                                    val motionBlur by transition.animateFloat(
                                        transitionSpec = { tween(600, easing = FastOutSlowInEasing) },
                                        label = "lyrics-motion-blur-radius"
                                    ) { state -> if (state == EnterExitState.Visible) 0f else if (blurLyricsEnabled) 7.0f else 0f }
                                    val restingBlur by animateFloatAsState(
                                        targetValue = if (hasSynchronizedLyrics && !isCurrent && blurLyricsEnabled) {
                                            1.6f + distance.coerceAtMost(4) * 0.35f
                                        } else 0f,
                                        animationSpec = tween(600, easing = FastOutSlowInEasing),
                                        label = "lyrics-resting-blur"
                                    )
                                    val totalBlur = motionBlur + restingBlur

                                    Column(
                                        modifier = Modifier.fillMaxWidth().graphicsLayer {
                                            alpha = animatedAlpha
                                            scaleX = animatedScale
                                            scaleY = animatedScale
                                        },
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                    if (activeLine && line.words.isNotEmpty()) {
                                        val animatedWordColors = line.words.mapIndexed { wordIndex, word ->
                                            val nextWordStart = line.words.getOrNull(wordIndex + 1)?.timeMs
                                                ?: lyricsList.getOrNull(idx + 1)?.timeMs
                                                ?: (word.timeMs + 700L)
                                            val wordDuration = (nextWordStart - word.timeMs).coerceAtLeast(180L)
                                            val elapsedMs = syncedPosMs - word.timeMs
                                            val fillProgress = (elapsedMs.toFloat() / wordDuration)
                                                .coerceIn(0f, 1f)
                                            // Words not reached by playback stay distinctly dim.
                                            // The current word fills progressively; completed words
                                            // remain in the active lyric color.
                                            val targetColor = when {
                                                elapsedMs < 0L -> Color.White.copy(alpha = 0.28f)
                                                fillProgress >= 1f -> primaryColor
                                                else -> androidx.compose.ui.graphics.lerp(
                                                    Color.White.copy(alpha = 0.62f),
                                                    primaryColor,
                                                    fillProgress
                                                )
                                            }
                                            animateColorAsState(
                                                targetValue = targetColor,
                                                animationSpec = tween(80, easing = LinearOutSlowInEasing),
                                                label = "lyric-word-fill-$idx-$wordIndex"
                                            ).value
                                        }
                                        val wordAnnotated = buildAnnotatedString {
                                            line.words.forEachIndexed { wordIndex, word ->
                                                withStyle(
                                                    SpanStyle(
                                                        color = animatedWordColors[wordIndex],
                                                        fontWeight = FontWeight.Medium
                                                    )
                                                ) { append(word.text) }
                                            }
                                        }
                                        Text(
                                            text = wordAnnotated,
                                            fontSize = 22.sp,
                                            lineHeight = 30.sp,
                                            modifier = Modifier.fillMaxWidth().blur(totalBlur.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
                                        )
                                    } else {
                                        Text(
                                            text = line.text,
                                            color = if (isInSelectedLoop) primaryColor else Color.White.copy(alpha = if (!hasSynchronizedLyrics || activeLine) 0.92f else rawAlpha),
                                            fontSize = 22.sp,
                                            fontWeight = FontWeight.Medium,
                                            lineHeight = 30.sp,
                                            modifier = Modifier.fillMaxWidth().blur(totalBlur.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
                                        )
                                    }
                                    line.backgroundText?.takeIf { it.isNotBlank() }?.let { backingVocal ->
                                        Text(
                                            text = backingVocal,
                                            color = Color.White.copy(alpha = 0.62f),
                                            fontSize = 14.3.sp,
                                            lineHeight = 18.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.fillMaxWidth()
                                                .blur(totalBlur.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
                                        )
                                    }
                                    }
                                }
                                }
                            }
                        }
                    }
                }

            val safeDur = track.durationMs.coerceAtLeast(1L)
            val progressFraction = (currentPosMs.toFloat() / safeDur.toFloat()).coerceIn(0f, 1f)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF222A2D).copy(0.92f))
                    .border(1.dp, Color.White.copy(0.16f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Box(
                            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(MMPShapeRadii.small)).background(primaryColor.copy(0.25f)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (validArt != null) {
                                Image(validArt.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            } else {
                                Icon(Icons.Filled.MusicNote, null, tint = primaryColor)
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(track.title, color = Color.White, fontWeight = FontWeight.Medium, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${track.artist} • ${formatMillis(currentPosMs)}", color = Color.White.copy(0.65f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(onClick = onPrev, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Filled.SkipPrevious, null, tint = Color.White, modifier = Modifier.size(24.dp))
                        }
                        IconButton(
                            onClick = onPlayPause,
                            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(MMPShapeRadii.small)).background(primaryColor)
                        ) {
                            PlaybackStateIcon(isPlaying, accentContentColor(primaryColor), Modifier.size(24.dp))
                        }
                        IconButton(onClick = onNext, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Filled.SkipNext, null, tint = Color.White, modifier = Modifier.size(24.dp))
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { progressFraction },
                    color = primaryColor,
                    trackColor = Color.White.copy(0.18f),
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50))
                )
                    }
        }
                }
            }
        }
    }
}

@Composable
fun CurvedSleepTimerDialog(
    currentMinutes: Int,
    stopAfterCurrentTrack: Boolean,
    cardShape: Shape,
    primaryColor: Color,
    textColor: Color,
    surfaceColor: Color,
    visualStyle: LompeedVisualStyle = LompeedVisualStyle.EXPRESSIVE,
    onDismiss: () -> Unit,
    onApplyTimer: (Int, Boolean) -> Unit
) {
    var selectedMinutes by remember { mutableIntStateOf(currentMinutes.coerceIn(0, 120)) }
    var stopEndTrack by remember { mutableStateOf(stopAfterCurrentTrack) }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier,
        shape = cardShape,
        containerColor = surfaceColor,
        title = { Text("Таймер сна", color = textColor, fontWeight = FontWeight.Black, fontSize = 20.sp) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Text("Проведи по дуге, чтобы выбрать время", color = textColor.copy(0.65f), fontSize = 12.sp, textAlign = TextAlign.Center)
                Spacer(modifier = Modifier.height(16.dp))

                Box(modifier = Modifier.size(220.dp), contentAlignment = Alignment.Center) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectDragGestures { change, _ ->
                                    change.consume()
                                    val cx = size.width / 2f
                                    val cy = size.height / 2f
                                    val dx = change.position.x - cx
                                    val dy = change.position.y - cy
                                    var angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
                                    if (angle < 0f) angle += 360f
                                    val rel = (angle - 135f + 360f) % 360f
                                    val clamped = if (rel > 315f) 0f else rel.coerceIn(0f, 270f)
                                    selectedMinutes = ((clamped / 270f) * 120f).roundToInt().coerceIn(0, 120)
                                }
                            }
                    ) {
                        val strokePx = 18.dp.toPx()
                        val arcDiameter = size.minDimension - strokePx * 2
                        val topLeft = Offset((size.width - arcDiameter) / 2f, (size.height - arcDiameter) / 2f)
                        val sweep = (selectedMinutes / 120f) * 270f

                        drawArc(
                            color = textColor.copy(alpha = 0.14f),
                            startAngle = 135f,
                            sweepAngle = 270f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = Size(arcDiameter, arcDiameter),
                            style = Stroke(width = strokePx, cap = StrokeCap.Round)
                        )

                        drawArc(
                            color = primaryColor,
                            startAngle = 135f,
                            sweepAngle = sweep,
                            useCenter = false,
                            topLeft = topLeft,
                            size = Size(arcDiameter, arcDiameter),
                            style = Stroke(width = strokePx, cap = StrokeCap.Round)
                        )

                        val thumbRad = Math.toRadians((135f + sweep).toDouble())
                        val radius = arcDiameter / 2f
                        val thumbX = size.width / 2f + (radius * cos(thumbRad)).toFloat()
                        val thumbY = size.height / 2f + (radius * sin(thumbRad)).toFloat()

                        drawCircle(color = Color.White, radius = 12.dp.toPx(), center = Offset(thumbX, thumbY))
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Filled.Bedtime, null, tint = primaryColor, modifier = Modifier.size(24.dp))
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(if (selectedMinutes == 0) "Выкл" else "$selectedMinutes мин", color = textColor, fontSize = 30.sp, fontWeight = FontWeight.Medium)
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    listOf(0, 15, 30, 60, 120).forEach { preset ->
                        ExpressiveFilterPill(if (preset == 0) "Выкл" else "${preset}м", selectedMinutes == preset, primaryColor, textColor) { selectedMinutes = preset }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(textColor.copy(0.06f)).clickable { stopEndTrack = !stopEndTrack }.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Остановить после конца трека", color = textColor, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Switch(checked = stopEndTrack, onCheckedChange = { stopEndTrack = it }, colors = SwitchDefaults.colors(checkedThumbColor = accentContentColor(primaryColor), checkedTrackColor = primaryColor))
                }
            }
        },
        confirmButton = {
            Button(onClick = { onApplyTimer(selectedMinutes, stopEndTrack) }, shape = RoundedCornerShape(50), colors = ButtonDefaults.buttonColors(containerColor = primaryColor)) {
                Text("Запустить", color = accentContentColor(primaryColor), fontWeight = FontWeight.Medium)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена", color = textColor.copy(0.7f)) } }
    )
}
