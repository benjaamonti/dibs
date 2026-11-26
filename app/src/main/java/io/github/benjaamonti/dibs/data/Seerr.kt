package io.github.benjaamonti.dibs.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import retrofit2.HttpException
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import java.io.IOException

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

    /** For the status pill: a reachable Seerr, and does it accept the key? */
    suspend fun status(): ServerStatus = try {
        when {
            !isSeerr() -> ServerStatus.OFFLINE
            api.me(key).code() in setOf(401, 403) -> ServerStatus.UNAUTHORIZED
            else -> ServerStatus.ONLINE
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
    suspend fun me(@Header("X-Api-Key") key: String): Response<Unit>

    /** type: "radarr" | "sonarr" */
    @GET("api/v1/service/{type}")
    suspend fun servers(@Header("X-Api-Key") key: String, @Path("type") type: String): List<ServiceServer>

    @GET("api/v1/service/{type}/{id}")
    suspend fun service(@Header("X-Api-Key") key: String, @Path("type") type: String, @Path("id") id: Int): ServiceOptions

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
