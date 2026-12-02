package io.github.benjaamonti.dibs.ui

import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.benjaamonti.dibs.R
import io.github.benjaamonti.dibs.data.Config
import io.github.benjaamonti.dibs.data.SwipeAction
import io.github.benjaamonti.dibs.data.ServerStatus
import io.github.benjaamonti.dibs.data.normalizeSeerrUrl

/**
 * What Ajustes is editing, held by the ViewModel so it survives switching tabs and rotating. In memory only:
 * typed keys never go into the saved instance state. A save starts a fresh draft from the saved config.
 */
class SettingsDraft(saved: Config) {
    var url by mutableStateOf(saved.seerrUrl)
    val key = TextFieldState(saved.seerrKey)
    val tmdb = TextFieldState(saved.tmdbToken)
    var wifiOnly by mutableStateOf(saved.wifiOnly)

    /** What a save would store; null while the URL isn't valid. */
    fun toConfig(): Config? = normalizeSeerrUrl(url)?.let { Config(it, key.text.toString(), tmdb.text.toString(), wifiOnly) }
}

/** The connection fields, shared by Ajustes and the first-run setup. */
@Composable
internal fun SeerrUrlField(draft: SettingsDraft) {
    val valid = normalizeSeerrUrl(draft.url) != null
    Field(stringResource(R.string.server_url)) { name ->
        OutlinedTextField(
            value = draft.url,
            onValueChange = { draft.url = it },
            placeholder = { Text("http://192.168.1.10:5055") },
            singleLine = true,
            isError = !valid,
            supportingText = { Text(stringResource(if (valid) R.string.url_scheme_added else R.string.url_invalid)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
            shape = MaterialTheme.shapes.small,
            colors = fieldColors(),
            modifier = name,
        )
    }
}

@Composable
internal fun SeerrKeyField(draft: SettingsDraft) = Field(stringResource(R.string.api_key)) { name ->
    OutlinedSecureTextField(
        state = draft.key,
        supportingText = { Text(stringResource(R.string.api_key_help)) },
        textObfuscationMode = TextObfuscationMode.Hidden,
        shape = MaterialTheme.shapes.small,
        colors = fieldColors(),
        modifier = name,
    )
}

@Composable
internal fun TmdbTokenField(draft: SettingsDraft) = Field(stringResource(R.string.tmdb_token)) { name ->
    OutlinedSecureTextField(
        state = draft.tmdb,
        supportingText = { Text(stringResource(R.string.tmdb_token_help)) },
        textObfuscationMode = TextObfuscationMode.Hidden,
        shape = MaterialTheme.shapes.small,
        colors = fieldColors(),
        modifier = name,
    )
}

@Composable
fun SettingsScreen(
    draft: SettingsDraft?, // null = config still loading
    serverStatus: ServerStatus,
    onRefreshServer: () -> Unit,
    hasNotifPermission: Boolean,
    onEnableNotifications: () -> Unit,
    language: String, // "" = follow the system, else "es" / "en"
    onLanguageChange: (String) -> Unit,
    swipeLeft: SwipeAction = SwipeAction.DELETE_REQUEST,
    swipeRight: SwipeAction = SwipeAction.NONE,
    onSwipeChange: (left: Boolean, SwipeAction) -> Unit = { _, _ -> },
    showTypePill: Boolean = true,
    onShowTypePill: (Boolean) -> Unit = {},
    askRequest: Boolean = true,
    askFiles: Boolean = true,
    onAskChange: (SwipeAction, ask: Boolean) -> Unit = { _, _ -> },
    onSave: (Config) -> Unit,
) {
    if (draft == null) return

    var wifiOnly by draft::wifiOnly
    val config = draft.toConfig() // null = can't be saved

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val side = gutter() // tablets: a centred column, still scrollable from anywhere
        Column(
            verticalArrangement = Arrangement.spacedBy(24.dp),
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(start = side, end = side, top = 28.dp, bottom = 24.dp),
        ) {
            PageHeader(stringResource(R.string.tab_settings))

            Group("Seerr") {
                ServerStatusAlert(serverStatus, onRefreshServer) // the one place the connection shows, next to what sets it up
                SeerrUrlField(draft)
                SeerrKeyField(draft)
            }

            Group("TMDB") { TmdbTokenField(draft) }

            Group(stringResource(R.string.delivery)) {
                // Off the main screens (user's call): the prompt lives with the delivery settings it is about.
                if (!hasNotifPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    SeerrAlert(
                        LocalDibsColors.current.info,
                        stringResource(R.string.notifications_off),
                        text = stringResource(R.string.notifications_off_body),
                    ) {
                        TextButton(onClick = onEnableNotifications, colors = ButtonDefaults.textButtonColors(contentColor = LocalDibsColors.current.info.title)) {
                            Text(stringResource(R.string.turn_on))
                        }
                    }
                }
                SwitchRow(stringResource(R.string.wifi_only), stringResource(R.string.wifi_only_help), wifiOnly) { wifiOnly = it }
            }

            PrimaryButton(
                stringResource(R.string.save),
                onClick = { config?.let(onSave) },
                enabled = config != null,
                modifier = Modifier.fillMaxWidth(),
            )

            // Outside the form: it applies at once, it doesn't wait for "Guardar".
            Group(stringResource(R.string.language)) { LanguagePicker(language, onLanguageChange) }

            Group(stringResource(R.string.display)) {
                SwitchRow(stringResource(R.string.show_type_pill), stringResource(R.string.show_type_pill_help), showTypePill, onShowTypePill)
            }

            // Also outside the form, applied at once.
            Group(stringResource(R.string.swipe_actions)) {
                Text(stringResource(R.string.swipe_actions_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val actions = listOf(
                    SwipeAction.NONE to stringResource(R.string.swipe_none),
                    SwipeAction.DELETE_REQUEST to stringResource(R.string.delete_request),
                    SwipeAction.REMOVE_MEDIA to stringResource(R.string.swipe_remove_media),
                )
                Text(stringResource(R.string.swipe_left), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 8.dp))
                ChoicePicker(actions, swipeLeft) { onSwipeChange(true, it) }
                Text(stringResource(R.string.swipe_right), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 8.dp))
                ChoicePicker(actions, swipeRight) { onSwipeChange(false, it) }
                SwitchRow(stringResource(R.string.ask_delete_request), null, askRequest) { onAskChange(SwipeAction.DELETE_REQUEST, it) }
                SwitchRow(stringResource(R.string.ask_delete_files), stringResource(R.string.ask_delete_files_help), askFiles) { onAskChange(SwipeAction.REMOVE_MEDIA, it) }
            }

            Credits()
        }
    }
}

/** A setting that is on or off: the whole row toggles it. */
@Composable
private fun SwitchRow(title: String, help: String?, checked: Boolean, onChange: (Boolean) -> Unit) =
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 56.dp),
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            if (help != null) Text(help, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.primary, checkedThumbColor = MaterialTheme.colorScheme.onPrimary),
        )
    }

