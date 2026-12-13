package io.github.benjaamonti.dibs.work

import android.content.Context
import io.github.benjaamonti.dibs.data.PendingDao
import io.github.benjaamonti.dibs.data.PendingRequest
import io.github.benjaamonti.dibs.data.RemoteRequest
import io.github.benjaamonti.dibs.data.TmdbItem
import io.github.benjaamonti.dibs.data.WatchlistItem
import io.github.benjaamonti.dibs.data.SeerrClient
import io.github.benjaamonti.dibs.data.SendResult
import io.github.benjaamonti.dibs.data.SeerrOptions
import io.github.benjaamonti.dibs.data.ServiceOptions
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The network situation when a sync runs. */
data class NetState(val onWifi: Boolean, val onVpn: Boolean)

/** What a sync did, and what should happen next. */
data class SyncResult(
    val sent: Int,
    /** Network changes worth waiting for (empty: nothing left, or no change would help). */
    val waitFor: List<WakeUp>,
    /** Refused for the first time or for a new reason (with that reason): refusals repeat on every retry, tell once. */
    val newlyRefused: List<PendingRequest>,
    /** Seerr didn't answer although we could send: it may be booting, try again soon. */
    val retrySoon: Boolean,
    /** Sent, but with choices Seerr no longer has (dropped or set back to the default): the user is told. */
    val adjusted: List<Adjusted> = emptyList(),
)

/** What had to change in a request so Seerr would take it, because the server no longer has it. */
data class Adjusted(val request: PendingRequest, val profileReset: Boolean, val folderReset: Boolean, val tagsRemoved: Int)

/**
 * [p]'s "Advanced" choices checked against what Seerr offers now: a profile or root folder that's gone goes back to
 * Seerr's default, tags that are gone are dropped. Unknown [now] (Seerr won't list them): sent as they are.
 */
fun reconcile(p: PendingRequest, now: ServiceOptions?): Pair<PendingRequest, Adjusted?> {
    if (now == null || p.advanced.isDefault) return p to null
    val a = p.advanced
    val profileGone = a.profileId != null && now.profiles.none { it.id == a.profileId }
    val folderGone = a.rootFolder != null && now.rootFolders.none { it.path == a.rootFolder }
    val keptTags = a.tags?.filter { id -> now.tags.any { it.id == id } }
    val tagsRemoved = (a.tags?.size ?: 0) - (keptTags?.size ?: 0)
    if (!profileGone && !folderGone && tagsRemoved == 0) return p to null
    val fixed = p.copy(
        profileId = if (profileGone) null else a.profileId,
        rootFolder = if (folderGone) null else a.rootFolder,
        tags = keptTags?.joinToString(","),
    )
    return fixed to Adjusted(p, profileGone, folderGone, tagsRemoved)
}

/** Quick retries per run while Seerr doesn't answer; WorkManager's default backoff spaces them 30 s, 1, 2, 4, 8 min. */
const val QUICK_RETRIES = 5

/** A network change worth waiting for, and how to arm it. */
enum class WakeUp(val arm: (Context) -> Unit) {
    WIFI({ Scheduler.runOnWifi(it) }),
    VPN({ Scheduler.runOnVpn(it) }),
    VPN_DROP({ Scheduler.runOnVpnDrop(it) }),
}

/** One pass at a time across all workers (they share this process): the next one sees only what's left. */
private val sending = Mutex()

/**
 * One pass over the queue: sends what may go now ("Solo Wi-Fi" sends only on Wi-Fi), removes what Seerr took,
 * records why it refused the rest, and says which network change to wait for if anything is left.
 * Each row is re-read right before sending, so a request cancelled or edited meanwhile goes as it is now, or not at all.
 * [attempt] is how many quick retries this run already had (WorkManager's runAttemptCount).
 */
