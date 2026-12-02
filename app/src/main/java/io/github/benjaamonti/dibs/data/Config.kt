package io.github.benjaamonti.dibs.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private val Context.store by preferencesDataStore("settings")
private val K_URL = stringPreferencesKey("seerr_url")
private val K_KEY = stringPreferencesKey("seerr_key_encrypted")
private val K_TMDB = stringPreferencesKey("tmdb_token_encrypted")
private val K_WIFI = booleanPreferencesKey("wifi_only")

/**
 * seerrUrl: e.g. http://your-seerr-host:5055 | seerrKey: Seerr > Settings > General | tmdbToken: TMDB "API Read Access Token"
 * wifiOnly: send the queue only over Wi-Fi; off allows mobile data (e.g. Seerr reachable through Tailscale)
 */
data class Config(val seerrUrl: String = "", val seerrKey: String = "", val tmdbToken: String = "", val wifiOnly: Boolean = true)

/**
 * Seerr URL as typed in Settings → what gets saved. "" stays "" (not configured), a missing scheme becomes
 * http:// ("192.168.1.10:5055"), and anything that still isn't an http(s) URL is null (Retrofit would throw on it).
 */
fun normalizeSeerrUrl(input: String): String? {
    val s = input.trim()
    if (s.isEmpty()) return ""
    return (if ("://" in s) s else "http://$s").toHttpUrlOrNull()?.toString()?.trimEnd('/')
}

suspend fun Context.loadConfig(): Config = store.data.first().let {
    val url = it[K_URL].orEmpty()
    val encryptedKey = it[K_KEY].orEmpty()
    val encryptedTmdb = it[K_TMDB].orEmpty()
    Config(
        seerrUrl = url,
        seerrKey = CryptoManager.decrypt(encryptedKey),
        tmdbToken = CryptoManager.decrypt(encryptedTmdb),
        wifiOnly = it[K_WIFI] ?: true,
    )
}

suspend fun Context.saveConfig(c: Config) {
    // A keystore failure keeps the secret already saved instead of replacing it with nothing.
    val encryptedKey = runCatching { CryptoManager.encrypt(c.seerrKey.trim()) }.getOrNull()
    val encryptedTmdb = runCatching { CryptoManager.encrypt(c.tmdbToken.trim()) }.getOrNull()
    store.edit {
        it[K_URL] = c.seerrUrl.trim()
        encryptedKey?.let { k -> it[K_KEY] = k }
        encryptedTmdb?.let { k -> it[K_TMDB] = k }
        it[K_WIFI] = c.wifiOnly
    }
}
