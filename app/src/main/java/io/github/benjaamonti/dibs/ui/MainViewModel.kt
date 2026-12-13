package io.github.benjaamonti.dibs.ui

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.benjaamonti.dibs.data.*
import io.github.benjaamonti.dibs.work.Scheduler
import io.github.benjaamonti.dibs.work.syncRemote
import io.github.benjaamonti.dibs.work.syncWatchlist
import io.github.benjaamonti.dibs.work.setWatchlisted
import io.github.benjaamonti.dibs.work.deleteRemote as deleteRemoteOnSeerr
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import java.io.IOException

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val dao = AppDb.get(app).dao()
    private var searchJob: Job? = null
    private var detailJob: Job? = null
    private var statusJob: Job? = null
    private var searchResults: TmdbCatalog.SearchResults? = null // the search on screen, for more pages
    private var searched: Triple<String, String, String>? = null // (query, token, TMDB language) of that search
    private var searchOffline = false // its last page failed for lack of network: retried when one comes back

    val config = MutableStateFlow<Config?>(null) // null = still loading
    val results = MutableStateFlow<List<TmdbItem>>(emptyList())
    val error = MutableStateFlow<UiText?>(null)
    val loading = MutableStateFlow(false) // a TMDB page is on its way
    val pending = dao.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val remote = dao.observeRemote().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()) // what Seerr has for the user
    val watchlist = dao.observeWatchlist().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val serverStatus = MutableStateFlow(ServerStatus.CHECKING)
    val episodes = MutableStateFlow<Map<Int, kotlin.Result<List<Episode>>>>(emptyMap()) // by season number; absent = not asked yet
    val detailItem = MutableStateFlow<TmdbItem?>(null) // open detail screen; here so it survives rotation
    val detail = MutableStateFlow<kotlin.Result<TmdbItem>?>(null) // null = loading
    // Seerr's profiles, folders and tags as last seen online: the Advanced choices work offline from this.
    val seerrOptions = MutableStateFlow<SeerrOptions?>(null)
    // What Ajustes is editing: survives tab switches and rotation, in memory only. A save starts a fresh one.
    val settingsDraft = config.map { it?.let(::SettingsDraft) }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    // TMDB failed offline: try again as soon as there is a network (it also fires once at start, harmlessly).
    private val connectivity = app.getSystemService(ConnectivityManager::class.java)
    private val onNetwork = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            viewModelScope.launch {
                checkServerStatus() // Seerr may be reachable now (home Wi-Fi): the status and the request list catch up
                if (searchOffline) retry()
                if (detail.value?.exceptionOrNull() is IOException) detailItem.value?.let(::openDetail)
            }
        }
    }

    init {
        viewModelScope.launch {
            val cfg = app.loadConfig()
            config.value = cfg
            checkServerStatus(cfg)
        }
        Scheduler.schedulePeriodic(app)
        Scheduler.runNow(app) // on app open, try to flush the queue
        connectivity.registerDefaultNetworkCallback(onNetwork)
        viewModelScope.launch { seerrOptions.value = seerrOptions.value ?: withContext(Dispatchers.IO) { OptionsCache.load(app) } }
    }

    override fun onCleared() = connectivity.unregisterNetworkCallback(onNetwork)

    /** "Enviar ahora" in Pending. */
    fun sendNow() {
        Scheduler.runNow(getApplication())
        checkServerStatus()
    }

    fun checkServerStatus(cfg: Config? = config.value) {
        statusJob?.cancel() // an older, slower check must not overwrite this one
        statusJob = viewModelScope.launch {
            if (cfg == null || cfg.seerrUrl.isBlank()) {
                serverStatus.value = ServerStatus.NOT_CONFIGURED
                return@launch
            }
            serverStatus.value = ServerStatus.CHECKING
            val client = SeerrClient(cfg.seerrUrl, cfg.seerrKey)
            val status = try {
                client.status()
            } catch (_: Exception) {
                ServerStatus.OFFLINE // e.g. a URL saved before Settings validated it
            }
            ensureActive() // cancelled meanwhile: the catch above also swallowed the cancellation
            serverStatus.value = status
            if (status == ServerStatus.ONLINE) {
                // Online: refresh the Advanced choices (reads only); keep the last ones if Seerr won't list them.
                client.options()?.let { fresh ->
                    seerrOptions.value = fresh
                    withContext(Dispatchers.IO) { OptionsCache.save(getApplication(), fresh) }
                }
                syncRemote(dao, client) // what was requested, and what was deleted, on Seerr
                syncWatchlist(dao, client)
            }
        }
    }

    fun search(q: String) {
        val cfg = config.value ?: return
        val language = tmdbLanguage()
        if (searched == Triple(q, cfg.tmdbToken, language) && error.value == null) return // the same search again (e.g. after rotation): keep the grid
        searched = Triple(q, cfg.tmdbToken, language)
        searchJob?.cancel()
        results.value = emptyList() // a new search starts on skeletons, not on the previous one's posters
        error.value = null
        searchOffline = false
        if (cfg.tmdbToken.isBlank()) { searchResults = null; loading.value = false; return } // Discover shows the setup prompt
        searchResults = TmdbCatalog(cfg.tmdbToken, language = language).search(q).also { loadPage(it) }
    }

    /** Titles and synopses in the app's language (Ajustes › Idioma, else the system's). */
    private fun tmdbLanguage() = AppLanguage.tmdbLanguage(AppLanguage.locale(getApplication()))

    /** "Reintentar" (or a network coming back): the page that failed, keeping what's already shown. */
    fun retry() {
        searchResults?.let(::loadPage) // null only without a token, where there's nothing to retry
    }

    /** The grid is near its end: next TMDB page, unless one is already loading. */
    fun loadMore() {
        val s = searchResults ?: return
        if (s.hasMore && searchJob?.isActive != true) loadPage(s)
    }

    private fun loadPage(s: TmdbCatalog.SearchResults) {
        if (searchJob?.isActive == true) return // one page at a time: SearchResults isn't safe to call twice at once
        loading.value = true
        searchJob = viewModelScope.launch {
            try {
                results.value = s.loadMore()
                error.value = null
                searchOffline = false
            } catch (e: Exception) {
                ensureActive() // replaced by a newer search: its cancellation isn't an error
                error.value = tmdbError(e)
                searchOffline = e is IOException
            } finally {
                if (isActive) loading.value = false // a cancelled search leaves `loading` to the one that replaced it
            }
        }
    }

    fun closeDetail() {
        detailItem.value = null
    }

    fun openDetail(item: TmdbItem) {
        detailItem.value = item
        detailJob?.cancel() // a slow previous detail must not overwrite this one
        detail.value = null
        episodes.value = emptyMap()
        val token = config.value?.tmdbToken.orEmpty()
        detailJob = viewModelScope.launch {
            val r = runCatching { TmdbCatalog(token, language = tmdbLanguage()).details(item) }
            ensureActive() // replaced by a newer detail: don't overwrite it
            detail.value = r
        }
    }

    /** Deletes a request Seerr has ([withMedia]: also its files, like "Remove from Radarr/Sonarr"). [done] gets whether Seerr did it. */
    fun deleteRemote(r: RemoteRequest, withMedia: Boolean, done: (Boolean) -> Unit) = viewModelScope.launch {
        val cfg = config.value
        val client = cfg?.takeIf { it.seerrUrl.isNotBlank() }?.let { SeerrClient(it.seerrUrl, it.seerrKey) }
        done(client != null && deleteRemoteOnSeerr(dao, client, r, withMedia))
    }

    /** The star: saved on the phone now, sent to Seerr as soon as it answers. */
    fun setWatchlisted(item: TmdbItem, on: Boolean) = viewModelScope.launch {
        setWatchlisted(dao, item, on)
        Scheduler.runNow(getApplication())
    }

    /** A season's episodes, when the user opens it. */
    fun loadEpisodes(season: Int) {
        val show = detailItem.value ?: return
        if (episodes.value[season]?.isSuccess == true) return
        viewModelScope.launch {
            val r = runCatching { TmdbCatalog(config.value?.tmdbToken.orEmpty(), language = tmdbLanguage()).episodes(show.id, season) }
            if (detailItem.value?.id == show.id) episodes.value += (season to r) // the user may have moved to another show meanwhile
        }
    }

    /** seasons: tv only, null = all, else "1,3". */
    fun queue(item: TmdbItem, seasons: String?, advanced: Advanced) = viewModelScope.launch {
        dao.insert(
            PendingRequest(
                tmdbId = item.id, mediaType = item.mediaType, title = item.displayTitle, posterUrl = item.posterUrl, seasons = seasons,
                profileId = advanced.profileId, rootFolder = advanced.rootFolder, tags = advanced.tags?.joinToString(","),
            )
        )
        Scheduler.runNow(getApplication())
    }

    /** A queued request's seasons and Advanced choices, while it hasn't been sent. */
    fun updateRequest(request: PendingRequest, seasons: String?, advanced: Advanced) = viewModelScope.launch {
        dao.update(request.id, seasons, advanced.profileId, advanced.rootFolder, advanced.tags?.joinToString(","))
    }

    fun cancelRequest(request: PendingRequest) = viewModelScope.launch {
        dao.delete(request)
    }

    /** "Deshacer": the same row back, seasons and Seerr's refusal included. */
    fun restoreRequest(request: PendingRequest) = viewModelScope.launch {
        dao.insert(request)
        Scheduler.runNow(getApplication())
    }

    fun saveConfig(c: Config) = viewModelScope.launch {
        getApplication<Application>().saveConfig(c)
        config.value = c
        checkServerStatus(c)
    }
}
