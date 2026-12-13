package com.example.mmp.data.repository

import android.content.Context
import android.content.SharedPreferences
import com.example.mmp.data.local.StorageHelper
import com.example.mmp.domain.model.DailyStatRecord
import com.example.mmp.domain.model.Track

data class ListeningStatsSnapshot(
    val artistSecondsAllTime: Map<String, Int>,
    val trackPlaysAllTime: Map<Long, Int>,
    val dailyStats: Map<String, DailyStatRecord>,
    val listenedSecondsTotal: Int
)

class ListeningStatsRepository(context: Context) {
    private val preferences: SharedPreferences =
        context.applicationContext.getSharedPreferences("mmp_prefs_v3", Context.MODE_PRIVATE)

    fun load(): ListeningStatsSnapshot = ListeningStatsSnapshot(
        artistSecondsAllTime = StorageHelper.loadArtistSeconds(preferences),
        trackPlaysAllTime = StorageHelper.loadTrackPlayCounts(preferences),
        dailyStats = StorageHelper.loadDailyStats(preferences),
        listenedSecondsTotal = preferences.getInt("listened_seconds_total", 0)
    )

    fun saveTrackPlayCounts(counts: Map<Long, Int>) {
        StorageHelper.saveTrackPlayCounts(preferences, counts)
    }

    fun saveSnapshot(snapshot: ListeningStatsSnapshot, track: Track, positionMs: Long) {
        preferences.edit().putInt("listened_seconds_total", snapshot.listenedSecondsTotal).apply()
        StorageHelper.saveArtistSeconds(preferences, snapshot.artistSecondsAllTime)
        StorageHelper.saveDailyStats(preferences, snapshot.dailyStats)
        StorageHelper.saveLastPlayedState(preferences, track, positionMs)
    }
}
