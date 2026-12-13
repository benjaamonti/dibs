package io.github.benjaamonti.dibs.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.annotation.StringRes
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.benjaamonti.dibs.R
import io.github.benjaamonti.dibs.data.AppLanguage
import io.github.benjaamonti.dibs.data.Onboarding
import io.github.benjaamonti.dibs.data.SwipeAction
import io.github.benjaamonti.dibs.data.SwipeActions
import io.github.benjaamonti.dibs.data.TypePills
import io.github.benjaamonti.dibs.data.TmdbItem
import io.github.benjaamonti.dibs.notifications.NotificationHelper
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    // The language chosen in Ajustes, over the system's (Android 13's per-app language only exists from API 33).
    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(AppLanguage.wrap(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        NotificationHelper.createNotificationChannel(this)
        setContent {
            DibsTheme {
                // Read before the first frame, like the language: no pill flashing in and out.
                var showTypePill by remember { mutableStateOf(TypePills.shown(this)) }
                CompositionLocalProvider(LocalShowTypePill provides showTypePill) {
                    App(onShowTypePill = { showTypePill = it; TypePills.set(this, it) })
                }
            }
        }
    }
}

/** The three destinations; Heroicons outline when idle, solid when selected, as in Seerr. */
private enum class Tab(@StringRes val label: Int, @DrawableRes val icon: Int, @DrawableRes val selectedIcon: Int) {
    DISCOVER(R.string.tab_discover, R.drawable.hi_sparkles_outline, R.drawable.hi_sparkles_solid),
    WATCHLIST(R.string.tab_watchlist, R.drawable.hi_star_outline, R.drawable.hi_star_solid),
    PENDING(R.string.tab_pending, R.drawable.hi_clock_outline, R.drawable.hi_clock_solid),
    SETTINGS(R.string.tab_settings, R.drawable.hi_cog_outline, R.drawable.hi_cog_solid),
}

