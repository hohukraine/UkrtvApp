package ua.ukrtv.app.ui.category

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ua.ukrtv.app.data.providers.ContentCategory
import ua.ukrtv.app.data.providers.MediaProvider
import ua.ukrtv.app.data.providers.ProviderManager
import ua.ukrtv.app.domain.model.Movie
import javax.inject.Inject

@HiltViewModel
class FullCategoryGridViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val providerManager: ProviderManager
) : ViewModel() {

    private val categoryKey: String = savedStateHandle["category"] ?: "movies"
    private val providerNameArg: String? = savedStateHandle["provider"]

    private val targetProvider: MediaProvider = providerNameArg?.let { name ->
        providerManager.availableProviders.find { it.name.equals(name, ignoreCase = true) }
    } ?: providerManager.activeProvider.value

    val category: ContentCategory = when (categoryKey) {
        "movies" -> ContentCategory.MOVIES
        "series" -> ContentCategory.SERIES
        "anime" -> ContentCategory.ANIME
        "cartoons" -> ContentCategory.CARTOONS
        "cartoon_series" -> ContentCategory.CARTOON_SERIES
        else -> ContentCategory.MOVIES
    }

    val categoryTitle: String = when (category) {
        ContentCategory.MOVIES -> "Фільми (${targetProvider.name})"
        ContentCategory.SERIES -> "Серіали (${targetProvider.name})"
        ContentCategory.ANIME -> "Аніме (${targetProvider.name})"
        ContentCategory.CARTOONS -> "Мультфільми (${targetProvider.name})"
        ContentCategory.CARTOON_SERIES -> "Мультсеріали (${targetProvider.name})"
        else -> "Контент (${targetProvider.name})"
    }

    private val _items = MutableStateFlow<List<Movie>>(emptyList())
    val items: StateFlow<List<Movie>> = _items

    private val _isLoading = MutableStateFlow(true)
    val isLoading: StateFlow<Boolean> = _isLoading

    private val _isLoadingMore = MutableStateFlow(false)
    val isLoadingMore: StateFlow<Boolean> = _isLoadingMore

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    // Lazy pagination state (main-thread confined).
    private var nextPage = 1
    private val knownUrls = linkedSetOf<String>()
    private var endReached = false

    @OptIn(ExperimentalCoroutinesApi::class)
    val brandColor: StateFlow<Long> = flowOf(
        try {
            val colorInt = android.graphics.Color.parseColor(targetProvider.brandColor)
            (colorInt.toLong() and 0xFFFFFFFFL)
        } catch (_: Exception) { 0xFF6E85B7L }
    ).stateIn(viewModelScope, SharingStarted.Eagerly, 0xFF6E85B7L)

    init {
        loadInitial()
    }

    private fun loadInitial() {
        viewModelScope.launch {
            _isLoading.value = true
            _error.value = null
            try {
                val fetched = withContext(Dispatchers.IO) {
                    (1..2).map { page ->
                        async { targetProvider.getMoviesByCategory(category, page) }
                    }.awaitAll().flatten()
                }
                val result = fetched.filter { knownUrls.add(it.pageUrl) }
                nextPage = 3
                _items.value = result
            } catch (e: Exception) {
                _error.value = e.message ?: "Помилка завантаження"
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun loadMore() {
        if (_isLoading.value || _isLoadingMore.value || endReached) return
        viewModelScope.launch {
            _isLoadingMore.value = true
            try {
                val fetched = withContext(Dispatchers.IO) {
                    targetProvider.getMoviesByCategory(category, nextPage)
                }
                val fresh = fetched.filter { knownUrls.add(it.pageUrl) }
                if (fresh.isEmpty()) {
                    endReached = true
                } else {
                    nextPage++
                    _items.value = _items.value + fresh
                }
            } catch (_: Exception) {
                // Pagination errors are non-fatal; user can scroll to retry.
            } finally {
                _isLoadingMore.value = false
            }
        }
    }

    fun retry() = loadInitial()
}
