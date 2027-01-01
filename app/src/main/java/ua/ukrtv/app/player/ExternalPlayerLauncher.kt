package ua.ukrtv.app.player

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import ua.ukrtv.app.Constants
import ua.ukrtv.app.domain.model.StreamType
import ua.ukrtv.app.util.AppLogger

class ExternalPlayerLauncher(private val context: Context) {

    data class PlayerLaunchConfig(
        val streamUrl: String,
        val streamType: StreamType,
        val title: String,
        val referer: String = "",
        val userAgent: String = Constants.USER_AGENT,
        val cookies: String = "",
        val positionMs: Long = 0L,
        val durationMs: Long = 0L,
        val subtitlesUrl: String? = null,
        val subtitlesName: String? = null
    )

    fun detectInstalledPlayers(): List<ExternalPlayerInfo> {
        return ExternalPlayerInfo.KNOWN_PLAYERS.filter { isInstalled(it.packageName) }
    }

    fun isInstalled(packageName: String): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(Uri.parse("http://test"), "video/*")
                setPackage(packageName)
            }
            intent.resolveActivity(context.packageManager) != null
        } catch (_: Exception) {
            false
        }
    }

    fun getPlayerInfo(packageName: String): ExternalPlayerInfo? {
        return ExternalPlayerInfo.KNOWN_PLAYERS.find { it.packageName == packageName }
            ?: run {
                val label = try {
                    val appInfo = context.packageManager.getApplicationInfo(packageName, 0)
                    context.packageManager.getApplicationLabel(appInfo).toString()
                } catch (_: Exception) {
                    packageName.substringAfterLast('.')
                }
                ExternalPlayerInfo(
                    packageName = packageName,
                    label = label
                )
            }
    }

    fun buildIntent(playerInfo: ExternalPlayerInfo, config: PlayerLaunchConfig): Intent? {
        if (!isInstalled(playerInfo.packageName)) return null

        val intent = when (playerInfo.packageName) {
            "org.videolan.vlc" -> buildVlcIntent(config)
            "com.brouken.player" -> buildJustPlayerIntent(config)
            else -> buildGenericIntent(playerInfo.packageName, config)
        }

        AppLogger.d("ExternalPlayer", "buildIntent: package=${playerInfo.packageName} component=${intent.component} data=${intent.data} type=${intent.type} flags=0x${Integer.toHexString(intent.flags)}")

        if (intent.component != null) return intent

        return if (intent.resolveActivity(context.packageManager) != null) {
            intent
        } else {
            intent.setDataAndType(intent.data, "video/*")
        }
    }

    private fun getMimeType(streamType: StreamType): String {
        return when (streamType) {
            StreamType.HLS -> "application/x-mpegURL"
            StreamType.MPD -> "application/dash+xml"
            StreamType.MP4 -> "video/mp4"
            else -> "video/*"
        }
    }

    private fun buildVlcIntent(config: PlayerLaunchConfig): Intent {
        val uri = Uri.parse(config.streamUrl)
        val mime = getMimeType(config.streamType)

        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            setPackage("org.videolan.vlc")
            setComponent(ComponentName("org.videolan.vlc", "org.videolan.vlc.gui.video.VideoPlayerActivity"))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            putExtra("title", config.title)
            putExtra("position", config.positionMs)
            putExtra("from_start", config.positionMs <= 0L)
            putExtra("return_result", true)
            if (config.durationMs > 0L) {
                putExtra("extra_duration", config.durationMs)
            }

            // Headers support
            val options = mutableListOf<String>()
            // Bypass VLC's certificate dialog for hosts with untrusted/self-signed certificates.
            // Note: boolean options must be passed WITHOUT "=value" - VLC parses bool values via
            // atoi() and atoi("true")==0, so ":opt=true" would actually DISABLE the option.
            options.add(":http-ignore-cert-errors")
            if (config.userAgent.isNotBlank()) {
                options.add(":http-user-agent=${config.userAgent}")
            }
            if (config.referer.isNotBlank()) {
                // VLC uses two 'r's: http-referrer
                options.add(":http-referrer=${config.referer}")
            }
            if (options.isNotEmpty()) {
                putExtra("options", options.toTypedArray())
            }

            val headers = mutableListOf<String>()
            if (config.userAgent.isNotBlank()) {
                headers.addAll(listOf("User-Agent", config.userAgent))
            }
            if (config.referer.isNotBlank()) {
                headers.addAll(listOf("Referer", config.referer))
            }
            if (headers.isNotEmpty()) {
                putExtra("headers", headers.toTypedArray())
            }
        }
    }

    private fun buildJustPlayerIntent(config: PlayerLaunchConfig): Intent {
        val uri = Uri.parse(config.streamUrl)
        val mime = getMimeType(config.streamType)

        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            setPackage("com.brouken.player")
            setComponent(ComponentName("com.brouken.player", "com.brouken.player.PlayerActivity"))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            putExtra("title", config.title)
            putExtra("return_result", true)
            if (config.positionMs > 0L) {
                putExtra("position", config.positionMs.toInt())
            }

            val headers = mutableListOf<String>()
            headers.addAll(listOf("User-Agent", config.userAgent))
            if (config.referer.isNotBlank()) {
                headers.addAll(listOf("Referer", config.referer))
            }
            if (config.cookies.isNotBlank()) {
                headers.addAll(listOf("Cookie", config.cookies))
            }
            putExtra("headers", headers.toTypedArray())
        }
    }

    private fun buildGenericIntent(packageName: String, config: PlayerLaunchConfig): Intent {
        val uri = Uri.parse(config.streamUrl)
        val mime = getMimeType(config.streamType)

        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            setPackage(packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra("title", config.title)
            if (config.positionMs > 0L) {
                putExtra("position", config.positionMs)
            }
        }
    }

    data class ExternalPlayerResult(
        val positionMs: Long,
        val durationMs: Long,
        val isFinished: Boolean = false,
        val url: String? = null,
        val endedManually: Boolean = false
    )

    fun extractResult(resultCode: Int, data: Intent?): ExternalPlayerResult? {
        if (data == null) return null
        if (resultCode == Activity.RESULT_CANCELED && data.extras == null) return null
        val extras = data.extras

        extras?.let { bundle ->
            val keys = bundle.keySet()
            val summary = keys.joinToString { key ->
                val v = bundle.get(key)
                "$key=$v"
            }
            AppLogger.d("ExternalPlayer", "Result extras (${keys.size}): $summary")
        } ?: AppLogger.d("ExternalPlayer", "Result extras: null")

        // VLC: extra_position / extra_duration (Int or Long depending on VLC version)
        @Suppress("DEPRECATION")
        var positionMs = (extras?.get("extra_position") as? Number)?.toLong()?.takeIf { it > 0L } ?: 0L
        @Suppress("DEPRECATION")
        var durationMs = (extras?.get("extra_duration") as? Number)?.toLong()?.takeIf { it > 0L } ?: 0L

        // Just Player: position / duration (may be Int or Long)
        if (positionMs == 0L && durationMs == 0L) {
            @Suppress("DEPRECATION")
            positionMs = (extras?.get("position") as? Number)?.toLong()?.takeIf { it > 0L } ?: 0L
            @Suppress("DEPRECATION")
            durationMs = (extras?.get("duration") as? Number)?.toLong()?.takeIf { it > 0L } ?: 0L
        }

        val endBy = extras?.getString("end_by")
        val resultUrl = data.dataString

        return parseResult(positionMs, durationMs, endBy, resultUrl)
    }

    companion object {
        fun parseResult(positionMs: Long, durationMs: Long, endBy: String?, url: String? = null): ExternalPlayerResult {
            val endedManually = endBy == "exit" || endBy == "stop"
            if (endBy == "playback_completion") {
                return ExternalPlayerResult(positionMs = positionMs, durationMs = durationMs, isFinished = true, url = url, endedManually = false)
            }
            if (endedManually) {
                return ExternalPlayerResult(positionMs = positionMs, durationMs = durationMs, isFinished = false, url = url, endedManually = true)
            }
            if (durationMs > 0) {
                val isFinished = positionMs.toFloat() / durationMs >= 0.90f
                return ExternalPlayerResult(positionMs = positionMs, durationMs = durationMs, isFinished = isFinished, url = url)
            }
            if (positionMs > 0) {
                return ExternalPlayerResult(positionMs = positionMs, durationMs = 0L, isFinished = false, url = url)
            }
            return ExternalPlayerResult(positionMs = 0L, durationMs = 0L, isFinished = false, url = url)
        }
    }
}
