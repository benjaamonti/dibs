package io.github.benjaamonti.dibs.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.benjaamonti.dibs.R
import io.github.benjaamonti.dibs.data.PendingRequest
import io.github.benjaamonti.dibs.data.RemoteRequest
import io.github.benjaamonti.dibs.data.TmdbItem
import io.github.benjaamonti.dibs.data.WatchlistItem

/** The user's Seerr watchlist as a poster wall, like Descubrir: changes made offline show at once and sync later. */
@Composable
fun WatchlistScreen(
    rows: List<WatchlistItem>, // every row: a waiting removal is counted, not shown
    pending: List<PendingRequest>,
    remote: List<RemoteRequest>,
    onOpen: (TmdbItem) -> Unit,
) {
    val items = rows.filter { it.shown }
    val waiting = rows.count { it.pending != null }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(116.dp), // as Descubrir: phones keep 3 columns
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                PageHeader(stringResource(R.string.tab_watchlist))
                Text(
                    when {
                        waiting > 0 -> pluralStringResource(R.plurals.watchlist_waiting, waiting, waiting)
                        items.isEmpty() -> stringResource(R.string.watchlist_empty)
                        else -> pluralStringResource(R.plurals.watchlist_count, items.size, items.size)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(items, key = { "${it.mediaType}-${it.tmdbId}" }) { w ->
            PosterCard(
                item = w.toTmdbItem(),
                queued = pending.find { it.tmdbId == w.tmdbId && it.mediaType == w.mediaType },
                remote = remote.find { it.tmdbId == w.tmdbId && it.mediaType == w.mediaType },
                onClick = { onOpen(w.toTmdbItem()) },
            )
        }
    }
}
