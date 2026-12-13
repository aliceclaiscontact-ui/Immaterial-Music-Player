package com.clais.imma3.data.remote

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.util.Log
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

/**
 * Keeps a small, app-owned diagnostic journal for SoundCloud extraction.
 * It does not request READ_LOGS or read the device's global log buffer.
 */
internal object SoundCloudDiagnostics {
    private const val TAG = "NewPipeExtractorClient"
    private const val MAX_ENTRIES = 400
    private const val MAX_FILE_BYTES = 512L * 1024L
    private val lock = Any()
    private val entries = ArrayDeque<String>()
    @Volatile private var appContext: Context? = null

    fun initialize(context: Context) {
        appContext = context.applicationContext
    }

    fun debug(message: String) = record(Log.DEBUG, "D", message)

    fun info(message: String) = record(Log.INFO, "I", message)

    fun warn(message: String) = record(Log.WARN, "W", message)

    fun error(message: String, error: Throwable) {
        val safeStackTrace = redactUrlQueries(Log.getStackTraceString(error))
        record(Log.ERROR, "E", "$message\n$safeStackTrace")
    }

    private fun record(priority: Int, level: String, message: String) {
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
        val safeMessage = redactUrlQueries(message)
        val line = "$timestamp $level/$TAG: $safeMessage"

        synchronized(lock) {
            entries.addLast(line)
            while (entries.size > MAX_ENTRIES) entries.removeFirst()

            val context = appContext
            if (context != null) {
                try {
                    val file = File(context.filesDir, "diagnostics/soundcloud-diagnostics.log")
                    file.parentFile?.mkdirs()
                    file.appendText(line + "\n", Charsets.UTF_8)
                    if (file.length() > MAX_FILE_BYTES) {
                        val tail = file.readLines(Charsets.UTF_8).takeLast(MAX_ENTRIES)
                        file.writeText(tail.joinToString("\n", postfix = "\n"), Charsets.UTF_8)
                    }
                } catch (writeError: Exception) {
                    Log.w(TAG, "Could not persist SoundCloud diagnostics", writeError)
                }
            }
        }

        Log.println(priority, TAG, safeMessage)
    }

    private fun redactUrlQueries(value: String): String {
        var result = value
        for (scheme in listOf("https://", "http://")) {
            var searchFrom = 0
            while (searchFrom < result.length) {
                val start = result.indexOf(scheme, searchFrom)
                if (start < 0) break
                var end = start
                while (end < result.length && !result[end].isWhitespace() &&
                    result[end] != ')' && result[end] != ']' && result[end] != '}'
                ) {
                    end++
                }
                val rawUrl = result.substring(start, end)
                val queryIndex = rawUrl.indexOf('?')
                if (queryIndex >= 0) {
                    val redacted = rawUrl.substring(0, queryIndex) + "?<redacted>"
                    result = result.replaceRange(start, end, redacted)
                    searchFrom = start + redacted.length
                } else {
                    searchFrom = end
                }
            }
        }
        return result
    }

    fun shareReport(context: Context) {
        val app = context.applicationContext
        val logText = synchronized(lock) {
            val file = File(app.filesDir, "diagnostics/soundcloud-diagnostics.log")
            if (file.isFile) {
                try {
                    file.readLines(Charsets.UTF_8).takeLast(MAX_ENTRIES).joinToString("\n")
                } catch (_: Exception) {
                    entries.joinToString("\n")
                }
            } else {
                entries.joinToString("\n")
            }
        }

        val packageInfo = app.packageManager.getPackageInfo(app.packageName, 0)
        val versionName = packageInfo.versionName ?: "unknown"
        val versionCode = if (Build.VERSION.SDK_INT >= 28) packageInfo.longVersionCode else packageInfo.versionCode.toLong()
        val network = describeNetwork(app)
        val report = buildString {
            appendLine("Imma3 — SoundCloud diagnostic report")
            appendLine("Generated: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(Date())}")
            appendLine("App: $versionName ($versionCode)")
            appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Network: $network")
            appendLine()
            appendLine("Recent SoundCloud events (maximum $MAX_ENTRIES):")
            appendLine(logText.ifBlank { "No SoundCloud diagnostics recorded in this app session yet." })
            appendLine()
            appendLine("Recent Media3 playback events:")
            appendLine(com.clais.imma3.playback.PlaybackDiagnostics.snapshot(app).ifBlank { "No Media3 playback events recorded yet." })
        }

        val reportsDir = File(app.cacheDir, "shared").apply { mkdirs() }
        val reportFile = File(reportsDir, "soundcloud-diagnostics.txt")
        reportFile.writeText(report, Charsets.UTF_8)

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            reportFile
        )
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Imma3 — SoundCloud diagnostic report")
            putExtra(Intent.EXTRA_TEXT, "Отчёт диагностики SoundCloud из Imma3.")
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newUri(context.contentResolver, reportFile.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(sendIntent, "Отправить отчёт SoundCloud"))
    }

    private fun describeNetwork(context: Context): String {
        return try {
            val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return "unavailable"
            val network = manager.activeNetwork ?: return "offline"
            val capabilities = manager.getNetworkCapabilities(network) ?: return "unknown"
            val transports = buildList {
                if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) add("Wi-Fi")
                if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) add("cellular")
                if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) add("ethernet")
                if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) add("VPN")
            }
            val validated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            "${transports.ifEmpty { listOf("other") }.joinToString()}, validated=$validated"
        } catch (_: Exception) {
            "unknown"
        }
    }
}
