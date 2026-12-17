package com.clais.imma3.ui.online

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import kotlin.math.abs
import kotlinx.coroutines.launch

@Composable
fun YouTubeMusicScreen(
    cardShape: Shape,
    expressiveShape: Shape,
    primaryColor: Color,
    textColor: Color,
    surfaceColor: Color,
    likedTracks: List<Track>,
    searchResults: List<YtMusicTrack>,
    recommendedTracks: List<YtMusicTrack> = emptyList(),
    isLoadingRecommendations: Boolean = false,
    isSearching: Boolean = false,
    searchQuery: String,
    onQueryChange: (String) -> Unit,
    onSearchCommit: (String) -> Unit,
    onLoadRecommendations: () -> Unit = {},
    onPlayYtTrack: (YtMusicTrack, List<YtMusicTrack>) -> Unit,
    onOpenArtist: (String) -> Unit = {},
    onPlaySavedTrack: (Track) -> Unit,
    onDownloadYtTrack: (YtMusicTrack) -> Unit,
    onToggleLikeYtTrack: (YtMusicTrack) -> Unit,
    onAddYtToPlaylist: (YtMusicTrack) -> Unit,
    visualStyle: LompeedVisualStyle = LompeedVisualStyle.EXPRESSIVE
) {
    val resultShape = when (visualStyle) {
        LompeedVisualStyle.EXPRESSIVE -> RoundedCornerShape(20.dp)
        LompeedVisualStyle.LIQUID_GLASS -> RoundedCornerShape(26.dp)
        LompeedVisualStyle.MINIMALISM -> RoundedCornerShape(10.dp)
        LompeedVisualStyle.IOS_15 -> RoundedCornerShape(15.dp)
    }
    var activeTab by remember { mutableIntStateOf(0) }
    var openedArtist by remember { mutableStateOf<String?>(null) }
    var openedAlbum by remember { mutableStateOf<String?>(null) }
    var previousQuery by remember { mutableStateOf("") }

    LaunchedEffect(Unit) { onLoadRecommendations() }

    BackHandler(enabled = openedArtist != null || openedAlbum != null) {
        if (openedAlbum != null) {
            openedAlbum = null
        } else {
            openedArtist = null
            onQueryChange(previousQuery)
            if (previousQuery.isNotBlank()) onSearchCommit(previousQuery)
        }
    }

    val albumGroups = remember(searchResults) {
        searchResults.filter { it.albumTitle.isNotBlank() }
            .groupBy { it.albumTitle.trim() }
            .entries.sortedByDescending { it.value.size }
    }
    val artistTracks = remember(openedArtist, searchResults) {
        val artist = openedArtist
        if (artist.isNullOrBlank()) searchResults
        else searchResults.filter {
            it.artist.contains(artist, ignoreCase = true) || artist.contains(it.artist, ignoreCase = true)
        }.ifEmpty { searchResults }
    }
    val visibleTracks = when {
        openedAlbum != null -> searchResults.filter { it.albumTitle.equals(openedAlbum, ignoreCase = true) }
        openedArtist != null -> artistTracks
        else -> searchResults
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            if (openedArtist != null || openedAlbum != null) {
                IconButton(onClick = {
                    if (openedAlbum != null) openedAlbum = null
                    else {
                        openedArtist = null
                        onQueryChange(previousQuery)
                        if (previousQuery.isNotBlank()) onSearchCommit(previousQuery)
                    }
                }, modifier = Modifier.size(38.dp)) {
                    Icon(Icons.Filled.ArrowBack, "Назад", tint = textColor)
                }
            } else {
                YouTubeMusicLogoBadge(34)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    when {
                        openedAlbum != null -> openedAlbum!!
                        openedArtist != null -> openedArtist!!
                        else -> "YouTube Music"
                    },
                    fontSize = if (openedArtist != null || openedAlbum != null) 22.sp else 25.sp,
                    fontWeight = FontWeight.Black,
                    color = textColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    when {
                        openedAlbum != null -> "Альбом • ${visibleTracks.size} треков"
                        openedArtist != null -> "Страница исполнителя"
                        else -> "Поиск, альбомы и рекомендации"
                    },
                    color = textColor.copy(0.56f),
                    fontSize = 11.sp
                )
            }
            if (openedArtist == null && openedAlbum == null) {
                IconButton(onClick = onLoadRecommendations) {
                    Icon(Icons.Filled.Refresh, "Обновить рекомендации", tint = textColor.copy(0.72f))
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (openedArtist == null && openedAlbum == null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                ExpressiveFilterPill("Обзор", activeTab == 0, primaryColor, textColor, onClick = { activeTab = 0 }, visualStyle = visualStyle)
                ExpressiveFilterPill("Медиатека (${likedTracks.size})", activeTab == 1, primaryColor, textColor, onClick = { activeTab = 1 }, visualStyle = visualStyle)
            }
            Spacer(modifier = Modifier.height(12.dp))
        }

        if (activeTab == 1 && openedArtist == null && openedAlbum == null) {
            if (likedTracks.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Сохраняй понравившиеся песни — они появятся здесь.", color = textColor.copy(0.62f), textAlign = TextAlign.Center, fontSize = 14.sp)
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(likedTracks, key = { trackStableKey(it) }) { savedTrack ->
                        TrackListItem(
                            track = savedTrack,
                            cardShape = cardShape,
                            expressiveShape = expressiveShape,
                            primaryColor = primaryColor,
                            textColor = textColor,
                            surfaceColor = surfaceColor,
                            badgeText = "YT ❤️",
                            showCoverThumb = true,
                            isSelected = false,
                            isSelectionMode = false,
                            onAddToPlaylist = null,
                            onLongClick = {},
                            onClick = { onPlaySavedTrack(savedTrack) },
                            visualStyle = visualStyle
                        )
                    }
                }
            }
        } else {
            if (openedArtist == null && openedAlbum == null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onQueryChange,
                    placeholder = { Text("Трек, альбом или исполнитель", color = textColor.copy(0.48f), fontSize = 13.sp) },
                    singleLine = true,
                    trailingIcon = {
                        if (searchQuery.isNotBlank()) {
                            IconButton(onClick = {
                                openedArtist = null
                                openedAlbum = null
                                onQueryChange("")
                            }) {
                                Icon(Icons.Filled.Close, "Очистить поиск", tint = textColor.copy(0.55f))
                            }
                        }
                    },
                    shape = cardShape,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        val query = searchQuery.trim()
                        if (query.isNotBlank()) {
                            openedArtist = null
                            openedAlbum = null
                            onSearchCommit(query)
                        }
                    },
                    shape = RoundedCornerShape(50),
                    enabled = !isSearching,
                    colors = ButtonDefaults.buttonColors(containerColor = primaryColor),
                    modifier = Modifier.height(52.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp)
                ) {
                    if (isSearching) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = Color.Black,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(Icons.Filled.Search, null, tint = Color.Black)
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            }

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 26.dp)
            ) {
                if (openedArtist != null) {
                    item {
                        val artistSample = visibleTracks.firstOrNull()
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(resultShape).background(surfaceColor).padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(13.dp)
                        ) {
                            if (artistSample != null) {
                                val artistCoverTrack = Track(
                                    id = artistSample.videoId.hashCode().toLong(),
                                    uri = Uri.parse("ytm://${artistSample.videoId}"),
                                    title = artistSample.artist,
                                    artist = artistSample.artist,
                                    album = "",
                                    durationMs = 0L,
                                    mimeType = "audio/mp4",
                                    sizeBytes = 0L,
                                    customCoverUri = artistSample.artworkUrl
                                )
                                TrackCoverThumb(artistCoverTrack, expressiveShape, primaryColor, 68)
                            } else {
                                Box(Modifier.size(68.dp).clip(resultShape).background(primaryColor.copy(0.16f)), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Filled.Person, null, tint = primaryColor, modifier = Modifier.size(30.dp))
                                }
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(openedArtist.orEmpty(), color = textColor, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(
                                    if (visibleTracks.isEmpty()) "Ищем треки исполнителя…" else "${visibleTracks.size} найденных треков",
                                    color = textColor.copy(0.56f),
                                    fontSize = 11.sp
                                )
                            }
                            IconButton(
                                onClick = { visibleTracks.firstOrNull()?.let { onPlayYtTrack(it, visibleTracks) } },
                                enabled = visibleTracks.isNotEmpty()
                            ) {
                                Icon(Icons.Filled.PlayArrow, "Слушать исполнителя", tint = primaryColor, modifier = Modifier.size(30.dp))
                            }
                        }
                    }
                }

                if (openedArtist == null && openedAlbum == null && searchResults.isEmpty()) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Подобрано для тебя", color = textColor, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                Text("На основе прослушиваний и любимых артистов", color = textColor.copy(0.55f), fontSize = 12.sp)
                            }
                            TextButton(onClick = onLoadRecommendations) { Text("Обновить", color = primaryColor) }
                        }
                    }
                    if (isLoadingRecommendations && recommendedTracks.isEmpty()) {
                        item {
                            Box(Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = primaryColor)
                            }
                        }
                    } else if (recommendedTracks.isEmpty()) {
                        item {
                            Text(
                                "Начни слушать музыку или сохрани любимые треки — здесь появятся персональные рекомендации.",
                                color = textColor.copy(0.6f), fontSize = 13.sp
                            )
                        }
                    } else {
                        items(recommendedTracks.take(18), key = { "rec${it.videoId}" }) { ytTrack ->
                            YtMusicTrackRow(
                                track = ytTrack,
                                queue = recommendedTracks,
                                resultShape = resultShape,
                                expressiveShape = expressiveShape,
                                primaryColor = primaryColor,
                                textColor = textColor,
                                surfaceColor = surfaceColor,
                                visualStyle = visualStyle,
                                likedTracks = likedTracks,
                                onPlay = onPlayYtTrack,
                                onOpenArtist = { artist ->
                                    previousQuery = searchQuery
                                    openedArtist = artist
                                    openedAlbum = null
                                    onQueryChange(artist)
                                    onSearchCommit(artist)
                                    onOpenArtist(artist)
                                },
                                onLike = onToggleLikeYtTrack,
                                onDownload = onDownloadYtTrack,
                                onAdd = onAddYtToPlaylist
                            )
                        }
                    }
                }

                if (searchResults.isNotEmpty() && openedAlbum == null && albumGroups.isNotEmpty()) {
                    item {
                        Text(
                            if (openedArtist != null) "Альбомы исполнителя" else "Альбомы в результатах",
                            color = textColor,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    items(albumGroups.take(12), key = { "album${it.key}" }) { entry ->
                        val album = entry.key
                        val tracks = entry.value
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(resultShape).background(surfaceColor)
                                .clickable { openedAlbum = album }.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val cover = tracks.firstOrNull()
                            val dummy = Track(
                                id = cover?.videoId?.hashCode()?.toLong() ?: album.hashCode().toLong(),
                                uri = Uri.EMPTY,
                                title = album,
                                artist = cover?.artist ?: "",
                                album = album,
                                durationMs = 0L,
                                mimeType = "audio/mp4",
                                sizeBytes = 0L,
                                customCoverUri = cover?.artworkUrl
                            )
                            TrackCoverThumb(dummy, expressiveShape, primaryColor, 54)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(album, color = textColor, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${cover?.artist.orEmpty()} • ${tracks.size} тр.", color = textColor.copy(0.55f), fontSize = 12.sp, maxLines = 1)
                            }
                            IconButton(onClick = { onPlayYtTrack(tracks.first(), tracks) }) {
                                Icon(Icons.Filled.PlayArrow, "Слушать альбом", tint = primaryColor)
                            }
                        }
                    }
                }

                if (searchResults.isNotEmpty() || openedArtist != null || openedAlbum != null) {
                    item {
                        Text(
                            when {
                                openedAlbum != null -> "Треки альбома"
                                openedArtist != null -> "Популярные треки"
                                else -> "Треки"
                            },
                            color = textColor, fontSize = 18.sp, fontWeight = FontWeight.Bold
                        )
                    }
                    items(visibleTracks, key = { "track-${it.videoId}" }) { ytTrack ->
                        YtMusicTrackRow(
                            track = ytTrack,
                            queue = visibleTracks,
                            resultShape = resultShape,
                            expressiveShape = expressiveShape,
                            primaryColor = primaryColor,
                            textColor = textColor,
                            surfaceColor = surfaceColor,
                            visualStyle = visualStyle,
                            likedTracks = likedTracks,
                            onPlay = onPlayYtTrack,
                            onOpenArtist = { artist ->
                                previousQuery = searchQuery
                                openedArtist = artist
                                openedAlbum = null
                                onQueryChange(artist)
                                onSearchCommit(artist)
                                onOpenArtist(artist)
                            },
                            onLike = onToggleLikeYtTrack,
                            onDownload = onDownloadYtTrack,
                            onAdd = onAddYtToPlaylist
                        )
                    }
                }

                if (searchResults.isNotEmpty() && openedArtist == null && openedAlbum == null && recommendedTracks.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text("Продолжить открывать", color = textColor, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                                Text("Ещё музыка по твоему вкусу", color = textColor.copy(0.55f), fontSize = 11.sp)
                            }
                            TextButton(onClick = onLoadRecommendations) { Text("Обновить", color = primaryColor) }
                        }
                    }
                    items(recommendedTracks.take(6), key = { "more-${it.videoId}" }) { ytTrack ->
                        YtMusicTrackRow(
                            track = ytTrack,
                            queue = recommendedTracks,
                            resultShape = resultShape,
                            expressiveShape = expressiveShape,
                            primaryColor = primaryColor,
                            textColor = textColor,
                            surfaceColor = surfaceColor,
                            visualStyle = visualStyle,
                            likedTracks = likedTracks,
                            onPlay = onPlayYtTrack,
                            onOpenArtist = { artist ->
                                previousQuery = searchQuery
                                openedArtist = artist
                                openedAlbum = null
                                onQueryChange(artist)
                                onSearchCommit(artist)
                                onOpenArtist(artist)
                            },
                            onLike = onToggleLikeYtTrack,
                            onDownload = onDownloadYtTrack,
                            onAdd = onAddYtToPlaylist
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun YtMusicTrackRow(
    track: YtMusicTrack,
    queue: List<YtMusicTrack>,
    resultShape: Shape,
    expressiveShape: Shape,
    primaryColor: Color,
    textColor: Color,
    surfaceColor: Color,
    visualStyle: LompeedVisualStyle,
    likedTracks: List<Track>,
    onPlay: (YtMusicTrack, List<YtMusicTrack>) -> Unit,
    onOpenArtist: (String) -> Unit,
    onLike: (YtMusicTrack) -> Unit,
    onDownload: (YtMusicTrack) -> Unit,
    onAdd: (YtMusicTrack) -> Unit
) {
    val trackId = track.videoId.hashCode().toLong()
    val isLiked = likedTracks.any { it.id == trackId || it.id == -trackId }
    Row(
        modifier = Modifier.fillMaxWidth().then(
            if (visualStyle == LompeedVisualStyle.LIQUID_GLASS) {
                Modifier.liquidGlassSurface(
                    shape = resultShape, surfaceColor = surfaceColor, primaryColor = primaryColor,
                    isLightMode = textColor.luminance() < 0.5f, depth = 0.36f
                )
            } else {
                Modifier.clip(resultShape).background(surfaceColor)
                    .border(
                        if (visualStyle == LompeedVisualStyle.EXPRESSIVE) 1.dp else 0.dp,
                        if (visualStyle == LompeedVisualStyle.EXPRESSIVE) textColor.copy(alpha = 0.07f) else Color.Transparent,
                        resultShape
                    )
            }
        ).clickable { onPlay(track, queue) }.padding(11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val dummyTrack = remember(track) {
            Track(
                id = trackId,
                uri = Uri.parse("ytm://${track.videoId}"),
                title = track.title,
                artist = track.artist,
                album = track.albumTitle.ifBlank { "YouTube Music" },
                durationMs = track.durationMs,
                mimeType = "audio/mp4",
                sizeBytes = 0L,
                filePath = "ytm://${track.videoId}",
                customCoverUri = track.artworkUrl
            )
        }
        TrackCoverThumb(dummyTrack, expressiveShape, primaryColor, 52)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(track.title, color = textColor, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                track.artist, color = primaryColor, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable { onOpenArtist(track.artist) }
            )
            if (track.albumTitle.isNotBlank()) {
                Text(track.albumTitle, color = textColor.copy(0.52f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (track.durationMs > 0L) Text(formatDuration(track.durationMs), color = textColor.copy(0.48f), fontSize = 10.sp)
        IconButton(onClick = { onLike(track) }, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Filled.Favorite, null, tint = if (isLiked) primaryColor else textColor.copy(0.45f), modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = { onAdd(track) }, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Filled.Add, null, tint = textColor.copy(0.7f), modifier = Modifier.size(19.dp))
        }
        IconButton(onClick = { onDownload(track) }, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Filled.Download, null, tint = textColor.copy(0.7f), modifier = Modifier.size(18.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SoundCloudScreen(
    cardShape: Shape,
    expressiveShape: Shape,
    primaryColor: Color,
    textColor: Color,
    surfaceColor: Color,
    likedScTracks: List<Track>,
    searchResults: List<SoundCloudTrack>,
    searchQuery: String,
    onQueryChange: (String) -> Unit,
    onSearchCommit: (String, Int) -> Unit,
    onPlaySoundCloudTrack: (SoundCloudTrack, List<SoundCloudTrack>) -> Unit,
    onPlaySavedScTrack: (Track) -> Unit,
    onDownloadScTrack: (SoundCloudTrack) -> Unit,
    onDownloadScPlaylist: (SoundCloudPlaylist) -> Unit,
    downloadingPlaylistTitle: String?,
    downloadPlaylistCurrent: Int,
    downloadPlaylistTotal: Int,
    onToggleLikeScTrack: (SoundCloudTrack) -> Unit,
    onAddScToPlaylist: (SoundCloudTrack) -> Unit,
    visualStyle: LompeedVisualStyle = LompeedVisualStyle.EXPRESSIVE
) {
    val resultShape = when (visualStyle) {
        LompeedVisualStyle.EXPRESSIVE -> RoundedCornerShape(20.dp)
        LompeedVisualStyle.LIQUID_GLASS -> RoundedCornerShape(26.dp)
        LompeedVisualStyle.MINIMALISM -> RoundedCornerShape(10.dp)
        LompeedVisualStyle.IOS_15 -> RoundedCornerShape(15.dp)
    }
    var activeTab by remember { mutableIntStateOf(0) }
    var searchType by remember { mutableIntStateOf(0) }
    var playlistResults by remember { mutableStateOf<List<SoundCloudPlaylist>>(emptyList()) }
    var openedScPlaylist by remember { mutableStateOf<SoundCloudPlaylist?>(null) }
    var isLoadingPlaylistTracks by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    if (openedScPlaylist != null) {
        val pl = openedScPlaylist!!
        BackHandler { openedScPlaylist = null }
        var currentPlTracks by remember(pl.id) { mutableStateOf(pl.tracks) }

        LaunchedEffect(pl.id) {
            if (currentPlTracks.size < pl.trackCount) {
                isLoadingPlaylistTracks = true
                val full = SoundCloudClient.fetchFullPlaylist(pl.id)
                if (full.isNotEmpty()) {
                    currentPlTracks = full
                }
                isLoadingPlaylistTracks = false
            }
        }

        LazyColumn(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            item {
                Spacer(modifier = Modifier.height(14.dp))
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        IconButton(onClick = { openedScPlaylist = null }) {
                            Icon(Icons.Filled.ArrowBackIosNew, null, tint = textColor, modifier = Modifier.size(20.dp))
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(pl.title, fontSize = 20.sp, fontWeight = FontWeight.Black, color = textColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Button(
                        onClick = { onDownloadScPlaylist(pl.copy(tracks = currentPlTracks)) },
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(containerColor = primaryColor),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Filled.Download, null, tint = Color.Black, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Скачать", color = Color.Black, fontWeight = FontWeight.Medium, fontSize = 13.sp)
                    }
                }

                if (downloadingPlaylistTitle != null && downloadPlaylistTotal > 0) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(cardShape)
                            .background(primaryColor.copy(0.16f))
                            .border(1.dp, primaryColor, cardShape)
                            .padding(14.dp)
                    ) {
                        Text(
                            "Скачано $downloadPlaylistCurrent из $downloadPlaylistTotal треков",
                            color = textColor,
                            fontWeight = FontWeight.Medium,
                            fontSize = 13.sp
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { (downloadPlaylistCurrent.toFloat() / downloadPlaylistTotal.toFloat()).coerceIn(0f, 1f) },
                            color = primaryColor,
                            trackColor = textColor.copy(0.15f),
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50))
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val plCoverTrack = remember(pl) {
                        Track(id = -pl.id, uri = Uri.EMPTY, title = pl.title, artist = pl.author, album = "SoundCloud", durationMs = 0L, mimeType = "audio/mpeg", sizeBytes = 0L, customCoverUri = pl.artworkUrl)
                    }
                    TrackCoverThumb(plCoverTrack, expressiveShape, primaryColor, 72)
                    Spacer(modifier = Modifier.width(16.dp))
                    Column {
                        Text("Автор: ${pl.author}", color = textColor, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                        Text("Треков: ${currentPlTracks.size} из ${pl.trackCount}", color = textColor.copy(0.6f), fontSize = 12.sp)
                        if (isLoadingPlaylistTracks) {
                            Text("Загружаем все треки...", color = primaryColor, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
            items(currentPlTracks, key = { it.id }) { scTrack ->
                val isLiked = likedScTracks.any { kotlin.math.abs(it.id) == kotlin.math.abs(scTrack.id) }
                Row(
                    modifier = Modifier.fillMaxWidth().then(
                        if (visualStyle == LompeedVisualStyle.LIQUID_GLASS) Modifier.liquidGlassSurface(
                            shape = resultShape, surfaceColor = surfaceColor, primaryColor = primaryColor,
                            isLightMode = textColor.luminance() < 0.5f, depth = 0.36f
                        ) else Modifier.clip(resultShape).background(surfaceColor)
                            .border(if (visualStyle == LompeedVisualStyle.EXPRESSIVE) 1.dp else 0.dp, if (visualStyle == LompeedVisualStyle.EXPRESSIVE) textColor.copy(alpha = 0.07f) else Color.Transparent, resultShape)
                    ).clickable { onPlaySoundCloudTrack(scTrack, currentPlTracks) }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val dummyTrack = remember(scTrack) {
                        Track(id = -scTrack.id, uri = Uri.EMPTY, title = scTrack.title, artist = scTrack.artist, album = pl.title, durationMs = scTrack.durationMs, mimeType = "audio/mpeg", sizeBytes = 0L, customCoverUri = scTrack.artworkUrl ?: pl.artworkUrl)
                    }
                    TrackCoverThumb(dummyTrack, expressiveShape, primaryColor, 48)
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(scTrack.title, color = textColor, fontWeight = FontWeight.Medium, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${scTrack.artist} • ${formatDuration(scTrack.durationMs)}", color = textColor.copy(0.6f), fontSize = 12.sp, maxLines = 1)
                    }
                    IconButton(onClick = { onToggleLikeScTrack(scTrack) }, modifier = Modifier.size(36.dp)) {
                        Icon(if (isLiked) Icons.Filled.Favorite else Icons.Filled.Favorite, null, tint = if (isLiked) primaryColor else textColor.copy(0.6f), modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = { onAddScToPlaylist(scTrack) }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Filled.Add, null, tint = primaryColor, modifier = Modifier.size(20.dp))
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SoundCloudLogoBadge(34)
            Text("SoundCloud", fontSize = 26.sp, fontWeight = FontWeight.Black, color = textColor)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(
                onClick = {
                    try {
                        SoundCloudDiagnostics.shareReport(context)
                    } catch (error: Exception) {
                        Toast.makeText(
                            context,
                            "Не удалось подготовить отчёт: ${error.message ?: "ошибка"}",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            ) {
                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Отправить отчёт", fontSize = 13.sp)
            }
        }
        Text(
            "В отчёт попадут поисковые запросы и ошибки; параметры подписанных ссылок скрываются.",
            color = textColor.copy(0.5f),
            fontSize = 10.sp
        )

        if (downloadingPlaylistTitle != null && downloadPlaylistTotal > 0) {
            Spacer(modifier = Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape)
                    .background(primaryColor.copy(0.16f))
                    .border(1.dp, primaryColor, cardShape)
                    .padding(14.dp)
            ) {
                Text(
                    "«$downloadingPlaylistTitle»: скачано $downloadPlaylistCurrent из $downloadPlaylistTotal треков",
                    color = textColor,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp
                )
                Spacer(modifier = Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { (downloadPlaylistCurrent.toFloat() / downloadPlaylistTotal.toFloat()).coerceIn(0f, 1f) },
                    color = primaryColor,
                    trackColor = textColor.copy(0.15f),
                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(50))
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ExpressiveFilterPill("Поиск в сети", activeTab == 0, primaryColor, textColor, onClick = { activeTab = 0 }, visualStyle = visualStyle)
            ExpressiveFilterPill("Понравившееся (${likedScTracks.size})", activeTab == 1, primaryColor, textColor, onClick = { activeTab = 1 }, visualStyle = visualStyle)
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (activeTab == 0) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                ExpressiveFilterPill("Треки", searchType == 0, primaryColor, textColor, onClick = { searchType = 0 }, visualStyle = visualStyle)
                ExpressiveFilterPill("Плейлисты", searchType == 1, primaryColor, textColor, onClick = { searchType = 1 }, visualStyle = visualStyle)
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onQueryChange,
                    placeholder = { Text(if (searchType == 0) "Поиск треков..." else "Поиск плейлистов...", color = textColor.copy(0.5f), fontSize = 13.sp) },
                    singleLine = true,
                    shape = cardShape,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        if (searchQuery.isNotBlank()) {
                            if (searchType == 1) {
                                scope.launch {
                                    playlistResults = SoundCloudClient.searchPlaylists(searchQuery.trim())
                                }
                            } else {
                                onSearchCommit(searchQuery.trim(), searchType)
                            }
                        }
                    },
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = primaryColor),
                    modifier = Modifier.height(52.dp)
                ) {
                    Icon(Icons.Filled.Search, null, tint = Color.Black)
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (searchType == 1) {
                if (playlistResults.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Введите запрос и нажмите поиск для плейлистов", color = textColor.copy(0.6f), fontSize = 14.sp)
                    }
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxSize()) {
                        items(playlistResults, key = { it.id }) { pl ->
                            Row(
                                modifier = Modifier.fillMaxWidth().clip(resultShape).background(surfaceColor).border(if (visualStyle == LompeedVisualStyle.EXPRESSIVE) 1.dp else 0.dp, if (visualStyle == LompeedVisualStyle.EXPRESSIVE) textColor.copy(alpha = 0.07f) else Color.Transparent, resultShape).clickable { openedScPlaylist = pl }.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val plCoverTrack = remember(pl) {
                                    Track(id = -pl.id, uri = Uri.EMPTY, title = pl.title, artist = pl.author, album = "SoundCloud", durationMs = 0L, mimeType = "audio/mpeg", sizeBytes = 0L, customCoverUri = pl.artworkUrl)
                                }
                                TrackCoverThumb(plCoverTrack, expressiveShape, primaryColor, 52)
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(pl.title, color = textColor, fontWeight = FontWeight.Medium, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${pl.author} • ${pl.trackCount} треков", color = textColor.copy(0.6f), fontSize = 12.sp, maxLines = 1)
                                }
                                IconButton(onClick = { onDownloadScPlaylist(pl) }, modifier = Modifier.size(38.dp)) {
                                    Icon(Icons.Filled.Download, "Скачать плейлист", tint = primaryColor, modifier = Modifier.size(24.dp))
                                }
                                Icon(Icons.Filled.ChevronRight, null, tint = primaryColor)
                            }
                        }
                    }
                }
            } else {
                if (searchResults.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Введите название трека или имя исполнителя", color = textColor.copy(0.6f), fontSize = 14.sp)
                    }
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxSize()) {
                        items(searchResults, key = { it.id }) { scTrack ->
                            val isLiked = likedScTracks.any { kotlin.math.abs(it.id) == kotlin.math.abs(scTrack.id) }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(cardShape)
                                    .background(surfaceColor)
                                    .clickable { onPlaySoundCloudTrack(scTrack, searchResults) }
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val dummyTrack = remember(scTrack) {
                                    Track(id = -scTrack.id, uri = Uri.EMPTY, title = scTrack.title, artist = scTrack.artist, album = "SoundCloud", durationMs = scTrack.durationMs, mimeType = "audio/mpeg", sizeBytes = 0L, customCoverUri = scTrack.artworkUrl)
                                }
                                TrackCoverThumb(dummyTrack, expressiveShape, primaryColor, 50)
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(scTrack.title, color = textColor, fontWeight = FontWeight.Medium, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${scTrack.artist} • ${formatDuration(scTrack.durationMs)}", color = textColor.copy(0.6f), fontSize = 12.sp, maxLines = 1)
                                }
                                IconButton(onClick = { onToggleLikeScTrack(scTrack) }, modifier = Modifier.size(36.dp)) {
                                    Icon(if (isLiked) Icons.Filled.Favorite else Icons.Filled.Favorite, null, tint = if (isLiked) primaryColor else textColor.copy(0.6f), modifier = Modifier.size(20.dp))
                                }
                                IconButton(onClick = { onDownloadScTrack(scTrack) }, modifier = Modifier.size(36.dp)) {
                                    Icon(Icons.Filled.Download, null, tint = primaryColor, modifier = Modifier.size(20.dp))
                                }
                                IconButton(onClick = { onAddScToPlaylist(scTrack) }, modifier = Modifier.size(36.dp)) {
                                    Icon(Icons.Filled.Add, null, tint = textColor.copy(0.75f), modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                }
            }
        } else {
            if (likedScTracks.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Нажми ❤️ рядом с треком, чтобы сохранить его сюда", color = textColor.copy(0.6f), textAlign = TextAlign.Center, fontSize = 14.sp)
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxSize()) {
                    items(likedScTracks, key = { trackStableKey(it) }) { savedTrack ->
                        TrackListItem(
                            track = savedTrack,
                            cardShape = cardShape,
                            expressiveShape = expressiveShape,
                            primaryColor = primaryColor,
                            textColor = textColor,
                            surfaceColor = surfaceColor,
                            badgeText = "SC ❤️",
                            showCoverThumb = true,
                            isSelected = false,
                            isSelectionMode = false,
                            onAddToPlaylist = {
                                onAddScToPlaylist(
                                    SoundCloudTrack(
                                        id = kotlin.math.abs(savedTrack.id),
                                        title = savedTrack.title,
                                        artist = savedTrack.artist,
                                        artworkUrl = savedTrack.customCoverUri,
                                        durationMs = savedTrack.durationMs,
                                        streamProgressiveUrl = savedTrack.filePath.ifBlank { savedTrack.uri.toString() }
                                    )
                                )
                            },
                            onLongClick = {},
                            onClick = { onPlaySavedScTrack(savedTrack) },
                            visualStyle = visualStyle
                        )
                    }
                }
            }
        }
    }
}
