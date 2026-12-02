package io.github.benjaamonti.dibs.data

import io.github.benjaamonti.dibs.R
import kotlinx.serialization.SerialName
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import retrofit2.HttpException
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import java.io.IOException

@Serializable
data class TmdbItem(
    val id: Int,
    @SerialName("media_type") val mediaType: String = "",
    val title: String? = null,
    val name: String? = null,
    val overview: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    // Only filled by TmdbCatalog.details
    val genres: List<Genre> = emptyList(),
    val seasons: List<Season> = emptyList(),
    val credits: Credits? = null,
    val keywords: Keywords? = null, // details only: Seerr tells anime apart by TMDB's "anime" keyword
    // Details only, for the info panel
    val tagline: String? = null,
    val runtime: Int? = null,
    @SerialName("episode_run_time") val episodeRunTime: List<Int> = emptyList(),
    val status: String? = null,
    val type: String? = null, // tv: "Scripted", "Miniseries"...
    @SerialName("original_title") val originalTitle: String? = null,
    @SerialName("original_name") val originalName: String? = null,
    @SerialName("original_language") val originalLanguage: String? = null,
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    val revenue: Long = 0,
    val budget: Long = 0,
    @SerialName("last_air_date") val lastAirDate: String? = null,
    @SerialName("number_of_episodes") val numberOfEpisodes: Int = 0,
    @SerialName("production_countries") val productionCountries: List<Country> = emptyList(),
    @SerialName("production_companies") val productionCompanies: List<Company> = emptyList(),
    val networks: List<Company> = emptyList(),
    @SerialName("created_by") val createdBy: List<Person> = emptyList(),
    @SerialName("belongs_to_collection") val collection: MediaCollection? = null,
    @SerialName("release_dates") val releaseDates: ReleaseDates? = null,
    @SerialName("content_ratings") val contentRatings: ContentRatings? = null,
    @SerialName("watch/providers") val watchProviders: WatchProviders? = null,
    @SerialName("external_ids") val externalIds: ExternalIds? = null,
    @SerialName("imdb_id") val imdbId: String? = null,
    val recommendations: Page? = null,
    val similar: Page? = null,
    @Transient val collectionParts: List<TmdbItem> = emptyList(), // filled by TmdbCatalog.details
) {
    /** The age rating in [region] ("PG-13", "TV-MA"), if TMDB has one. */
    fun certification(region: String): String? =
        (releaseDates?.results?.firstOrNull { it.iso == region }?.dates?.firstNotNullOfOrNull { it.certification.ifBlank { null } }
            ?: contentRatings?.results?.firstOrNull { it.iso == region }?.rating?.ifBlank { null })

    /** Earliest release of each kind in [region]: theatrical (3), digital (4), physical (5). */
    fun releases(region: String): List<Pair<Int, String>> =
        releaseDates?.results?.firstOrNull { it.iso == region }?.dates.orEmpty()
            .filter { it.type in 3..5 && it.date.isNotBlank() }
            .groupBy { it.type }.map { (t, l) -> t to l.minOf { it.date }.take(10) }.sortedBy { it.first }

    val minutes get() = runtime?.takeIf { it > 0 } ?: episodeRunTime.firstOrNull()
    val originalDisplayTitle get() = (originalTitle ?: originalName)?.takeIf { it != displayTitle }
    fun providers(region: String) = watchProviders?.results?.get(region)?.flatrate.orEmpty()
    val tmdbPercent get() = (voteAverage * 10).toInt().takeIf { it > 0 }

    /** As Seerr decides it, to show the anime defaults (profile, folder, tags) Seerr will use. */
    val isAnime get() = keywords?.let { (it.results + it.keywords).any { k -> k.id == ANIME_KEYWORD } } == true
    val displayTitle get() = title ?: name ?: "?"
    val year get() = (releaseDate ?: firstAirDate)?.take(4).orEmpty()
    val posterUrl get() = posterPath?.let { "https://image.tmdb.org/t/p/w342$it" }
    val backdropUrl get() = backdropPath?.let { "https://image.tmdb.org/t/p/w1280$it" }
}

