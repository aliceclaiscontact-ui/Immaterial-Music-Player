package com.clais.imma3.ui.online

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.clais.imma3.data.repository.OnlineLibraryRepository
import com.clais.imma3.domain.model.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class OnlineLibraryViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = OnlineLibraryRepository(application)

    private val _savedTracks = MutableStateFlow(repository.loadSavedTracks())
    val savedTracks = _savedTracks.asStateFlow()

    private val _likedTracks = MutableStateFlow(repository.loadLikedTracks())
    val likedTracks = _likedTracks.asStateFlow()

    fun saveTrackIfMissing(track: Track) {
        val current = _savedTracks.value
        if (current.any { it.id == track.id }) return
        val updated = current + track
        _savedTracks.value = updated
        repository.saveSavedTracks(updated)
    }

    fun toggleLike(track: Track) {
        saveTrackIfMissing(track)
        val current = _likedTracks.value
        val updated = if (current.any { it.id == track.id }) {
            current.filterNot { it.id == track.id }
        } else {
            current + track
        }
        _likedTracks.value = updated
        repository.saveLikedTracks(updated)
    }
}
