package ua.ukrtv.app.data.streaming

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.jsoup.Jsoup
import ua.ukrtv.app.data.network.HtmlHttpClient
import ua.ukrtv.app.data.providers.DleResolutionUtils
import ua.ukrtv.app.domain.model.Movie
import ua.ukrtv.app.domain.model.StreamResolutionResult
import ua.ukrtv.app.matching.SearchScorer
import ua.ukrtv.app.util.AppLogger
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Playback-only fallback for uakino.cx.
 *
 * It deliberately is not a MediaProvider: the mirror is used only when the original provider
 * page cannot produce a stream. Search results are matched by title with the same scorer used
 * for cross-provider playback, and the mirror page's S/E is checked before its stream is used.
 */
@Singleton
class UakinoMirrorResolver @Inject constructor(
    private val htmlHttpClient: HtmlHttpClient,
    private val streamResolver: StreamResolver
) {
    suspend fun resolve(
        originalUrl: String,
        title: String,
        season: Int?,
        episode: Int?
    ): StreamResolutionResult? = withContext(Dispatchers.IO) {
        withTimeoutOrNull(MIRROR_TIMEOUT_MS) { resolveInternal(originalUrl, title, season, episode) }
    }

    private suspend fun resolveInternal(
        originalUrl: String,
        title: String,
        season: Int?,
        episode: Int?
    ): StreamResolutionResult? {
        if (originalUrl.contains(MIRROR_HOST, ignoreCase = true)) return null

        val query = SearchScorer.cleanSearchQuery(title)
        if (query.length < MIN_QUERY_LENGTH) return null

        val searchUrl = "$MIRROR_BASE/index.php?do=search&subaction=search&story=" +
            URLEncoder.encode(query, "UTF-8")
        val searchHtml = htmlHttpClient.getHtml(searchUrl, MIRROR_BASE) ?: run {
            AppLogger.w(TAG, "Mirror search unavailable: $searchUrl")
            return null
        }

        val candidates = Jsoup.parse(searchHtml, searchUrl)
            .select("a.item__title[href]")
            .mapNotNull { link ->
                val href = link.attr("abs:href")
                val candidateTitle = link.text().trim()
                if (candidateTitle.isEmpty() || !href.contains(MIRROR_HOST, ignoreCase = true)) {
                    null
                } else {
                    Movie(
                        id = href,
                        title = candidateTitle,
                        poster = "",
                        pageUrl = href,
                        provider = MIRROR_NAME
                    )
                }
            }
            .filter { candidate ->
                val consistency = SearchScorer.titleSlugConsistency(candidate.title, candidate.pageUrl)
                if (consistency < MIN_SLUG_CONSISTENCY) {
                    AppLogger.w(TAG, "Rejected mismatched mirror candidate '${candidate.title}' @ ${candidate.pageUrl}")
                    false
                } else true
            }

        val match = SearchScorer.pickBestMatch(candidates, listOf(query)) ?: run {
            AppLogger.w(TAG, "No confident mirror match for '$title'")
            return null
        }

        val detailHtml = htmlHttpClient.getHtml(match.pageUrl, MIRROR_BASE) ?: run {
            AppLogger.w(TAG, "Mirror detail unavailable: ${match.pageUrl}")
            return null
        }
        val detailDoc = Jsoup.parse(detailHtml, match.pageUrl)

        val expectedSeason = season ?: DleResolutionUtils.extractSeasonNum(originalUrl)
        val expectedEpisode = episode ?: DleResolutionUtils.extractEpisodeNum(originalUrl)
        val mirrorLabel = detailDoc.selectFirst(".item__label")?.text().orEmpty()
            .ifBlank { detailDoc.title() }
        val (mirrorSeason, mirrorEpisode) = mirrorSeasonEpisode(mirrorLabel)

        if (!isSameTarget(expectedSeason, expectedEpisode, mirrorSeason, mirrorEpisode)) {
            AppLogger.w(
                TAG,
                "Mirror S/E mismatch for '$title': expected S${expectedSeason ?: "-"}E${expectedEpisode ?: "-"}, " +
                    "mirror S${mirrorSeason ?: "-"}E${mirrorEpisode ?: "-"}"
            )
            return null
        }

        val iframes = detailDoc.select("iframe").mapNotNull { iframe ->
            val src = iframe.attr("abs:data-src").ifEmpty { iframe.attr("abs:src") }
            when {
                src.isBlank() -> null
                src.contains("youtube", ignoreCase = true) -> null
                src.contains("facebook", ignoreCase = true) -> null
                else -> src
            }
        }.distinct().take(MAX_IFRAMES)

        for (iframeUrl in iframes) {
            val result = try {
                streamResolver.resolve(
                    url = iframeUrl,
                    referer = match.pageUrl,
                    isDeep = false
                )
            } catch (e: Exception) {
                AppLogger.w(TAG, "Mirror iframe resolution failed for $iframeUrl: ${e.message}")
                null
            } ?: continue

            if (!isDirectStreamUrl(result.streamUrl)) continue

            AppLogger.d(TAG, "Mirror stream resolved: '${match.title}' @ ${match.pageUrl} -> ${result.streamUrl}")
            return result.copy(
                providerName = MIRROR_NAME,
                referer = result.referer.ifBlank { match.pageUrl },
                // Series keep the original page URL: the mirror only exposes its latest episode
                // and has no S/E navigation, so deeper resolution must stay on the source page.
                sourcePageUrl = if (expectedSeason == null && expectedEpisode == null) {
                    match.pageUrl
                } else {
                    originalUrl
                }
            )
        }

        AppLogger.w(TAG, "No playable iframe found on mirror page ${match.pageUrl}")
        return null
    }

    /**
     * The mirror labels episodes as "3 сезон 8 серія". The generic extractor reads the number
     * after "сезон" as the season (8 here), so the pair has to be parsed in one pass.
     */
    private fun mirrorSeasonEpisode(text: String): Pair<Int?, Int?> {
        val match = MIRROR_EPISODE_LABEL.find(text)
        if (match != null) {
            return match.groupValues[1].toIntOrNull() to match.groupValues[2].toIntOrNull()
        }
        return DleResolutionUtils.extractSeasonNum(text) to DleResolutionUtils.extractEpisodeNum(text)
    }

    private fun isSameTarget(
        expectedSeason: Int?,
        expectedEpisode: Int?,
        mirrorSeason: Int?,
        mirrorEpisode: Int?
    ): Boolean {
        if (mirrorSeason == null || mirrorEpisode == null) return expectedSeason == null && expectedEpisode == null
        return mirrorSeason == expectedSeason && mirrorEpisode == expectedEpisode
    }

    companion object {
        private const val TAG = "UakinoMirrorResolver"
        private const val MIRROR_NAME = "UAKino.cx"
        private const val MIRROR_HOST = "uakino.cx"
        private val MIRROR_BASE = "https://$MIRROR_HOST/"
        private const val MIN_QUERY_LENGTH = 3
        private const val MIN_SLUG_CONSISTENCY = 0.35f
        private const val MAX_IFRAMES = 3
        private const val MIRROR_TIMEOUT_MS = 25_000L
        private val MIRROR_EPISODE_LABEL = Regex(
            """([0-9]{1,2})\s*(?:сезон|season|sezon)[^0-9]{0,12}([0-9]{1,3})""",
            RegexOption.IGNORE_CASE
        )
    }
}
