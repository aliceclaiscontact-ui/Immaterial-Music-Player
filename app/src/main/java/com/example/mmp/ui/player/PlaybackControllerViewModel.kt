package com.clais.imma3.ui.player

import android.app.Application
import android.content.ComponentName
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.clais.imma3.playback.MediaPlaybackService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class PlaybackControllerViewModel(application: Application) : AndroidViewModel(application) {
    private val _controller = MutableStateFlow<MediaController?>(null)
    val controller = _controller.asStateFlow()

    private val _connectionFailed = MutableStateFlow(false)
    val connectionFailed = _connectionFailed.asStateFlow()

    @Volatile
    private var cleared = false

    private val controllerFuture = MediaController.Builder(
        application,
        SessionToken(application, ComponentName(application, MediaPlaybackService::class.java))
    ).buildAsync()

    init {
        controllerFuture.addListener({
            if (!cleared) {
                try {
                    _controller.value = controllerFuture.get()
                    _connectionFailed.value = false
                } catch (error: Throwable) {
                    _connectionFailed.value = true
                    Log.e("MMPPlayer", "MediaSession connection failed", error)
                }
            }
        }, ContextCompat.getMainExecutor(application))
    }

    override fun onCleared() {
        cleared = true
        _controller.value = null
        MediaController.releaseFuture(controllerFuture)
        super.onCleared()
    }
}
