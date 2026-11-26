package io.github.benjaamonti.dibs.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.benjaamonti.dibs.R
import io.github.benjaamonti.dibs.data.Advanced
import io.github.benjaamonti.dibs.data.ServiceOptions

/** Survives rotation: tags as "1,3" ("" = none), null fields = Seerr's default. */
internal val AdvancedSaver = listSaver<Advanced, Any?>(
    save = { listOf(it.profileId, it.rootFolder, it.tags?.joinToString(",")) },
    restore = { Advanced(it[0] as Int?, it[1] as String?, (it[2] as String?)?.split(",")?.filter(String::isNotEmpty)?.map(String::toInt)) },
)

/**
 * Seerr's "Advanced" request choices, folded by default: untouched, the request goes with Seerr's defaults (anime ones
 * for anime). [options] are the server's last known profiles, folders and tags; null until Seerr has been seen online.
 */
@Composable
internal fun AdvancedSection(options: ServiceOptions?, anime: Boolean, value: Advanced, onChange: (Advanced) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val profile = value.profileId ?: options?.defaultProfile(anime)
    val tags = value.tags ?: options?.defaultTags(anime).orEmpty()
    val summary = if (options == null || value.isDefault) stringResource(R.string.advanced_seerr_defaults)
    else (listOfNotNull(options.profiles.firstOrNull { it.id == profile }?.name) + options.tags.filter { it.id in tags }.map { it.label }).joinToString(" · ")

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable { open = !open }.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.advanced), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                    Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                HeroIcon(R.drawable.hi_chevron_down, contentDescription = null, modifier = Modifier.rotate(if (open) 180f else 0f), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!open) return@Column
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (options == null) {
                    Text(stringResource(R.string.advanced_offline), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    return@Column
                }
                Picker(stringResource(R.string.quality_profile), options.profiles.map { it.id to it.name }, profile, options.defaultProfile(anime)) {
                    onChange(value.copy(profileId = it))
                }
                if (options.rootFolders.size > 1) { // one folder: nothing to choose, as in Seerr
                    val default = options.defaultFolder(anime)
                    Picker(stringResource(R.string.root_folder), options.rootFolders.map { it.path to it.path }, value.rootFolder ?: default, default) {
                        onChange(value.copy(rootFolder = it))
                    }
                }
                if (options.tags.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.tags), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                        val c = LocalDibsColors.current
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            options.tags.forEach { tag ->
                                val on = tag.id in tags
                                FilterChip(
                                    selected = on,
                                    onClick = { onChange(value.copy(tags = if (on) tags - tag.id else tags + tag.id)) },
                                    label = { Text(tag.label) },
                                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = c.button, selectedLabelColor = c.onButton),
                                )
                            }
                        }
                    }
                }
                if (!value.isDefault) {
                    TextButton(onClick = { onChange(Advanced()) }, modifier = Modifier.align(Alignment.Start)) { Text(stringResource(R.string.reset_to_defaults)) }
                }
            }
        }
    }
}

/** A labelled read-only dropdown, the label above it as in the rest of the app; the default option says so. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> Picker(label: String, items: List<Pair<T, String>>, selected: T?, default: T?, onPick: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val suffix = stringResource(R.string.default_suffix)
    val name = { key: T? -> items.firstOrNull { it.first == key }?.second.orEmpty().let { if (key == default) suffix.format(it) else it } }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
            OutlinedTextField(
                value = name(selected),
                onValueChange = {},
                readOnly = true,
                singleLine = true,
                trailingIcon = { HeroIcon(R.drawable.hi_chevron_down, contentDescription = null, modifier = Modifier.rotate(if (expanded) 180f else 0f)) },
                shape = MaterialTheme.shapes.small,
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                ),
                modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
            )
            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                items.forEach { (key, _) ->
                    DropdownMenuItem(text = { Text(name(key)) }, onClick = { onPick(key); expanded = false })
                }
            }
        }
    }
}
