package io.github.benjaamonti.dibs.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.compositionLocalOf
import io.github.benjaamonti.dibs.data.UiText
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.benjaamonti.dibs.R
import io.github.benjaamonti.dibs.data.PendingRequest
import io.github.benjaamonti.dibs.data.RemoteRequest
import io.github.benjaamonti.dibs.data.TmdbItem

/** Content never gets wider than this: phones are unaffected, tablets get a centred column. */
val ContentMaxWidth = 640.dp

/** Side padding for a screen: 16dp, or more, so the content stays within [ContentMaxWidth]. */
fun BoxWithConstraintsScope.gutter(): Dp = maxOf(16.dp, (maxWidth - ContentMaxWidth) / 2)

/** A Heroicon (res/drawable/hi_*), tinted like any Material icon. */
@Composable
fun HeroIcon(@DrawableRes id: Int, contentDescription: String?, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) =
    Icon(painterResource(id), contentDescription, modifier, tint)

@Composable
fun mediaLabel(mediaType: String) = stringResource(if (mediaType == "tv") R.string.media_tv else R.string.media_movie)

/** A [UiText] in the language on screen. */
@Composable
fun UiText.text(): String = stringResource(id, *args.toTypedArray())

/** Seerr's bold indigo page heading. */
@Composable
fun PageHeader(text: String, modifier: Modifier = Modifier) =
    Text(text, style = MaterialTheme.typography.headlineMedium, color = LocalDibsColors.current.header, modifier = modifier)

/** Settings › Show MOVIE / SERIES: false hides every [TypePill]. */
val LocalShowTypePill = compositionLocalOf { true }

/** Top-left pill on posters: PELÍCULA light (Text), SERIE purple, 80 % fill with a solid border. */
@Composable
fun TypePill(mediaType: String, modifier: Modifier = Modifier) {
    if (!LocalShowTypePill.current) return // turned off in Settings
    val c = LocalDibsColors.current
    val (fill, border) = if (mediaType == "tv") c.tv to c.tv else c.movie to c.movieBorder
    Text(
        mediaLabel(mediaType).uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = if (mediaType == "tv") c.badgeInk else c.movieInk,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .background(fill, CircleShape) // solid: at 80 % white text over a light poster fell to 3.6:1
            .border(1.dp, border, CircleShape)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/** Top-right mini badge: a coloured circle with an icon (queued: yellow clock; refused: red mark). */
@Composable
fun StatusDot(refused: Boolean, modifier: Modifier = Modifier) {
    val c = LocalDibsColors.current
    if (refused) Dot(R.drawable.hi_exclamation_mini, c.refusedFill, c.refused, c.refusedInk, stringResource(R.string.status_refused_by_seerr), modifier)
    else Dot(R.drawable.hi_clock_mini, c.queued, c.queuedBorder, c.queuedInk, stringResource(R.string.status_queued), modifier)
}

/** Seerr's states in one colour set, the same on poster dots and text badges: (fill, border, ink). */
@Composable
private fun remoteColors(state: String): Triple<Color, Color, Color> {
    val c = LocalDibsColors.current
    return when (state) {
        "available" -> Triple(c.available, c.available, c.availableInk)
        "partial" -> Triple(c.partial, c.partial, c.partialInk) // not yellow: that's the phone's queue
        "declined" -> Triple(c.refusedFill, c.refused, c.refusedInk)
        else -> Triple(c.requested, c.requested, c.requestedInk) // requested, pending, processing: blue
    }
}

/** What Seerr has, as a mini badge on a poster: ✓ there, – partly, ✕ declined, a clock while on its way. */
@Composable
fun RemoteDot(state: String, modifier: Modifier = Modifier) {
    val (fill, border, ink) = remoteColors(state)
    val icon = when (state) {
        "available" -> R.drawable.hi_check_mini
        "partial" -> R.drawable.hi_minus_mini
        "declined" -> R.drawable.hi_x_mark_mini
        else -> R.drawable.hi_clock_mini
    }
    Dot(icon, fill, border, ink, remoteLabel(state), modifier)
}

/** What Seerr has, in words, next to a title: the same colours as [RemoteDot]. */
@Composable
fun RemoteBadge(state: String, modifier: Modifier = Modifier) {
    val (fill, border, ink) = remoteColors(state)
    Text(
        remoteLabel(state),
        style = MaterialTheme.typography.labelMedium,
        color = ink,
        modifier = modifier.background(fill, CircleShape).border(1.dp, border, CircleShape).padding(horizontal = 10.dp, vertical = 2.dp),
    )
}

@Composable
private fun Dot(icon: Int, fill: Color, border: Color, ink: Color, description: String, modifier: Modifier) =
    HeroIcon(
        icon,
        contentDescription = description,
        tint = ink,
        modifier = modifier
            .size(18.dp)
            .background(fill, CircleShape)
            .border(1.dp, border, CircleShape)
            .padding(2.dp),
    )

/** Seerr's status badge next to a title: rounded pill, solid fill, hairline border. */
@Composable
fun StatusBadge(text: String, refused: Boolean, modifier: Modifier = Modifier) {
    val c = LocalDibsColors.current
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = if (refused) c.refusedInk else c.queuedInk,
        modifier = modifier
            .background(if (refused) c.refusedFill else c.queued, CircleShape)
            .border(1.dp, if (refused) c.refused else c.queuedBorder, CircleShape)
            .padding(horizontal = 10.dp, vertical = 2.dp),
    )
}

/** Primary button: Seerr's shape (rounded-md, hairline), in pastel indigo with dark ink. */
@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val c = LocalDibsColors.current
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.small,
        border = BorderStroke(1.dp, if (enabled) c.buttonBorder else Color.Transparent),
        colors = ButtonDefaults.buttonColors(containerColor = c.button, contentColor = c.onButton),
        modifier = modifier.heightIn(min = 48.dp),
    ) { Text(text, style = MaterialTheme.typography.labelLarge) }
}