@Serializable data class Genre(val name: String)

/** TMDB puts a show's keywords in "results" and a movie's in "keywords". */
@Serializable data class Keywords(val results: List<Keyword> = emptyList(), val keywords: List<Keyword> = emptyList())
@Serializable data class Keyword(val id: Int, val name: String = "")

private const val ANIME_KEYWORD = 210024 // TMDB's "anime", the one Seerr checks
@Serializable data class Season(@SerialName("season_number") val number: Int, val name: String = "", @SerialName("episode_count") val episodeCount: Int = 0)
@Serializable data class Credits(val cast: List<Person> = emptyList(), val crew: List<Person> = emptyList())
@Serializable data class Person(
    val name: String,
    val character: String? = null, // cast
    val job: String? = null, // crew
    @SerialName("profile_path") val profilePath: String? = null,
) { val photoUrl get() = profilePath?.let { "https://image.tmdb.org/t/p/w185$it" } }

@Serializable data class Page(val results: List<TmdbItem> = emptyList())
@Serializable data class MediaCollection(val id: Int, val name: String = "")
@Serializable data class Country(@SerialName("iso_3166_1") val iso: String = "", val name: String = "")
@Serializable data class Company(val name: String = "")
@Serializable data class ReleaseDates(val results: List<RegionDates> = emptyList())
@Serializable data class RegionDates(@SerialName("iso_3166_1") val iso: String = "", @SerialName("release_dates") val dates: List<ReleaseDate> = emptyList())
@Serializable data class ReleaseDate(val type: Int = 0, @SerialName("release_date") val date: String = "", val certification: String = "")
@Serializable data class ContentRatings(val results: List<ContentRating> = emptyList())
@Serializable data class ContentRating(@SerialName("iso_3166_1") val iso: String = "", val rating: String = "")
@Serializable data class WatchProviders(val results: Map<String, ProviderRegion> = emptyMap())
@Serializable data class ProviderRegion(val flatrate: List<Provider> = emptyList())
@Serializable data class Provider(@SerialName("provider_name") val name: String = "", @SerialName("logo_path") val logoPath: String? = null) {
    val logoUrl get() = logoPath?.let { "https://image.tmdb.org/t/p/w92$it" }
}
@Serializable data class ExternalIds(@SerialName("imdb_id") val imdb: String? = null, @SerialName("tvdb_id") val tvdb: Int? = null)

/** One episode of a season, as TMDB lists it. */
@Serializable data class Episode(
    @SerialName("episode_number") val number: Int,
    val name: String = "",
    val overview: String? = null,
    @SerialName("air_date") val airDate: String? = null,
    @SerialName("still_path") val stillPath: String? = null,
) { val stillUrl get() = stillPath?.let { "https://image.tmdb.org/t/p/w300$it" } }

@Serializable internal data class SeasonDetails(val episodes: List<Episode> = emptyList())

/** TMDB as the app needs it: only movies and shows, each item knowing its type. Show failures with [tmdbError]. */
/** [language] is TMDB's, e.g. "es-AR" or "en-US": titles and synopses come in it. */
class TmdbCatalog(token: String, baseUrl: String = "https://api.themoviedb.org/3/", private val language: String = "es-AR") {
    private val api = Net.tmdb(token, baseUrl)

    /** Movies and shows matching [query] (blank: this week's trending), read page by page as the user scrolls. */
    fun search(query: String) = SearchResults(query)

