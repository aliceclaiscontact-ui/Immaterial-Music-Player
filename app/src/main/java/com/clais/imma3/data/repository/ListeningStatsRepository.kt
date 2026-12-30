package com.clais.imma3.data.repository

import android.content.Context
import android.content.SharedPreferences
import com.clais.imma3.data.local.StorageHelper
import com.clais.imma3.domain.model.DailyStatRecord
import com.clais.imma3.domain.model.Track
import java.util.Calendar

data class ListeningStatsSnapshot(
    val artistSecondsAllTime: Map<String, Int>,
    val trackPlaysAllTime: Map<Long, Int>,
    val dailyStats: Map<String, DailyStatRecord>,
    val listenedSecondsTotal: Int,
    val statsYear: Int = Calendar.getInstance().get(Calendar.YEAR)
)

class ListeningStatsRepository(context: Context) {
    private val preferences: SharedPreferences =
        context.applicationContext.getSharedPreferences("mmp_prefs_v3", Context.MODE_PRIVATE)

    fun load(): ListeningStatsSnapshot {
        StorageHelper.checkAndResetYearlyStats(preferences)
        return ListeningStatsSnapshot(
            artistSecondsAllTime = StorageHelper.loadArtistSeconds(preferences),
            trackPlaysAllTime = StorageHelper.loadTrackPlayCounts(preferences),
            dailyStats = StorageHelper.loadDailyStats(preferences),
            listenedSecondsTotal = preferences.getInt("listened_seconds_total", 0),
            statsYear = Calendar.getInstance().get(Calendar.YEAR)
        )
    }

    fun saveTrackPlayCounts(
        counts: Map<Long, Int>,
        snapshotYear: Int = Calendar.getInstance().get(Calendar.YEAR)
    ) {
        val currentYear = Calendar.getInstance().get(Calendar.YEAR)
        if (snapshotYear != currentYear) {
            // A queued background write from the previous year must never
            // repopulate counters after the annual reset has completed.
            StorageHelper.checkAndResetYearlyStats(preferences)
            return
        }
        StorageHelper.saveTrackPlayCounts(preferences, counts)
    }

    fun saveSnapshot(snapshot: ListeningStatsSnapshot, track: Track, positionMs: Long) {
        val currentYear = Calendar.getInstance().get(Calendar.YEAR)
        if (snapshot.statsYear != currentYear) {
            // Never allow a snapshot created before New Year to resurrect old totals.
            StorageHelper.checkAndResetYearlyStats(preferences)
            return
        }
        preferences.edit().putInt("listened_seconds_total", snapshot.listenedSecondsTotal).apply()
        StorageHelper.saveArtistSeconds(preferences, snapshot.artistSecondsAllTime)
        StorageHelper.saveDailyStats(preferences, snapshot.dailyStats)
        StorageHelper.saveLastPlayedState(preferences, track, positionMs)
    }
}
