package io.github.benjaamonti.dibs.data

import io.github.benjaamonti.dibs.R
import kotlinx.serialization.SerialName
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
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
) {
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
@Serializable data class Keyword(val id: Int)

private const val ANIME_KEYWORD = 210024 // TMDB's "anime", the one Seerr checks
@Serializable data class Season(@SerialName("season_number") val number: Int, val name: String = "", @SerialName("episode_count") val episodeCount: Int = 0)
@Serializable data class Credits(val cast: List<Person> = emptyList())
@Serializable data class Person(val name: String)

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
    suspend fun details(item: TmdbItem): TmdbItem = api.details(item.mediaType, item.id, lang = language).copy(mediaType = item.mediaType)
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

internal interface TmdbApi {
    /** type: "movie" | "tv" */
    @GET("{type}/{id}")
    suspend fun details(
        @Path("type") type: String,
        @Path("id") id: Int,
        @Query("append_to_response") append: String = "credits,keywords",
        @Query("language") lang: String = "es-AR",
    ): TmdbItem

    @GET("search/multi")
    suspend fun search(@Query("query") q: String, @Query("page") page: Int, @Query("language") lang: String = "es-AR"): TmdbResponse

    @GET("trending/all/week")
    suspend fun trending(@Query("page") page: Int, @Query("language") lang: String = "es-AR"): TmdbResponse
}
