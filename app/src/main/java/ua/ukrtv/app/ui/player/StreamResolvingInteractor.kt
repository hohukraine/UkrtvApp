package ua.ukrtv.app.ui.player

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ua.ukrtv.app.data.providers.ProviderManager
import ua.ukrtv.app.data.streaming.StreamResolver
import ua.ukrtv.app.data.streaming.UakinoMirrorResolver
import ua.ukrtv.app.domain.model.Movie
import ua.ukrtv.app.domain.model.StreamResolutionResult
import ua.ukrtv.app.util.AppLogger
import ua.ukrtv.app.matching.SearchScorer

sealed class StreamResolutionException(message: String) : Exception(message) {
    class Network(message: String) : StreamResolutionException(message)
    class Blocked(message: String) : StreamResolutionException(message)
    class NotFound(message: String) : StreamResolutionException(message)
}

class StreamResolvingInteractor(
    private val streamResolver: StreamResolver,
    private val providerManager: ProviderManager,
    private val mirrorResolver: UakinoMirrorResolver
) {
    suspend fun resolve(
        url: String,
        title: String,
        season: Int?,
        episode: Int?,
        voiceover: String?,
        isDeep: Boolean = false
    ): StreamResolutionResult? = withContext(Dispatchers.IO) {
        var primaryError: Exception? = null
        val primary = try {
            streamResolver.resolve(url, season = season, episode = episode, voiceover = voiceover, isDeep = isDeep)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            primaryError = e
            AppLogger.e("StreamResolvingInteractor", "Resolve failed", e)
            null
        }
        if (primary != null) return@withContext primary

        // uakino.cx is a playback-only mirror: it has the same catalogue but a different
        // engine/URL scheme, so it is searched by title only after the source page fails.
        resolveOnMirror(url, title, season, episode)?.let { return@withContext it }

        val alternate = try {
            searchAndResolveOnAlternateProvider(url, title, season, episode, voiceover)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            null
        }
        if (alternate != null) return@withContext alternate

        primaryError?.let { throw mapResolveError(it) }
        null
    }

    /** Explicit mirror retry used when the embedded player exhausts all resolved streams. */
    suspend fun resolveOnMirror(
        originalUrl: String,
        title: String,
        season: Int?,
        episode: Int?
    ): StreamResolutionResult? = withContext(Dispatchers.IO) {
        try {
            mirrorResolver.resolve(originalUrl, title, season, episode)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            AppLogger.w("StreamResolvingInteractor", "Mirror fallback failed: ${e.message}")
            null
        }
    }

    suspend fun searchAndResolveOnAlternateProvider(
        originalUrl: String,
        title: String,
        season: Int?,
        episode: Int?,
        voiceover: String?
    ): StreamResolutionResult? {
        val other = providerManager.getOppositeProvider(originalUrl) ?: return null
        return try {
            val query = SearchScorer.cleanSearchQuery(title)
            val results = other.search(query, limit = 10)

            // Loose list scans can return entries whose title is paired with a neighbour
            // card's URL (title↔slug mismatch). Never resolve such candidates for playback.
            val candidates = results.mapNotNull { item ->
                if (SearchScorer.titleSlugConsistency(item.title, item.url) < MIN_SLUG_CONSISTENCY) {
                    AppLogger.w("StreamResolvingInteractor", "Rejected mismatched candidate '${item.title}' @ ${item.url}")
                    null
                } else {
                    Movie(
                        id = item.url,
                        title = item.title,
                        poster = item.imageUrl,
                        pageUrl = item.url,
                        year = item.year?.toIntOrNull(),
                        provider = item.provider
                    )
                }
            }

            val match = SearchScorer.pickBestMatch(candidates, listOf(query)) ?: run {
                AppLogger.w("StreamResolvingInteractor", "No confident cross-provider match for '$title' on ${other.name}; skipping playback")
                return null
            }

            AppLogger.d("StreamResolvingInteractor", "Cross-provider match: '${match.title}' @ ${match.pageUrl}")
            streamResolver.resolve(match.pageUrl, season = season, episode = episode, voiceover = voiceover, isDeep = false)
        } catch (e: Exception) {
            null
        }
    }

    private fun mapResolveError(e: Exception): StreamResolutionException = when {
        e is java.net.SocketTimeoutException || e.message?.contains("timeout", true) == true ->
            StreamResolutionException.Network("Мережева помилка: перевірте з'єднання")
        e.message?.contains("403") == true || e.message?.contains("429") == true ->
            StreamResolutionException.Blocked("Контент тимчасово недоступний")
        e.message?.contains("404") == true ->
            StreamResolutionException.NotFound("Відео не знайдено")
        else -> StreamResolutionException.NotFound("Відео не знайдено")
    }

    companion object {
        private const val MIN_SLUG_CONSISTENCY = 0.35f
    }
}
