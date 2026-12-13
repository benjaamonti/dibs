package io.github.benjaamonti.dibs.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.ResponseBody
import retrofit2.HttpException
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import java.io.IOException
import java.time.Instant

/** The Seerr server as the app shows it. NOT_CONFIGURED and CHECKING come from the app, not from Seerr. */
enum class ServerStatus { NOT_CONFIGURED, CHECKING, ONLINE, OFFLINE, UNAUTHORIZED }

/** What happened to one request. */
sealed interface SendResult {
    /** Created, or Seerr already had it (409): it leaves the queue. */
    data object Sent : SendResult

    /** Bad key, no permission, quota, server error...: it stays queued; [reason] is shown in Pending. */
    data class Refused(val reason: String) : SendResult

    /** Off, not Seerr, or the connection dropped: stop here and retry later. */
    data object Unreachable : SendResult
}

/**
 * The user's Seerr. The API key (admin-level) is only ever sent after the server proved it is Seerr, because on a
 * foreign Wi-Fi the configured LAN IP can belong to someone else's device. Something actively imitating Seerr would
 * still get it: outside home, use an encrypted URL (Tailscale `*.ts.net`).
 */
class SeerrClient(url: String, private val key: String) {
    private val api = Net.seerr(url)
    private var verified = false // proved to be Seerr: checked once, before the first send
    private var userId: Int? = null // the key's user, learnt while checking the key

    /** For the status pill: a reachable Seerr, and does it accept the key? */
    suspend fun status(): ServerStatus = try {
        verified = isSeerr() // asked every time: this is the check the pill shows
        when {
            !verified -> ServerStatus.OFFLINE
            else -> api.me(key).let { me ->
                if (me.code() in setOf(401, 403)) ServerStatus.UNAUTHORIZED
                else {
                    userId = runCatching { Json.parseToJsonElement(me.body()?.string().orEmpty()).jsonObject["id"]?.jsonPrimitive?.intOrNull }.getOrNull()
                    ServerStatus.ONLINE
                }
            }
        }
    } catch (_: IOException) {
        ServerStatus.OFFLINE
    }

    suspend fun send(p: PendingRequest): SendResult = try {
        if (!verified) verified = isSeerr()
        if (!verified) {
            SendResult.Unreachable
        } else {
            val r = api.request(key, requestBody(p))
            if (r.isSuccessful || r.code() == 409) SendResult.Sent
            else SendResult.Refused("${r.code()}" + (seerrMessage(r.errorBody()?.string())?.let { ": $it" } ?: "")) // shown as "Seerr respondió …" in the app's language
        }
    } catch (_: IOException) {
        SendResult.Unreachable
    }

    /**
     * What Seerr's request dialog offers under "Advanced", from its default (non-4K) Radarr and Sonarr servers. Reads only;
     * null when Seerr isn't reachable or won't list them (the key lacks the permission).
     */
    suspend fun options(): SeerrOptions? = try {
        if (!verified) verified = isSeerr()
        if (!verified) null else SeerrOptions(movie = service("radarr"), tv = service("sonarr"))
    } catch (_: IOException) {
        null
    } catch (_: HttpException) {
        null
    } catch (_: SerializationException) {
        null
    }

    /**
     * What this user has requested on Seerr, as it is now: null when Seerr can't be asked (offline, bad key), so the
     * caller keeps what it has. Titles of [known] requests aren't fetched again; one whose title can't be had is left
     * out until next time.
     */
    suspend fun requests(known: Map<Pair<String, Int>, RemoteRequest>): List<RemoteRequest>? = try {
        if (!verified) verified = isSeerr()
        if (!verified) null else {
            val me = userId ?: api.user(key)["id"]?.jsonPrimitive?.intOrNull ?: return null
            val rows = mutableListOf<JsonObject>()
            while (rows.size < MAX_REQUESTS) {
                val page = api.requests(key, me, rows.size, PAGE)["results"]?.jsonArray.orEmpty().map { it.jsonObject }
                rows += page
                if (page.size < PAGE) break
            }
            var asked = 0
            parseRequests(rows).mapNotNull { r ->
                known[r.mediaType to r.tmdbId]?.let { r.copy(title = it.title, posterUrl = it.posterUrl, year = it.year) }
                    ?: if (asked++ < MAX_NEW_TITLES) titled(r) else null // the rest on the next pass: one pass stays short
            }
        }
    } catch (_: IOException) {
        null
    } catch (_: HttpException) {
        null
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null // JSON of a shape we don't know
    }

