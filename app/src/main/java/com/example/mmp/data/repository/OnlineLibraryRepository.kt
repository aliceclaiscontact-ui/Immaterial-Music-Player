package com.example.mmp.data.repository

import android.content.Context
import android.content.SharedPreferences
import com.example.mmp.data.local.StorageHelper
import com.example.mmp.domain.model.Track

class OnlineLibraryRepository(context: Context) {
    private val preferences: SharedPreferences =
        context.applicationContext.getSharedPreferences("mmp_prefs_v3", Context.MODE_PRIVATE)

    fun loadSavedTracks(): List<Track> = StorageHelper.loadSoundCloudTracks(preferences)

    fun saveSavedTracks(tracks: List<Track>) {
        StorageHelper.saveSoundCloudTracks(preferences, tracks)
    }

    fun loadLikedTracks(): List<Track> {
        val likedIds = preferences.getString("liked_sc_tracks_v1", null)
            .orEmpty()
            .split(',')
            .mapNotNull { it.trim().toLongOrNull() }
            .toSet()
        return loadSavedTracks().filter { it.id in likedIds }
    }

    fun saveLikedTracks(tracks: List<Track>) {
        preferences.edit()
            .putString("liked_sc_tracks_v1", tracks.joinToString(",") { it.id.toString() })
            .apply()
    }
}
