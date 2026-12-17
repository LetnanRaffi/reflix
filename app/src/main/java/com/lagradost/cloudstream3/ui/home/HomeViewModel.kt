package com.lagradost.cloudstream3.ui.home

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fasterxml.jackson.annotation.JsonProperty
import com.lagradost.cloudstream3.APIHolder.apis
import com.lagradost.cloudstream3.APIHolder.getApiFromNameNull
import com.lagradost.cloudstream3.AnimeSearchResponse
import com.lagradost.cloudstream3.MovieSearchResponse
import com.lagradost.cloudstream3.TvSeriesSearchResponse
import com.lagradost.cloudstream3.CloudStreamApp.Companion.context
import com.lagradost.cloudstream3.CloudStreamApp.Companion.getKey
import com.lagradost.cloudstream3.CloudStreamApp.Companion.setKey
import com.lagradost.cloudstream3.HomePageList
import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainActivity
import com.lagradost.cloudstream3.Score
import com.lagradost.cloudstream3.SearchQuality
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.mvvm.Resource
import com.lagradost.cloudstream3.mvvm.debugAssert
import com.lagradost.cloudstream3.mvvm.debugWarning
import com.lagradost.cloudstream3.mvvm.launchSafe
import com.lagradost.cloudstream3.mvvm.logError
import com.lagradost.cloudstream3.plugins.PluginManager
import com.lagradost.cloudstream3.ui.APIRepository
import com.lagradost.cloudstream3.ui.APIRepository.Companion.allSourcesApi
import com.lagradost.cloudstream3.ui.APIRepository.Companion.noneApi
import com.lagradost.cloudstream3.ui.APIRepository.Companion.randomApi
import com.lagradost.cloudstream3.ui.WatchType
import com.lagradost.cloudstream3.ui.library.LibraryViewModel
import com.lagradost.cloudstream3.ui.quicksearch.QuickSearchFragment
import com.lagradost.cloudstream3.ui.search.SEARCH_ACTION_FOCUSED
import com.lagradost.cloudstream3.ui.search.SearchClickCallback
import com.lagradost.cloudstream3.ui.search.SearchHelper
import com.lagradost.cloudstream3.utils.AppContextUtils.filterHomePageListByFilmQuality
import com.lagradost.cloudstream3.utils.AppContextUtils.filterProviderByPreferredMedia
import com.lagradost.cloudstream3.utils.AppContextUtils.filterSearchResultByFilmQuality
import com.lagradost.cloudstream3.utils.AppContextUtils.loadResult
import com.lagradost.cloudstream3.utils.Coroutines.ioSafe
import com.lagradost.cloudstream3.utils.DataStoreHelper
import com.lagradost.cloudstream3.utils.DataStoreHelper.getAllBookmarkedData
import com.lagradost.cloudstream3.utils.DataStoreHelper.getAllWatchStateIds
import com.lagradost.cloudstream3.utils.DataStoreHelper.getBookmarkedData
import com.lagradost.cloudstream3.utils.DataStoreHelper.getCurrentAccount
import com.lagradost.cloudstream3.utils.DataStoreHelper.getResultWatchState
import com.lagradost.cloudstream3.utils.HOME_BANNER_CACHE
import com.lagradost.cloudstream3.utils.HOME_PAGE_CACHE
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Semaphore
import java.util.EnumSet
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.Calendar

class HomeViewModel : ViewModel() {
    companion object {
        const val ALL_SOURCES_NAME = "Semua Sumber"
        private const val SOURCE_FETCH_TIMEOUT_MS = 10_000L
        private const val HOME_PAGE_FETCH_TIMEOUT_MS = 6_500L
        private const val RESUME_WATCHING_TITLE = "Lanjutkan Menonton"
        private const val TOP_10_INTL_TITLE = "Top 10 Internasional Hari Ini"
        private const val TOP_10_INDO_TITLE = "Top 10 Film Indonesia Hari Ini"
        private const val MIN_COMBINED_CATEGORY_ROWS = 15
        private const val HERO_BANNER_LIMIT = 7
        private val cachedHomeStates = ConcurrentHashMap<String, Map<String, ExpandableHomepageList>>()

        private val INDO_KEYWORDS = listOf(
            "indonesia", "indo", "lokal", "sinetron", "ftv", "nusantara",
            "jakarta", "jawa", "sunda", "kuntilanak", "pocong", "pesugihan",
            "pengabdi", "agak laen", "kang mak", "dilan", "sewu dino",
            "siksa kubur", "hantu", "santet", "keramat", "ipar adalah maut",
            "cinta", "nikah", "suami", "istri", "keluarga", "azab", "malam jumat",
            "setan", "iblis", "teluh", "tuyul", "genderuwo", "wibu"
        )
        private val ANIME_PROVIDER_HINTS = listOf(
            "anime", "otakudesu", "kurama", "anichin", "oploverz",
            "nimegami", "kuronime", "samehadaku", "neonime", "kusonime",
            "donghua", "winbu", "nontonanime", "moenime", "animasu"
        )
        private val ASIAN_DRAMA_KEYWORDS = listOf(
            "korea", "drakor", "k-drama", "kdrama", "asian", "asia", "china",
            "mandarin", "c-drama", "cdrama", "japan", "jdrama", "thailand",
            "thai", "lakorn", "layarasia", "dorama", "pinoy"
        )
        private val HORROR_KEYWORDS = listOf(
            "horror", "horor", "hantu", "setan", "ghost", "mistis", "santet",
            "pocong", "kuntilanak", "iblis", "supernatural", "zombie", "slasher", "teror"
        )
        private val COMEDY_KEYWORDS = listOf(
            "comedy", "komedi", "lucu", "ngakak", "parodi", "sitcom", "humor"
        )
        private val ROMANCE_KEYWORDS = listOf(
            "romance", "romantis", "romansa", "cinta", "love", "romantic", "melodrama"
        )
        private val ACTION_KEYWORDS = listOf(
            "action", "aksi", "laga", "martial", "fighter", "war", "perang", "crime", "kriminal"
        )
        private val DRAMA_KEYWORDS = listOf(
            "drama", "drakor", "keluarga", "family", "kehidupan", "melodrama"
        )
        private val THRILLER_KEYWORDS = listOf(
            "thriller", "misteri", "mystery", "suspense", "detective", "detektif", "psikopat", "crime"
        )
        private val SCIFI_FANTASY_KEYWORDS = listOf(
            "sci-fi", "scifi", "fantasy", "fantasi", "adventure", "petualangan", "magic", "sihir"
        )
        private val TRENDING_KEYWORDS = listOf(
            "trend", "trending", "populer", "popular", "top", "hits", "terlaris", "unggulan", "hot"
        )
        private val LATEST_KEYWORDS = listOf(
            "latest", "terbaru", "baru", "new", "update", "recent", "rilis", "ongoing", "sekarang"
        )
    }

    enum class HomeFilterChip(val label: String, val isGenre: Boolean = false) {
        SHOWS("Shows"),
        MOVIES("Movies"),
        ANIME("Anime"),
        INDONESIA("Indonesia"),
        HORROR("Horror", isGenre = true),
        COMEDY("Comedy", isGenre = true),
        ROMANCE("Romance", isGenre = true),
        ACTION("Action", isGenre = true),
        DRAMA("Drama", isGenre = true),
        THRILLER("Thriller", isGenre = true),
    }

    private enum class SeedOrigin {
        INDONESIA,
        ANIME,
        KOREAN_ASIAN,
        GENERAL,
    }

    private data class SeedProfile(
        val title: String,
        val url: String,
        val apiName: String,
        val type: TvType?,
        val year: Int?,
        val origin: SeedOrigin,
        val genres: Set<HomeFilterChip>,
        val tags: List<String>,
    )

    private data class IndexedItem(
        val response: SearchResponse,
        val categoryName: String,
        val apiName: String,
        val apiMainUrl: String,
        val apiLang: String,
        val apiTypes: Set<TvType>,
        val isFromSearch: Boolean = false,
        val isFromIndoSearch: Boolean = false,
        val sourcePage: Int = 1,
        val isFromMainPage: Boolean = false,
    )

    fun deleteBookmarks(list: List<SearchResponse>) {
        list.forEach { DataStoreHelper.deleteBookmarkedData(it.id) }
        loadStoredData()
    }

    var repo: APIRepository? = null

    private val _apiName = MutableLiveData<String>()
    val apiName: LiveData<String> = _apiName

    private val _currentAccount = MutableLiveData<DataStoreHelper.Account?>()
    val currentAccount: MutableLiveData<DataStoreHelper.Account?> = _currentAccount

    private val _randomItems = MutableLiveData<List<SearchResponse>?>(null)
    val randomItems: LiveData<List<SearchResponse>?> = _randomItems

    private val _selectedFilters = MutableLiveData<Set<HomeFilterChip>>(emptySet())
    val selectedFilters: LiveData<Set<HomeFilterChip>> = _selectedFilters

    private var currentShuffledList: List<SearchResponse> = listOf()

    private val indexedItemsLock = Any()
    private val multiSourceIndexedItems = mutableListOf<IndexedItem>()
    private val singleSourceIndexedItems = mutableListOf<IndexedItem>()
    private val filterSearchIndexedItems = mutableListOf<IndexedItem>()
    private val indoSeedIndexedItems = mutableListOf<IndexedItem>()
    private val becauseYouWatchedSearchItems = mutableListOf<IndexedItem>()

    @Volatile
    private var resumeWatchingItems: List<DataStoreHelper.ResumeWatchingResult> = emptyList()

    @Volatile
    private var activeSeedProfiles: List<SeedProfile> = emptyList()

    private val _availableWatchStatusTypes =
        MutableLiveData<Pair<Set<WatchType>, Set<WatchType>>>()
    val availableWatchStatusTypes: LiveData<Pair<Set<WatchType>, Set<WatchType>>> =
        _availableWatchStatusTypes
    private val _bookmarks = MutableLiveData<Pair<Boolean, List<SearchResponse>>>()
    val bookmarks: LiveData<Pair<Boolean, List<SearchResponse>>> = _bookmarks