    /** Deletes the request(s) on Seerr; the files stay. True when Seerr no longer has them (404 counts: already gone). */
    suspend fun deleteRequests(r: RemoteRequest): Boolean = gone {
        val ids = r.requestIds.split(",").filter { it.isNotEmpty() }
        ids.isNotEmpty() && ids.all { ok(api.deleteRequest(key, it.toInt())) } // nothing to delete is not "deleted"
    }

    /** What Seerr's "Remove from Radarr/Sonarr" does: deletes the files, then the media (and with it its requests). */
    suspend fun deleteMedia(r: RemoteRequest): Boolean = gone { ok(api.deleteMediaFile(key, r.mediaId)) && ok(api.deleteMedia(key, r.mediaId)) }

    private fun ok(r: Response<Unit>) = r.isSuccessful || r.code() == 404

    private suspend fun gone(call: suspend () -> Boolean) = try {
        if (!verified) verified = isSeerr()
        verified && call()
    } catch (_: IOException) {
        false
    }

    private suspend fun titled(r: RemoteRequest) =
        mediaInfo(r.mediaType, r.tmdbId)?.let { (title, year, poster) -> r.copy(title = title, year = year, posterUrl = poster?.let { "https://image.tmdb.org/t/p/w342$it" }) }

    /** A title's (name, year, poster path) as Seerr knows it. null: left out, tried again next time. */
    private suspend fun mediaInfo(type: String, id: Int): Triple<String, String, String?>? = try {
        val m = api.media(key, type, id)
        val title = (m["title"] ?: m["name"])?.jsonPrimitive?.contentOrNull
        val year = (m["releaseDate"] ?: m["firstAirDate"])?.jsonPrimitive?.contentOrNull?.take(4).orEmpty()
        title?.let { Triple(it, year, m["posterPath"]?.jsonPrimitive?.contentOrNull) }
    } catch (_: HttpException) {
        null
    } catch (_: IOException) {
        null // one slow or broken title must not sink the whole list: it is left out and tried again next time
    } catch (_: SerializationException) {
        null
    }

