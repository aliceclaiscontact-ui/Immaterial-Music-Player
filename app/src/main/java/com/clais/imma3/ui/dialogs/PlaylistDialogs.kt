package com.clais.imma3.ui.dialogs

import android.app.DatePickerDialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.SystemClock
import androidx.activity.compose.PredictiveBackHandler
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
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun EditPlaylistDialog(
    playlist: PlaylistItem,
    cardShape: Shape,
    expressiveShape: Shape,
    primaryColor: Color,
    textColor: Color,
    surfaceColor: Color,
    visualStyle: LompeedVisualStyle = LompeedVisualStyle.EXPRESSIVE,
    selectedCoverUri: String?,
    onPickCoverClick: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (String, String, String?) -> Unit
) {
    var name by remember { mutableStateOf(playlist.name) }
    var desc by remember { mutableStateOf(playlist.description) }
    val context = LocalContext.current
    val effectiveCover = selectedCoverUri ?: playlist.coverUri
    val coverBitmap = run {
        if (effectiveCover != null && !effectiveCover.startsWith("http")) {
            try { context.contentResolver.openInputStream(Uri.parse(effectiveCover))?.use { BitmapFactory.decodeStream(it) } } catch (_: Exception) { null }
        } else null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = if (visualStyle == LompeedVisualStyle.LIQUID_GLASS) Modifier.liquidGlassSurface(
            shape = cardShape, surfaceColor = surfaceColor, primaryColor = primaryColor,
            isLightMode = textColor.luminance() < 0.5f, depth = 0.86f
        ) else Modifier,
        shape = cardShape,
        containerColor = if (visualStyle == LompeedVisualStyle.LIQUID_GLASS) Color.Transparent else surfaceColor,
        title = { Text("Настройки плейлиста", color = textColor, fontWeight = FontWeight.Black, fontSize = 18.sp) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Box(modifier = Modifier.size(100.dp).clip(expressiveShape).background(primaryColor.copy(0.2f)).border(1.dp, primaryColor, expressiveShape).clickable { onPickCoverClick() }, contentAlignment = Alignment.Center) {
                    if (coverBitmap != null) Image(coverBitmap.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    else Icon(Icons.Filled.AddPhotoAlternate, null, tint = primaryColor, modifier = Modifier.size(32.dp))
                }
                Spacer(modifier = Modifier.height(16.dp))
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Название") }, singleLine = true, shape = cardShape, modifier = Modifier.fillMaxWidth())
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Описание") }, maxLines = 3, shape = cardShape, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(onClick = { onSave(name.trim(), desc.trim(), effectiveCover) }, colors = ButtonDefaults.buttonColors(containerColor = primaryColor), shape = RoundedCornerShape(50)) {
                Text("Сохранить", color = Color.Black, fontWeight = FontWeight.Medium)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена", color = textColor.copy(0.7f)) } }
    )
}

@Composable
fun EditTrackTagsDialog(
    track: Track,
    cardShape: Shape,
    expressiveShape: Shape,
    primaryColor: Color,
    textColor: Color,
    surfaceColor: Color,
    visualStyle: LompeedVisualStyle = LompeedVisualStyle.EXPRESSIVE,
    selectedCoverUri: String?,
    onPickCoverClick: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String?, String?) -> Unit
) {
    var title by remember { mutableStateOf(track.title) }
    var artist by remember { mutableStateOf(track.artist) }
    var album by remember { mutableStateOf(track.album) }
    var lyrics by remember { mutableStateOf(track.customLyrics ?: "") }
    val context = LocalContext.current

    val effectiveCoverUri = selectedCoverUri ?: track.customCoverUri
    val coverBitmap = run {
        if (effectiveCoverUri != null && !effectiveCoverUri.startsWith("http")) {
            try { context.contentResolver.openInputStream(Uri.parse(effectiveCoverUri))?.use { BitmapFactory.decodeStream(it) } } catch (_: Exception) { null }
        } else CoverCache.get(track.id)?.takeIf { !it.isRecycled }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = if (visualStyle == LompeedVisualStyle.LIQUID_GLASS) Modifier.liquidGlassSurface(
            shape = cardShape, surfaceColor = surfaceColor, primaryColor = primaryColor,
            isLightMode = textColor.luminance() < 0.5f, depth = 0.86f
        ) else Modifier,
        shape = cardShape,
        containerColor = if (visualStyle == LompeedVisualStyle.LIQUID_GLASS) Color.Transparent else surfaceColor,
        title = { Text("Изменить сведения о треке", color = textColor, fontWeight = FontWeight.Black, fontSize = 18.sp) },
        text = {
            LazyColumn(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                item {
                    Box(modifier = Modifier.size(96.dp).clip(expressiveShape).background(primaryColor.copy(0.2f)).border(1.dp, primaryColor, expressiveShape).clickable { onPickCoverClick() }, contentAlignment = Alignment.Center) {
                        if (coverBitmap != null) Image(coverBitmap.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        else Column(horizontalAlignment = Alignment.CenterHorizontally) { Icon(Icons.Filled.AddPhotoAlternate, null, tint = primaryColor); Text("Обложка", color = textColor, fontSize = 12.sp, fontWeight = FontWeight.Medium) }
                    }
                }
                item { OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Название трека") }, singleLine = true, shape = cardShape, modifier = Modifier.fillMaxWidth()) }
                item { OutlinedTextField(value = artist, onValueChange = { artist = it }, label = { Text("Исполнитель") }, singleLine = true, shape = cardShape, modifier = Modifier.fillMaxWidth()) }
                item { OutlinedTextField(value = album, onValueChange = { album = it }, label = { Text("Альбом") }, singleLine = true, shape = cardShape, modifier = Modifier.fillMaxWidth()) }
                item { OutlinedTextField(value = lyrics, onValueChange = { lyrics = it }, label = { Text("Текст песни") }, minLines = 3, maxLines = 6, shape = cardShape, modifier = Modifier.fillMaxWidth()) }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(title.trim(), artist.trim(), album.trim(), effectiveCoverUri, lyrics.ifBlank { null }) }, shape = RoundedCornerShape(50), colors = ButtonDefaults.buttonColors(containerColor = primaryColor)) {
                Text("Сохранить", color = Color.Black, fontWeight = FontWeight.Medium)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена", color = textColor.copy(0.7f)) } }
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun QueueManagementSheet(
    queue: List<Track>,
    currentTrack: Track?,
    cardShape: Shape,
    primaryColor: Color,
    textColor: Color,
    surfaceColor: Color,
    visualStyle: LompeedVisualStyle = LompeedVisualStyle.EXPRESSIVE,
    onDismiss: () -> Unit,
    onSelectTrack: (Track) -> Unit,
    onMoveTrack: (Int, Int) -> Unit,
    onRemoveTrack: (Int) -> Unit
) {
    // Show only items after the active song. Keep original indexes so move/remove
    // callbacks continue to address the source queue, not the filtered display list.
    val expressiveQueue = visualStyle == LompeedVisualStyle.EXPRESSIVE
    val upcomingEntries = remember(queue, currentTrack?.id) {
        val activeIndex = queue.indexOfFirst { it.id == currentTrack?.id }
        queue.mapIndexedNotNull { index, track ->
            if (activeIndex >= 0 && index <= activeIndex) null else index to track
        }
    }
    val latestUpcomingEntries by rememberUpdatedState(upcomingEntries)
    val listState = rememberLazyListState()
    var draggingIndex by remember { mutableIntStateOf(-1) }
    var dropTargetIndex by remember { mutableIntStateOf(-1) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var autoScrollDirection by remember { mutableIntStateOf(0) }
    val edge = with(androidx.compose.ui.platform.LocalDensity.current) { 76.dp.toPx() }
    var backGestureProgress by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(draggingIndex, autoScrollDirection) {
        while (draggingIndex >= 0 && autoScrollDirection != 0) {
            listState.scrollBy(autoScrollDirection * 12f)
            kotlinx.coroutines.delay(16)
        }
    }
    PredictiveBackHandler {
        progress ->
        try {
            progress.collect { event ->
                backGestureProgress = event.progress.coerceIn(0f, 1f)
            }
            backGestureProgress = 1f
            onDismiss()
        } catch (cancelled: CancellationException) {
            backGestureProgress = 0f
        }
    }

    Box(
        Modifier.fillMaxSize()
            .graphicsLayer {
                val progress = backGestureProgress.coerceIn(0f, 1f)
                translationX = size.width * 0.82f * progress
                val scale = 1f - 0.035f * progress
                scaleX = scale
                scaleY = scale
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                clip = true
                shape = RoundedCornerShape(24.dp)
            }
            .background(surfaceColor.copy(alpha = 1f))
            .clickable(onClick = {})
    ) {
        Column(
            Modifier.fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Очередь",
                        color = textColor,
                        fontSize = if (expressiveQueue) 28.sp else 24.sp,
                        fontWeight = if (expressiveQueue) FontWeight.Black else FontWeight.Medium,
                        letterSpacing = if (expressiveQueue) (-0.5).sp else 0.sp
                    )
                    Text(
                        when (upcomingEntries.size) {
                            0 -> "Нет следующих треков"
                            1 -> "1 следующий трек"
                            else -> "${upcomingEntries.size} следующих треков"
                        },
                        color = textColor.copy(0.62f), fontSize = 12.sp
                    )
                    Text("Удерживай ≡, чтобы изменить порядок", color = textColor.copy(0.55f), fontSize = 12.sp)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, "Закрыть очередь", tint = textColor)
                }
            }
            Spacer(Modifier.height(18.dp))

            if (currentTrack != null) {
                val currentTrackShape = RoundedCornerShape(if (expressiveQueue) 25.dp else 24.dp)
                Row(
                    Modifier.fillMaxWidth()
                        .then(
                            if (visualStyle == LompeedVisualStyle.LIQUID_GLASS) {
                                Modifier.prismalDynamicGlassSurface(
                                    shape = currentTrackShape,
                                    cornerRadius = if (expressiveQueue) 25.dp else 24.dp,
                                    surfaceColor = surfaceColor,
                                    primaryColor = primaryColor,
                                    isLightMode = textColor.luminance() < 0.5f,
                                    depth = 0.58f
                                )
                            } else {
                                Modifier.clip(currentTrackShape)
                                    .background(primaryColor.copy(0.14f))
                                    .then(if (expressiveQueue) Modifier.border(1.dp, primaryColor.copy(0.18f), currentTrackShape) else Modifier)
                            }
                        )
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TrackCoverThumb(currentTrack, RoundedCornerShape(14.dp), primaryColor, 46)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("СЕЙЧАС ИГРАЕТ", color = primaryColor, fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.sp)
                        Text(currentTrack.title, color = textColor, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(currentTrack.artist, color = textColor.copy(0.62f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(Icons.Filled.Equalizer, null, tint = primaryColor, modifier = Modifier.size(24.dp))
                }
                Spacer(Modifier.height(18.dp))
            }

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Следующие треки", color = textColor, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))

            if (upcomingEntries.isEmpty()) {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Filled.QueueMusic, null, tint = primaryColor.copy(0.86f), modifier = Modifier.size(52.dp))
                        Spacer(Modifier.height(12.dp))
                        Text("Очередь пока пуста", color = textColor, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                        Text("Добавленные треки появятся здесь", color = textColor.copy(0.60f), fontSize = 12.sp)
                    }
                }
            } else {
                LazyColumn(
                    Modifier.weight(1f).fillMaxWidth(),
                    state = listState,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 12.dp)
                ) {
                    itemsIndexed(
                        upcomingEntries,
                        key = { _, entry -> "${entry.first}_${trackStableKey(entry.second)}" }
                    ) { index, entry ->
                        val originalIndex = entry.first
                        val track = entry.second
                        val isDragging = draggingIndex == index
                        val isDropTarget = dropTargetIndex == index && draggingIndex >= 0 && !isDragging
                        val rowShape = if (expressiveQueue) RoundedCornerShape(19.dp) else RoundedCornerShape(22.dp)

                        Row(
                            Modifier.animateItem().fillMaxWidth()
                                .zIndex(if (isDragging) 1f else 0f)
                                .pointerInput(index, trackStableKey(track)) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = {
                                            android.util.Log.d("QueueDrag", "start drag")
                                            draggingIndex = index
                                            dropTargetIndex = index
                                            dragOffset = 0f
                                            autoScrollDirection = 0
                                        },
                                        onDragEnd = {
                                            val from = latestUpcomingEntries.getOrNull(draggingIndex)?.first
                                            val to = latestUpcomingEntries.getOrNull(dropTargetIndex)?.first
                                            if (from != null && to != null && from != to) onMoveTrack(from, to)
                                            draggingIndex = -1
                                            dropTargetIndex = -1
                                            dragOffset = 0f
                                            autoScrollDirection = 0
                                        },
                                        onDragCancel = {
                                            draggingIndex = -1
                                            dropTargetIndex = -1
                                            dragOffset = 0f
                                            autoScrollDirection = 0
                                        },
                                        onDrag = { change, delta ->
                                            change.consume()
                                            dragOffset += delta.y
                                            val layout = listState.layoutInfo
                                            val dragged = layout.visibleItemsInfo.firstOrNull { it.index == draggingIndex }
                                                ?: return@detectDragGesturesAfterLongPress
                                            val center = dragged.offset + dragged.size / 2 + dragOffset
                                            val target = layout.visibleItemsInfo.minByOrNull {
                                                kotlin.math.abs((it.offset + it.size / 2) - center)
                                            }
                                            if (target != null) {
                                                dropTargetIndex = target.index.coerceIn(0, latestUpcomingEntries.lastIndex.coerceAtLeast(0))
                                            }
                                            autoScrollDirection = when {
                                                center < layout.viewportStartOffset + edge -> -1
                                                center > layout.viewportEndOffset - edge -> 1
                                                else -> 0
                                            }
                                        }
                                    )
                                }
                                .graphicsLayer {
                                    translationY = if (isDragging) dragOffset else 0f
                                    scaleX = if (isDragging) 1.025f else 1f
                                    scaleY = if (isDragging) 1.025f else 1f
                                    shadowElevation = if (isDragging) 15.dp.toPx() else 0f
                                }
                                .then(
                                    when {
                                        isDragging || isDropTarget -> Modifier.clip(rowShape)
                                            .background(if (isDragging) primaryColor.copy(0.18f) else primaryColor.copy(0.10f))
                                            .border(1.5.dp, primaryColor.copy(0.72f), rowShape)
                                        visualStyle == LompeedVisualStyle.LIQUID_GLASS -> Modifier.prismalDynamicGlassSurface(
                                            shape = rowShape,
                                            cornerRadius = if (expressiveQueue) 19.dp else 22.dp,
                                            surfaceColor = surfaceColor,
                                            primaryColor = primaryColor,
                                            isLightMode = textColor.luminance() < 0.5f,
                                            depth = 0.34f
                                        )
                                        else -> Modifier.clip(rowShape)
                                            .background(if (expressiveQueue) surfaceColor.copy(alpha = 0.66f) else textColor.copy(0.045f))
                                    }
                                )
                                .clickable(enabled = draggingIndex < 0) { onSelectTrack(track) }
                                .padding(horizontal = 9.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TrackCoverThumb(track, RoundedCornerShape(12.dp), primaryColor, 44)
                            Spacer(Modifier.width(11.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    track.title, color = textColor, fontWeight = FontWeight.Medium,
                                    fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "${track.artist} • ${formatMillis(track.durationMs)}",
                                    color = textColor.copy(0.60f), fontSize = 12.sp,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { onRemoveTrack(originalIndex) },
                                enabled = draggingIndex < 0,
                                modifier = Modifier.size(38.dp)
                            ) {
                                Icon(Icons.Filled.Close, "Убрать из очереди", tint = textColor.copy(0.56f), modifier = Modifier.size(20.dp))
                            }
                            Box(
                                Modifier.size(40.dp).clip(CircleShape)
                                    .background(if (isDragging) primaryColor.copy(0.22f) else Color.Transparent),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Filled.DragIndicator, "Перетащить", tint = primaryColor, modifier = Modifier.size(24.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