    private val _preview = MutableLiveData<Resource<Pair<Boolean, List<LoadResponse>>>>()
    private val previewResponses = CopyOnWriteArrayList<LoadResponse>()
    private val previewResponsesAdded: MutableSet<String> =
        java.util.Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())

    val preview: LiveData<Resource<Pair<Boolean, List<LoadResponse>>>> = _preview

    fun loadStoredData(preferredWatchStatus: Set<WatchType>?) = viewModelScope.launchSafe {
        loadResumeWatchingAndSeeds()

        val watchStatusIds = withContext(Dispatchers.IO) {
            getAllWatchStateIds()?.map { id ->
                Pair(id, getResultWatchState(id))
            }
        }?.distinctBy { it.first } ?: return@launchSafe

        val length = WatchType.entries.size
        val currentWatchTypes = mutableSetOf<WatchType>()

        for (watch in watchStatusIds) {
            currentWatchTypes.add(watch.second)
            if (currentWatchTypes.size >= length) {
                break
            }
        }

        currentWatchTypes.remove(WatchType.NONE)

        if (currentWatchTypes.size <= 0) {
            DataStoreHelper.homeBookmarkedList = intArrayOf()
            _availableWatchStatusTypes.postValue(setOf<WatchType>() to setOf())
            _bookmarks.postValue(Pair(false, ArrayList()))
            return@launchSafe
        }

        val watchPrefNotNull = preferredWatchStatus ?: EnumSet.of(currentWatchTypes.first())

        DataStoreHelper.homeBookmarkedList = watchPrefNotNull.map { it.internalId }.toIntArray()
        _availableWatchStatusTypes.postValue(
            watchPrefNotNull to currentWatchTypes
        )

        val list = withContext(Dispatchers.IO) {
            watchStatusIds.filter { watchPrefNotNull.contains(it.second) }
                .mapNotNull { getBookmarkedData(it.first) }
                .sortedBy { -it.latestUpdatedTime }
        }
        _bookmarks.postValue(Pair(true, list))
    }

    private suspend fun loadResumeWatchingAndSeeds() {
        val loadedResume = try {
            LibraryViewModel.getResumeWatching().orEmpty()
        } catch (e: Exception) {
            logError(e)
            emptyList()
        }

        val bookmarks = withContext(Dispatchers.IO) {
            getAllBookmarkedData().sortedByDescending { it.latestUpdatedTime }
        }

        val newSeeds = buildSeedProfiles(loadedResume, bookmarks)

        val resumeChanged = resumeWatchingItems != loadedResume
        val seedsChanged = activeSeedProfiles.map { it.url } != newSeeds.map { it.url }
        resumeWatchingItems = loadedResume
        activeSeedProfiles = newSeeds

        if ((resumeChanged || seedsChanged) && expandable.isNotEmpty()) {
            rebuildDisplayedRows()
            if (_selectedFilters.value.isNullOrEmpty() && getActiveIndexedPool().isNotEmpty()) {
                updateDynamicHeroBanner()
            }
        }
    }

    private suspend fun buildSeedProfiles(
        resumeList: List<DataStoreHelper.ResumeWatchingResult>,
        bookmarks: List<DataStoreHelper.BookmarkedData>,
    ): List<SeedProfile> {
        val bookmarkByUrl = bookmarks.associateBy { it.url }
        val rawSeeds = mutableListOf<Triple<SearchResponse, List<String>, String?>>()

        // Prioritize 1-2 most recent watch history items, then fall back to My List if empty
        resumeList.take(2).forEach { r ->
            val bm = bookmarkByUrl[r.url] ?: r.parentId?.let { getBookmarkedData(it) }
            rawSeeds.add(Triple(r, bm?.tags.orEmpty(), bm?.plot))
        }
        if (rawSeeds.isEmpty()) {
            bookmarks.take(2).forEach { bm ->
                rawSeeds.add(Triple(bm, bm.tags.orEmpty(), bm.plot))
            }
        }

        if (rawSeeds.isEmpty()) return emptyList()

        return withContext(Dispatchers.IO) {
            rawSeeds.map { (sr, existingTags, existingPlot) ->
                var tags = existingTags
                var plot = existingPlot
                var resolvedType = sr.type

                val api = getApiFromNameNull(sr.apiName)
                val apiMainUrl = api?.mainUrl ?: ""
                val apiTypes = api?.supportedTypes ?: emptySet()
                val combinedText = "${sr.name} ${sr.url} ${sr.apiName} ${tags.joinToString(" ")} ${plot.orEmpty()}"

                val isAnimeSeed = isAnimeProvider(sr.apiName, apiMainUrl, apiTypes) ||
                    resolvedType == TvType.Anime ||
                    resolvedType == TvType.AnimeMovie ||
                    resolvedType == TvType.OVA ||
                    sr is AnimeSearchResponse ||
                    containsAnyKeyword(combinedText, listOf("anime", "donghua", "isekai", "shounen"))

                val origin = when {
                    isAnimeSeed -> SeedOrigin.ANIME
                    containsAnyKeyword(combinedText, INDO_KEYWORDS) -> SeedOrigin.INDONESIA
                    resolvedType == TvType.AsianDrama ||
                        containsAnyKeyword(combinedText, ASIAN_DRAMA_KEYWORDS) -> SeedOrigin.KOREAN_ASIAN
                    else -> SeedOrigin.GENERAL
                }

                val detectedGenres = mutableSetOf<HomeFilterChip>()
                if (containsAnyKeyword(combinedText, HORROR_KEYWORDS)) detectedGenres.add(HomeFilterChip.HORROR)
                if (containsAnyKeyword(combinedText, COMEDY_KEYWORDS)) detectedGenres.add(HomeFilterChip.COMEDY)
                if (containsAnyKeyword(combinedText, ROMANCE_KEYWORDS)) detectedGenres.add(HomeFilterChip.ROMANCE)
                if (containsAnyKeyword(combinedText, ACTION_KEYWORDS)) detectedGenres.add(HomeFilterChip.ACTION)
                if (containsAnyKeyword(combinedText, DRAMA_KEYWORDS)) detectedGenres.add(HomeFilterChip.DRAMA)
                if (containsAnyKeyword(combinedText, THRILLER_KEYWORDS)) detectedGenres.add(HomeFilterChip.THRILLER)

                SeedProfile(
                    title = sr.name,
                    url = sr.url,
                    apiName = sr.apiName,
                    type = resolvedType,
                    year = responseYear(sr) ?: Regex("\\b((?:19|20)\\d{2})\\b")
                        .find("${sr.name} ${plot.orEmpty()}")?.groupValues?.getOrNull(1)?.toIntOrNull(),
                    origin = origin,
                    genres = detectedGenres,
                    tags = tags.map { it.lowercase() }
                )
            }
        }
    }

    private var onGoingLoad: Job? = null
    private var filterSearchJob: Job? = null
    private var isCurrentlyLoadingName: String? = null
    @Volatile private var allSourcesFetchCompleted = false

    private fun loadAndCancel(api: MainAPI) {
        onGoingLoad?.cancel()
        isCurrentlyLoadingName = api.name
        onGoingLoad = load(api)
    }

    data class LoadingSearchResponse(
        @JsonProperty("name") override val name: String = "Loading...",
        @JsonProperty("url") override val url: String = "loading://",
        @JsonProperty("apiName") override val apiName: String = "",
        @JsonProperty("type") override var type: TvType? = null,
        @JsonProperty("posterUrl") override var posterUrl: String? = null,
        @JsonProperty("posterHeaders") override var posterHeaders: Map<String, String>? = null,
        @JsonProperty("id") override var id: Int? = -1,
        @JsonProperty("quality") override var quality: SearchQuality? = null,
        @JsonProperty("score") override var score: Score? = null
    ) : SearchResponse

    data class LoadResponsePreview(
        override var name: String,
        override var url: String,
        override var apiName: String,
        override var type: TvType,
        override var posterUrl: String?,
        override var posterHeaders: Map<String, String>? = null,
        override var year: Int? = null,
        override var plot: String? = null,
        override var score: Score? = null,
        override var tags: List<String>? = null,
        override var duration: Int? = null,
        override var trailers: MutableList<com.lagradost.cloudstream3.TrailerData> = mutableListOf(),
        override var recommendations: List<SearchResponse>? = null,
        override var actors: List<com.lagradost.cloudstream3.ActorData>? = null,
        override var comingSoon: Boolean = false,
        override var syncData: MutableMap<String, String> = mutableMapOf(),
        override var backgroundPosterUrl: String? = null,
        override var logoUrl: String? = null,
        override var contentRating: String? = null,
        override var uniqueUrl: String = url,
    ) : LoadResponse

    data class ExpandableHomepageList(
        @JsonProperty("list") val list: HomePageList,
        @JsonProperty("currentPage") val currentPage: Int,
        @JsonProperty("hasNext") val hasNext: Boolean,
    )

    private val expandable = ConcurrentHashMap<String, ExpandableHomepageList>()
    private val _page =
        MutableLiveData<Resource<Map<String, ExpandableHomepageList>>>()
    val page: LiveData<Resource<Map<String, ExpandableHomepageList>>> = _page

    val lock: MutableSet<String> = java.util.Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())

    suspend fun expandAndReturn(name: String): ExpandableHomepageList? {
        if (lock.contains(name)) return null
        lock += name

        repo?.apply {
            waitForHomeDelay()

            expandable[name]?.let { current ->
                debugAssert({ !current.hasNext }) {
                    "Expand called when not needed"
                }

                val nextPage = current.currentPage + 1
                val next = getMainPage(nextPage, mainPage.indexOfFirst { it.name == name })
                if (next is Resource.Success) {
                    next.value.filterNotNull().forEach { main ->
                        main.items.forEach { newList ->
                            val key = newList.name
                            expandable[key]?.let { innerCurrent ->
                                val updatedList = innerCurrent.list.copy(
                                    list = (innerCurrent.list.list + newList.list).distinctBy { it.url }
                                )
                                val updated = innerCurrent.copy(
                                    hasNext = main.hasNext,
                                    currentPage = nextPage,
                                    list = updatedList
                                )
                                expandable[key] = updated

                                val currentPopup = _popup.value
                                if (currentPopup != null && currentPopup.first.list.name == key) {
                                    _popup.postValue(updated to currentPopup.second)
                                }
                            } ?: debugWarning {
                                "Expanded an item not in main load named $key, current list is ${expandable.keys}"
                            }
                        }
                    }
                } else {
                    expandable[name] = current.copy(hasNext = false)
                }
            }
            _page.postValue(Resource.Success(expandable))
        }

        lock -= name

        return expandable[name]
    }

    fun expand(name: String) = viewModelScope.launchSafe {
        expandAndReturn(name)
    }

    fun loadMoreHomeScrollResponses() {
        // Hero cards are already populated from SearchResponse metadata. Do not
        // call api.load() while composing Home; that request can block or trip
        // provider rate limits. The complete hero batch is emitted eagerly.
        _preview.postValue(Resource.Success(false to previewResponses.toList()))
    }

    private fun loadCache(apiName: String) {
        val bannerCacheKey = "$apiName/$HOME_BANNER_CACHE"
        val pageCacheKey = "$apiName/$HOME_PAGE_CACHE"

        val hasRealData = expandable.values.any { row ->
            row.list.list.any { !it.url.startsWith("loading://") }
        }
        if (hasRealData && _apiName.value == apiName) return

        val cachedBanner = getKey<List<LoadResponse>>(bannerCacheKey)
        if (!cachedBanner.isNullOrEmpty()) {
            previewResponses.clear()
            previewResponses.addAll(cachedBanner)
            previewResponsesAdded.clear()
            previewResponsesAdded.addAll(cachedBanner.map { it.url })
            _preview.postValue(Resource.Success(true to previewResponses))
        } else {
            _preview.postValue(Resource.Loading())
            previewResponses.clear()
            previewResponsesAdded.clear()
        }

        val cachedPage = getKey<Map<String, ExpandableHomepageList>>(pageCacheKey)
        if (!cachedPage.isNullOrEmpty()) {
            expandable.clear()
            expandable.putAll(cachedPage)
            _page.postValue(Resource.Success(cachedPage))
        } else {
            val genericNames = listOf(
                TOP_10_INTL_TITLE,
                TOP_10_INDO_TITLE,
                "Sedang Tren Sekarang",
                "Film Populer"
            )
            val skeletons = linkedMapOf<String, ExpandableHomepageList>().apply {
                genericNames.forEach { name ->
                    val response = List(6) { i -> LoadingSearchResponse(url = "loading://$name/$i") }
                    put(name, ExpandableHomepageList(HomePageList(name, response), 1, false))
                }
            }
            expandable.clear()
            expandable.putAll(skeletons)
            _page.postValue(Resource.Success(skeletons))
        }
    }

    private fun getInstalledHomeApis(): List<MainAPI> {
        val filtered = context?.filterProviderByPreferredMedia(hasHomePageIsRequired = true)
            ?.takeIf { it.isNotEmpty() }
        val raw = filtered ?: apis.withLock { apis.filter { it.hasMainPage } }
        return raw.filter {
            it.hasMainPage && it.name != allSourcesApi.name && it.name != noneApi.name && it.name != randomApi.name
        }.distinctBy { it.name }
    }

    /**
     * Fetches one provider's native homepage page in a controlled, sequential
     * way. A provider may expose several homepage tabs; those tabs are kept
     * sequential because many scrapers share one Cloudflare-facing client.
     */
    private suspend fun fetchSingleExtensionMainPage(
        api: MainAPI,
        page: Int = 1,
    ): Pair<MainAPI, List<HomePageList>>? {
        val apiRepo = APIRepository(api)
        val indexes = api.mainPage.indices.toList().ifEmpty { listOf<Int?>(null) }
        val collected = mutableListOf<HomePageList>()

        for ((position, rawIndex) in indexes.withIndex()) {
            val index = rawIndex
            if (position > 0 && api.sequentialMainPage) {
                delay(api.sequentialMainPageDelay.coerceAtMost(800L))
            }

            var result: Resource<List<HomePageResponse?>>? = null
            repeat(2) { attempt ->
                if (result is Resource.Success) return@repeat
                try {
                    result = withTimeoutOrNull(HOME_PAGE_FETCH_TIMEOUT_MS) {
                        apiRepo.getMainPage(page, index)
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Throwable) {
                    logError(error)
                    result = null
                }
                if (result !is Resource.Success && attempt == 0) delay(250L)
            }

            if (result is Resource.Success) {
                result?.value.orEmpty().filterNotNull().forEach { response ->
                    collected.addAll(response.items)
                }
            }
        }

        return if (collected.isNotEmpty()) api to collected else null
    }

    private suspend fun fetchIndonesianGeneralSupplement(generalApis: List<MainAPI>): List<IndexedItem> {
        if (generalApis.isEmpty()) return emptyList()
        return withContext(Dispatchers.IO) {
            coroutineScope {
                generalApis.map { api ->
                    async(Dispatchers.IO) {
                        withTimeoutOrNull(SOURCE_FETCH_TIMEOUT_MS) {
                            try {
                                val res = APIRepository(api).search("indonesia", 1)
                                if (res is Resource.Success) {
                                    res.value.items
                                        .filterNot { item ->
                                            item.type == TvType.Anime ||
                                                item.type == TvType.AnimeMovie ||
                                                item.type == TvType.OVA ||
                                                item is AnimeSearchResponse
                                        }
                                        .map { item ->
                                            IndexedItem(
                                                response = item,
                                                categoryName = "Film Indonesia",
                                                apiName = api.name,
                                                apiMainUrl = api.mainUrl,
                                                apiLang = api.lang,
                                                apiTypes = api.supportedTypes,
                                                isFromSearch = true,
                                                isFromIndoSearch = true,
                                            )
                                        }
                                } else emptyList()
                            } catch (_: Throwable) {
                                emptyList()
                            }
                        } ?: emptyList()
                    }
                }.awaitAll().flatten()
            }
        }
    }

    private suspend fun fetchSeedRecommendationsIfNeeded(
        seeds: List<SeedProfile>,
        pool: List<IndexedItem>,
        installedApis: List<MainAPI>
    ) {
        val primarySeed = seeds.firstOrNull() ?: return
        val existingMatches = scoreSeedMatches(primarySeed, pool)
        if (existingMatches.size >= 10) return

        val queries = buildList {
            val topGenre = primarySeed.genres.firstOrNull()?.label?.lowercase()
            when (primarySeed.origin) {
                SeedOrigin.ANIME -> {
                    if (topGenre != null) add("anime $topGenre")
                    add("anime")
                }
                SeedOrigin.INDONESIA -> {
                    if (topGenre != null) add("$topGenre indonesia")
                    add("indonesia")
                }
                SeedOrigin.KOREAN_ASIAN -> {
                    if (topGenre != null) add("drama korea $topGenre")
                    add("drama korea")
                }
                SeedOrigin.GENERAL -> {
                    if (topGenre != null) add(topGenre)
                    primarySeed.tags.firstOrNull()?.let { add(it) }
                }
            }
        }.distinct()

        if (queries.isEmpty()) return

        val candidateApis = when (primarySeed.origin) {
            SeedOrigin.ANIME -> installedApis.filter {
                isAnimeProvider(it.name, it.mainUrl, it.supportedTypes)
            }.ifEmpty { installedApis }
            else -> installedApis.filterNot {
                isAnimeProvider(it.name, it.mainUrl, it.supportedTypes)
            }.ifEmpty { installedApis }
        }

        val fetched = withContext(Dispatchers.IO) {
            coroutineScope {
                candidateApis.take(6).map { api ->
                    async(Dispatchers.IO) {
                        withTimeoutOrNull(SOURCE_FETCH_TIMEOUT_MS) {
                            try {
                                val apiRepo = APIRepository(api)
                                val collected = mutableListOf<IndexedItem>()
                                for (q in queries.take(2)) {
                                    val res = apiRepo.search(q, 1)
                                    if (res is Resource.Success) {
                                        res.value.items.forEach { sr ->
                                            collected.add(
                                                IndexedItem(
                                                    response = sr,
                                                    categoryName = q,
                                                    apiName = api.name,
                                                    apiMainUrl = api.mainUrl,
                                                    apiLang = api.lang,
                                                    apiTypes = api.supportedTypes,
                                                    isFromSearch = true,
                                                    isFromIndoSearch = (primarySeed.origin == SeedOrigin.INDONESIA)
                                                )
                                            )
                                        }
                                        if (collected.isNotEmpty()) break
                                    }
                                }
                                collected
                            } catch (_: Throwable) {
                                emptyList()
                            }
                        } ?: emptyList()
                    }
                }.awaitAll().flatten()
            }
        }

        if (fetched.isNotEmpty()) {
            synchronized(indexedItemsLock) {
                becauseYouWatchedSearchItems.clear()
                becauseYouWatchedSearchItems.addAll(fetched)
            }
            if (_selectedFilters.value.isNullOrEmpty()) {
                rebuildDisplayedRows(saveCache = true)
                updateDynamicHeroBanner()
            }
        }
    }

    private fun loadAllSources(): Job = ioSafe {
        allSourcesFetchCompleted = false
        repo = null
        _apiName.postValue(allSourcesApi.name)
        _randomItems.postValue(listOf())

        loadCache(allSourcesApi.name)
        cachedHomeStates[allSourcesApi.name]?.let { cached ->
            expandable.clear()
            expandable.putAll(cached)
            _page.postValue(Resource.Success(cached))
        }
        synchronized(indexedItemsLock) {
            multiSourceIndexedItems.clear()
            indoSeedIndexedItems.clear()
            becauseYouWatchedSearchItems.clear()
        }
        loadResumeWatchingAndSeeds()

        val targetApis = getInstalledHomeApis()
        if (targetApis.isEmpty()) {
            if (!PluginManager.loadedOnlinePlugins && !PluginManager.isSafeMode()) {
                isCurrentlyLoadingName = null
                return@ioSafe
            }
            if (resumeWatchingItems.isNotEmpty()) {
                rebuildDisplayedRows()
            } else if (expandable.values.all { row -> row.list.list.all { it.url.startsWith("loading://") } }) {
                _page.postValue(Resource.Success(emptyMap()))
                _preview.postValue(Resource.Failure(false, "Belum ada ekstensi sumber terpasang"))
            }
            isCurrentlyLoadingName = null
            return@ioSafe
        }

        val rawFallback = CopyOnWriteArrayList<Pair<MainAPI, List<HomePageList>>>()
        val publishLock = Any()

        fun publishFetched(api: MainAPI, lists: List<HomePageList>, page: Int) {
            if (lists.isEmpty()) return
            rawFallback.add(api to lists)

            val indexed = lists.flatMap { homeList ->
                homeList.list.map { item ->
                    IndexedItem(
                        response = item,
                        categoryName = homeList.name,
                        apiName = api.name,
                        apiMainUrl = api.mainUrl,
                        apiLang = api.lang,
                        apiTypes = api.supportedTypes,
                        sourcePage = page,
                        isFromMainPage = true
                    )
                }
            }
            if (indexed.isEmpty()) return

            synchronized(publishLock) {
                synchronized(indexedItemsLock) {
                    multiSourceIndexedItems.addAll(indexed)
                }
                try {
                    rebuildDisplayedRows(saveCache = true)
                    updateDynamicHeroBanner()
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Throwable) {
                    logError(error)
                }
                if (!hasRenderableHomeRows()) {
                    emitHardHomeFallback(rawFallback.toList())
                }
                cachedHomeStates[allSourcesApi.name] = LinkedHashMap(expandable)
            }
        }

        try {
            // First paint: at most three providers at once. Each completed
            // provider is published immediately, so one slow extension cannot
            // keep the whole Home screen in its skeleton state.
            val firstPageSemaphore = Semaphore(3)
            withContext(Dispatchers.IO) {
                coroutineScope {
                    targetApis.map { api ->
                        launch(Dispatchers.IO) {
                            firstPageSemaphore.acquire()
                            try {
                                fetchSingleExtensionMainPage(api, 1)?.let { (source, lists) ->
                                    publishFetched(source, lists, 1)
                                }
                            } catch (error: CancellationException) {
                                throw error
                            } catch (error: Throwable) {
                                logError(error)
                            } finally {
                                firstPageSemaphore.release()
                            }
                        }
                    }.forEach { it.join() }
                }
            }

            val seedsSnapshot = activeSeedProfiles
            if (seedsSnapshot.isNotEmpty()) {
                viewModelScope.launchSafe {
                    fetchSeedRecommendationsIfNeeded(
                        seedsSnapshot,
                        getCombinedAllSourcesPool(),
                        targetApis
                    )
                }
            }

            if (!hasRenderableHomeRows()) {
                if (rawFallback.isNotEmpty()) {
                    emitHardHomeFallback(rawFallback.toList())
                } else if (resumeWatchingItems.isNotEmpty()) {
                    rebuildDisplayedRows()
                } else {
                    _page.postValue(Resource.Success(emptyMap()))
                    _preview.postValue(Resource.Failure(false, "Tidak ada respons dari sumber terpasang"))
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            logError(error)
            if (rawFallback.isNotEmpty()) {
                emitHardHomeFallback(rawFallback.toList())
            } else if (!hasRenderableHomeRows()) {
                _page.postValue(Resource.Success(emptyMap()))
                _preview.postValue(Resource.Failure(false, "Beranda sementara tidak tersedia"))
            }
        }
        finally {
            allSourcesFetchCompleted = true
            updateDynamicHeroBanner()
            cachedHomeStates[allSourcesApi.name] = LinkedHashMap(expandable)
        }
        isCurrentlyLoadingName = null
    }

    private fun hasRenderableHomeRows(): Boolean = expandable.values.any { row ->
        row.list.list.any { !it.url.startsWith("loading://") }
    }

    /** Keeps Home useful when ranking metadata is incomplete or a scraper is degraded. */
    private fun emitHardHomeFallback(raw: List<Pair<MainAPI, List<HomePageList>>>) {
        val fallbackRows = LinkedHashMap<String, ExpandableHomepageList>()
        val fallbackItems = raw.flatMap { (_, lists) -> lists.flatMap { it.list } }
            .distinctBy { it.url }
        raw.flatMap { it.second }.forEach { list ->
            if (list.list.isNotEmpty() && !fallbackRows.containsKey(list.name)) {
                fallbackRows[list.name] = ExpandableHomepageList(list, 1, false)
            }
        }
        if (fallbackRows.isNotEmpty()) {
            expandable.clear()
            expandable.putAll(fallbackRows)
            _page.postValue(Resource.Success(fallbackRows))
        }

        val heroItems = fallbackItems.filter { !it.posterUrl.isNullOrBlank() }.take(5)
        if (heroItems.isNotEmpty()) {
            _randomItems.postValue(heroItems)
            _preview.postValue(Resource.Success(false to heroItems.map {
                LoadResponsePreview(
                    name = it.name,
                    url = it.url,
                    apiName = it.apiName,
                    type = it.type ?: TvType.Others,
                    posterUrl = it.posterUrl,
                    posterHeaders = it.posterHeaders,
                    score = it.score
                )
            }))
        }
    }

    private fun normalizeTitle(name: String): String {
        return name.lowercase()
            .replace(Regex("\\b(19|20)\\d{2}\\b"), " ")
            .replace(Regex("\\b(2160p|1080p|720p|480p|web[- ]?dl|webrip|bluray|hdtv|camrip|uncut|season\\s*\\d+|complete)\\b"), " ")
            .replace(Regex("[^a-z0-9]"), "")
    }

    private fun responseYear(response: SearchResponse): Int? = when (response) {
        is MovieSearchResponse -> response.year
        is TvSeriesSearchResponse -> response.year
        is AnimeSearchResponse -> response.year
        else -> null
    }

    private fun inferredYear(item: IndexedItem): Int? {
        responseYear(item.response)?.let { return it }
        val text = "${item.response.name} ${item.categoryName} ${item.response.url}"
        Regex("\\b((?:19|20)\\d{2})\\b").find(text)?.groupValues?.getOrNull(1)
            ?.toIntOrNull()?.let { return it }
        // Missing years remain unknown; ranking gives them a conservative boost.
        return null
    }

    private fun normalizedKey(item: IndexedItem): String =
        normalizeTitle(item.response.name).ifEmpty { item.response.url.lowercase() }

    private fun isAnimeType(response: SearchResponse): Boolean =
        response.type == TvType.Anime || response.type == TvType.AnimeMovie || response.type == TvType.OVA ||
            response is AnimeSearchResponse

    private fun interleaveByApi(items: List<IndexedItem>): List<IndexedItem> {
        if (items.isEmpty()) return emptyList()
        val buckets = items.groupBy { it.apiName }.values.map { it.toMutableList() }
        val result = ArrayList<IndexedItem>(items.size)
        val seenKeys = HashSet<String>()
        var added = true
        while (added) {
            added = false
            for (bucket in buckets) {
                while (bucket.isNotEmpty()) {
                    val next = bucket.removeAt(0)
                    val key = "${normalizeTitle(next.response.name)}|${next.response.apiName}"
                    if (seenKeys.add(key)) {
                        result.add(next)
                        added = true
                        break
                    }
                }
            }
        }
        return result
    }

    private fun deduplicateResponses(items: List<IndexedItem>, limit: Int = 24): List<SearchResponse> {
        val completionByProvider = resumeWatchingItems.groupingBy { it.apiName }.eachCount()
        val plotByUrl = getAllBookmarkedData().associate { it.url to it.plot.orEmpty().length }
        val bestByTitle = items.groupBy { normalizeTitle(it.response.name).ifEmpty { it.response.url } }
            .mapValues { (_, candidates) ->
                candidates.maxWithOrNull(compareBy<IndexedItem> {
                    if (!it.response.posterUrl.isNullOrBlank()) 3 else 0
                }.thenBy {
                    val poster = it.response.posterUrl.orEmpty()
                    if (poster.startsWith("http", ignoreCase = true)) 2 else 0
                }.thenBy { it.response.score?.toFloat(10) ?: 0f }
                    .thenBy { plotByUrl[it.response.url] ?: 0 }
                    .thenBy { completionByProvider[it.apiName] ?: 0 }) ?: candidates.first()
            }
        return bestByTitle.values
            .take(limit)
            .map { it.response }
    }

    private fun completedHistoryKeys(): Set<String> {
        val keys = resumeWatchingItems.mapNotNullTo(mutableSetOf()) { resume ->
            val progress = resume.watchPos?.let { pos ->
                if (pos.duration > 0) pos.position.toDouble() / pos.duration else 0.0
            } ?: 0.0
            if (progress > .90) normalizeTitle(resume.name) else null
        }
        getAllBookmarkedData().forEach { bookmarked ->
            if (bookmarked.id != null && getResultWatchState(bookmarked.id!!) == WatchType.COMPLETED) {
                keys += normalizeTitle(bookmarked.name)
            }
        }
        return keys
    }

    private fun effectiveYear(item: IndexedItem): Int = inferredYear(item) ?: 2022

    private fun isHomeEligible(item: IndexedItem, completed: Set<String>, minimumYear: Int = 2000): Boolean {
        if (normalizedKey(item) in completed) return false
        return effectiveYear(item) >= minimumYear
    }

    private fun genreTokens(item: IndexedItem): Set<String> {
        val text = "${item.categoryName} ${item.response.name} ${item.response.url}".lowercase()
        return buildSet {
            if (containsAnyKeyword(text, HORROR_KEYWORDS)) add("horror")
            if (containsAnyKeyword(text, COMEDY_KEYWORDS)) add("comedy")
            if (containsAnyKeyword(text, ROMANCE_KEYWORDS)) add("romance")
            if (containsAnyKeyword(text, ACTION_KEYWORDS)) add("action")
            if (containsAnyKeyword(text, DRAMA_KEYWORDS)) add("drama")
            if (containsAnyKeyword(text, THRILLER_KEYWORDS)) add("thriller")
            if (containsAnyKeyword(text, SCIFI_FANTASY_KEYWORDS)) add("fantasy")
            if (item.response.type == TvType.AsianDrama) add("asian")
        }
    }

    private fun bayesianRating(
        item: IndexedItem,
        pool: List<IndexedItem>,
        bookmarkedKeys: Set<String> = getAllBookmarkedData().mapTo(mutableSetOf()) { normalizeTitle(it.name) },
        providerCountMap: Map<String, Int> = pool.groupBy { normalizedKey(it) }
            .mapValues { (_, values) -> values.map { it.apiName }.distinct().size },
    ): Float {
        val rawRating = item.response.score?.toFloat(10)?.takeIf { it > 0f } ?: 6.5f
        val key = normalizedKey(item)
        val providerCount = providerCountMap[key] ?: 1
        val metadataComplete = key in bookmarkedKeys
        val effectiveVotes = 5.0 +
            (if (item.isFromMainPage || containsAnyKeyword(item.categoryName, TRENDING_KEYWORDS)) 10.0 else 0.0) +
            (if (metadataComplete) 8.0 else 0.0) +
            (if (providerCount > 1) 12.0 else 0.0)
        return ((effectiveVotes / (effectiveVotes + 40.0)) * rawRating +
            (40.0 / (effectiveVotes + 40.0)) * 6.5).toFloat()
    }

    private fun recencyBoost(year: Int?): Float = when (year) {
        null -> .95f
        in 2025..2026 -> 1.35f
        in 2023..2024 -> 1.15f
        in 2010..2022 -> 1.0f
        in 2000..2009 -> 0.85f
        else -> 0f
    }

    private fun rankingScore(item: IndexedItem, pool: List<IndexedItem>): Float {
        val year = inferredYear(item)
        if (year != null && year < 2000) return 0f
        return bayesianRating(item, pool) * recencyBoost(year)
    }

    private fun ranked(items: List<IndexedItem>, pool: List<IndexedItem>): List<IndexedItem> =
        items.sortedByDescending { rankingScore(it, pool) }

    private fun containsAnyKeyword(text: String, keywords: List<String>): Boolean {
        val lower = text.lowercase()
        return keywords.any { lower.contains(it) }
    }

    private fun isAnimeProvider(apiName: String, apiMainUrl: String, apiTypes: Set<TvType>): Boolean {
        val combined = "$apiName $apiMainUrl".lowercase()
        if (ANIME_PROVIDER_HINTS.any { combined.contains(it) }) return true
        if (apiTypes.isNotEmpty() && apiTypes.all {
                it == TvType.Anime || it == TvType.AnimeMovie || it == TvType.OVA
            }
        ) {
            return true
        }
        return false
    }

    private fun isAnimeItem(item: IndexedItem): Boolean {
        if (isAnimeProvider(item.apiName, item.apiMainUrl, item.apiTypes)) return true
        val type = item.response.type
        if (type == TvType.Anime || type == TvType.AnimeMovie || type == TvType.OVA) return true
        if (item.response is AnimeSearchResponse) return true
        val catLower = item.categoryName.lowercase()
        return catLower.contains("anime") || catLower.contains("donghua") || catLower.contains("ova")
    }

    /**
     * Strict Indonesian movie/series check:
     * NEVER classifies based on `api.lang == "id"`, and ALWAYS excludes Anime/Sub Ep items.
     */
    private fun isIndonesianFilmItem(item: IndexedItem): Boolean {
        if (isAnimeItem(item)) return false
        if (item.isFromIndoSearch) return true
        val catLower = item.categoryName.lowercase()
        if (catLower.contains("indonesia") ||
            catLower.contains("indo") ||
            catLower.contains("lokal") ||
            catLower.contains("sinetron") ||
            catLower.contains("ftv") ||
            catLower.contains("sinema")
        ) {
            return true
        }
        val titleAndUrl = "${item.response.name} ${item.response.url}"
        return containsAnyKeyword(titleAndUrl, INDO_KEYWORDS)
    }

    private fun isMovieItem(item: IndexedItem): Boolean {
        val type = item.response.type
        if (type == TvType.Movie || type == TvType.AnimeMovie) return true
        if (type == TvType.TvSeries || type == TvType.AsianDrama || type == TvType.Anime || type == TvType.OVA) return false
        val cat = item.categoryName.lowercase()
        return cat.contains("movie") || cat.contains("film") || cat.contains("box office") || cat.contains("cinema")
    }

    private fun isShowItem(item: IndexedItem): Boolean {
        val type = item.response.type
        if (type == TvType.TvSeries || type == TvType.AsianDrama || type == TvType.Documentary ||
            type == TvType.Cartoon || type == TvType.OVA
        ) return true
        if (type == TvType.Movie || type == TvType.AnimeMovie) return false
        val cat = item.categoryName.lowercase()
        return cat.contains("series") || cat.contains("serial") || cat.contains("drama") ||
            cat.contains("tv") || cat.contains("episode") || cat.contains("show")
    }

    private fun matchesGenre(item: IndexedItem, keywords: List<String>): Boolean {
        val text = "${item.categoryName} ${item.response.name} ${item.response.url}"
        return containsAnyKeyword(text, keywords)
    }

    private fun matchesFilter(item: IndexedItem, chip: HomeFilterChip): Boolean {
        return when (chip) {
            HomeFilterChip.SHOWS -> isShowItem(item)
            HomeFilterChip.MOVIES -> isMovieItem(item)
            HomeFilterChip.ANIME -> isAnimeItem(item)
            HomeFilterChip.INDONESIA -> isIndonesianFilmItem(item)
            HomeFilterChip.HORROR -> matchesGenre(item, HORROR_KEYWORDS)
            HomeFilterChip.COMEDY -> matchesGenre(item, COMEDY_KEYWORDS)
            HomeFilterChip.ROMANCE -> matchesGenre(item, ROMANCE_KEYWORDS)
            HomeFilterChip.ACTION -> matchesGenre(item, ACTION_KEYWORDS)
            HomeFilterChip.DRAMA -> matchesGenre(item, DRAMA_KEYWORDS) || item.response.type == TvType.AsianDrama
            HomeFilterChip.THRILLER -> matchesGenre(item, THRILLER_KEYWORDS)
        }
    }

    private fun buildTop10International(pool: List<IndexedItem>): List<SearchResponse> {
        val completed = completedHistoryKeys()
        val dated = pool.filter { isHomeEligible(it, completed) && !isAnimeItem(it) && !isIndonesianFilmItem(it) && (inferredYear(it) ?: 0) >= 2024 }
        val candidates = dated.ifEmpty { pool.filter { isHomeEligible(it, completed) && !isAnimeItem(it) && !isIndonesianFilmItem(it) && (inferredYear(it) ?: 0) >= 2023 } }
        return deduplicateResponses(ranked(candidates, pool), limit = 10)
    }

    private fun buildTop10Indonesian(pool: List<IndexedItem>): List<SearchResponse> {
        val completed = completedHistoryKeys()
        val dated = pool.filter { isHomeEligible(it, completed) && !isAnimeItem(it) && isIndonesianFilmItem(it) && (inferredYear(it) ?: 0) >= 2024 }
        val candidates = dated.ifEmpty { pool.filter { isHomeEligible(it, completed) && !isAnimeItem(it) && isIndonesianFilmItem(it) && (inferredYear(it) ?: 0) >= 2023 } }
        return deduplicateResponses(ranked(candidates, pool), limit = 10)
    }

    private fun scoreSeedMatches(seed: SeedProfile, pool: List<IndexedItem>): List<IndexedItem> {
        val seedNorm = normalizeTitle(seed.title)
        val seedGenres = seed.genres.mapTo(mutableSetOf()) { it.label.lowercase() } + seed.tags.toSet()
        val seedApiLang = getApiFromNameNull(seed.apiName)?.lang
        val strict = pool.mapNotNull { item ->
            val itemNorm = normalizeTitle(item.response.name)
            if (itemNorm.isNotEmpty() && itemNorm == seedNorm) return@mapNotNull null

            val itemIsAnime = isAnimeItem(item)
            // Strict isolation: Anime seeds only get Anime; non-anime seeds never get Anime
            if (seed.origin == SeedOrigin.ANIME && !itemIsAnime) return@mapNotNull null
            if (seed.origin != SeedOrigin.ANIME && itemIsAnime) return@mapNotNull null

            val candidateGenres = genreTokens(item) + item.categoryName.lowercase()
                .split(Regex("[^a-z]+"))
                .filter { it.length >= 4 }
            val intersection = seedGenres.intersect(candidateGenres.toSet())
            val union = seedGenres.union(candidateGenres.toSet())
            val jaccard = if (union.isEmpty()) 0f else intersection.size.toFloat() / union.size
            val typeMatch = when {
                seed.type == null -> .4f
                seed.type == item.response.type -> 1f
                isMovieItem(item) == (seed.type == TvType.Movie || seed.type == TvType.AnimeMovie) -> .65f
                else -> .4f
            }
            val regionMatch = if (seedApiLang != null && seedApiLang == item.apiLang) 1f else .3f
            val candidateYear = effectiveYear(item)
            if (seed.year != null && seed.year >= 2010 && candidateYear < 2014) return@mapNotNull null
            if (seed.year != null && seedGenres.isNotEmpty() && intersection.isEmpty()) return@mapNotNull null
            val era = seed.year?.let { 1f / (1f + kotlin.math.abs(it - candidateYear) * .15f) } ?: .5f
            val quality = (bayesianRating(item, pool) / 10f) +
                if (candidateYear in 2024..2026) .15f else 0f
            val similarity = jaccard * .40f + typeMatch * .15f + regionMatch * .15f +
                era * .15f + quality * .15f
            if (similarity < .25f) return@mapNotNull null
            item to similarity
        }
        if (strict.isNotEmpty()) return strict.sortedByDescending { it.second }.map { it.first }

        // Sparse providers get a conservative fallback using region, type and
        // nearest modern year rather than unrelated genre matches.
        return pool.map { item ->
            val type = if (seed.type != null && seed.type == item.response.type) .15f else 0f
            val region = if (seedApiLang != null && seedApiLang == item.apiLang) .15f else 0f
            val year = seed.year?.let { 1f / (1f + kotlin.math.abs(it - effectiveYear(item)) * .15f) } ?: 0f
            item to (type + region + year + rankingScore(item, pool) / 100f)
        }.sortedByDescending { it.second }.map { it.first }
    }

    private fun buildBecauseYouWatchedRows(pool: List<IndexedItem>): List<Pair<String, List<SearchResponse>>> {
        if (activeSeedProfiles.isEmpty() || pool.isEmpty()) return emptyList()
        val rows = mutableListOf<Pair<String, List<SearchResponse>>>()
        for (seed in activeSeedProfiles.take(2)) {
            val matched = scoreSeedMatches(seed, pool)
            val deduped = deduplicateResponses(interleaveByApi(matched.take(40)) + matched, limit = 15)
            if (deduped.size >= 4) {
                rows.add("Karena kamu menonton ${seed.title}" to deduped)
                if (rows.size >= 1) break // Keep Home clean with the strongest primary seed row
            }
        }
        return rows
    }

    private fun profileAffinity(item: IndexedItem, bookmarks: Set<String>): Int {
        val matchingResume = resumeWatchingItems.firstOrNull {
            normalizeTitle(it.name) == normalizeTitle(item.response.name)
        }
        var score = 0
        if (matchingResume != null) {
            val progress = matchingResume.watchPos?.let { pos ->
                if (pos.duration > 0) pos.position.toDouble() / pos.duration else 0.0
            } ?: 0.0
            score += when {
                progress > .70 -> 5
                progress < .10 -> -3
                else -> 2
            }
            // ResumeWatching is ordered newest-first by the library.
            if (resumeWatchingItems.indexOf(matchingResume) < 3) score += 2
        }
        if (bookmarks.contains(item.response.url)) score += 4
        return score
    }

    private fun buildCombinedHomepageRows(pool: List<IndexedItem>): LinkedHashMap<String, ExpandableHomepageList> {
        val orderedMap = LinkedHashMap<String, ExpandableHomepageList>()
        val seenNormalizedKeys = mutableSetOf<String>()

        fun addRow(title: String, items: List<SearchResponse>) {
            val uniqueItems = items.filter { response ->
                val key = normalizeTitle(response.name).ifEmpty { response.url.lowercase() }
                key.isNotBlank() && seenNormalizedKeys.add(key)
            }
            if (uniqueItems.isNotEmpty() && !orderedMap.containsKey(title)) {
                orderedMap[title] = ExpandableHomepageList(
                    HomePageList(title, uniqueItems, isHorizontalImages = false),
                    currentPage = 1,
                    hasNext = false
                )
            }
        }

        // Put general film discovery first so Anime/Donghua lanes never lead Home.
        val completed = completedHistoryKeys()
        if (pool.isEmpty()) {
            val resumeOnly = resumeWatchingItems.filter { resume ->
                val progress = resume.watchPos?.let { pos ->
                    if (pos.duration > 0) pos.position.toDouble() / pos.duration else 0.0
                } ?: 0.0
                progress >= .05 && progress <= .90 && normalizeTitle(resume.name) !in completed
            }
            if (resumeOnly.isNotEmpty()) addRow(RESUME_WATCHING_TITLE, resumeOnly)
            return orderedMap
        }

        val eligiblePool = pool.filter { isHomeEligible(it, completed) }
        val interleaved = interleaveByApi(eligiblePool)
        addRow("Film Populer", deduplicateResponses(
            ranked(interleaved.filter { !isAnimeItem(it) && isMovieItem(it) }, eligiblePool),
            limit = 12
        ))

        // Continue watching follows the first general film lane.
        val resumeForHome = resumeWatchingItems.filter { resume ->
            val progress = resume.watchPos?.let { pos ->
                if (pos.duration > 0) pos.position.toDouble() / pos.duration else 0.0
            } ?: 0.0
            progress >= .05 && progress <= .90 && normalizeTitle(resume.name) !in completed
        }
        if (resumeForHome.isNotEmpty()) {
            addRow(RESUME_WATCHING_TITLE, resumeForHome)
        }

        // The two ranked Top 10 rows reserve their titles before personalized
        // rows, preventing cross-row duplicates.
        addRow(TOP_10_INTL_TITLE, buildTop10International(eligiblePool))
        addRow(TOP_10_INDO_TITLE, buildTop10Indonesian(eligiblePool))

        val bookmarkedUrls = getAllBookmarkedData().map { it.url }.toSet()
        val generalPool = interleaved.filterNot { isAnimeItem(it) }
        val affinitySorted = generalPool.sortedWith(
            compareByDescending<IndexedItem> { profileAffinity(it, bookmarkedUrls) }
                .thenByDescending { rankingScore(it, eligiblePool) }
        )

        // The personalized 80% lane: affinity, completion and My List signals
        // are applied before the generic catalogue lanes.
        addRow("Pilihan Terbaik Untukmu", deduplicateResponses(affinitySorted, limit = 10))

        // Do not let an Anime seed row lead Home while general titles are still
        // arriving from other sources. Keep it after general recommendations.
        if (generalPool.isNotEmpty() || allSourcesFetchCompleted) {
            buildBecauseYouWatchedRows(eligiblePool).forEach { (title, items) ->
                addRow(title, items)
            }
        }

        val themeRows = listOf(
            "Detektif & Investigasi" to listOf("detektif", "detective", "investigasi", "investigation"),
            "Kriminal & Kejahatan" to listOf("kriminal", "crime", "criminal", "mafia"),
            "Cinta & Romansa" to ROMANCE_KEYWORDS,
            "Keluarga & Kehidupan" to listOf("keluarga", "family", "kehidupan", "friendship"),
            "Aksi & Petualangan" to (ACTION_KEYWORDS + SCIFI_FANTASY_KEYWORDS)
        )
        themeRows.forEach { (title, keywords) ->
            val matches = interleaved.filter { !isAnimeItem(it) && matchesGenre(it, keywords) }
            addRow(title, deduplicateResponses(matches.sortedByDescending { profileAffinity(it, bookmarkedUrls) }, 20))
        }

        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        if (hour >= 21 || hour < 3) {
            addRow("Horor & Misteri Malam Ini", deduplicateResponses(
                interleaved.filter { !isAnimeItem(it) && matchesGenre(it, HORROR_KEYWORDS + THRILLER_KEYWORDS) }, 20
            ))
        }

        // The remaining 20% is deliberately cross-genre and rating-gated.
        addRow("Coba Sesuatu yang Baru", deduplicateResponses(
            ranked(interleaved.filter { bayesianRating(it, eligiblePool) >= 8.0f }, eligiblePool), 20
        ))

        // Minimal 10 baris kategori gabungan yang bervariasi
        val categorySpecs = listOf<Pair<String, (IndexedItem) -> Boolean>>(
            "Sedang Tren Sekarang" to {
                !isAnimeItem(it) && containsAnyKeyword(it.categoryName, TRENDING_KEYWORDS)
            },
            "Film Populer" to { !isAnimeItem(it) && isMovieItem(it) },
            "Serial TV & Series Unggulan" to { !isAnimeItem(it) && isShowItem(it) },
            "Film & Serial Indonesia" to { isIndonesianFilmItem(it) },
            "Anime & Donghua Pilihan" to { isAnimeItem(it) },
            "Drama Korea & Asia" to {
                !isAnimeItem(it) && (
                    it.response.type == TvType.AsianDrama ||
                        containsAnyKeyword("${it.apiName} ${it.categoryName}", ASIAN_DRAMA_KEYWORDS)
                    )
            },
            "Aksi & Laga" to { !isAnimeItem(it) && matchesGenre(it, ACTION_KEYWORDS) },
            "Horor & Misteri" to { !isAnimeItem(it) && matchesGenre(it, HORROR_KEYWORDS) },
            "Komedi & Romansa" to {
                !isAnimeItem(it) && (matchesGenre(it, COMEDY_KEYWORDS) || matchesGenre(it, ROMANCE_KEYWORDS))
            },
            "Sci-Fi, Fantasi & Thriller" to {
                !isAnimeItem(it) && (matchesGenre(it, THRILLER_KEYWORDS) || matchesGenre(it, SCIFI_FANTASY_KEYWORDS))
            },
            "Rekomendasi Rating Tertinggi" to {
                !isAnimeItem(it) && (it.response.score?.toFloat(10) ?: 0f) >= 7.0f
            },
            "Baru Dirilis & Update Terbaru" to {
                !isAnimeItem(it) && containsAnyKeyword(it.categoryName, LATEST_KEYWORDS)
            },
        )

        var categoryRowCount = 0
        for ((title, predicate) in categorySpecs) {
            val matched = if (title == "Rekomendasi Rating Tertinggi") {
                ranked(interleaved.filter(predicate), eligiblePool)
            } else {
                ranked(interleaved.filter(predicate), eligiblePool)
            }
            val list = deduplicateResponses(matched, limit = 24)
            if (list.isNotEmpty()) {
                addRow(title, list)
                categoryRowCount++
            }
        }

        // Tambah kategori mentah dari sumber non-anime bila masih perlu variasi
        val groupedByCategory = eligiblePool.filterNot { isAnimeItem(it) }.groupBy { it.categoryName.trim() }
        for ((catName, items) in groupedByCategory) {
            if (catName.isBlank() || orderedMap.containsKey(catName)) continue
            val deduped = deduplicateResponses(interleaveByApi(items), limit = 20)
            if (deduped.size >= 4) {
                addRow(catName, deduped)
                categoryRowCount++
                if (categoryRowCount >= 16) break
            }
        }

        // Pastikan selalu tersedia minimal 10 baris kategori gabungan jika item mencukupi
        val nonAnimeInterleaved = interleaved.filterNot { isAnimeItem(it) }.ifEmpty { interleaved }
        if (categoryRowCount < MIN_COMBINED_CATEGORY_ROWS && nonAnimeInterleaved.isNotEmpty()) {
            val fillerNames = listOf(
                "Pilihan Editor",
                "Tontonan Akhir Pekan",
                "Koleksi Populer",
                "Maraton Akhir Pekan",
                "Rekomendasi Untukmu",
                "Tayangan Unggulan",
                "Favorit Penonton",
                "Sorotan Minggu Ini",
                "Jelajahi Lebih Banyak",
                "Pilihan Reflix",
                "Film Modern Pilihan",
                "Serial Terbaru",
                "Koleksi Rating Tinggi",
                "Pilihan Malam Ini",
                "Eksplorasi Genre"
            )
            val chunkSize = maxOf(6, minOf(18, nonAnimeInterleaved.size / 3))
            var offset = 0
            for (filler in fillerNames) {
                if (categoryRowCount >= MIN_COMBINED_CATEGORY_ROWS) break
                val rotated = nonAnimeInterleaved.drop(offset) + nonAnimeInterleaved.take(offset)
                val items = deduplicateResponses(rotated, limit = chunkSize)
                if (items.isNotEmpty() && !orderedMap.containsKey(filler)) {
                    addRow(filler, items)
                    categoryRowCount++
                    offset = (offset + maxOf(1, chunkSize / 2)) % nonAnimeInterleaved.size
                }
            }
        }

        return orderedMap
    }

    private fun getFilteredCandidates(
        activeFilters: Set<HomeFilterChip>,
        pool: List<IndexedItem>
    ): List<IndexedItem> {
        val completed = completedHistoryKeys()
        val eligiblePool = pool.filter { isHomeEligible(it, completed) }
        val excludeAnime = activeFilters.contains(HomeFilterChip.INDONESIA) &&
            !activeFilters.contains(HomeFilterChip.ANIME)
        val safePool = if (excludeAnime) eligiblePool.filterNot { isAnimeItem(it) } else eligiblePool

        val strictMatches = safePool.filter { item ->
            activeFilters.all { chip -> matchesFilter(item, chip) }
        }
        val searchBoostMatches = safePool.filter { item ->
            if (!item.isFromSearch) return@filter false
            if (activeFilters.contains(HomeFilterChip.ANIME) && !isAnimeItem(item)) return@filter false
            if (activeFilters.contains(HomeFilterChip.INDONESIA) && !isIndonesianFilmItem(item)) return@filter false
            activeFilters.any { chip -> matchesFilter(item, chip) || chip.isGenre }
        }
        return interleaveByApi((strictMatches + searchBoostMatches).distinctBy { it.response.url })
    }

    private fun buildFilteredRows(
        activeFilters: Set<HomeFilterChip>,
        pool: List<IndexedItem>
    ): LinkedHashMap<String, ExpandableHomepageList> {
        val orderedMap = LinkedHashMap<String, ExpandableHomepageList>()
        val filterTitle = activeFilters.joinToString(" + ") { it.label }

        val combinedStrict = getFilteredCandidates(activeFilters, pool)

        val primaryResponses = deduplicateResponses(combinedStrict, limit = 30)
        if (primaryResponses.isNotEmpty()) {
            orderedMap["Hasil Filter: $filterTitle"] = ExpandableHomepageList(
                HomePageList("Hasil Filter: $filterTitle", primaryResponses, isHorizontalImages = false),
                currentPage = 1,
                hasNext = false
            )
        }

        if (!activeFilters.contains(HomeFilterChip.SHOWS)) {
            val moviesOnly = deduplicateResponses(combinedStrict.filter { isMovieItem(it) }, limit = 24)
            if (moviesOnly.isNotEmpty()) {
                orderedMap["Film $filterTitle"] = ExpandableHomepageList(
                    HomePageList("Film $filterTitle", moviesOnly, isHorizontalImages = false),
                    currentPage = 1,
                    hasNext = false
                )
            }
        }

        if (!activeFilters.contains(HomeFilterChip.MOVIES)) {
            val showsOnly = deduplicateResponses(combinedStrict.filter { isShowItem(it) }, limit = 24)
            if (showsOnly.isNotEmpty()) {
                orderedMap["Serial & Series $filterTitle"] = ExpandableHomepageList(
                    HomePageList("Serial & Series $filterTitle", showsOnly, isHorizontalImages = false),
                    currentPage = 1,
                    hasNext = false
                )
            }
        }

        // Breakdown per sumber ekstensi (sudah otomatis bebas ekstensi Anime saat filter Indonesia)
        combinedStrict.groupBy { it.apiName }.forEach { (sourceName, items) ->
            val deduped = deduplicateResponses(items, limit = 20)
            if (deduped.size >= 3) {
                val rowTitle = "$filterTitle • $sourceName"
                orderedMap[rowTitle] = ExpandableHomepageList(
                    HomePageList(rowTitle, deduped, isHorizontalImages = false),
                    currentPage = 1,
                    hasNext = false
                )
            }
        }

        if (primaryResponses.size < 6 && activeFilters.size > 1) {
            val excludeAnime = activeFilters.contains(HomeFilterChip.INDONESIA) &&
                !activeFilters.contains(HomeFilterChip.ANIME)
            val safePool = if (excludeAnime) pool.filterNot { isAnimeItem(it) } else pool
            val partialMatches = safePool.filter { item ->
                activeFilters.any { chip -> matchesFilter(item, chip) }
            }
            val partialList = deduplicateResponses(interleaveByApi(partialMatches), limit = 24)
            if (partialList.isNotEmpty()) {
                orderedMap["Rekomendasi Terkait ($filterTitle)"] = ExpandableHomepageList(
                    HomePageList("Rekomendasi Terkait ($filterTitle)", partialList, isHorizontalImages = false),
                    currentPage = 1,
                    hasNext = false
                )
            }
        }

        return orderedMap
    }

    private fun getCombinedAllSourcesPool(): List<IndexedItem> {
        return synchronized(indexedItemsLock) {
            (multiSourceIndexedItems + indoSeedIndexedItems + becauseYouWatchedSearchItems).toList()
        }
    }

    private fun getActiveIndexedPool(): List<IndexedItem> {
        return synchronized(indexedItemsLock) {
            val base = if (_apiName.value == allSourcesApi.name || multiSourceIndexedItems.isNotEmpty()) {
                multiSourceIndexedItems + indoSeedIndexedItems + becauseYouWatchedSearchItems
            } else {
                singleSourceIndexedItems
            }
            (base + filterSearchIndexedItems).toList()
        }
    }

    /** Snapshot used by the empty Search tab without duplicating catalogue logic. */
    fun getTopRecommendationItems(limit: Int = 12): List<SearchResponse> {
        val preferredRows = listOf(
            "Pilihan Terbaik Untukmu",
            TOP_10_INTL_TITLE,
            TOP_10_INDO_TITLE,
            "Film Populer",
            "Sedang Tren Sekarang"
        )
        val fromRows = preferredRows.flatMap { name ->
            expandable[name]?.list?.list.orEmpty().filterNot { it.url.startsWith("loading://") }
        }
        val fromPool = getActiveIndexedPool()
            .filter { isHomeEligible(it, completedHistoryKeys()) && !isAnimeItem(it) }
            .let { ranked(it, it) }
            .map { it.response }
        return (fromRows + fromPool).distinctBy { it.url }.take(limit)
    }

    private fun updateDynamicHeroBanner() {
        val activeFilters = _selectedFilters.value.orEmpty()
        val rawPool = getActiveIndexedPool()
        val completed = completedHistoryKeys()
        val eligiblePool = rawPool.filter { isHomeEligible(it, completed) }
        val animeChipSelected = activeFilters.contains(HomeFilterChip.ANIME)
        val nonAnimePool = eligiblePool.filterNot { isAnimeItem(it) }
        val heroSourcePool = when {
            animeChipSelected -> eligiblePool.filter { isAnimeItem(it) }
            nonAnimePool.isNotEmpty() -> nonAnimePool
            allSourcesFetchCompleted -> eligiblePool
            else -> emptyList()
        }
        val recentHeroPool = heroSourcePool.filter {
            !it.response.posterUrl.isNullOrBlank() && (inferredYear(it) ?: 0) >= 2025
        }.ifEmpty {
            heroSourcePool.filter { !it.response.posterUrl.isNullOrBlank() && (inferredYear(it) ?: 0) >= 2024 }
        }.ifEmpty {
            heroSourcePool.filter { !it.response.posterUrl.isNullOrBlank() && inferredYear(it) == null }
        }
        val pool = recentHeroPool
        if (pool.isEmpty()) return

        val heroCandidates: List<SearchResponse> = if (activeFilters.isNotEmpty()) {
            val filtered = getFilteredCandidates(activeFilters, pool)
            deduplicateResponses(ranked(filtered, pool), limit = HERO_BANNER_LIMIT)
        } else {
            val seedPicks = activeSeedProfiles.firstOrNull()?.let { seed ->
                scoreSeedMatches(seed, pool).take(12)
            }.orEmpty()
            val popularPicks = ranked(pool, pool)
            val combined = seedPicks.take(4) + popularPicks
            deduplicateResponses(combined.distinctBy { normalizedKey(it) }, limit = HERO_BANNER_LIMIT)
        }

        if (heroCandidates.isEmpty()) return

        val randomPool = context?.filterSearchResultByFilmQuality(heroCandidates) ?: heroCandidates
        currentShuffledList = randomPool
        _randomItems.postValue(randomPool)

        val instantPreviews = heroCandidates.map {
            LoadResponsePreview(
                name = it.name,
                url = it.url,
                apiName = it.apiName,
                type = it.type ?: TvType.Others,
                posterUrl = it.posterUrl,
                posterHeaders = it.posterHeaders,
                score = it.score
            )
        }

        previewResponses.clear()
        previewResponses.addAll(instantPreviews)
        previewResponsesAdded.clear()
        previewResponsesAdded.addAll(instantPreviews.map { it.url })
        _preview.postValue(Resource.Success(false to previewResponses.toList()))
        if (activeFilters.isEmpty()) {
            val apiKey = _apiName.value ?: allSourcesApi.name
            setKey("$apiKey/$HOME_BANNER_CACHE", previewResponses.toList())
        }
    }

    private fun rebuildDisplayedRows(saveCache: Boolean = false) {
        val activeFilters = _selectedFilters.value.orEmpty()
        val isAllSources = _apiName.value == allSourcesApi.name

        if (activeFilters.isNotEmpty()) {
            val filtered = buildFilteredRows(activeFilters, getActiveIndexedPool())
            expandable.clear()
            expandable.putAll(filtered)
            _page.postValue(Resource.Success(filtered))
            return
        }

        if (isAllSources) {
            val pool = getCombinedAllSourcesPool()
            if (pool.isEmpty()) {
                val ordered = LinkedHashMap<String, ExpandableHomepageList>()
                if (resumeWatchingItems.isNotEmpty()) {
                    ordered[RESUME_WATCHING_TITLE] = ExpandableHomepageList(
                        HomePageList(RESUME_WATCHING_TITLE, resumeWatchingItems, isHorizontalImages = false),
                        1,
                        false
                    )
                }
                expandable.forEach { (k, v) ->
                    if (k != RESUME_WATCHING_TITLE) ordered[k] = v
                }
                if (ordered.isNotEmpty()) {
                    _page.postValue(Resource.Success(ordered))
                }
                return
            }
            val combined = buildCombinedHomepageRows(pool)
            if (combined.isNotEmpty()) {
                expandable.clear()
                expandable.putAll(combined)
                _page.postValue(Resource.Success(combined))
                if (saveCache) {
                    setKey("${allSourcesApi.name}/$HOME_PAGE_CACHE", combined)
                }
            }
        } else {
            val singlePool = synchronized(indexedItemsLock) { singleSourceIndexedItems.toList() }
            val ordered = LinkedHashMap<String, ExpandableHomepageList>()
            if (resumeWatchingItems.isNotEmpty()) {
                ordered[RESUME_WATCHING_TITLE] = ExpandableHomepageList(
                    HomePageList(RESUME_WATCHING_TITLE, resumeWatchingItems, isHorizontalImages = false),
                    1,
                    false
                )
            }
            if (singlePool.isNotEmpty()) {
                buildBecauseYouWatchedRows(singlePool).forEach { (title, items) ->
                    ordered[title] = ExpandableHomepageList(
                        HomePageList(title, items, isHorizontalImages = false),
                        1,
                        false
                    )
                }
                val top10Intl = buildTop10International(singlePool)
                if (top10Intl.isNotEmpty()) {
                    ordered[TOP_10_INTL_TITLE] = ExpandableHomepageList(
                        HomePageList(TOP_10_INTL_TITLE, top10Intl, isHorizontalImages = false),
                        1,
                        false
                    )
                }
                val top10Indo = buildTop10Indonesian(singlePool)
                if (top10Indo.isNotEmpty()) {
                    ordered[TOP_10_INDO_TITLE] = ExpandableHomepageList(
                        HomePageList(TOP_10_INDO_TITLE, top10Indo, isHorizontalImages = false),
                        1,
                        false
                    )
                }
            }
            expandable.forEach { (k, v) ->
                if (k != RESUME_WATCHING_TITLE &&
                    k != TOP_10_INTL_TITLE &&
                    k != TOP_10_INDO_TITLE &&
                    !k.startsWith("Karena kamu menonton ")
                ) {
                    ordered[k] = v
                }
            }
            if (ordered.isNotEmpty()) {
                _page.postValue(Resource.Success(ordered))
            }
        }
    }

    fun clearFilters() {
        filterSearchJob?.cancel()
        synchronized(indexedItemsLock) {
            filterSearchIndexedItems.clear()
        }
        _selectedFilters.value = emptySet()
        rebuildDisplayedRows()
        updateDynamicHeroBanner()
    }

    fun toggleFilterChip(chip: HomeFilterChip) {
        val current = _selectedFilters.value.orEmpty()
        val updated = LinkedHashSet<HomeFilterChip>(current)
        if (updated.contains(chip)) {
            updated.remove(chip)
        } else {
            if (updated.size >= 2) {
                val oldest = updated.firstOrNull()
                if (oldest != null) updated.remove(oldest)
            }
            updated.add(chip)
        }

        _selectedFilters.value = updated
        filterSearchJob?.cancel()

        if (updated.isEmpty()) {
            synchronized(indexedItemsLock) {
                filterSearchIndexedItems.clear()
            }
            rebuildDisplayedRows()
            updateDynamicHeroBanner()
            return
        }

        // Immediate local filtering & hero update first
        rebuildDisplayedRows()
        updateDynamicHeroBanner()

        // Launch parallel multi-source search to enrich combo/genre filters
        val queries = buildSearchQueriesForChips(updated)
        if (queries.isEmpty()) return

        filterSearchJob = ioSafe {
            val installed = getInstalledHomeApis()
            val prioritizedApis = prioritizeApisForChips(installed, updated)
            if (prioritizedApis.isEmpty()) return@ioSafe

            val isIndoSearch = updated.contains(HomeFilterChip.INDONESIA)
            val searchResults = withContext(Dispatchers.IO) {
                coroutineScope {
                    prioritizedApis.map { api ->
                        async(Dispatchers.IO) {
                            withTimeoutOrNull(SOURCE_FETCH_TIMEOUT_MS) {
                                try {
                                    val apiRepo = APIRepository(api)
                                    val collected = mutableListOf<IndexedItem>()
                                    for (q in queries.take(2)) {
                                        val res = apiRepo.search(q, 1)
                                        if (res is Resource.Success) {
                                            res.value.items.forEach { item ->
                                                collected.add(
                                                    IndexedItem(
                                                        response = item,
                                                        categoryName = q,
                                                        apiName = api.name,
                                                        apiMainUrl = api.mainUrl,
                                                        apiLang = api.lang,
                                                        apiTypes = api.supportedTypes,
                                                        isFromSearch = true,
                                                        isFromIndoSearch = isIndoSearch
                                                    )
                                                )
                                            }
                                            if (collected.isNotEmpty()) break
                                        }
                                    }
                                    collected
                                } catch (_: Throwable) {
                                    emptyList()
                                }
                            } ?: emptyList()
                        }
                    }.awaitAll().flatten()
                }
            }

            if (searchResults.isNotEmpty() && _selectedFilters.value == updated) {
                synchronized(indexedItemsLock) {
                    filterSearchIndexedItems.clear()
                    filterSearchIndexedItems.addAll(searchResults)
                }
                rebuildDisplayedRows()
                updateDynamicHeroBanner()
            }
        }
    }

    private fun buildSearchQueriesForChips(chips: Set<HomeFilterChip>): List<String> {
        val hasIndo = chips.contains(HomeFilterChip.INDONESIA)
        val hasAnime = chips.contains(HomeFilterChip.ANIME)
        val genres = chips.filter { it.isGenre }

        return when {
            hasIndo && genres.isNotEmpty() -> {
                val g = genres.first()
                when (g) {
                    HomeFilterChip.COMEDY -> listOf("komedi indonesia", "indonesia comedy")
                    HomeFilterChip.ROMANCE -> listOf("romance indonesia", "cinta indonesia")
                    HomeFilterChip.HORROR -> listOf("horor indonesia", "horror indonesia")
                    HomeFilterChip.ACTION -> listOf("action indonesia", "laga indonesia")
                    HomeFilterChip.DRAMA -> listOf("drama indonesia", "indonesia")
                    HomeFilterChip.THRILLER -> listOf("thriller indonesia", "misteri indonesia")
                    else -> listOf("indonesia ${g.label.lowercase()}")
                }
            }
            hasAnime && genres.isNotEmpty() -> {
                val g = genres.first()
                listOf("anime ${g.label.lowercase()}", g.label.lowercase())
            }
            genres.size == 2 -> {
                val list = genres.toList()
                listOf("${list[0].label.lowercase()} ${list[1].label.lowercase()}", list[0].label.lowercase())
            }
            genres.size == 1 -> {
                val g = genres.first()
                when (g) {
                    HomeFilterChip.HORROR -> listOf("horror", "horor")
                    HomeFilterChip.COMEDY -> listOf("comedy", "komedi")
                    else -> listOf(g.label.lowercase())
                }
            }
            hasIndo -> listOf("indonesia", "film indonesia")
            hasAnime -> listOf("anime")
            else -> emptyList()
        }
    }

    private fun prioritizeApisForChips(apis: List<MainAPI>, chips: Set<HomeFilterChip>): List<MainAPI> {
        return when {
            chips.contains(HomeFilterChip.ANIME) && !chips.contains(HomeFilterChip.INDONESIA) -> {
                apis.filter { isAnimeProvider(it.name, it.mainUrl, it.supportedTypes) }
                    .ifEmpty { apis }
            }
            chips.contains(HomeFilterChip.INDONESIA) && !chips.contains(HomeFilterChip.ANIME) -> {
                // Strictly exclude all Anime sub Indo providers from Indonesia queries
                apis.filterNot { isAnimeProvider(it.name, it.mainUrl, it.supportedTypes) }
            }
            else -> apis.filterNot { isAnimeProvider(it.name, it.mainUrl, it.supportedTypes) }
                .ifEmpty { apis }
        }
    }

    private fun load(api: MainAPI): Job = ioSafe {
        repo = APIRepository(api)
        val currentRepo = this@HomeViewModel.repo ?: return@ioSafe

        _apiName.postValue(currentRepo.name)
        _randomItems.postValue(listOf())
        synchronized(indexedItemsLock) {
            singleSourceIndexedItems.clear()
        }

        loadResumeWatchingAndSeeds()

        if (currentRepo.hasMainPage != true) {
            _page.postValue(Resource.Success(emptyMap()))
            _preview.postValue(Resource.Failure(false, "No homepage"))
            return@ioSafe
        }

        loadCache(api.name)


        val mainPageData = currentRepo.mainPage
        val bannerCacheKey = "${api.name}/$HOME_BANNER_CACHE"
        val pageCacheKey = "${api.name}/$HOME_PAGE_CACHE"
        val homeResults = arrayOfNulls<List<ExpandableHomepageList>>(maxOf(3, mainPageData.size))

        if (mainPageData.isNotEmpty()) {
            val hasRealData = expandable.values.any { row ->
                row.list.list.any { !it.url.startsWith("loading://") }
            }
            if (!hasRealData) {
                expandable.clear()
            }

            mainPageData.forEachIndexed { index, pageData ->
                val cached = expandable[pageData.name]
                if (cached != null) {
                    homeResults[index] = listOf(cached)
                } else if (index < 3) {
                    val skeletons = List(6) { i -> LoadingSearchResponse(url = "loading://${pageData.name}/$i") }
                    val skeleton = ExpandableHomepageList(HomePageList(pageData.name, skeletons, pageData.horizontalImages), 1, false)
                    homeResults[index] = listOf(skeleton)
                    expandable[pageData.name] = skeleton
                }
            }
        } else {
            val genericNames = listOf("Trending", "Popular", "Top Rated")
            val skeletons = genericNames.associateWith { name ->
                val response = List(6) { i -> LoadingSearchResponse(url = "loading://$name/$i") }
                ExpandableHomepageList(HomePageList(name, response), 1, false)
            }
            expandable.clear()
            expandable.putAll(skeletons)
            _page.postValue(Resource.Success(skeletons))
        }

        val initialMap = LinkedHashMap<String, ExpandableHomepageList>()
        if (resumeWatchingItems.isNotEmpty()) {
            initialMap[RESUME_WATCHING_TITLE] = ExpandableHomepageList(
                HomePageList(RESUME_WATCHING_TITLE, resumeWatchingItems, isHorizontalImages = false),
                1,
                false
            )
        }
        homeResults.forEach { list ->
            list?.forEach { item ->
                initialMap[item.list.name] = item
            }
        }
        if (initialMap.isNotEmpty()) {
            _page.postValue(Resource.Success(initialMap))
        }

        val allItems = mutableListOf<SearchResponse>()
        val syncLock = Any()
        var lastFailure: Resource.Failure? = null

        fun processHomeResponse(res: Resource<List<HomePageResponse?>>, index: Int, page: Int) {
            when (res) {
                is Resource.Success -> {
                    val newItems = mutableListOf<SearchResponse>()
                    val currentResults = mutableListOf<ExpandableHomepageList>()
                    res.value.filterNotNull().forEach { home ->
                        home.items.forEach { list ->
                            val filteredList = context?.filterHomePageListByFilmQuality(list) ?: list
                            val previous = expandable[list.name]
                            val mergedList = if (page > 1 && previous != null) {
                                filteredList.copy(list = (previous.list.list + filteredList.list).distinctBy { it.url })
                            } else filteredList
                            val expandableList = ExpandableHomepageList(mergedList, page, home.hasNext)

                            expandable[list.name] = expandableList

                            synchronized(indexedItemsLock) {
                                filteredList.list.forEach { sr ->
                                    singleSourceIndexedItems.add(
                                        IndexedItem(
                                            response = sr,
                                            categoryName = list.name,
                                            apiName = api.name,
                                            apiMainUrl = api.mainUrl,
                                            apiLang = api.lang,
                                            apiTypes = api.supportedTypes,
                                            sourcePage = page,
                                            isFromMainPage = true
                                        )
                                    )
                                }
                            }

                            newItems.addAll(filteredList.list)
                            currentResults.add(expandableList)

                            val currentPopup = _popup.value
                            if (currentPopup != null && currentPopup.first.list.name == list.name) {
                                _popup.postValue(expandableList to currentPopup.second)
                            }
                        }
                    }

                    synchronized(syncLock) {
                        if (index < homeResults.size) {
                            homeResults[index] = currentResults
                        }

                        val orderedMap = LinkedHashMap<String, ExpandableHomepageList>()
                        if (resumeWatchingItems.isNotEmpty()) {
                            orderedMap[RESUME_WATCHING_TITLE] = ExpandableHomepageList(
                                HomePageList(RESUME_WATCHING_TITLE, resumeWatchingItems, isHorizontalImages = false),
                                1,
                                false
                            )
                        }

                        val currentPool = synchronized(indexedItemsLock) { singleSourceIndexedItems.toList() }
                        if (currentPool.isNotEmpty()) {
                            buildBecauseYouWatchedRows(currentPool).forEach { (title, items) ->
                                orderedMap[title] = ExpandableHomepageList(
                                    HomePageList(title, items, isHorizontalImages = false),
                                    1,
                                    false
                                )
                            }
                            val top10Intl = buildTop10International(currentPool)
                            if (top10Intl.isNotEmpty()) {
                                orderedMap[TOP_10_INTL_TITLE] = ExpandableHomepageList(
                                    HomePageList(TOP_10_INTL_TITLE, top10Intl, isHorizontalImages = false),
                                    1,
                                    false
                                )
                            }
                            val top10Indo = buildTop10Indonesian(currentPool)
                            if (top10Indo.isNotEmpty()) {
                                orderedMap[TOP_10_INDO_TITLE] = ExpandableHomepageList(
                                    HomePageList(TOP_10_INDO_TITLE, top10Indo, isHorizontalImages = false),
                                    1,
                                    false
                                )
                            }
                        }

                        homeResults.forEach { list ->
                            list?.forEach { item ->
                                orderedMap[item.list.name] = item
                            }
                        }

                        expandable.forEach { (name, list) ->
                            if (!orderedMap.containsKey(name)) {
                                val isSkeleton = list.list.list.all { it.url.startsWith("loading://") }
                                if (!isSkeleton) {
                                    orderedMap[name] = list
                                }
                            }
                        }

                        if (_selectedFilters.value.isNullOrEmpty()) {
                            if (orderedMap.isNotEmpty()) {
                                _page.postValue(Resource.Success(orderedMap))
                            }
                            setKey(pageCacheKey, orderedMap)
                        } else {
                            rebuildDisplayedRows()
                        }

                        allItems.addAll(newItems)
                        if (allItems.isNotEmpty()) {
                            updateDynamicHeroBanner()
                        }
                    }
                }

                is Resource.Failure -> {
                    synchronized(syncLock) {
                        lastFailure = res
                    }
                }

                else -> Unit
            }
        }

        try {
            val firstBatchSize = 4
            if (api.sequentialMainPage) {
                for (page in 1..2) {
                    for (index in 0 until mainPageData.size) {
                        if (page > 1 || index > 0) delay(api.sequentialMainPageDelay)
                        processHomeResponse(currentRepo.getMainPage(page, index), index, page)
                    }
                }
            } else {
                coroutineScope {
                    for (page in 1..2) {
                        for (index in 0 until minOf(firstBatchSize, mainPageData.size)) {
                            launch {
                                processHomeResponse(currentRepo.getMainPage(page, index), index, page)
                            }
                        }
                    }
                }

                for (page in 1..2) {
                    for (index in firstBatchSize until mainPageData.size) {
                        launch {
                            processHomeResponse(currentRepo.getMainPage(page, index), index, page)
                        }
                    }
                }
            }

            if (expandable.isEmpty()) {
                val failure = synchronized(syncLock) { lastFailure }
                if (failure != null) {
                    _page.postValue(failure)
                    _preview.postValue(failure)
                } else {
                    _page.postValue(Resource.Success(emptyMap()))
                    _preview.postValue(Resource.Failure(false, "No homepage responses"))
                }
            }
        } catch (e: Exception) {
            logError(e)
            if (expandable.isEmpty()) {
                _page.postValue(Resource.Failure(false, e.message ?: "Error loading homepage"))
            }
        }
        isCurrentlyLoadingName = null
    }

    fun click(callback: SearchClickCallback) {
        if (callback.action != SEARCH_ACTION_FOCUSED) {
            SearchHelper.handleSearchClickCallback(callback)
        }
    }

    private val _popup = MutableLiveData<Pair<ExpandableHomepageList, (() -> Unit)?>?>(null)
    val popup: LiveData<Pair<ExpandableHomepageList, (() -> Unit)?>?> = _popup

    fun popup(list: ExpandableHomepageList?, deleteCallback: (() -> Unit)? = null) {
        if (list == null)
            _popup.postValue(null)
        else
            _popup.postValue(list to deleteCallback)
    }

    private fun bookmarksUpdated(unused: Boolean) {
        reloadStored()
    }

    private fun afterPluginsLoaded(forceReload: Boolean) {
        loadAndCancel(DataStoreHelper.currentHomePage ?: allSourcesApi.name, forceReload)
    }

    private fun afterMainPluginsLoaded(unused: Boolean = false) {
        loadAndCancel(DataStoreHelper.currentHomePage ?: allSourcesApi.name, false)
    }

    private fun reloadHome(unused: Boolean = false) {
        loadAndCancel(DataStoreHelper.currentHomePage ?: allSourcesApi.name, true)
    }

    private fun reloadAccount(unused: Boolean = false) {
        _currentAccount.postValue(
            getCurrentAccount()
        )
    }

    init {
        MainActivity.bookmarksUpdatedEvent += ::bookmarksUpdated
        MainActivity.afterPluginsLoadedEvent += ::afterPluginsLoaded
        MainActivity.mainPluginsLoadedEvent += ::afterMainPluginsLoaded
        MainActivity.reloadHomeEvent += ::reloadHome
        MainActivity.reloadAccountEvent += ::reloadAccount

        val lastApi = DataStoreHelper.currentHomePage ?: allSourcesApi.name
        if (lastApi != noneApi.name) {
            _apiName.value = lastApi
            _preview.value = Resource.Loading()
            loadCache(lastApi)
        }
    }

    override fun onCleared() {
        MainActivity.bookmarksUpdatedEvent -= ::bookmarksUpdated
        MainActivity.afterPluginsLoadedEvent -= ::afterPluginsLoaded
        MainActivity.mainPluginsLoadedEvent -= ::afterMainPluginsLoaded
        MainActivity.reloadHomeEvent -= ::reloadHome
        MainActivity.reloadAccountEvent -= ::reloadAccount
        super.onCleared()
    }

    fun queryTextSubmit(query: String) {
        val apiNames = if (_apiName.value == allSourcesApi.name || repo == null) {
            null
        } else {
            repo?.name?.let { arrayOf(it) }
        }
        QuickSearchFragment.pushSearch(query, apiNames)
    }

    fun queryTextChange(newText: String) {
        // do nothing
    }

    fun loadStoredData() {
        val list = EnumSet.noneOf(WatchType::class.java)
        DataStoreHelper.homeBookmarkedList.map { WatchType.fromInternalId(it) }.let {
            list.addAll(it)
        }
        loadStoredData(list)
    }

    fun reloadStored() {
        loadStoredData()
    }

    fun click(load: LoadClickCallback) {
        loadResult(load.response.url, load.response.apiName, load.response.name, load.action)
    }

    fun loadAndCancel(
        preferredApiName: String?,
        forceReload: Boolean = true,
        fromUI: Boolean = false
    ) =
        ioSafe {
            val effectiveApiName = preferredApiName ?: allSourcesApi.name
            val currentPage = page.value
            val currentLoading = isCurrentlyLoadingName

            val hasFetchedInSession = synchronized(indexedItemsLock) {
                if (effectiveApiName == allSourcesApi.name) {
                    multiSourceIndexedItems.isNotEmpty()
                } else {
                    singleSourceIndexedItems.isNotEmpty()
                }
            }

            val hasRealData = hasFetchedInSession && currentPage is Resource.Success &&
                _apiName.value == effectiveApiName &&
                currentPage.value.values.any { row ->
                    row.list.list.isNotEmpty() && row.list.list.any { !it.url.startsWith("loading://") }
                }

            if (!forceReload && (hasRealData || (currentLoading != null && currentLoading == effectiveApiName))) {
                return@ioSafe
            }

            if (effectiveApiName != noneApi.name) {
                _apiName.postValue(effectiveApiName)
                loadCache(effectiveApiName)
            }

            val api = getApiFromNameNull(effectiveApiName)
            when {
                effectiveApiName == allSourcesApi.name -> {
                    if (fromUI) DataStoreHelper.currentHomePage = allSourcesApi.name
                    onGoingLoad?.cancel()
                    isCurrentlyLoadingName = allSourcesApi.name
                    onGoingLoad = loadAllSources()
                }

                effectiveApiName == noneApi.name -> {
                    if (fromUI) DataStoreHelper.currentHomePage = noneApi.name
                    loadAndCancel(noneApi)
                }

                effectiveApiName == randomApi.name -> {
                    val validAPIs = context?.filterProviderByPreferredMedia()
                    if (validAPIs.isNullOrEmpty()) {
                        loadAndCancel(noneApi)
                    } else {
                        val apiRandom = validAPIs.random()
                        loadAndCancel(apiRandom)
                        if (fromUI) DataStoreHelper.currentHomePage = apiRandom.name
                    }
                }

                api == null -> {
                    if (PluginManager.loadedOnlinePlugins || PluginManager.isSafeMode()) {
                        onGoingLoad?.cancel()
                        isCurrentlyLoadingName = allSourcesApi.name
                        onGoingLoad = loadAllSources()
                    }
                }

                else -> {
                    if (fromUI) DataStoreHelper.currentHomePage = api.name
                    loadAndCancel(api)
                }
            }
            reloadAccount()
        }
}