    /**
     * The user's Seerr watchlist as it is now; null when Seerr can't be asked, so the caller keeps what it has.
     * Titles of [known] items aren't fetched again.
     */
    suspend fun watchlist(known: Map<Pair<String, Int>, WatchlistItem>): List<WatchlistItem>? = try {
        if (!verified) verified = isSeerr()
        if (!verified) null else {
            val rows = mutableListOf<JsonObject>()
            var page = 1
            do {
                val r = api.watchlist(key, page)
                rows += r["results"]?.jsonArray.orEmpty().map { it.jsonObject }
                val pages = r["totalPages"]?.jsonPrimitive?.intOrNull ?: 1
            } while (page++ < minOf(pages, MAX_REQUESTS / PAGE))
            var asked = 0
            rows.mapNotNull { w ->
                val type = w["mediaType"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val id = w["tmdbId"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
                known[type to id]?.copy(pending = null)
                    ?: if (asked++ < MAX_NEW_TITLES) mediaInfo(type, id)?.let { (title, year, poster) ->
                        WatchlistItem(id, type, title, poster, year, addedAt = millis(w["createdAt"]))
                    } else null
            }.distinctBy { it.mediaType to it.tmdbId }
        }
    } catch (_: IOException) {
        null
    } catch (_: HttpException) {
        null
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    /** Sends one change made on the phone. true: Seerr has it so; false: refused (tried again later); null: unreachable. */
    suspend fun sendWatch(w: WatchlistItem): Boolean? = try {
        if (!verified) verified = isSeerr()
        when {
            !verified -> null
            w.pending == "remove" -> api.unwatch(key, w.tmdbId, w.mediaType).code().let { it in 200..299 || it == 404 } // 404: already gone
            else -> api.watch(key, buildJsonObject { put("tmdbId", w.tmdbId); put("mediaType", w.mediaType); put("title", w.title) })
                .code().let { it in 200..299 || it == 409 } // 409: already there
        }
    } catch (_: IOException) {
        null
    }

    private suspend fun service(type: String): ServiceOptions? {
        val servers = api.servers(key, type).filter { !it.is4k }
        val server = servers.firstOrNull { it.isDefault } ?: servers.firstOrNull() ?: return null
        return api.service(key, type, server.id)
    }

    /** A 200 with Seerr's {"version": ...}. Off, another service or not JSON: no. Never carries the key. */
    private suspend fun isSeerr(): Boolean = try {
        val r = api.status()
        r.isSuccessful && r.body()?.get("version") != null
    } catch (_: IOException) {
        false
    } catch (_: SerializationException) {
        false // a 200 that isn't JSON
    }
}

internal interface SeerrApi {
    @GET("api/v1/status")
    suspend fun status(): Response<JsonObject>

    @GET("api/v1/auth/me")
    suspend fun me(@Header("X-Api-Key") key: String): Response<ResponseBody>

    @GET("api/v1/auth/me")
    suspend fun user(@Header("X-Api-Key") key: String): JsonObject

    /** type: "radarr" | "sonarr" */
    @GET("api/v1/service/{type}")
    suspend fun servers(@Header("X-Api-Key") key: String, @Path("type") type: String): List<ServiceServer>

    @GET("api/v1/service/{type}/{id}")
    suspend fun service(@Header("X-Api-Key") key: String, @Path("type") type: String, @Path("id") id: Int): ServiceOptions

    @GET("api/v1/request")
    suspend fun requests(
        @Header("X-Api-Key") key: String,
        @Query("requestedBy") user: Int,
        @Query("skip") skip: Int,
        @Query("take") take: Int,
    ): JsonObject

    /** type: "movie" | "tv"; only its title and poster are read. */
    @GET("api/v1/{type}/{id}")
    suspend fun media(@Header("X-Api-Key") key: String, @Path("type") type: String, @Path("id") id: Int): JsonObject

    @DELETE("api/v1/request/{id}")
    suspend fun deleteRequest(@Header("X-Api-Key") key: String, @Path("id") id: Int): Response<Unit>

    @DELETE("api/v1/media/{id}/file")
    suspend fun deleteMediaFile(@Header("X-Api-Key") key: String, @Path("id") id: Int): Response<Unit>

    @DELETE("api/v1/media/{id}")
    suspend fun deleteMedia(@Header("X-Api-Key") key: String, @Path("id") id: Int): Response<Unit>

    @GET("api/v1/discover/watchlist")
    suspend fun watchlist(@Header("X-Api-Key") key: String, @Query("page") page: Int): JsonObject

    @POST("api/v1/watchlist")
    suspend fun watch(@Header("X-Api-Key") key: String, @Body body: JsonObject): Response<Unit>

    @DELETE("api/v1/watchlist/{tmdbId}")
    suspend fun unwatch(@Header("X-Api-Key") key: String, @Path("tmdbId") tmdbId: Int, @Query("mediaType") mediaType: String): Response<Unit>

    @POST("api/v1/request")
    suspend fun request(@Header("X-Api-Key") key: String, @Body body: JsonObject): Response<Unit>
}

/**
 * {"mediaType":"movie","mediaId":603} or {"mediaType":"tv","mediaId":1399,"seasons":"all" | [1,3]}, plus only the
 * "Advanced" choices the user made: what's left out, Seerr fills with its defaults.
 */
internal fun requestBody(p: PendingRequest) = buildJsonObject {
    put("mediaType", p.mediaType)
    put("mediaId", p.tmdbId)
    if (p.mediaType == "tv") {
        val s = p.seasons
        if (s == null) put("seasons", "all") else putJsonArray("seasons") { s.split(",").forEach { add(it.toInt()) } }
    }
    val a = p.advanced
    a.profileId?.let { put("profileId", it) }
    a.rootFolder?.let { put("rootFolder", it) }
    a.tags?.let { tags -> putJsonArray("tags") { tags.forEach { add(it) } } }
}

private const val PAGE = 100
private const val MAX_NEW_TITLES = 30
private const val MAX_REQUESTS = 2000 // a runaway server must not keep us paging forever

/**
 * Seerr's request list as one row per title (several requests of the same show merge: seasons add up, the newest
 * request, which Seerr lists first, gives the state). The title and poster are filled in by the caller.
 */
internal fun parseRequests(rows: List<JsonObject>): List<RemoteRequest> = rows.mapNotNull { r ->
    val media = r["media"]?.jsonObject ?: return@mapNotNull null
    val type = media["mediaType"]?.jsonPrimitive?.contentOrNull ?: r["type"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
    val id = media["tmdbId"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
    val declined = r["status"]?.jsonPrimitive?.intOrNull == 3 // a declined season can be asked for again
    val seasons = if (declined) emptyList() else r["seasons"]?.jsonArray.orEmpty().mapNotNull { it.jsonObject["seasonNumber"]?.jsonPrimitive?.intOrNull }
    RemoteRequest(
        tmdbId = id, mediaType = type, title = "", posterUrl = null,
        state = requestState(r["status"]?.jsonPrimitive?.intOrNull, media["status"]?.jsonPrimitive?.intOrNull),
        seasons = seasons.takeIf { it.isNotEmpty() }?.joinToString(","),
        requestedAt = millis(r["createdAt"]),
        requestIds = r["id"]?.jsonPrimitive?.intOrNull?.toString().orEmpty(), mediaId = media["id"]?.jsonPrimitive?.intOrNull ?: 0,
    )
}.groupBy { it.mediaType to it.tmdbId }.values.map { same ->
    same.first().copy(seasons = same.flatMap { it.seasons?.split(",").orEmpty() }.map(String::toInt).distinct().sorted().joinToString(",").ifEmpty { null },
        requestIds = same.map { it.requestIds }.filter { it.isNotEmpty() }.joinToString(","))
}

private fun millis(iso: JsonElement?) = runCatching { Instant.parse(iso?.jsonPrimitive?.content).toEpochMilli() }.getOrDefault(0L)

/** Seerr's request status (1 pending approval, 3 declined) and media status (3 processing, 4 partial, 5 available) as one word. */
internal fun requestState(request: Int?, media: Int?) = when {
    media == 5 -> "available"
    request == 3 -> "declined"
    media == 4 -> "partial"
    request == 1 -> "pending"
    media == 3 -> "processing"
    else -> "approved"
}

/** What the request dialog offers per media type; null where Seerr has no such server. */
@Serializable
data class SeerrOptions(val movie: ServiceOptions? = null, val tv: ServiceOptions? = null) {
    fun forType(mediaType: String) = if (mediaType == "tv") tv else movie
}

/** One Radarr/Sonarr server as Seerr lists it: its profiles, root folders and tags. */
@Serializable
data class ServiceOptions(
    val server: ServiceServer,
    val profiles: List<QualityProfile> = emptyList(),
    val rootFolders: List<RootFolder> = emptyList(),
    val tags: List<ServiceTag> = emptyList(),
) {
    // What Seerr uses when the request doesn't say; anime series get Sonarr's anime settings, as in Seerr.
    fun defaultProfile(anime: Boolean) = (if (anime) server.activeAnimeProfileId else null) ?: server.activeProfileId
    fun defaultFolder(anime: Boolean) = (if (anime) server.activeAnimeDirectory else null) ?: server.activeDirectory
    fun defaultTags(anime: Boolean) = if (anime) server.activeAnimeTags else server.activeTags
}

@Serializable
data class ServiceServer(
    val id: Int,
    val name: String = "",
    val is4k: Boolean = false,
    val isDefault: Boolean = false,
    val activeProfileId: Int? = null,
    val activeDirectory: String? = null,
    val activeTags: List<Int> = emptyList(),
    val activeAnimeProfileId: Int? = null,
    val activeAnimeDirectory: String? = null,
    val activeAnimeTags: List<Int> = emptyList(),
)

@Serializable data class QualityProfile(val id: Int, val name: String)
@Serializable data class RootFolder(val path: String)
@Serializable data class ServiceTag(val id: Int, val label: String)

/** Seerr's error text: {"message": ...} from its routes, {"error": ...} from its auth middleware. */
private fun seerrMessage(body: String?): String? = runCatching {
    val o = Json.parseToJsonElement(body.orEmpty()).jsonObject
    (o["message"] ?: o["error"])?.jsonPrimitive?.contentOrNull
}.getOrNull()
