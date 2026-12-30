package com.clais.imma3.ui.home

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.clais.imma3.data.local.StorageHelper
import com.clais.imma3.data.repository.ListeningStatsRepository
import com.clais.imma3.data.repository.ListeningStatsSnapshot
import com.clais.imma3.domain.splitArtists
import com.clais.imma3.domain.model.DailyStatRecord
import com.clais.imma3.domain.model.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Calendar

class ListeningStatsViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = ListeningStatsRepository(application)
    private val _stats = MutableStateFlow(repository.load())
    val stats = _stats.asStateFlow()

    fun reloadFromStorage() {
        _stats.value = repository.load()
    }

    fun recordListenedSecond(track: Track, positionMs: Long, countPlay: Boolean) {
        val currentYear = Calendar.getInstance().get(Calendar.YEAR)
        var old = _stats.value
        if (old.statsYear != currentYear) {
            // A retained ViewModel can outlive the Activity across New Year.
            // Refresh before mutating so old totals cannot be written back.
            StorageHelper.checkAndResetYearlyStats(
                getApplication<Application>().getSharedPreferences("mmp_prefs_v3", android.content.Context.MODE_PRIVATE)
            )
            old = repository.load()
            _stats.value = old
        }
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
        val todayTotal = (oldToday?.totalListenedSeconds ?: (oldToday?.artistSeconds?.values?.maxOrNull() ?: 0)) + 1
        daily[today] = DailyStatRecord(todayArtists, todayPlays, todayTotal)

        val updated = ListeningStatsSnapshot(
            artistSecondsAllTime = artists,
            trackPlaysAllTime = playCounts,
            dailyStats = daily,
            listenedSecondsTotal = old.listenedSecondsTotal + 1,
            statsYear = currentYear
        )
        _stats.value = updated

        if (countPlay) repository.saveTrackPlayCounts(playCounts)
        if (updated.listenedSecondsTotal % 5 == 0) {
            repository.saveSnapshot(updated, track, positionMs)
        }
    }
}
