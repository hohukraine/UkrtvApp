package ua.ukrtv.app.data.providers

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.builtins.ListSerializer
import org.jsoup.Jsoup
import ua.ukrtv.app.data.TtlLruCache
import ua.ukrtv.app.data.network.HtmlHttpClient
import ua.ukrtv.app.domain.model.HomeSection
import ua.ukrtv.app.domain.model.Movie
import ua.ukrtv.app.domain.model.MovieDetail
import ua.ukrtv.app.util.AppLogger
import java.net.URLEncoder

class DopiznaProvider(
    private val htmlHttpClient: HtmlHttpClient
) : MediaProvider {

    override val name: String = "Dopizna"
    override val baseUrl: String = "https://dopizna.com/"
    override val brandColor: String = "#7C4DFF"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val pageCache = TtlLruCache<String, String>(30, 30 * 60 * 1000L)

    private val categoryPaths = linkedMapOf(
        ContentCategory.TRENDS to "filmy",
        ContentCategory.MOVIES to "filmy",
        ContentCategory.SERIES to "serialy",
        ContentCategory.CARTOONS to "multfilmy",
        ContentCategory.ANIME to "anime",
        ContentCategory.CARTOON_SERIES to "multserialy"
    )

    override fun getHomeCategories(): List<ContentCategory> = listOf(
        ContentCategory.TRENDS, ContentCategory.MOVIES, ContentCategory.SERIES,
        ContentCategory.CARTOONS, ContentCategory.ANIME
    )

    override fun supportsUrl(url: String): Boolean = url.contains("dopizna.com")

    override suspend fun initializeSession(): Boolean = true

    override suspend fun getHomeSections(page: Int): List<HomeSection> = withContext(Dispatchers.IO) {
        if (page > 1) return@withContext emptyList()
        val sections = mutableListOf<HomeSection>()
        runCatching {
            val movies = fetchCategory("filmy", 1).take(20)
            if (movies.isNotEmpty()) sections.add(HomeSection("Фільми", movies))
        }
        runCatching {
            val series = fetchCategory("serialy", 1).take(20)
            if (series.isNotEmpty()) sections.add(HomeSection("Серіали", series))
        }
        sections
    }

    override suspend fun getMoviesByCategory(category: ContentCategory, page: Int): List<Movie> = withContext(Dispatchers.IO) {
        val path = categoryPaths[category] ?: return@withContext emptyList()
        if (path == "multserialy") {
            // dopizna has no /multserialy page; fallback to /multfilmy
            return@withContext fetchCategory("multfilmy", page)
        }
        fetchCategory(path, page)
    }

    private suspend fun fetchCategory(path: String, page: Int): List<Movie> {
        val url = absoluteUrl(if (page > 1) "$path?page=$page" else path)
        val html = htmlHttpClient.getHtml(url, baseUrl) ?: return emptyList()
        return parseCards(html).map { it.copy(provider = name) }
    }

    private fun parseCards(html: String): List<Movie> {
        val doc = Jsoup.parse(html, baseUrl)
        val out = linkedMapOf<String, Movie>()
        // cards are anchors to /filmy/<slug> or /serialy/<slug> containing img alt
        doc.select("a[href^=/filmy/], a[href^=/serialy/], a[href^=/anime/], a[href^=/multfilmy/]").forEach { a ->
            val href = a.attr("abs:href").ifBlank { absoluteUrl(a.attr("href")) }
            val slug = href.substringAfter("dopizna.com/").trim('/')
            if (slug.isBlank() || slug.count { it == '/' } != 1) return@forEach
            val img = a.selectFirst("img[alt]") ?: return@forEach
            val title = img.attr("alt").trim().ifBlank { a.text().trim() }
            if (title.isBlank()) return@forEach
            val poster = img.attr("abs:src").ifBlank { img.attr("abs:data-src") }
            val posterAbs = when {
                poster.startsWith("http") -> poster
                poster.startsWith("/") -> "https://dopizna.com$poster"
                else -> poster
            }
            if (!out.containsKey(href)) {
                out[href] = Movie(
                    id = href,
                    title = title,
                    poster = posterAbs,
                    pageUrl = href,
                    provider = name
                )
            }
        }
        return out.values.toList()
    }

    override suspend fun search(query: String, limit: Int): List<SearchItem> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isBlank()) return@withContext emptyList()
        val url = "https://dopizna.com/api/v1/search?q=" + URLEncoder.encode(q, "UTF-8")
        val body = runCatching { htmlHttpClient.getHtml(url, baseUrl) }.getOrNull() ?: return@withContext emptyList()
        val parsed = runCatching { json.decodeFromString(SearchResponse.serializer(), body) }.getOrNull()
            ?: return@withContext emptyList()
        parsed.titles.take(limit).mapNotNull { t ->
            val kindPath = when (t.kind) {
                "series" -> "serialy"
                "anime" -> "anime"
                "cartoon" -> "filmy" // cartoon movies; series cartoons also resolve via /filmy/ on dopizna
                else -> "filmy"
            }
            val href = "https://dopizna.com/$kindPath/${t.slug}"
            val poster = t.look?.src?.let { if (it.startsWith("/")) "https://dopizna.com$it" else it } ?: ""
            SearchItem(
                title = t.title,
                url = href,
                imageUrl = poster,
                provider = name,
                type = t.kind,
                year = t.year?.toString()
            )
        }
    }

    override suspend fun getMovieDetails(url: String): MovieDetail = withContext(Dispatchers.IO) {
        val html = getPage(url)
        val doc = Jsoup.parse(html, url)
        val title = doc.selectFirst("h1")?.text()?.trim()
            ?: doc.selectFirst("meta[property=og:title]")?.attr("content")?.substringBefore(" дивит")?.trim()
            ?: ""
        val ogPoster = doc.selectFirst("meta[property=og:image]")?.attr("content")?.let { absUrl(it) } ?: ""
        val description = doc.selectFirst("meta[name=description]")?.attr("content")?.trim().orEmpty()
        val year = Regex("""\((\d{4})\)""").find(doc.title())?.groupValues?.get(1)?.toIntOrNull()
            ?: Regex("\"year\"\\s*:\\s*(\\d{4})").find(html)?.groupValues?.get(1)?.toIntOrNull()
        val genres = Regex("\"genres\"\\s*:\\s*\\[(.*?)\\]").find(html)?.groupValues?.get(1)
            ?.let { Regex("\"([^\"]+)\"").findAll(it).map { m -> m.groupValues[1] }.toList() }
            ?: emptyList()
        val rating = Regex("\"imdb\"\\s*:\\s*([0-9.]+)").find(html)?.groupValues?.get(1)
        val slug = url.substringAfterLast('/').substringBefore('?')
        val poster = findPosterBySlug(slug, title) ?: ogPoster

        MovieDetail(
            id = url,
            title = title,
            poster = poster,
            description = description,
            year = year,
            genres = genres,
            pageUrl = url,
            providerName = name,
            seasons = null,
            streamUrl = null,
            rating = rating,
            brandColor = brandColor
        )
    }

    private suspend fun findPosterBySlug(slug: String, title: String): String? {
        val query = title.ifBlank { slug.replace('-', ' ') }.trim()
        if (query.isBlank()) return null
        val url = "https://dopizna.com/api/v1/search?q=" + URLEncoder.encode(query.take(60), "UTF-8")
        val body = runCatching { htmlHttpClient.getHtml(url, baseUrl) }.getOrNull() ?: return null
        val parsed = runCatching { json.decodeFromString(SearchResponse.serializer(), body) }.getOrNull() ?: return null
        val match = parsed.titles.firstOrNull { it.slug == slug }
            ?: parsed.titles.firstOrNull { title.isNotBlank() && it.title.equals(title, ignoreCase = true) }
        val src = match?.look?.src ?: return null
        return when {
            src.startsWith("http") -> src
            src.startsWith("/") -> "https://dopizna.com$src"
            else -> src
        }
    }

    override suspend fun getMediaSource(
        pageUrl: String,
        season: Int?,
        episode: Int?,
        isDeep: Boolean,
        prefetchedHtml: String?
    ): MediaSource? = withContext(Dispatchers.IO) {
        val html = prefetchedHtml ?: getPage(pageUrl)
        val payload = extractPayload(html) ?: run {
            AppLogger.w("Dopizna", "No payload found for $pageUrl")
            return@withContext null
        }

        val isFilm = payload.film == true
        val partnerUrl = payload.partner?.url ?: payload.partner?.first
        val altUrl = payload.alt?.url
        val referer = "https://dopizna.com/"

        if (!isFilm) {
            val iframeEpisodeMap = partnerUrl?.let { fetchIframeSerialEpisodes(it) }
                .takeIf { !it.isNullOrEmpty() }
                ?: altUrl?.let { fetchIframeSerialEpisodes(it) }.orEmpty()

            val seasons = payload.seasons.orEmpty().mapNotNull { s ->
                val sNum = s.n ?: return@mapNotNull null
                val eps = s.eps.orEmpty().mapNotNull { e ->
                    val eNum = e.n ?: return@mapNotNull null
                    val stream = iframeEpisodeMap[sNum to eNum]
                        ?: resolveEpisodeUrlFallback(partnerUrl ?: altUrl, sNum, eNum)
                        ?: return@mapNotNull null
                    ProviderEpisode(number = eNum, title = "Серія $eNum", url = stream)
                }
                if (eps.isEmpty()) null else ProviderSeason(number = sNum, episodes = eps)
            }.sortedBy { it.number }

            if (seasons.isNotEmpty()) {
                return@withContext MediaSource.Series(seasons = seasons, referer = referer, providerName = name)
            }

            // Fallback: give ashdi serial url to iframe resolver
            val first = partnerUrl ?: altUrl
            if (first != null) return@withContext MediaSource.Movie(url = first, referer = referer, providerName = name)
            return@withContext null
        }

        // movie
        val primaryRaw = partnerUrl ?: altUrl ?: return@withContext null
        val altRaw = altUrl?.takeIf { it != primaryRaw }
        val primary = extractDirectUrl(primaryRaw) ?: primaryRaw
        val fallbacks = listOfNotNull(altRaw?.let { extractDirectUrl(it) ?: it }).filter { it != primary }
        MediaSource.Movie(url = primary, fallbackUrls = fallbacks, referer = referer, providerName = name)
    }

    private suspend fun fetchIframeSerialEpisodes(iframeUrl: String): Map<Pair<Int, Int>, String> {
        val referer = when {
            iframeUrl.contains("ashdi.vip") -> "https://ashdi.vip/"
            iframeUrl.contains("hdvbua.pro") || iframeUrl.contains("hdvb") -> "https://hdvbua.pro/"
            else -> "https://dopizna.com/"
        }
        val html = runCatching { htmlHttpClient.getHtml(iframeUrl, referer) }.getOrNull() ?: return emptyMap()
        val cleanHtml = if (html.contains("\\/")) html.replace("\\/", "/") else html

        val map = linkedMapOf<Pair<Int, Int>, String>()
        val m3u8Regex = Regex("""https?://[^\s"'\\]+\.m3u8[^\s"'\\]*""", RegexOption.IGNORE_CASE)
        val epPatterns = listOf(
            Regex("""s_?(\d+)[._-]*ep_?(\d+)""", RegexOption.IGNORE_CASE),
            Regex("""s(\d+)e(\d+)""", RegexOption.IGNORE_CASE),
            Regex("""sezon[._-]*(\d+)[._-]*seriy?a[._-]*(\d+)""", RegexOption.IGNORE_CASE)
        )

        m3u8Regex.findAll(cleanHtml).forEach { m ->
            val u = m.value
            for (pattern in epPatterns) {
                val match = pattern.find(u)
                if (match != null) {
                    val s = match.groupValues[1].toIntOrNull()
                    val e = match.groupValues[2].toIntOrNull()
                    if (s != null && e != null && s in 1..100 && e in 1..2000) {
                        map.putIfAbsent(s to e, u)
                        break
                    }
                }
            }
        }
        return map
    }

    private fun resolveEpisodeUrlFallback(partnerUrl: String?, season: Int, episode: Int): String? {
        if (partnerUrl.isNullOrBlank()) return null
        if (partnerUrl.contains("?")) return "$partnerUrl&s=$season&e=$episode"
        return "$partnerUrl?s=$season&e=$episode"
    }

    private suspend fun extractDirectUrl(url: String): String? {
        if (isDirect(url)) return url
        val referer = when {
            url.contains("ashdi.vip") -> "https://ashdi.vip/"
            url.contains("hdvbua.pro") || url.contains("hdvb") -> "https://hdvbua.pro/"
            else -> baseUrl
        }
        val html = runCatching { htmlHttpClient.getHtml(url, referer) }.getOrNull() ?: return null
        // prefer m3u8
        val m3u8 = Regex("""https?://[^\s"'\\]+\.m3u8[^\s"'\\]*""").findAll(html)
            .map { it.value.replace("\\/", "/") }
            .firstOrNull { !it.contains("preview", true) && !it.contains("trailer", true) }
        if (m3u8 != null) return m3u8
        val mp4 = Regex("""https?://[^\s"'\\]+\.mp4[^\s"'\\]*""").findAll(html)
            .map { it.value.replace("\\/", "/") }
            .firstOrNull { !it.contains("preview", true) && !it.contains("trailer", true) }
        return mp4
    }

    private fun isDirect(url: String): Boolean {
        val clean = url.lowercase().substringBefore("?")
        return clean.endsWith(".m3u8") || clean.endsWith(".mp4") || clean.endsWith(".mpd")
    }

    private suspend fun getPage(url: String): String {
        pageCache.get(url)?.let { return it }
        val html = htmlHttpClient.getHtml(url, baseUrl)
            ?: throw java.io.IOException("Не вдалося завантажити сторінку: $url")
        pageCache.put(url, html)
        return html
    }

    private fun extractPayload(html: String): PagePayload? {
        // RSC payload contains escaped quotes; normalize.
        val source = html.replace(Regex("""\\+""""), "\"")
        if (!source.contains("\"partner\"")) return null

        val film = Regex("\"film\"\\s*:\\s*(true|false)").find(source)?.groupValues?.get(1)?.toBoolean()

        val partner = extractObjectAfter(source, "\"partner\"")?.let {
            runCatching { json.decodeFromString(Partner.serializer(), it) }.getOrNull()
        }
        val alt = extractObjectAfter(source, "\"alt\"")?.let {
            runCatching { json.decodeFromString(Partner.serializer(), it) }.getOrNull()
        }
        val seasons = extractArrayAfter(source, "\"seasons\"")?.let {
            runCatching { json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(SeasonPayload.serializer()), it) }.getOrNull()
        }

        if (partner == null && alt == null && seasons == null) return null
        return PagePayload(film = film, partner = partner, alt = alt, seasons = seasons)
    }

    private fun extractObjectAfter(source: String, key: String): String? {
        val idx = source.indexOf(key)
        if (idx < 0) return null
        val colon = source.indexOf(':', idx + key.length)
        if (colon < 0) return null
        var i = colon + 1
        while (i < source.length && source[i].isWhitespace()) i++
        if (i >= source.length || source[i] != '{') return null
        return extractBalancedObject(source, i)
    }

    private fun extractArrayAfter(source: String, key: String): String? {
        var searchFrom = 0
        while (searchFrom < source.length) {
            val idx = source.indexOf(key, searchFrom)
            if (idx < 0) return null
            val colon = source.indexOf(':', idx + key.length)
            if (colon >= 0) {
                var i = colon + 1
                while (i < source.length && source[i].isWhitespace()) i++
                if (i < source.length && source[i] == '[') {
                    return extractBalancedArray(source, i)
                }
            }
            searchFrom = idx + key.length
        }
        return null
    }

    private fun extractBalancedObject(text: String, start: Int): String? = extractBalanced(text, start, '{', '}')

    private fun extractBalancedArray(text: String, start: Int): String? = extractBalanced(text, start, '[', ']')

    private fun extractBalanced(text: String, start: Int, open: Char, close: Char): String? {
        var depth = 0
        var inString = false
        var escape = false
        for (i in start until text.length) {
            val c = text[i]
            when {
                escape -> escape = false
                c == '\\' && inString -> escape = true
                c == '"' -> inString = !inString
                !inString -> {
                    if (c == open) depth++
                    else if (c == close) {
                        depth--
                        if (depth == 0) return text.substring(start, i + 1)
                    }
                }
            }
        }
        return null
    }

    private fun absUrl(url: String): String = when {
        url.startsWith("http") -> url
        url.startsWith("//") -> "https:$url"
        url.startsWith("/") -> "https://dopizna.com$url"
        else -> url
    }

    private fun absoluteUrl(path: String): String = absUrl("/" + path.trimStart('/'))

    override fun clearCache(url: String?) {
        if (url == null) pageCache.clear() else pageCache.invalidate(url)
    }

    @Serializable
    private data class SearchResponse(val titles: List<SearchTitle> = emptyList())

    @Serializable
    private data class SearchTitle(
        val slug: String = "",
        val kind: String = "",
        val title: String = "",
        val year: Int? = null,
        val look: SearchLook? = null
    )

    @Serializable
    private data class SearchLook(val src: String? = null)

    @Serializable
    private data class PagePayload(
        val film: Boolean? = null,
        val partner: Partner? = null,
        val alt: Partner? = null,
        val seasons: List<SeasonPayload>? = null
    )

    @Serializable
    private data class Partner(val url: String? = null, val provider: String? = null, val first: String? = null)

    @Serializable
    private data class SeasonPayload(val n: Int? = null, val eps: List<EpPayload>? = null)

    @Serializable
    private data class EpPayload(val n: Int? = null)
}
