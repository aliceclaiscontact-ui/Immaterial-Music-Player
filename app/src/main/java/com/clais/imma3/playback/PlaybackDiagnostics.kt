package com.clais.imma3.playback

import android.content.Context
import android.os.SystemClock
import android.net.Uri
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** App-owned Media3 diagnostics. Signed URL query parameters are never persisted. */
internal object PlaybackDiagnostics {
    private const val MAX_LINES = 1200
    private val lock = Any()
    @Volatile private var appContext: Context? = null
    private val lines = ArrayDeque<String>()

    fun initialize(context: Context) { appContext = context.applicationContext }

    fun log(message: String) {
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
        val safe = redact(message)
        val line = "$stamp +${SystemClock.elapsedRealtime()}ms Media3: $safe"
        synchronized(lock) {
            lines.addLast(line)
            while (lines.size > MAX_LINES) lines.removeFirst()
            appContext?.let { context ->
                try {
                    val file = File(context.filesDir, "diagnostics/media3-playback.log")
                    file.parentFile?.mkdirs()
                    file.appendText(line + "\n", Charsets.UTF_8)
                    if (file.length() > 1024L * 1024L) {
                        val tail = file.readLines(Charsets.UTF_8).takeLast(MAX_LINES)
                        file.writeText(tail.joinToString("\n", postfix = "\n"), Charsets.UTF_8)
                    }
                } catch (_: Exception) { }
            }
        }
        android.util.Log.i("Media3Playback", safe)
    }

    fun snapshot(context: Context): String = synchronized(lock) {
        val file = File(context.applicationContext.filesDir, "diagnostics/media3-playback.log")
        if (file.isFile) runCatching {
            file.readLines(Charsets.UTF_8).takeLast(MAX_LINES).joinToString("\n")
        }.getOrDefault("") else lines.joinToString("\n")
    }

    private fun redact(value: String): String =
        Regex("""https?://[^\\s]+""").replace(value) { match ->
            runCatching {
                val uri = Uri.parse(match.value.trimEnd(',', ')', ']', '}'))
                "${uri.scheme}://${uri.host ?: "unknown"}${uri.path.orEmpty()}?<redacted>"
            }.getOrDefault("<url-redacted>")
        }
}
