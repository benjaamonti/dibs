package io.github.benjaamonti.dibs.data

import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit

/** HTTP plumbing shared by SeerrClient and TmdbCatalog. */
object Net {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private val base = OkHttpClient() // shared connection pool and threads: no new TLS handshake per search

    private fun retrofit(base: String, headers: Map<String, String>, timeoutSec: Long): Retrofit {
        val client = this.base.newBuilder()
            .connectTimeout(timeoutSec, TimeUnit.SECONDS)
            .readTimeout(timeoutSec, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val req = chain.request().newBuilder().apply { headers.forEach { (k, v) -> addHeader(k, v) } }.build()
                chain.proceed(req)
            }.build()
        return Retrofit.Builder()
            .baseUrl(base)
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
    }

    internal fun tmdb(token: String, baseUrl: String): TmdbApi =
        retrofit(baseUrl, mapOf("Authorization" to "Bearer $token"), 15).create(TmdbApi::class.java)

    // Short timeout: if the server is off we want to know quickly. No headers: SeerrClient adds the key per call.
    internal fun seerr(url: String): SeerrApi =
        retrofit(url.trimEnd('/') + "/", emptyMap(), 5).create(SeerrApi::class.java)
}
