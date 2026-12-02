package io.github.benjaamonti.dibs.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.benjaamonti.dibs.R
import io.github.benjaamonti.dibs.data.Episode
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import io.github.benjaamonti.dibs.data.TmdbItem

/** Seerr's info panel: facts as label / value rows. Rows TMDB has nothing for are left out. */
@Composable
internal fun InfoTable(d: TmdbItem, isTv: Boolean, region: String, locale: Locale) {
    fun date(iso: String?) = iso?.takeIf { it.isNotBlank() }?.let {
        runCatching { LocalDate.parse(it.take(10)).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale)) }.getOrNull()
    }
    val money = remember(locale) { NumberFormat.getCurrencyInstance(Locale.US).apply { maximumFractionDigits = 0 } }
    val crew = d.credits?.crew.orEmpty()
    fun crewOf(vararg jobs: String) = crew.filter { it.job in jobs }.map { it.name }.distinct().joinToString(", ")
    val releases = d.releases(region).mapNotNull { (type, iso) ->
        date(iso)?.let { stringResource(when (type) { 3 -> R.string.release_theatrical; 4 -> R.string.release_digital; else -> R.string.release_physical }) + ": " + it }
    }
    val rows = listOf(
        "TMDB" to d.tmdbPercent?.let { "$it%" },
        stringResource(R.string.original_title) to d.originalDisplayTitle,
        stringResource(R.string.series_type) to if (!isTv) null else if (d.isAnime) stringResource(R.string.series_type_anime) else d.type,
        stringResource(R.string.status) to d.status,
        stringResource(if (isTv) R.string.first_air_date else R.string.release_dates) to
            if (isTv) date(d.firstAirDate) else releases.joinToString("\n").ifEmpty { date(d.releaseDate) },
        stringResource(R.string.last_air_date) to if (isTv) date(d.lastAirDate) else null,
        stringResource(if (isTv) R.string.episode_runtime else R.string.runtime) to d.minutes?.let { pluralStringResource(R.plurals.minutes, it, it) },
        stringResource(R.string.episodes_total) to d.numberOfEpisodes.takeIf { isTv && it > 0 }?.toString(),
        stringResource(R.string.revenue) to d.revenue.takeIf { it > 0 }?.let(money::format),
        stringResource(R.string.budget) to d.budget.takeIf { it > 0 }?.let(money::format),
        stringResource(R.string.original_language) to d.originalLanguage?.takeIf { it.isNotBlank() }?.let { Locale(it).getDisplayLanguage(locale).replaceFirstChar(Char::titlecase) },
        stringResource(R.string.production_country) to d.productionCountries.joinToString(", ") { Locale("", it.iso).getDisplayCountry(locale).ifEmpty { it.name } },
        stringResource(R.string.director) to crewOf("Director"),
        stringResource(R.string.writers) to crewOf("Screenplay", "Writer"),
        stringResource(R.string.creators) to d.createdBy.joinToString(", ") { it.name },
        stringResource(if (isTv) R.string.network else R.string.studios) to (if (isTv) d.networks else d.productionCompanies).joinToString("\n") { it.name },
    ).mapNotNull { (k, v) -> v?.takeIf { it.isNotBlank() }?.let { k to it } }
    if (rows.isEmpty()) return
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column {
            rows.forEachIndexed { i, (k, v) ->
                if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(k, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(0.4f))
                    Text(v, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End, modifier = Modifier.weight(0.6f))
                }
            }
        }
    }
}

/** A season's episodes as Seerr lists them: number and title, air date, synopsis and a still. */
@Composable
internal fun EpisodeList(state: Result<List<Episode>>?, locale: Locale, onRetry: () -> Unit) {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    when {
        state == null -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp))
        state.isFailure -> Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 16.dp)) {
            Text(stringResource(R.string.episodes_failed), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            TextButton(onClick = onRetry) { Text(stringResource(R.string.retry)) }
        }
        else -> state.getOrThrow().forEachIndexed { i, e ->
            if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${e.number} - ${e.name}", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    runCatching { LocalDate.parse(e.airDate).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)) }.getOrNull()
                        ?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    e.overview?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                if (e.stillUrl != null) AsyncImage(e.stillUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(112.dp, 63.dp).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerHighest))
            }
        }
    }
}
