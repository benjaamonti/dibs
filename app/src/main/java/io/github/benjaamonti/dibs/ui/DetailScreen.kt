package io.github.benjaamonti.dibs.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.benjaamonti.dibs.R
import io.github.benjaamonti.dibs.data.PendingRequest
import io.github.benjaamonti.dibs.data.TmdbItem
import io.github.benjaamonti.dibs.data.tmdbError
import io.github.benjaamonti.dibs.data.Advanced
import io.github.benjaamonti.dibs.data.ServiceOptions

@Composable
fun DetailScreen(
    item: TmdbItem,
    detail: Result<TmdbItem>?, // null = loading
    queued: PendingRequest?, // non-null: already in the queue, a TV show's seasons can still be changed
    onBack: () -> Unit,
    onRetry: () -> Unit,
    options: ServiceOptions?, // Seerr's profiles, folders and tags for this media type, as last seen online
    onQueue: (seasons: String?, advanced: Advanced) -> Unit
) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val side = gutter() // tablets: a centred column; the backdrop still runs edge to edge
    // Show the search data right away, swap in the full details once loaded.
    val d = detail?.getOrNull() ?: item
    val isTv = item.mediaType == "tv"
    val seasons = d.seasons // season 0 = specials; Seerr refuses them unless "special episodes" is enabled there
    val all = seasons.map { it.number }.toSet()
    val initial = queued?.seasons?.split(",")?.map(String::toInt)?.toSet() // null = all seasons
    var selected by rememberSaveable(item.id, queued?.seasons, stateSaver = SeasonSelectionSaver) { mutableStateOf(initial) }
    val initialAdvanced = queued?.advanced ?: Advanced()
    var advanced by rememberSaveable(item.id, queued?.profileId, queued?.rootFolder, queued?.tags, stateSaver = AdvancedSaver) { mutableStateOf(initialAdvanced) }
    val changed = queued != null && (selected != initial || advanced != initialAdvanced)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0), // the backdrop runs under the status bar
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.background) {
                Column {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    PrimaryButton(
                        text = when {
                            queued == null -> stringResource(R.string.request)
                            changed -> stringResource(R.string.update_seasons)
                            queued.lastError != null -> stringResource(R.string.refused_retrying) // the reason is under the title
                            else -> stringResource(R.string.already_queued)
                        },
                        onClick = { onQueue(selected?.sorted()?.joinToString(","), advanced) },
                        enabled = (queued == null || changed) && selected?.isEmpty() != true,
                        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = side, vertical = 16.dp),
                    )
                }
            }
        }
    ) { pad ->
        val list = rememberLazyListState()
        val headerPx = with(LocalDensity.current) { 280.dp.roundToPx() }
        val scrolled by remember { derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > headerPx } }
        Box(Modifier.fillMaxSize().padding(bottom = pad.calculateBottomPadding())) {
            LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 24.dp)) {
                item { DetailHeader(d, item.mediaType, queued) }
                when {
                    detail == null -> item {
                        LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = side, vertical = 12.dp))
                    }
                    detail.isFailure -> item {
                        val colors = LocalDibsColors.current.error
                        SeerrAlert(colors, tmdbError(detail.exceptionOrNull()).text(), modifier = Modifier.padding(horizontal = side, vertical = 16.dp)) {
                            TextButton(onClick = onRetry, colors = ButtonDefaults.textButtonColors(contentColor = colors.title)) { Text(stringResource(R.string.retry)) }
                        }
                    }
                }
                if (!d.overview.isNullOrBlank()) {
                    item { Section(stringResource(R.string.synopsis), side) { Text(d.overview, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
                }
                val cast = d.credits?.cast.orEmpty().take(10)
                if (cast.isNotEmpty()) {
                    item { Section(stringResource(R.string.cast), side) { Text(cast.joinToString { it.name }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
                }
                if (isTv) {
                    item {
                        Section(stringResource(R.string.seasons), side) {
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Column {
                                    SeasonRow(stringResource(R.string.all_seasons), null, checked = selected == null) {
                                        selected = if (selected == null) emptySet() else null
                                    }
                                    seasons.forEach { s ->
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                        val episodes = pluralStringResource(R.plurals.episodes, s.episodeCount, s.episodeCount)
                                        SeasonRow(s.name, episodes, checked = selected?.contains(s.number) ?: true) {
                                            val next = (selected ?: all).let { if (s.number in it) it - s.number else it + s.number }
                                            selected = if (next == all) null else next
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                item {
                    Box(Modifier.padding(start = side, end = side, top = 28.dp)) {
                        AdvancedSection(options, anime = isTv && d.isAnime, value = advanced, onChange = { advanced = it })
                    }
                }
            }

            DetailTopBar(d.displayTitle, scrolled = scrolled, onBack = onBack)
        }
    }
}

/**
 * Over the backdrop: just a back button on a dark disc. Once the header scrolls away the bar takes the ground colour
 * and shows the title, so content never runs under the status bar.
 */
@Composable
private fun DetailTopBar(title: String, scrolled: Boolean, onBack: () -> Unit) {
    val bar by animateFloatAsState(if (scrolled) 1f else 0f, tween(200), label = "bar")
    val ground = MaterialTheme.colorScheme.background
    Column(Modifier.fillMaxWidth().background(ground.copy(alpha = bar))) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.statusBarsPadding().padding(8.dp).fillMaxWidth(),
        ) {
            IconButton(
                onClick = onBack,
                colors = IconButtonDefaults.iconButtonColors(
                    containerColor = Mocha.Crust.copy(alpha = 0.6f * (1 - bar)), // over any backdrop, both themes
                    contentColor = lerp(Color.White, MaterialTheme.colorScheme.onSurface, bar),
                ),
            ) { HeroIcon(R.drawable.hi_arrow_left, contentDescription = stringResource(R.string.back)) }
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = bar),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = bar))
    }
}

/** Seerr's media header: the backdrop fades into the ground behind a centred poster, badges, title and facts. */
@Composable
private fun DetailHeader(d: TmdbItem, mediaType: String, queued: PendingRequest?) {
    val ground = MaterialTheme.colorScheme.background
    Box(Modifier.fillMaxWidth()) {
        if (d.backdropUrl != null) {
            AsyncImage(d.backdropUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().height(340.dp))
            Box(
                Modifier.fillMaxWidth().height(340.dp)
                    .background(Brush.verticalGradient(listOf(ground.copy(alpha = 0.47f), ground)))
            )
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp, end = 16.dp, top = 64.dp),
        ) {
            AsyncImage(
                d.posterUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(150.dp, 225.dp)
                    .shadow(16.dp, MaterialTheme.shapes.small)
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 20.dp, bottom = 8.dp)) {
                TypePill(mediaType)
                if (queued != null) StatusBadge(stringResource(if (queued.lastError != null) R.string.status_refused else R.string.status_queued), refused = queued.lastError != null)
            }
            Text(d.displayTitle, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
            val facts = listOf(d.year, d.genres.joinToString(", ") { it.name }).filter { it.isNotEmpty() }
            if (facts.isNotEmpty()) {
                Text(
                    facts.joinToString("  |  "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            queued?.lastError?.let {
                Text(stringResource(R.string.seerr_refused_reason, it), style = MaterialTheme.typography.bodySmall, color = LocalDibsColors.current.error.text, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}

@Composable
private fun Section(title: String, side: Dp, content: @Composable () -> Unit) {
    Column(Modifier.padding(start = side, end = side, top = 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
        content()
    }
}

/** null (all seasons) stays null; a selection is stored as an IntArray. */
private val SeasonSelectionSaver = Saver<Set<Int>?, IntArray>(save = { it?.toIntArray() }, restore = { it.toSet() })

@Composable
private fun SeasonRow(label: String, episodes: String?, checked: Boolean, onToggle: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = { onToggle() })
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
        if (episodes != null) {
            Text(episodes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 12.dp))
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.primary, checkedThumbColor = MaterialTheme.colorScheme.onPrimary),
        )
    }
}