/** Seerr's alert: tinted fill, coloured hairline, title + text, optional trailing action. */
@Composable
fun SeerrAlert(
    colors: AlertColors,
    title: String,
    modifier: Modifier = Modifier,
    text: String? = null,
    action: (@Composable () -> Unit)? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite } // TalkBack reads it when it appears or changes
            .background(colors.container, MaterialTheme.shapes.medium)
            .border(1.dp, colors.border, MaterialTheme.shapes.medium)
            .padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = if (action == null) 16.dp else 4.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = colors.title)
            if (text != null) Text(text, style = MaterialTheme.typography.bodySmall, color = colors.text)
        }
        if (action != null) CompositionLocalProvider(LocalContentColor provides colors.title, content = action)
    }
}

/** Seerr's pill search field. */
@Composable
fun SearchPill(value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) =
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        singleLine = true,
        placeholder = { Text(stringResource(R.string.search_hint), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { HeroIcon(R.drawable.hi_magnifying_glass, contentDescription = null, modifier = Modifier.size(20.dp)) },
        shape = CircleShape,
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedLeadingIconColor = MaterialTheme.colorScheme.onSurface,
            focusedLeadingIconColor = MaterialTheme.colorScheme.onSurface,
            unfocusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
            focusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        modifier = modifier,
    )

/** Seerr's title card: just the poster, with the type pill and, when queued, the status dot (red if Seerr refused it); when Seerr has it, its state. */
@Composable
fun PosterCard(item: TmdbItem, queued: PendingRequest?, onClick: () -> Unit, modifier: Modifier = Modifier, remote: RemoteRequest? = null) {
    Card(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.aspectRatio(2f / 3f),
    ) {
        Box(Modifier.fillMaxSize()) {
            if (item.posterUrl == null) {
                Text(
                    item.displayTitle,
                    style = MaterialTheme.typography.titleSmall,
                    textAlign = TextAlign.Center,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.Center).padding(12.dp),
                )
            }
            AsyncImage(
                model = item.posterUrl,
                contentDescription = listOf(item.displayTitle, item.year).filter { it.isNotEmpty() }.joinToString(", "),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            // The pill keeps clear of the dot's corner, so at large font scales it truncates instead of overlapping.
            TypePill(item.mediaType, Modifier.align(Alignment.TopStart).padding(start = 8.dp, top = 8.dp, end = if (queued != null || remote != null) 30.dp else 8.dp))
            // The phone's queue first: a request waiting there is the newer news.
            if (queued != null) StatusDot(refused = queued.lastError != null, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp))
            else if (remote != null) RemoteDot(remote.state, Modifier.align(Alignment.TopEnd).padding(8.dp))
        }
    }
}
