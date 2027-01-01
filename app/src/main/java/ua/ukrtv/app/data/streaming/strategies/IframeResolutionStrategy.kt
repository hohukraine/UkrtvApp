package ua.ukrtv.app.data.streaming.strategies

import ua.ukrtv.app.data.network.HtmlHttpClient
import ua.ukrtv.app.data.streaming.*
import ua.ukrtv.app.domain.model.StreamResolutionResult
import javax.inject.Inject

class IframeResolutionStrategy @Inject constructor(
    private val htmlHttpClient: ua.ukrtv.app.data.network.HtmlHttpClient,
    private val hlsExtractor: ua.ukrtv.app.data.streaming.HlsExtractor,
    private val logger: ua.ukrtv.app.util.ResolutionLogger
) : ResolutionStrategy {
    override val name: String = "Iframe"

    override suspend fun canHandle(url: String, context: ResolutionContext): Boolean {
        return url.contains("ashdi") || url.contains("hdvb") || url.contains("vidmoly") || url.contains("mcloud") ||
                (!url.contains("uakino") && !url.contains("uaflix") && !url.contains("uafix") && !url.contains("dopizna.com") && !isDirectStreamUrl(url))
    }

    override suspend fun resolve(url: String, context: ResolutionContext): StreamResolutionResult? {
        val fetchReferer = if (url.contains("ashdi")) {
            context.referer.ifEmpty { "https://dopizna.com/" }
        } else {
            context.referer.ifEmpty { inferReferer(url) }
        }
        if (url.contains("ashdi")) {
            try {
                htmlHttpClient.getHtml("https://ashdi.vip/", fetchReferer)
            } catch (_: Exception) {}
        }
        logger.log(url, name, "Fetching HTML for iframe extraction")
        val html = try {
            htmlHttpClient.getHtml(url, fetchReferer)
        } catch (e: Exception) {
            logger.log(url, name, "HTML fetch failed: ${e.message}", isError = true)
            null
        } ?: return null
        
        val extracted = hlsExtractor.extractFromHtml(html)
        if (extracted.isNotEmpty()) {
            logger.log(url, name, "Extracted ${extracted.size} links from HTML")
            val epMatch = if (context.season != null && context.episode != null) {
                extracted.firstOrNull { item ->
                    val clean = item.url.replace("\\/", "/")
                    val sNum = ua.ukrtv.app.data.providers.DleResolutionUtils.extractSeasonNum(clean)
                    val eNum = ua.ukrtv.app.data.providers.DleResolutionUtils.extractEpisodeNum(clean)
                    sNum == context.season && eNum == context.episode
                }
            } else null

            val master = extracted.firstOrNull {
                it.url.contains("master.m3u8", ignoreCase = true) ||
                it.url.contains("playlist.m3u8", ignoreCase = true) ||
                it.url.contains("index.m3u8", ignoreCase = true)
            }
            val primary = epMatch ?: master ?: extracted.first()
            val playbackReferer = normalizePlaybackReferer(primary.url, fetchReferer)
            return StreamResolutionResult(
                streamUrl = primary.url,
                streamType = primary.type,
                referer = playbackReferer,
                fallbackStreams = extracted.filter { it.url != primary.url }.map { it.url },
                sourcePageUrl = url
            )
        }
        
        logger.log(url, name, "No links found in HTML", isError = true)
        return null
    }
}