suspend fun syncQueue(
    queue: PendingDao,
    seerr: SeerrClient,
    wifiOnly: Boolean,
    net: NetState,
    attempt: Int = 0,
): SyncResult = sending.withLock {
    var sent = 0
    var unreachable = false
    val newlyRefused = mutableListOf<PendingRequest>()
    val adjusted = mutableListOf<Adjusted>()
    var options: SeerrOptions? = null // read once per pass, only if a request has choices to check
    if (net.onWifi || !wifiOnly) {
        for (snapshot in queue.getAll()) {
            val queued = queue.get(snapshot.id) ?: continue
            if (!queued.advanced.isDefault && options == null) options = seerr.options()
            val (p, change) = reconcile(queued, options?.forType(queued.mediaType))
            when (val r = seerr.send(p)) {
                SendResult.Sent -> { queue.delete(queued); sent++; change?.let(adjusted::add) }
                is SendResult.Refused -> {
                    queue.setLastError(queued.id, r.reason)
                    if (r.reason != queued.lastError) newlyRefused += queued.copy(lastError = r.reason)
                }
                SendResult.Unreachable -> { unreachable = true; break }
            }
        }
    }
    // Watchlist changes made offline wait for the same wake-ups (syncWatchlist runs right after).
    if (queue.getAll().isEmpty() && queue.getWatchlist().none { it.pending != null }) return@withLock SyncResult(sent, emptyList(), newlyRefused, retrySoon = false, adjusted)

    val waitFor = buildList {
        if (!net.onWifi) add(WakeUp.WIFI)
        // VPN down: wait for it (Tailscale reconnecting). VPN up: wait for it to drop; that pass arms the former.
        if (!wifiOnly) add(if (net.onVpn) WakeUp.VPN_DROP else WakeUp.VPN)
    }
    SyncResult(sent, waitFor, newlyRefused, retrySoon = unreachable && attempt < QUICK_RETRIES, adjusted)
}

/** Syncing and deleting never overlap: a sync that read the list before a delete must not put the row back. */
private val remoteLock = Mutex()

/** Deletes a request Seerr has ([withMedia]: also its files); the local row goes only if Seerr did it. */
suspend fun deleteRemote(dao: PendingDao, seerr: SeerrClient, r: RemoteRequest, withMedia: Boolean): Boolean = remoteLock.withLock {
    val ok = if (withMedia) seerr.deleteMedia(r) else seerr.deleteRequests(r)
    if (ok) dao.deleteRemote(r.mediaType, r.tmdbId)
    ok
}

/** Makes the local copy of the user's Seerr requests match Seerr's. Seerr can't be asked: nothing changes. */
suspend fun syncRemote(dao: PendingDao, seerr: SeerrClient) = remoteLock.withLock {
    val known = dao.getRemote().associateBy { it.mediaType to it.tmdbId }
    seerr.requests(known)?.let { dao.replaceRemote(it) }
}

/**
 * The star on a title: on the phone at once, on Seerr at the next sync. Undoing a change that hasn't left yet just
 * drops it.
 */
suspend fun setWatchlisted(dao: PendingDao, item: TmdbItem, on: Boolean) = watchLock.withLock {
    val row = dao.getWatchlist().find { it.mediaType == item.mediaType && it.tmdbId == item.id }
    when {
        on && row == null -> dao.putWatch(WatchlistItem(item.id, item.mediaType, item.displayTitle, item.posterPath, item.year, pending = "add"))
        on && row?.pending == "remove" -> dao.putWatch(row.copy(pending = null))
        !on && row?.pending == "add" -> dao.deleteWatch(row.mediaType, row.tmdbId)
        !on && row != null && row.pending == null -> dao.putWatch(row.copy(pending = "remove"))
    }
}

/** Sends the phone's watchlist changes, then takes Seerr's list. Seerr can't be asked: everything waits. */
suspend fun syncWatchlist(dao: PendingDao, seerr: SeerrClient) = watchLock.withLock {
    for (w in dao.getWatchlist().filter { it.pending != null }) {
        when (seerr.sendWatch(w)) {
            null -> return@withLock // unreachable: the rest waits too
            true -> if (w.pending == "remove") dao.watchRemoved(w.mediaType, w.tmdbId) else dao.watchAdded(w.mediaType, w.tmdbId)
            false -> Unit // refused: stays pending, tried again next time
        }
    }
    val known = dao.getWatchlist().associateBy { it.mediaType to it.tmdbId }
    seerr.watchlist(known)?.let { dao.replaceSyncedWatchlist(it) }
}

private val watchLock = Mutex()
