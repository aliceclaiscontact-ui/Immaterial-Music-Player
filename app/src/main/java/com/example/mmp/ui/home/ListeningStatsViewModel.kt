package com.example.mmp.ui.home

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.example.mmp.data.local.StorageHelper
import com.example.mmp.data.repository.ListeningStatsRepository
import com.example.mmp.data.repository.ListeningStatsSnapshot
import com.example.mmp.domain.TrackUtilities.splitArtists
import com.example.mmp.domain.model.DailyStatRecord
import com.example.mmp.domain.model.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class ListeningStatsViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = ListeningStatsRepository(application)
    private val _stats = MutableStateFlow(repository.load())
    val stats = _stats.asStateFlow()

    fun recordListenedSecond(track: Track, positionMs: Long, countPlay: Boolean) {
        val old = _stats.value
        val artists = old.artistSecondsAllTime.toMutableMap()
        val playCounts = old.trackPlaysAllTime.toMutableMap()
        val daily = old.dailyStats.toMutableMap()
        val today = StorageHelper.getTodayDateString()
        val oldToday = daily[today]
        val todayArtists = oldToday?.artistSeconds?.toMutableMap() ?: mutableMapOf()
        val todayPlays = oldToday?.trackPlays?.toMutableMap() ?: mutableMapOf()

        splitArtists(track.artist).forEach { artist ->
            artists[artist] = (artists[artist] ?: 0) + 1
            todayArtists[artist] = (todayArtists[artist] ?: 0) + 1
        }
        if (countPlay) {
            playCounts[track.id] = (playCounts[track.id] ?: 0) + 1
            todayPlays[track.id] = (todayPlays[track.id] ?: 0) + 1
        }
        daily[today] = DailyStatRecord(todayArtists, todayPlays)

        val updated = ListeningStatsSnapshot(
            artistSecondsAllTime = artists,
            trackPlaysAllTime = playCounts,
            dailyStats = daily,
            listenedSecondsTotal = old.listenedSecondsTotal + 1
        )
        _stats.value = updated

        if (countPlay) repository.saveTrackPlayCounts(playCounts)
        if (updated.listenedSecondsTotal % 5 == 0) {
            repository.saveSnapshot(updated, track, positionMs)
        }
    }
}
