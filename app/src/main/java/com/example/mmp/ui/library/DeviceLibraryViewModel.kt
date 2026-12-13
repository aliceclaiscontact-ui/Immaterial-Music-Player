package com.clais.imma3.ui.library

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.clais.imma3.data.local.StorageHelper
import com.clais.imma3.data.local.scanDeviceMusicResult
import com.clais.imma3.data.local.scanUnindexedDownloadTracks
import com.clais.imma3.domain.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DeviceLibraryViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application.applicationContext
    private val _tracks = MutableStateFlow<List<Track>>(emptyList())
    val tracks = _tracks.asStateFlow()
    private var refreshJob: Job? = null

    suspend fun loadCachedTracks() {
        val cached = withContext(Dispatchers.IO) {
            StorageHelper.loadDeviceLibraryCache(app)
        }
        if (cached.isNotEmpty()) _tracks.value = cached
    }

    suspend fun refreshNow() {
        val scan = scanDeviceMusicResult(app)
        if (scan.isComplete) {
            _tracks.value = scan.tracks
            persistSnapshot(scan.tracks)
        } else if (scan.tracks.isNotEmpty()) {
            _tracks.value = mergeTracks(_tracks.value, scan.tracks)
        }

        // Compatibility pass for downloads not indexed by MediaStore.
        val unindexed = scanUnindexedDownloadTracks(app)
        if (unindexed.isNotEmpty()) {
            val updated = mergeTracks(_tracks.value, unindexed)
            _tracks.value = updated
            persistSnapshot(updated)
        }
    }

    fun scheduleRefresh() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            delay(850L)
            try {
                refreshNow()
            } catch (error: Throwable) {
                Log.w("MMPDeviceLibrary", "Device library refresh failed; keeping the last good snapshot", error)
            }
        }
    }

    fun addTrack(track: Track) {
        _tracks.value = mergeTracks(_tracks.value, listOf(track))
    }

    private suspend fun persistSnapshot(snapshot: List<Track>) {
        withContext(Dispatchers.IO) {
            StorageHelper.saveDeviceLibraryCache(app, snapshot)
        }
    }

    private fun mergeTracks(current: List<Track>, additions: List<Track>): List<Track> =
        (current + additions).distinctBy { it.filePath.ifBlank { it.uri.toString() } }

    override fun onCleared() {
        refreshJob?.cancel()
        super.onCleared()
    }
}