/** System, Español, English: each language named in itself, the system option in the current one. */
@Composable
private fun LanguagePicker(selected: String, onSelect: (String) -> Unit) =
    ChoicePicker(listOf("" to stringResource(R.string.language_system), "es" to "Español", "en" to "English"), selected, onSelect)

/** One choice of a few, as segmented buttons. */
@Composable
private fun <T> ChoicePicker(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    val c = LocalDibsColors.current
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { i, (tag, name) ->
            SegmentedButton(
                selected = tag == selected,
                onClick = { if (tag != selected) onSelect(tag) },
                shape = SegmentedButtonDefaults.itemShape(i, options.size),
                icon = {}, // the pastel fill marks the choice; no Material check mixed into the Heroicons
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = c.button,
                    activeContentColor = c.onButton,
                    activeBorderColor = MaterialTheme.colorScheme.outline,
                    inactiveContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    inactiveContentColor = MaterialTheme.colorScheme.onSurface,
                    inactiveBorderColor = MaterialTheme.colorScheme.outline,
                ),
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(name, style = MaterialTheme.typography.labelLarge) }
        }
    }
}

/** TMDB API terms §3: their logo (less prominent than the app's name) and the notice, inside the app. */
@Composable
private fun Credits() {
    val context = LocalContext.current
    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text(stringResource(R.string.credits), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 16.dp))
        Text("Dibs $version", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        Image(painterResource(R.drawable.tmdb_logo), contentDescription = "The Movie Database (TMDB)", modifier = Modifier.padding(top = 8.dp))
        Text(
            "This product uses TMDB and the TMDB APIs but is not endorsed, certified, or otherwise approved by TMDB.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Seerr's form row: the label sits above the input (no floating label). The input gets it as its accessible name. */
@Composable
private fun Field(label: String, input: @Composable (Modifier) -> Unit) =
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // Read once, as the input's name, not twice.
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.clearAndSetSemantics {})
        input(Modifier.fillMaxWidth().semantics { contentDescription = label })
    }

@Composable
internal fun Group(title: String, content: @Composable ColumnScope.() -> Unit) =
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
        content()
    }

/** Seerr's inputs: card-coloured fill, neutral hairline, indigo when focused. */
@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
)
