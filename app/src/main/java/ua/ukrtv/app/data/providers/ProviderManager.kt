package ua.ukrtv.app.data.providers

import android.graphics.Color
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ua.ukrtv.app.data.network.HtmlHttpClient
import ua.ukrtv.app.data.repository.CatalogRepository
import ua.ukrtv.app.data.repository.SeriesIndexRepository
import ua.ukrtv.app.data.repository.SessionRepository
import ua.ukrtv.app.util.AppLogger
import ua.ukrtv.app.util.HomePreferences
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ProviderManager @Inject constructor(
    private val htmlHttpClient: HtmlHttpClient,
    private val sessionRepository: SessionRepository,
    private val catalogRepository: CatalogRepository,
    private val seriesIndexRepository: SeriesIndexRepository,
    private val homePreferences: HomePreferences
) {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private val allProviders: List<MediaProvider> = listOf(
        DopiznaProvider(htmlHttpClient),
        UaflixProvider(htmlHttpClient, sessionRepository, catalogRepository, seriesIndexRepository)
    )

    private fun getById(id: String): MediaProvider? =
        allProviders.find { it.name.equals(id, ignoreCase = true) }

    val uaflixProvider: MediaProvider get() = getById("UAFLIX") ?: allProviders.first()
    val dopiznaProvider: MediaProvider get() = getById("Dopizna") ?: allProviders.first()

    private val _activeProvider = MutableStateFlow<MediaProvider>(dopiznaProvider)
    val activeProvider: StateFlow<MediaProvider> = _activeProvider

    private val _brandColor = MutableStateFlow(Color.parseColor(dopiznaProvider.brandColor))
    val brandColor: StateFlow<Int> = _brandColor

    val availableProviders: List<MediaProvider> get() = allProviders

    init {
        val savedProvider = homePreferences.getDefaultProvider()
        val provider = getById(savedProvider)
        if (provider != null && provider.name != _activeProvider.value.name) {
            _activeProvider.value = provider
            _brandColor.value = Color.parseColor(provider.brandColor)
        } else if (savedProvider.equals("Both", ignoreCase = true)) {
            // Keep default active as Dopizna, both shown on home
        } else if (provider == null && savedProvider.isNotBlank()) {
            homePreferences.setDefaultProvider("Both")
            _activeProvider.value = dopiznaProvider
            _brandColor.value = Color.parseColor(dopiznaProvider.brandColor)
        }
    }

    fun getProviderForUrl(url: String): MediaProvider? {
        return allProviders.find { it.supportsUrl(url) }
    }

    fun getOppositeProvider(url: String): MediaProvider? {
        return when {
            url.contains("dopizna.com") -> uaflixProvider
            url.contains("uafix") || url.contains("uaflix") -> dopiznaProvider
            else -> null
        }
    }

    fun setActiveProvider(providerId: String) {
        val provider = getById(providerId) ?: return
        if (_activeProvider.value.name == provider.name) return
        
        _activeProvider.value = provider
        _brandColor.value = Color.parseColor(provider.brandColor)
        homePreferences.setDefaultProvider(providerId)

        allProviders.forEach { it.clearCache() }

        scope.launch {
            try {
                // DNS Pre-warming
                val host = try { java.net.URI(provider.baseUrl).host } catch(e: Exception) {
                    AppLogger.w("ProviderManager", "Failed to parse host: ${e.message}")
                    null
                }
                if (host != null) {
                    withContext(Dispatchers.IO) {
                        try { java.net.InetAddress.getAllByName(host) } catch(e: Exception) {
                            AppLogger.w("ProviderManager", "DNS pre-warm failed: ${e.message}")
                        }
                    }
                }
                provider.initializeSession()
            } catch (e: Exception) {
                AppLogger.w("ProviderManager", "Provider switch failed: ${e.message}")
            }
        }
    }

    fun clearCaches() {
        allProviders.forEach { it.clearCache() }
    }
}
