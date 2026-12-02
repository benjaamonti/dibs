package io.github.benjaamonti.dibs.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.github.benjaamonti.dibs.data.UiText
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.benjaamonti.dibs.R
import io.github.benjaamonti.dibs.data.PendingRequest
import io.github.benjaamonti.dibs.data.RemoteRequest
import io.github.benjaamonti.dibs.data.TmdbItem
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

@Composable
fun DiscoverScreen(
    query: String,
    onQueryChange: (String) -> Unit,
    results: List<TmdbItem>,
    pending: List<PendingRequest>,
    error: UiText?,
    loading: Boolean, // a TMDB page is on its way: skeleton posters
    onRetry: () -> Unit,
    needsSetup: Boolean, // no TMDB token yet: first run
    onSetup: () -> Unit,
    gridState: LazyGridState,
    onOpen: (TmdbItem) -> Unit,
    onLoadMore: () -> Unit,
    remote: List<RemoteRequest> = emptyList(), // what Seerr already has: shown on the posters
) {
    // Near the end of the grid: next page. Keyed on the item count too, so a short page right after
    // another still asks for more while the user stays at the bottom.
    LaunchedEffect(gridState) {
        snapshotFlow {
            val info = gridState.layoutInfo
            info.totalItemsCount to ((info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 6)
        }
            .distinctUntilChanged()
            .filter { (count, nearEnd) -> count > 0 && nearEnd }
            .collect { onLoadMore() }
    }

    Column(Modifier.fillMaxSize()) {
        // The server's status lives in Ajustes (user's call): Descubrir is just the catalog.
        SearchPill(
            query, onQueryChange,
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
            enabled = !needsSetup,
        )

        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Adaptive(116.dp), // narrowest cell still fits "PELÍCULA" + the status dot; phones keep 3 columns
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (needsSetup) {
                item(span = { GridItemSpan(maxLineSpan) }, contentType = "setup") { SetupPrompt(onSetup) }
                return@LazyVerticalGrid
            }
            item(span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
                Column(Modifier.padding(top = 16.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    PageHeader(stringResource(if (query.isBlank()) R.string.trending else R.string.results))
                    error?.let {
                        val colors = LocalDibsColors.current.error
                        SeerrAlert(colors, it.text(), modifier = Modifier.padding(top = 12.dp)) {
                            TextButton(onClick = onRetry, colors = ButtonDefaults.textButtonColors(contentColor = colors.title)) { Text(stringResource(R.string.retry)) }
                        }
                    }
                }
            }
            if (results.isEmpty() && query.isNotBlank() && error == null && !loading) {
                item(span = { GridItemSpan(maxLineSpan) }, contentType = "empty") {
                    Text(
                        stringResource(R.string.no_results, query.trim()),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(vertical = 48.dp, horizontal = 24.dp),
                    )
                }
            }
            items(results, key = { "${it.mediaType}-${it.id}" }, contentType = { "poster" }) { item ->
                PosterCard(
                    item = item,
                    queued = pending.find { it.tmdbId == item.id && it.mediaType == item.mediaType },
                    remote = remote.find { it.tmdbId == item.id && it.mediaType == item.mediaType },
                    onClick = { onOpen(item) },
                )
            }
            if (loading) {
                // A full grid while the first page loads; a short row at the end while the next one does.
                items(if (results.isEmpty()) 12 else 3, key = { "skeleton-$it" }, contentType = { "skeleton" }) { i ->
                    val loadingLabel = stringResource(R.string.loading)
                    PosterSkeleton(if (i == 0) Modifier.semantics { contentDescription = loadingLabel } else Modifier)
                }
            }
        }
    }
}

/** A poster-shaped placeholder that pulses gently, with a block where the type pill goes. */
@Composable
private fun PosterSkeleton(modifier: Modifier = Modifier) {
    val pulse by rememberInfiniteTransition(label = "skeleton")
        .animateFloat(1f, 0.45f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "pulse")
    val shape = MaterialTheme.shapes.medium
    Box(
        modifier
            .aspectRatio(2f / 3f)
            .graphicsLayer { alpha = pulse } // read at draw time: the pulse never recomposes
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape),
    ) {
        Box(Modifier.padding(8.dp).size(width = 56.dp, height = 18.dp).background(MaterialTheme.colorScheme.outline, CircleShape)) // outlineVariant is the fill's own colour in Latte
    }
}

/** First run: the catalog needs a TMDB token, so the first thing on Descubrir is the way to Ajustes, not an error. */
@Composable
private fun SetupPrompt(onSetup: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 48.dp, start = 16.dp, end = 16.dp),
    ) {
        HeroIcon(R.drawable.hi_sparkles_outline, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(R.string.setup_title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        Text(
            stringResource(R.string.setup_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        PrimaryButton(stringResource(R.string.go_to_settings), onSetup, Modifier.padding(top = 8.dp))
    }
}
