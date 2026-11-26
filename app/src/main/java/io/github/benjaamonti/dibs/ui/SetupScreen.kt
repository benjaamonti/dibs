package io.github.benjaamonti.dibs.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.benjaamonti.dibs.R
import io.github.benjaamonti.dibs.data.Config

/**
 * First run, right after the notification question: the connection, with the same fields as Ajustes (and the same
 * draft, so what's typed here is still there in Ajustes). Skippable: Descubrir then shows its setup prompt.
 */
@Composable
fun SetupScreen(draft: SettingsDraft?, onSave: (Config) -> Unit, onSkip: () -> Unit) {
    SecureWindow()
    if (draft == null) return
    val config = draft.toConfig() // null = the URL isn't valid yet

    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        val side = gutter()
        Column(
            verticalArrangement = Arrangement.spacedBy(24.dp),
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .systemBarsPadding()
                .imePadding()
                .padding(start = side, end = side, top = 40.dp, bottom = 24.dp),
        ) {
            Image(
                painterResource(R.mipmap.ic_launcher_foreground),
                contentDescription = null,
                modifier = Modifier.size(88.dp).clip(RoundedCornerShape(24.dp)).background(colorResource(R.color.ic_launcher_background))
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(24.dp)), // in dark the tile is the ground's colour
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PageHeader(stringResource(R.string.first_run_title))
                Text(stringResource(R.string.setup_intro), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Group("Seerr") {
                SeerrUrlField(draft)
                SeerrKeyField(draft)
            }
            Group("TMDB") { TmdbTokenField(draft) }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                PrimaryButton(stringResource(R.string.setup_save), onClick = { config?.let(onSave) }, enabled = config != null, modifier = Modifier.fillMaxWidth())
                TextButton(onClick = onSkip) { Text(stringResource(R.string.setup_later)) }
                Text(
                    stringResource(R.string.setup_later_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
