package io.github.benjaamonti.dibs.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.benjaamonti.dibs.R
import io.github.benjaamonti.dibs.data.PendingRequest
import io.github.benjaamonti.dibs.data.ServerStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PendingScreen(
    pending: List<PendingRequest>,
    serverStatus: ServerStatus,
    onSendNow: () -> Unit,
    onCancel: (PendingRequest) -> Unit,
    onOpen: (PendingRequest) -> Unit,
) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val side = gutter() // tablets: a centred column, still scrollable from anywhere
    LazyColumn(
        contentPadding = PaddingValues(start = side, end = side, top = 28.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    PageHeader(stringResource(R.string.tab_pending))
                    Text(
                        if (pending.isEmpty()) stringResource(R.string.nothing_waiting)
                        else pluralStringResource(R.plurals.requests_waiting, pending.size, pending.size),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (pending.isNotEmpty() && serverStatus == ServerStatus.ONLINE) PrimaryButton(stringResource(R.string.send_now), onSendNow)
            }
        }


        if (pending.isEmpty()) {
            item {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(top = 48.dp, start = 16.dp, end = 16.dp),
                ) {
                    HeroIcon(R.drawable.hi_clock_outline, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(R.string.queue_empty), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                }
            }
        } else {
            items(pending, key = { it.id }) { item ->
                RequestCard(item = item, onOpen = { onOpen(item) }, onCancel = { onCancel(item) })
            }
        }
    }
}

/** Seerr's request card: title, badges and facts on the left, the poster on the right. */
@Composable
fun RequestCard(item: PendingRequest, onOpen: () -> Unit, onCancel: () -> Unit) {
    val dateFormat = remember { SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()) }
    val refused = item.lastError != null
    val removeLabel = stringResource(R.string.remove_description, item.title) // TalkBack: which one, when several cards say the same
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant // 5.5:1 or more on the card in both palettes

    Card(
        onClick = onOpen, // detail, where a TV show's seasons can be changed
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp, end = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    item.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TypePill(item.mediaType)
                    StatusBadge(stringResource(if (refused) R.string.status_refused else R.string.status_queued), refused)
                }
                if (item.mediaType == "tv") {
                    Text(seasonsLabel(item.seasons, seasonWords()), style = MaterialTheme.typography.bodySmall, color = secondary)
                }
                item.lastError?.let { Text(stringResource(R.string.seerr_refused_reason, it), style = MaterialTheme.typography.bodySmall, color = LocalDibsColors.current.error.text) }
                Text(
                    stringResource(R.string.queued_since, dateFormat.format(Date(item.createdAt))),
                    style = MaterialTheme.typography.bodySmall,
                    color = secondary,
                )
                TextButton(
                    onClick = onCancel, // no dialog: the app offers "Deshacer" right after
                    colors = ButtonDefaults.textButtonColors(contentColor = LocalDibsColors.current.error.text),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    modifier = Modifier.offset(x = (-8).dp), // text lines up with the column, the touch area doesn't shrink
                ) {
                    HeroIcon(R.drawable.hi_trash, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(
                        stringResource(R.string.remove),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(start = 6.dp).semantics { contentDescription = removeLabel },
                    )
                }
            }
            AsyncImage(
                model = item.posterUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .width(72.dp)
                    .aspectRatio(2f / 3f)
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            )
        }
    }
}

/** The words [seasonsLabel] uses: from resources in the app, plain strings in tests. Formats take "%1$s". */
internal class SeasonWords(val all: String, val numbered: String, val specials: String, val withSpecials: String)

@Composable
private fun seasonWords() = SeasonWords(
    stringResource(R.string.all_seasons), stringResource(R.string.seasons_list),
    stringResource(R.string.specials), stringResource(R.string.seasons_plus_specials),
)

/** Pending card text for a TV request: null = all, "0,1,3" → "Temporadas 1, 3 + especiales". */
internal fun seasonsLabel(seasons: String?, w: SeasonWords): String {
    if (seasons == null) return w.all
    val numbers = seasons.split(",")
    val regular = numbers.filter { it != "0" }.takeIf { it.isNotEmpty() }?.let { w.numbered.format(it.joinToString(", ")) }
    return when {
        "0" !in numbers -> regular!!
        regular == null -> w.specials
        else -> w.withSpecials.format(regular)
    }
}
