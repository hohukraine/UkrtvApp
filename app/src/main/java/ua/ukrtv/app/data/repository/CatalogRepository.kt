package ua.ukrtv.app.data.repository

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery
import ua.ukrtv.app.data.local.dao.CatalogIndexDao
import ua.ukrtv.app.data.local.entity.CatalogIndexEntity
import ua.ukrtv.app.data.providers.UaflixProfile
import ua.ukrtv.app.util.AppLogger
import ua.ukrtv.app.matching.SearchScorer
import javax.inject.Inject
import javax.inject.Singleton

data class CatalogIndexState(
    val uaflixReady: Boolean = false,
    val uaflixCount: Int = 0,
    val isBuilding: Boolean = false,
    val progress: String = ""
)

@Singleton
class CatalogRepository @Inject constructor(
    private val context: Context,
    private val catalogDao: CatalogIndexDao,
    private val builder: CatalogIndexBuilder
) {
    private val scope = CoroutineScope(Dispatchers.IO.limitedParallelism(2) + SupervisorJob())

    private var buildJob: Job? = null

    private val _state = MutableStateFlow(CatalogIndexState())
    val state: StateFlow<CatalogIndexState> = _state.asStateFlow()

    init {
        launchBuild("importFromAssetIfEmpty") {
            importFromAssetIfEmpty()
        }
    }

    private fun launchBuild(tag: String, block: suspend () -> Unit) {
        if (buildJob?.isActive == true) {
            AppLogger.d("CatalogRepository", "Build already in progress, skipping ($tag)")
            return
        }
        buildJob = scope.launch {
            try {
                block()
            } catch (e: Exception) {
                AppLogger.e("CatalogRepository", "Build failed ($tag): ${e.message}", e)
            } finally {
                _state.update { it.copy(isBuilding = false, progress = "") }
            }
        }
    }

    private suspend fun importFromAssetIfEmpty() {
        // One-time cleanup: Uakino removed from app.
        try { catalogDao.deleteByProvider("Uakino") } catch (_: Exception) { }

        val uaCount = try { catalogDao.countByProvider("UAFLIX") } catch (_: Exception) { 0 }
        if (uaCount > 1000) {
            _state.update { it.copy(uaflixReady = true, uaflixCount = uaCount) }
            return
        }

        // Mark building BEFORE the delay so awaitReady()/ensureBuilt() block on the real
        // import instead of returning early against an empty catalog (first-launch race).
        _state.update { it.copy(isBuilding = true, progress = "Importing catalog index...") }

        // Delay catalog import to avoid competition with Home content loading
        delay(8000)

        try { catalogDao.deleteByProviderNotIn(listOf("UAFLIX")) } catch (_: Exception) { }

        try {
            context.assets.open("catalog_index.json").use { stream ->
                val reader = android.util.JsonReader(stream.bufferedReader())
                val items = mutableListOf<CatalogIndexEntity>()

                reader.beginArray()
                while (reader.hasNext()) {
                    var url = ""
                    var title = ""
                    var titleEn = ""
                    var poster = ""
                    var provider = ""
                    var year = ""
                    var rating = ""
                    var quality = ""
                    var contentType = ""
                    var updatedAt = System.currentTimeMillis()

                    reader.beginObject()
                    while (reader.hasNext()) {
                        when (reader.nextName()) {
                            "url" -> url = reader.nextString()
                            "title" -> title = reader.nextString().lowercase(java.util.Locale.ROOT)
                            "titleEn" -> titleEn = reader.nextString().lowercase(java.util.Locale.ROOT)
                            "poster" -> poster = reader.nextString()
                            "provider" -> provider = reader.nextString()
                            "year" -> year = reader.nextString()
                            "rating" -> rating = reader.nextString()
                            "quality" -> quality = reader.nextString()
                            "contentType" -> contentType = reader.nextString()
                            "updatedAt" -> updatedAt = reader.nextLong()
                            else -> reader.skipValue()
                        }
                    }
                    reader.endObject()

                    if (url.isNotEmpty() && provider.equals("UAFLIX", ignoreCase = true)) {
                        items.add(CatalogIndexEntity(
                            url = url, title = title, titleEn = titleEn, poster = poster,
                            provider = "UAFLIX", year = year, rating = rating, quality = quality,
                            contentType = contentType, updatedAt = updatedAt
                        ))
                    }

                    if (items.size >= 500) {
                        catalogDao.insertAll(items.toList())
                        items.clear()
                        kotlinx.coroutines.yield()
                    }
                }
                reader.endArray()

                if (items.isNotEmpty()) {
                    catalogDao.insertAll(items)
                }

                val uaflixCount = catalogDao.countByProvider("UAFLIX")
                _state.update { it.copy(uaflixReady = uaflixCount > 1000, uaflixCount = uaflixCount) }
                AppLogger.i("CatalogRepository", "Imported catalog from asset ($uaflixCount UAFLIX)")
            }
        } catch (e: Exception) {
            AppLogger.w("CatalogRepository", "Asset import failed: ${e.message}")
            ensureBuilt()
        }
    }

    fun ensureBuilt() {
        val s = _state.value
        if (s.isBuilding || s.uaflixReady) return
        launchBuild("ensureBuilt") {
            try { catalogDao.deleteByProviderNotIn(listOf("UAFLIX")) } catch (_: Exception) { }
            try { catalogDao.deleteByProvider("Uakino") } catch (_: Exception) { }
            _state.update { it.copy(isBuilding = true, progress = "Building catalog index...") }

            _state.update { it.copy(progress = "Building UAFLIX index...") }
            val uaCurrent = catalogDao.countByProvider("UAFLIX")
            val uaResult = if (uaCurrent > 0) {
                val existingUrls = catalogDao.getUrlsByProvider("UAFLIX").toSet()
                builder.buildForProviderIncremental(UaflixProfile, CatalogIndexBuilder.UaflixSources, existingUrls)
            } else {
                builder.buildForProvider(UaflixProfile, CatalogIndexBuilder.UaflixSources)
            }
            val newTotal = uaCurrent + uaResult.itemsInserted
            AppLogger.i("CatalogRepository", "UAFLIX: +${uaResult.itemsInserted} new items, ${uaResult.pagesScanned} pages, ${uaResult.errors} errors")
            _state.update { it.copy(uaflixReady = newTotal > 1000, uaflixCount = newTotal) }
        }
    }

    suspend fun search(query: String, limit: Int = 30): List<CatalogIndexEntity> {
        return catalogDao.search(query.trim().lowercase(), limit)
    }

    suspend fun searchByProvider(provider: String, query: String, limit: Int = 30): List<CatalogIndexEntity> {
        val q = query.trim().lowercase()
        if (q.length < 2) return emptyList()
        val variants = SearchScorer.gVariants(q).take(4)
        if (variants.size == 1) return catalogDao.searchByProvider(provider, variants[0], limit)
        val results = mutableListOf<CatalogIndexEntity>()
        val seen = mutableSetOf<String>()
        for (v in variants) {
            for (e in catalogDao.searchByProvider(provider, v, limit)) {
                if (seen.add(e.url)) results.add(e)
            }
        }
        return results.take(limit)
    }

    /**
     * Word-based per-provider search with a sliding recall chain: for each word position
     * in the query it tries a 3-word, 2-word and single-word window, so leading words that
     * the catalog dropped (numbers like "13" in "13 годин", ordinal prefixes, etc.) don't
     * block retrieval. г/ґ spelling variants of the query are all tried, since the catalog
     * may store either form. Results from the most specific window are returned first.
     */
    suspend fun searchByProviderWordsExact(provider: String, query: String, limit: Int = 30): List<CatalogIndexEntity> {
        val q = query.trim().lowercase()
        if (q.length < 2) return emptyList()
        val tokenList = q.split(Regex("\\s+")).filter { it.length >= 2 }.distinct()
        if (tokenList.isEmpty()) return searchByProvider(provider, q, limit)
        val seen = mutableSetOf<String>()
        val results = mutableListOf<CatalogIndexEntity>()
        for (variant in SearchScorer.gVariants(q).take(4)) {
            val tokens = variant.split(Regex("\\s+")).filter { it.length >= 2 }.distinct()
            if (tokens.isEmpty()) continue
            val conditions = tokens.map { "title LIKE '%' || ? || '%'" }
            val args = mutableListOf<Any>(provider)
            args.addAll(tokens)
            args.add(limit)
            val sql = "SELECT * FROM catalog_index WHERE provider = ? AND ${conditions.joinToString(" AND ")} LIMIT ?"
            val queryObj = SimpleSQLiteQuery(sql, args.toTypedArray())
            for (e in catalogDao.searchByProviderWordsRaw(queryObj)) {
                if (seen.add(e.url)) results.add(e)
            }
            if (results.size >= limit) break
        }
        return results.take(limit)
    }

    suspend fun searchByProviderWords(provider: String, query: String, limit: Int = 30): List<CatalogIndexEntity> {
        val q = query.trim().lowercase()
        if (q.length < 2) return emptyList()

        val tokenList = q.split(Regex("\\s+")).filter { it.length >= 2 }.distinct()
        if (tokenList.isEmpty()) return searchByProvider(provider, q, limit)

        val seen = mutableSetOf<String>()
        val results = mutableListOf<CatalogIndexEntity>()

        suspend fun collectBatch(tokens: List<String>) {
            if (tokens.isEmpty()) return
            val conditions = tokens.map { "title LIKE '%' || ? || '%'" }
            val args = mutableListOf<Any>(provider)
            args.addAll(tokens)
            args.add(limit)
            val sql = "SELECT * FROM catalog_index WHERE provider = ? AND ${conditions.joinToString(" AND ")} LIMIT ?"
            val queryObj = SimpleSQLiteQuery(sql, args.toTypedArray())
            for (e in catalogDao.searchByProviderWordsRaw(queryObj)) {
                if (seen.add(e.url)) results.add(e)
            }
        }

        for (variant in SearchScorer.gVariants(q).take(4)) {
            val tokens = variant.split(Regex("\\s+")).filter { it.length >= 2 }.distinct()
            if (tokens.isEmpty()) continue

            for (window in listOf(3, 2, 1)) {
                if (tokens.size < window) continue
                for (start in 0..(tokens.size - window)) {
                    collectBatch(tokens.subList(start, start + window))
                }
                if (results.size >= limit) break
            }
            if (results.size >= limit) break
        }

        return results.take(limit)
    }


    fun isProviderReady(providerName: String): Boolean {
        val s = _state.value
        return when (providerName.uppercase()) {
            "UAFLIX" -> s.uaflixReady
            else -> true // providers without local catalog index (e.g. Dopizna)
        }
    }

    /**
     * Waits only until the given provider's local catalog index is ready.
     * Providers without a local catalog (e.g. Dopizna) return immediately.
     */
    suspend fun awaitProviderReady(providerName: String) {
        if (!providerName.equals("UAFLIX", ignoreCase = true)) return
        if (isProviderReady(providerName)) return
        ensureBuilt()
        state.first { !it.isBuilding || isProviderReady(providerName) }
    }

    fun updateCatalogSuspend() {
        val s = _state.value
        if (s.isBuilding) return
        launchBuild("updateCatalogSuspend") {
            _state.update { it.copy(isBuilding = true, progress = "Updating catalog index...") }
            try { catalogDao.deleteByProvider("Uakino") } catch (_: Exception) { }

            val uaCount = catalogDao.countByProvider("UAFLIX")
            if (uaCount > 0) {
                val existingUrls = catalogDao.getUrlsByProvider("UAFLIX").toSet()
                val result = builder.buildForProviderIncremental(UaflixProfile, CatalogIndexBuilder.UaflixSources, existingUrls)
                val newTotal = uaCount + result.itemsInserted
                AppLogger.i("CatalogRepository", "UAFLIX update: +${result.itemsInserted} new items, ${result.pagesScanned} pages, ${result.errors} errors")
                _state.update { it.copy(uaflixReady = newTotal > 1000, uaflixCount = newTotal) }
            }
        }
    }

    fun rebuild() {
        val s = _state.value
        if (s.isBuilding) return
        launchBuild("rebuild") {
            try { catalogDao.deleteByProviderNotIn(listOf("UAFLIX")) } catch (_: Exception) { }
            try { catalogDao.deleteByProvider("Uakino") } catch (_: Exception) { }
            _state.update { it.copy(isBuilding = true, progress = "Rebuilding UAFLIX index...") }
            val uaResult = builder.buildForProvider(UaflixProfile, CatalogIndexBuilder.UaflixSources)
            _state.update { it.copy(uaflixReady = uaResult.itemsInserted > 1000, uaflixCount = uaResult.itemsInserted) }
        }
    }
}