@Composable
fun App(vm: MainViewModel = viewModel(), onShowTypePill: (Boolean) -> Unit = {}) {
    val results by vm.results.collectAsState()
    val pending by vm.pending.collectAsState()
    val remote by vm.remote.collectAsState()
    val watchlist by vm.watchlist.collectAsState()
    val episodes by vm.episodes.collectAsState()
    val error by vm.error.collectAsState()
    val loading by vm.loading.collectAsState()
    val settingsDraft by vm.settingsDraft.collectAsState()
    val seerrOptions by vm.seerrOptions.collectAsState()
    val cfg by vm.config.collectAsState()
    val serverStatus by vm.serverStatus.collectAsState()

    val context = LocalContext.current
    var swipeLeft by remember { mutableStateOf(SwipeActions.get(context, left = true)) }
    var swipeRight by remember { mutableStateOf(SwipeActions.get(context, left = false)) }
    var askRequest by remember { mutableStateOf(SwipeActions.confirms(context, SwipeAction.DELETE_REQUEST)) }
    var askFiles by remember { mutableStateOf(SwipeActions.confirms(context, SwipeAction.REMOVE_MEDIA)) }
    val activity = LocalActivity.current
    val resources = LocalResources.current
    var hasNotifPermission by remember {
        mutableStateOf(NotificationHelper.hasNotificationPermission(context))
    }
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPermission = granted
    }
    val lanPermission = "android.permission.ACCESS_LOCAL_NETWORK"
    val lanLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.checkServerStatus() }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 37 && context.checkSelfPermission(lanPermission) != PackageManager.PERMISSION_GRANTED) lanLauncher.launch(lanPermission)
    }
    // Re-read on return: it may have been turned on from the system settings
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        hasNotifPermission = NotificationHelper.hasNotificationPermission(context)
    }

    // Saveable: survive rotation (the open detail lives in the ViewModel)
    var tab by rememberSaveable { mutableStateOf(Tab.DISCOVER) }
    var query by rememberSaveable { mutableStateOf("") }
    val detailItem by vm.detailItem.collectAsState()
    val detail by vm.detail.collectAsState()
    val gridState = rememberLazyGridState() // hoisted: the grid keeps its scroll while a detail is open
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // First run, once: the notification question (the system dialog shows over the setup screen), then the setup.
    var firstRun by remember { mutableStateOf(!Onboarding.done(context)) }
    var askedNotifications by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(firstRun) {
        if (firstRun && !askedNotifications && !hasNotifPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            askedNotifications = true
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    val finishFirstRun = { Onboarding.finish(context); firstRun = false }
    if (firstRun) {
        val config = cfg ?: return // config still loading: no flash of the app behind the setup
        if (Onboarding.needsSetup(config)) {
            SetupScreen(settingsDraft, onSave = { vm.saveConfig(it); finishFirstRun() }, onSkip = finishFirstRun)
            return
        }
        LaunchedEffect(Unit) { finishFirstRun() } // already set up (an update from 1.0): straight in
    }

    // Debounced search; with empty query shows trending items
    LaunchedEffect(query, cfg) {
        if (cfg == null) return@LaunchedEffect
        if (query.isNotBlank()) delay(400)
        vm.search(query)
    }

    val open = detailItem
    if (open != null) {
        val queued = pending.find { it.tmdbId == open.id && it.mediaType == open.mediaType }
        BackHandler { vm.closeDetail() }
        DetailScreen(
            item = open,
            detail = detail,
            queued = queued,
            onBack = { vm.closeDetail() },
            onRetry = { vm.openDetail(open) },
            options = seerrOptions?.forType(open.mediaType),
            remote = remote.find { it.tmdbId == open.id && it.mediaType == open.mediaType },
            episodes = episodes,
            onLoadEpisodes = vm::loadEpisodes,
            onOpenItem = { vm.openDetail(it) },
            watchlisted = watchlist.any { it.tmdbId == open.id && it.mediaType == open.mediaType && it.shown },
            onWatchlist = { on -> vm.setWatchlisted(detail?.getOrNull() ?: open, on) }, // the details carry the poster
            onQueue = { seasons, advanced -> if (queued == null) vm.queue(open, seasons, advanced) else vm.updateRequest(queued, seasons, advanced) }
        )
        return
    }

    val focus = LocalFocusManager.current
    // The app's start: Descubrir, no search, the grid at the top of trending.
    val backToTrending = {
        tab = Tab.DISCOVER
        query = ""
        focus.clearFocus()
        scope.launch { gridState.animateScrollToItem(0) }
    }
    // Back from another tab returns to Descubrir with the search intact; from Descubrir it clears the search; then it leaves the app.
    // With the keyboard up, the first Back only hides it, as everywhere on Android: the results stay.
    val keyboardUp = WindowInsets.isImeVisible
    BackHandler(enabled = tab != Tab.DISCOVER || query.isNotEmpty()) { if (keyboardUp) focus.clearFocus() else if (tab != Tab.DISCOVER) tab = Tab.DISCOVER else backToTrending() }
    val doubleTap = LocalViewConfiguration.current.doubleTapTimeoutMillis
    var lastDiscoverTap by remember { mutableLongStateOf(0L) }
    // A double tap on Descubrir (only a double tap) does what Back does: back to the start.
    val selectTab = { t: Tab ->
        tab = t
        if (t == Tab.DISCOVER) {
            val now = SystemClock.uptimeMillis()
            if (now - lastDiscoverTap <= doubleTap) {
                backToTrending()
                lastDiscoverTap = 0L // a third quick tap starts a new pair
            } else {
                lastDiscoverTap = now
            }
        }
    }
    val wide = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() } >= 600.dp // tablets and landscape: navigation rail

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = { if (!wide) DibsNavigationBar(tab, pending.size, selectTab) },
    ) { pad ->
        Row(Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad)) {
            if (wide) DibsNavigationRail(tab, pending.size, selectTab)
            Box(Modifier.weight(1f)) {
                when (tab) {
                    Tab.DISCOVER -> DiscoverScreen(
                        query = query,
                        onQueryChange = { query = it },
                        results = results,
                        pending = pending,
                        error = error,
                        loading = loading,
                        onRetry = { vm.retry() },
                        needsSetup = cfg?.tmdbToken?.isBlank() == true,
                        onSetup = { tab = Tab.SETTINGS },
                        gridState = gridState,
                        onOpen = { vm.openDetail(it) },
                        onLoadMore = { vm.loadMore() },
                        remote = remote,
                    )
                    Tab.WATCHLIST -> WatchlistScreen(
                        rows = watchlist,
                        pending = pending,
                        remote = remote,
                        onOpen = { vm.openDetail(it) },
                    )
                    Tab.PENDING -> PendingScreen(
                        pending = pending,
                        serverStatus = serverStatus,
                        onSendNow = { vm.sendNow() },
                        remote = remote,
                        swipeLeft = swipeLeft,
                        swipeRight = swipeRight,
                        confirms = { if (it == SwipeAction.REMOVE_MEDIA) askFiles else askRequest },
                        onDeleteRemote = { r, withMedia ->
                            vm.deleteRemote(r, withMedia) { ok ->
                                if (!ok) scope.launch { snackbar.showSnackbar(resources.getString(R.string.delete_failed)) }
                            }
                        },
                        onOpenRemote = { vm.openDetail(TmdbItem(id = it.tmdbId, mediaType = it.mediaType, title = it.title)) },
                        onCancel = { request ->
                            vm.cancelRequest(request)
                            snackbar.currentSnackbarData?.dismiss() // a newer removal takes over the bar
                            scope.launch {
                                val undo = snackbar.showSnackbar(resources.getString(R.string.removed, request.title), actionLabel = resources.getString(R.string.undo), duration = SnackbarDuration.Long)
                                if (undo == SnackbarResult.ActionPerformed) vm.restoreRequest(request)
                            }
                        },
                        // The detail fills in the rest (poster, seasons) from TMDB
                        onOpen = { vm.openDetail(TmdbItem(id = it.tmdbId, mediaType = it.mediaType, title = it.title)) },
                    )
                    Tab.SETTINGS -> SettingsScreen(
                        draft = settingsDraft,
                        language = AppLanguage.tag(context),
                        onLanguageChange = { tag ->
                            AppLanguage.setTag(context, tag)
                            activity?.recreate() // every text re-reads in the new language; the ViewModel (and the Ajustes draft) survives
                        },
                        serverStatus = serverStatus,
                        swipeLeft = swipeLeft,
                        swipeRight = swipeRight,
                        onSwipeChange = { left, action ->
                            SwipeActions.set(context, left, action) // applies at once, like the language
                            if (left) swipeLeft = action else swipeRight = action
                        },
                        showTypePill = LocalShowTypePill.current,
                        onShowTypePill = onShowTypePill,
                        askRequest = askRequest,
                        askFiles = askFiles,
                        onAskChange = { action, ask ->
                            SwipeActions.setConfirms(context, action, ask)
                            if (action == SwipeAction.REMOVE_MEDIA) askFiles = ask else askRequest = ask
                        },
                        onRefreshServer = { vm.checkServerStatus() },
                        hasNotifPermission = hasNotifPermission,
                        // The app's notification settings: still works after the system stops showing the dialog (denied twice)
                        onEnableNotifications = {
                            context.startActivity(
                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                            )
                        },
                        onSave = {
                            val firstSetup = cfg?.tmdbToken.isNullOrBlank() && it.tmdbToken.isNotBlank()
                            vm.saveConfig(it)
                            if (firstSetup) tab = Tab.DISCOVER // straight to the catalog it just unlocked
                            scope.launch { snackbar.showSnackbar(resources.getString(R.string.settings_saved)) }
                        },
                    )
                }
            }
        }
    }
}

