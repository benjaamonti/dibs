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
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontStyle
import io.github.benjaamonti.dibs.data.AppLanguage
import io.github.benjaamonti.dibs.data.Episode
import io.github.benjaamonti.dibs.data.RemoteRequest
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
    onQueue: (seasons: String?, advanced: Advanced) -> Unit,
    remote: RemoteRequest? = null, // what Seerr already has for this title
    episodes: Map<Int, Result<List<Episode>>> = emptyMap(), // by season, as the user opened them
    onLoadEpisodes: (Int) -> Unit = {},
    onOpenItem: (TmdbItem) -> Unit = {}, // another title (a collection's)
    watchlisted: Boolean = false, // on the user's Seerr watchlist (or about to be)
    onWatchlist: (Boolean) -> Unit = {},
) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val side = gutter() // tablets: a centred column; the backdrop still runs edge to edge
    // Show the search data right away, swap in the full details once loaded.
    val d = detail?.getOrNull() ?: item
    val isTv = item.mediaType == "tv"
    val seasons = d.seasons // season 0 = specials; Seerr refuses them unless "special episodes" is enabled there
    val taken = remote?.seasons?.split(",")?.map(String::toInt)?.toSet().orEmpty() // seasons Seerr already has: not requestable again
    val all = seasons.map { it.number }.toSet() - taken
    val initial = queued?.seasons?.split(",")?.map(String::toInt)?.toSet() // null = all seasons
    var selected by rememberSaveable(item.id, queued?.seasons, stateSaver = SeasonSelectionSaver) { mutableStateOf(initial) }
    val initialAdvanced = queued?.advanced ?: Advanced()
    var advanced by rememberSaveable(item.id, queued?.profileId, queued?.rootFolder, queued?.tags, stateSaver = AdvancedSaver) { mutableStateOf(initialAdvanced) }
    val context = LocalContext.current
    val locale = remember { AppLanguage.locale(context) }
    val region = locale.country.ifEmpty { "US" }
    val uri = LocalUriHandler.current
    var openSeason by rememberSaveable(item.id) { mutableStateOf<Int?>(null) }
    val onSeerr = remote != null && (!isTv || all.isEmpty()) // a show can still get the seasons Seerr lacks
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
                            queued == null && onSeerr -> stringResource(R.string.already_on_seerr)
                            queued == null -> stringResource(R.string.request)
                            changed -> stringResource(R.string.update_seasons)
                            queued.lastError != null -> stringResource(R.string.refused_retrying) // the reason is under the title
                            else -> stringResource(R.string.already_queued)
                        },
                        onClick = { onQueue((selected ?: all.takeIf { taken.isNotEmpty() })?.sorted()?.joinToString(","), advanced) },
                        enabled = ((queued == null && !onSeerr) || changed) && selected?.isEmpty() != true,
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
                item { DetailHeader(d, item.mediaType, queued, remote, region) }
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
                item { Section(stringResource(R.string.details), side) { InfoTable(d, isTv, region, locale) } }
                val providers = d.providers(region)
                if (providers.isNotEmpty()) {
                    item {
                        Section(stringResource(R.string.streaming_on), side) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                providers.forEach { AsyncImage(it.logoUrl, contentDescription = it.name, modifier = Modifier.size(44.dp).clip(MaterialTheme.shapes.small)) }
                            }
                        }
                    }
                }
                item {
                    Section(stringResource(R.string.links), side) {
                        val links = listOfNotNull(
                            "TMDB" to "https://www.themoviedb.org/${item.mediaType}/${item.id}",
                            (d.imdbId ?: d.externalIds?.imdb)?.let { "IMDb" to "https://www.imdb.com/title/$it" },
                            d.externalIds?.tvdb?.let { "TheTVDB" to "https://www.thetvdb.com/?tab=series&id=$it" },
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { links.forEach { (n, u) -> OutlinedButton(onClick = { uri.openUri(u) }) { Text(n) } } }
                    }
                }
                val parts = d.collectionParts.filter { it.id != item.id }
                if (parts.isNotEmpty()) {
                    item {
                        Section(d.collection?.name ?: stringResource(R.string.collection), side) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                parts.forEach { p ->
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth().clickable { onOpenItem(p) }) {
                                        AsyncImage(p.posterUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(48.dp, 72.dp).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerHighest))
                                        Column {
                                            Text(p.displayTitle, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                                            Text(p.year, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                val cast = d.credits?.cast.orEmpty().take(15)
                if (cast.isNotEmpty()) {
                    item {
                        Section(stringResource(R.string.cast), side) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(cast) { p ->
                                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(84.dp)) {
                                        AsyncImage(p.photoUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(64.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest))
                                        Text(p.name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        p.character?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                                    }
                                }
                            }
                        }
                    }
                }
                for ((titleRes, list) in listOf(R.string.recommendations to d.recommendations, R.string.similar to d.similar)) {
                    val shown = list?.results.orEmpty()
                    if (shown.isNotEmpty()) item(key = titleRes) {
                        Section(stringResource(titleRes), side) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(shown, key = { it.id }) { p ->
                                    Column(Modifier.width(110.dp).clickable { onOpenItem(p) }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        AsyncImage(p.posterUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerHighest))
                                        Text(p.displayTitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
                val keywords = (d.keywords?.let { it.results + it.keywords }).orEmpty().map { it.name }.filter { it.isNotBlank() }
                if (keywords.isNotEmpty()) {
                    item { Section(stringResource(R.string.keywords), side) { Text(keywords.joinToString(", "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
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
                                    SeasonRow(stringResource(R.string.all_seasons), null, checked = selected == null, expanded = false, onExpand = null, locked = false) {
                                        selected = if (selected == null) emptySet() else null
                                    }
                                    seasons.forEach { s ->
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                        val episodeCount = pluralStringResource(R.plurals.episodes, s.episodeCount, s.episodeCount)
                                        val open = openSeason == s.number
                                        SeasonRow(s.name, episodeCount, checked = s.number !in taken && (selected?.contains(s.number) ?: true), locked = s.number in taken, expanded = open, onExpand = {
                                            openSeason = if (open) null else s.number
                                            if (!open) onLoadEpisodes(s.number)
                                        }) {
                                            val next = (selected ?: all).let { if (s.number in it) it - s.number else it + s.number }
                                            selected = if (next == all) null else next
                                        }
                                        if (open) EpisodeList(episodes[s.number], locale) { onLoadEpisodes(s.number) }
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

            DetailTopBar(d.displayTitle, scrolled = scrolled, onBack = onBack, watchlisted = watchlisted, onWatchlist = onWatchlist)
        }
    }
}

/**
 * Over the backdrop: just a back button on a dark disc. Once the header scrolls away the bar takes the ground colour
 * and shows the title, so content never runs under the status bar.
 */
@Composable
private fun DetailTopBar(title: String, scrolled: Boolean, onBack: () -> Unit, watchlisted: Boolean, onWatchlist: (Boolean) -> Unit) {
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
                modifier = Modifier.padding(start = 8.dp).weight(1f),
            )
            // Seerr's watchlist star, as a screen action. Works offline: it syncs later.
            val disc = Mocha.Crust.copy(alpha = 0.6f * (1 - bar))
            IconToggleButton(
                checked = watchlisted,
                onCheckedChange = onWatchlist,
                colors = IconButtonDefaults.iconToggleButtonColors(
                    containerColor = disc,
                    contentColor = lerp(Color.White, MaterialTheme.colorScheme.onSurface, bar),
                    checkedContainerColor = disc,
                    checkedContentColor = lerp(Mocha.Lavender, MaterialTheme.colorScheme.primary, bar), // the accent; yellow means "waiting on this phone"
                ),
            ) {
                HeroIcon(if (watchlisted) R.drawable.hi_star_solid else R.drawable.hi_star_outline, contentDescription = stringResource(R.string.watchlist_star))
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = bar))
    }
}

/** Seerr's media header: the backdrop fades into the ground behind a centred poster, badges, title and facts. */
@Composable
private fun DetailHeader(d: TmdbItem, mediaType: String, queued: PendingRequest?, remote: RemoteRequest?, region: String) {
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
                if (remote != null) RemoteBadge(remote.state)
                if (queued != null) StatusBadge(stringResource(if (queued.lastError != null) R.string.status_refused else R.string.status_queued), refused = queued.lastError != null)
            }
            Text(d.displayTitle, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
            val facts = listOf(d.certification(region).orEmpty(), d.year, d.minutes?.let { pluralStringResource(R.plurals.minutes, it, it) }.orEmpty(), d.genres.joinToString(", ") { it.name }).filter { it.isNotEmpty() }
            if (facts.isNotEmpty()) {
                Text(
                    facts.joinToString("  |  "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            d.tagline?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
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
private fun SeasonRow(label: String, episodes: String?, checked: Boolean, locked: Boolean, expanded: Boolean, onExpand: (() -> Unit)?, onToggle: () -> Unit) {
    val context = LocalContext.current
    val lockedMessage = stringResource(R.string.season_on_seerr)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .then(
                // A season Seerr has can't be asked for again: a tap only says so, the episodes stay one tap away.
                if (locked) Modifier.clickable { Toast.makeText(context, lockedMessage, Toast.LENGTH_SHORT).show() }
                else Modifier.toggleable(value = checked, role = Role.Switch, onValueChange = { onToggle() })
            )
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
        if (episodes != null) {
            Text(episodes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 12.dp))
        }
        if (onExpand != null) IconButton(onClick = onExpand, modifier = Modifier.padding(end = 4.dp)) {
            HeroIcon(
                R.drawable.hi_chevron_down,
                contentDescription = stringResource(if (expanded) R.string.hide_episodes else R.string.show_episodes),
                modifier = Modifier.rotate(if (expanded) 180f else 0f),
            )
        }
        Switch(
            checked = checked,
            enabled = !locked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.primary, checkedThumbColor = MaterialTheme.colorScheme.onPrimary),
        )
    }
}
