package com.clais.imma3

import android.content.Intent
import android.os.Bundle
import android.os.Process
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.clais.imma3.data.remote.SoundCloudDiagnostics
import com.clais.imma3.playback.MediaPlaybackService
import androidx.media3.common.util.UnstableApi

@UnstableApi
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        SoundCloudDiagnostics.initialize(applicationContext)
        setContent {
            MMPApp(
                onThemeLightChanged = { isLight ->
                    val barStyle = if (isLight) {
                        SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    }
                    enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
                },
                onRestartApp = {
                    val pm = packageManager
                    val launchIntent = pm.getLaunchIntentForPackage(packageName)
                    if (launchIntent != null) {
                        val mainIntent = Intent.makeRestartActivityTask(launchIntent.component)
                        startActivity(mainIntent)
                    }
                    Process.killProcess(Process.myPid())
                },
                onKillAppIdle = {
                    try { stopService(Intent(this, MediaPlaybackService::class.java)) } catch (error: Throwable) { android.util.Log.w("MMP", "Could not stop idle playback service", error); Unit }
                }
            )
        }
    }
}