/** Bottom bar: dark navy in the dark theme (user's choice), white in light; pastel indigo when selected. */
@Composable
private fun DibsNavigationBar(selected: Tab, pendingCount: Int, onSelect: (Tab) -> Unit) {
    val c = LocalDibsColors.current
    Column {
        HorizontalDivider(color = c.navEdge)
        NavigationBar(containerColor = c.navBar, tonalElevation = 0.dp) {
            Tab.entries.forEach { t ->
                NavigationBarItem(
                    selected = t == selected,
                    onClick = { onSelect(t) },
                    icon = { TabIcon(t, t == selected, pendingCount) },
                    label = { Text(stringResource(t.label)) },
                    colors = navColors(),
                )
            }
        }
    }
}

@Composable
private fun DibsNavigationRail(selected: Tab, pendingCount: Int, onSelect: (Tab) -> Unit) {
    NavigationRail(containerColor = LocalDibsColors.current.navBar) {
        Tab.entries.forEach { t ->
            NavigationRailItem(
                selected = t == selected,
                onClick = { onSelect(t) },
                icon = { TabIcon(t, t == selected, pendingCount) },
                label = { Text(stringResource(t.label)) },
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.primary,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                ),
            )
        }
    }
}

@Composable
private fun TabIcon(t: Tab, selected: Boolean, pendingCount: Int) {
    val icon = @Composable { HeroIcon(if (selected) t.selectedIcon else t.icon, contentDescription = null) }
    if (t == Tab.PENDING && pendingCount > 0) {
        BadgedBox(badge = { Badge(containerColor = MaterialTheme.colorScheme.primary) { Text("$pendingCount") } }) { icon() }
    } else {
        icon()
    }
}

@Composable
private fun navColors() = NavigationBarItemDefaults.colors(
    selectedIconColor = MaterialTheme.colorScheme.primary,
    selectedTextColor = MaterialTheme.colorScheme.primary,
    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
    indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
)
