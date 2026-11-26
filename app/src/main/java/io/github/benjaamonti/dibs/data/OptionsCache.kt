package io.github.benjaamonti.dibs.data

import android.content.Context
import kotlinx.serialization.json.Json
import java.io.File

/**
 * The last [SeerrOptions] read while Seerr was online, so the "Advanced" choices work offline.
 * No secrets in it: profile names, folder paths and tag labels.
 */
object OptionsCache {
    private val json = Json { ignoreUnknownKeys = true }
    private fun file(context: Context) = File(context.filesDir, "seerr-options.json")

    fun load(context: Context): SeerrOptions? = runCatching { json.decodeFromString<SeerrOptions>(file(context).readText()) }.getOrNull()

    fun save(context: Context, options: SeerrOptions) = file(context).writeText(json.encodeToString(options))
}