    inner class SearchResults internal constructor(private val query: String) {
        /** Everything loaded so far, each title once. */
        var items: List<TmdbItem> = emptyList()
            private set
        private var nextPage: Int? = 1
        val hasMore get() = nextPage != null

        /** Loads the next page and returns [items]. Not safe to call twice at once. */
        suspend fun loadMore(): List<TmdbItem> {
            val page = nextPage ?: return items
            val r = if (query.isBlank()) api.trending(page = page, lang = language) else api.search(query, page = page, lang = language)
            // Pages can overlap (trending shifts between calls): a repeated title would break the grid's keys.
            items = (items + r.results.filter { it.mediaType == "movie" || it.mediaType == "tv" }).distinctBy { it.mediaType to it.id }
            nextPage = (r.page + 1).takeIf { r.page < minOf(r.totalPages, LAST_PAGE) }
            return items
        }
    }

    private companion object {
        const val LAST_PAGE = 500 // TMDB refuses pages past 500 even when total_pages says more
    }

    /** Genres, cast and seasons of [item]. TMDB's details have no media_type, so it's kept from [item]. */
    suspend fun details(item: TmdbItem): TmdbItem {
        val extra = if (item.mediaType == "tv") "content_ratings" else "release_dates"
        val d = api.details(item.mediaType, item.id, append = "credits,keywords,watch/providers,external_ids,recommendations,similar,$extra", lang = language).copy(mediaType = item.mediaType)
        val parts = d.collection?.let { c -> runCatching { api.collection(c.id, language).parts } .getOrNull() }.orEmpty() // a side list: its failure must not fail the details
        fun again(p: Page?) = Page(p?.results.orEmpty().map { it.copy(mediaType = item.mediaType) }) // TMDB leaves media_type out of these lists
        return d.copy(recommendations = again(d.recommendations), similar = again(d.similar), collectionParts = parts.map { it.copy(mediaType = "movie") }.sortedBy { it.releaseDate.orEmpty() })
    }

    /** The episodes of one season of a show. */
    suspend fun episodes(showId: Int, season: Int): List<Episode> = api.season(showId, season, language).episodes
}

/** A TMDB failure as shown to the user: what happened and what to do, never a raw exception. A blank token also gets a 401. */
fun tmdbError(e: Throwable?): UiText = when {
    e is HttpException && e.code() == 401 -> UiText(R.string.tmdb_error_token)
    e is HttpException && e.code() == 404 -> UiText(R.string.tmdb_error_not_found)
    e is HttpException && e.code() == 429 -> UiText(R.string.tmdb_error_rate_limit)
    e is HttpException && e.code() >= 500 -> UiText(R.string.tmdb_error_server, listOf(e.code()))
    e is HttpException -> UiText(R.string.tmdb_error_http, listOf(e.code()))
    e is IOException -> UiText(R.string.tmdb_error_offline)
    e is SerializationException -> UiText(R.string.tmdb_error_unexpected)
    else -> UiText(R.string.tmdb_error_other)
}

@Serializable
internal data class TmdbResponse(
    val results: List<TmdbItem> = emptyList(),
    val page: Int = 1,
    @SerialName("total_pages") val totalPages: Int = 1,
)

@Serializable internal data class CollectionResponse(val parts: List<TmdbItem> = emptyList())

internal interface TmdbApi {
    /** type: "movie" | "tv" */
    @GET("{type}/{id}")
    suspend fun details(
        @Path("type") type: String,
        @Path("id") id: Int,
        @Query("append_to_response") append: String = "credits,keywords",
        @Query("language") lang: String = "es-AR",
    ): TmdbItem

    @GET("collection/{id}")
    suspend fun collection(@Path("id") id: Int, @Query("language") lang: String): CollectionResponse

    @GET("tv/{id}/season/{season}")
    suspend fun season(@Path("id") id: Int, @Path("season") season: Int, @Query("language") lang: String): SeasonDetails

    @GET("search/multi")
    suspend fun search(@Query("query") q: String, @Query("page") page: Int, @Query("language") lang: String = "es-AR"): TmdbResponse

    @GET("trending/all/week")
    suspend fun trending(@Query("page") page: Int, @Query("language") lang: String = "es-AR"): TmdbResponse
}
