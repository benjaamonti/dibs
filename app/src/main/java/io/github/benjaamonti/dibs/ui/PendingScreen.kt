package io.github.benjaamonti.dibs.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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
import android.text.format.DateUtils
import io.github.benjaamonti.dibs.data.PendingRequest
import io.github.benjaamonti.dibs.data.RemoteRequest
import io.github.benjaamonti.dibs.data.SwipeAction
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.CustomAccessibilityAction
import kotlinx.coroutines.launch
import androidx.compose.ui.semantics.customActions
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
    remote: List<RemoteRequest> = emptyList(),
    onOpenRemote: (RemoteRequest) -> Unit = {},
    onDeleteRemote: (RemoteRequest, Boolean) -> Unit = { _, _ -> }, // (request, also its files)
    swipeLeft: SwipeAction = SwipeAction.NONE, // what a swipe on a Seerr request does, from Settings
    swipeRight: SwipeAction = SwipeAction.NONE,
    confirms: (SwipeAction) -> Boolean = { true }, // ask before it (Settings)
) = BoxWithConstraints(Modifier.fillMaxSize()) {
    // Which card and action the dialog is for, as "tv:1399:true": a key survives rotation, the card is looked up again.
    var confirmKey by rememberSaveable { mutableStateOf<String?>(null) }
    val confirm = confirmKey?.split(":")?.let { (type, id, withMedia) ->
        remote.find { it.mediaType == type && it.tmdbId == id.toInt() }?.let { it to withMedia.toBoolean() }
    }
    confirm?.let { (r, withMedia) ->
        AlertDialog(
            onDismissRequest = { confirmKey = null },
            text = { Text(stringResource(if (withMedia) R.string.remove_media_confirm else R.string.delete_request_confirm, r.title)) },
            confirmButton = {
                TextButton(onClick = { onDeleteRemote(r, withMedia); confirmKey = null }, colors = ButtonDefaults.textButtonColors(contentColor = LocalDibsColors.current.error.text)) {
                    Text(stringResource(if (withMedia) mediaRemoveLabel(r) else R.string.delete_request))
                }
            },
            dismissButton = { TextButton(onClick = { confirmKey = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    val side = gutter() // tablets: a centred column, still scrollable from anywhere
    LazyColumn(
        contentPadding = PaddingValues(start = side, end = side, top = 28.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item { PageHeader(stringResource(R.string.tab_pending)) }

        // Only while something is on this phone and not yet on Seerr; once sent, it shows up in the list below.
        if (pending.isNotEmpty()) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        SectionTitle(stringResource(R.string.pending_section))
                        Text(
                            pluralStringResource(R.plurals.requests_waiting, pending.size, pending.size),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (serverStatus == ServerStatus.ONLINE) PrimaryButton(stringResource(R.string.send_now), onSendNow)
                }
            }
            items(pending, key = { "p${it.id}" }) { item ->
                RequestCard(item = item, onOpen = { onOpen(item) }, onCancel = { onCancel(item) })
            }
            item { SectionTitle(stringResource(R.string.on_seerr), Modifier.padding(top = 12.dp)) }
        }
        if (remote.isEmpty()) {
            item { Text(stringResource(R.string.nothing_on_seerr), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else {
            items(remote, key = { "r${it.mediaType}${it.tmdbId}" }) { RemoteCard(
                    it,
                    left = swipeLeft.takeIf { serverStatus == ServerStatus.ONLINE } ?: SwipeAction.NONE, // they act on the server: only while it answers
                    right = swipeRight.takeIf { serverStatus == ServerStatus.ONLINE } ?: SwipeAction.NONE,
                    onClick = { onOpenRemote(it) },
                    onAction = { action ->
                        val withMedia = action == SwipeAction.REMOVE_MEDIA
                        if (confirms(action)) confirmKey = "${it.mediaType}:${it.tmdbId}:$withMedia" else onDeleteRemote(it, withMedia)
                    },
                ) }
        }
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) =
    Text(text, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface, modifier = modifier)

private fun mediaRemoveLabel(r: RemoteRequest) = if (r.mediaType == "tv") R.string.remove_from_sonarr else R.string.remove_from_radarr

@Composable
internal fun remoteLabel(state: String) = stringResource(
    when (state) {
        "pending" -> R.string.remote_pending
        "processing" -> R.string.remote_processing
        "partial" -> R.string.remote_partial
        "available" -> R.string.remote_available
        "declined" -> R.string.remote_declined
        else -> R.string.remote_approved
    }
)

/** A request Seerr already has, as its Requests page lists it: poster, year, title, seasons, status and when. Swipe for [left] / [right]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RemoteCard(r: RemoteRequest, left: SwipeAction, right: SwipeAction, onClick: () -> Unit, onAction: (SwipeAction) -> Unit) {
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    val state = rememberSwipeToDismissBoxState()
    val scope = rememberCoroutineScope()
    val labels = listOf(left, right).filter { it != SwipeAction.NONE }.distinct().associateWith { swipeLabel(it, r) }
    SwipeToDismissBox(
        state = state,
        enableDismissFromEndToStart = left != SwipeAction.NONE,
        enableDismissFromStartToEnd = right != SwipeAction.NONE,
        onDismiss = { direction -> // once per swipe, when it's let go past the threshold
            onAction(if (direction == SwipeToDismissBoxValue.EndToStart) left else right)
            scope.launch { state.snapTo(SwipeToDismissBoxValue.Settled) } // straight back, no slow slide: the dialog (if any) is the next thing seen
        },
        backgroundContent = {
            // Icon only: a yellow ✕ takes back the request, a red bin deletes the files.
            val toLeft = state.dismissDirection == SwipeToDismissBoxValue.EndToStart
            val action = if (state.dismissDirection == SwipeToDismissBoxValue.Settled) SwipeAction.NONE else if (toLeft) left else right
            val c = LocalDibsColors.current
            val (fill, ink, icon) = when (action) {
                SwipeAction.REMOVE_MEDIA -> Triple(c.refusedFill, c.refusedInk, R.drawable.hi_trash)
                SwipeAction.DELETE_REQUEST -> Triple(c.queued, c.queuedInk, R.drawable.hi_x_mark)
                SwipeAction.NONE -> Triple(Color.Transparent, Color.Transparent, null)
            }
            Box(
                contentAlignment = if (toLeft) Alignment.CenterEnd else Alignment.CenterStart,
                modifier = Modifier.fillMaxSize().clip(MaterialTheme.shapes.medium).background(fill).padding(horizontal = 28.dp),
            ) {
                if (icon != null) HeroIcon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(28.dp))
            }
        },
    ) {
        Card(
            onClick = onClick,
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            // TalkBack can't swipe a card: the same actions, as actions.
            modifier = Modifier.fillMaxWidth().semantics { customActions = labels.map { (a, label) -> CustomAccessibilityAction(label) { onAction(a); true } } },
        ) {
            Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AsyncImage(
                    model = r.posterUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.width(56.dp).aspectRatio(2f / 3f).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerHighest),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (r.year.isNotEmpty()) Text(r.year, style = MaterialTheme.typography.bodySmall, color = secondary)
                    Text(r.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (r.mediaType == "tv" && r.seasons != null) Text(seasonsLabel(r.seasons, seasonWords()), style = MaterialTheme.typography.bodySmall, color = secondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        TypePill(r.mediaType)
                        RemoteBadge(r.state)
                    }
                    if (r.requestedAt > 0) {
                        val ago = DateUtils.getRelativeTimeSpanString(r.requestedAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
                        Text(stringResource(R.string.requested_ago, ago.toString()), style = MaterialTheme.typography.bodySmall, color = secondary)
                    }
                }
            }
        }
    }
}

/** A remove action as the swipe and the confirmation name it ("Remove from Radarr" for a movie). */
@Composable
private fun swipeLabel(action: SwipeAction, r: RemoteRequest) =
    stringResource(if (action == SwipeAction.REMOVE_MEDIA) mediaRemoveLabel(r) else R.string.delete_request)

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
internal class SeasonWords(val all: String, val numbered: String, val specials: String, val withSpecials: String, val one: String = numbered)

@Composable
private fun seasonWords() = SeasonWords(
    stringResource(R.string.all_seasons), stringResource(R.string.seasons_list),
    stringResource(R.string.specials), stringResource(R.string.seasons_plus_specials), stringResource(R.string.season_one),
)

/** Pending card text for a TV request: null = all, "0,1,3" → "Temporadas 1, 3 + especiales". */
internal fun seasonsLabel(seasons: String?, w: SeasonWords): String {
    if (seasons == null) return w.all
    val numbers = seasons.split(",")
    val regular = numbers.filter { it != "0" }.takeIf { it.isNotEmpty() }?.let { (if (it.size == 1) w.one else w.numbered).format(it.joinToString(", ")) }
    return when {
        "0" !in numbers -> regular!!
        regular == null -> w.specials
        else -> w.withSpecials.format(regular)
    }
}
