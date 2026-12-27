package com.mono.launcher.ui

import android.content.pm.ShortcutInfo
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mono.launcher.data.AppEntry
import com.mono.launcher.data.AppKey
import com.mono.launcher.data.AppRepository
import com.mono.launcher.data.BackupManager
import com.mono.launcher.data.Focus
import com.mono.launcher.data.FocusState
import com.mono.launcher.data.FuzzyMatcher
import com.mono.launcher.data.LetterGroup
import com.mono.launcher.data.LetterIndex
import com.mono.launcher.data.MAX_FAVORITES
import com.mono.launcher.data.Settings
import com.mono.launcher.data.SettingsRepository
import com.mono.launcher.media.MediaRepository
import com.mono.launcher.media.MediaState
import com.mono.launcher.notifications.NotificationSource
import com.mono.launcher.notifications.NotificationState
import com.mono.launcher.notifications.NotificationStore
import com.mono.launcher.notifications.notificationSource
import com.mono.launcher.wallpaper.Wallpaper
import com.mono.launcher.wallpaper.WallpaperSetter
import com.mono.launcher.wallpaper.WallpaperTarget
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** Group label used for the separate work-profile section of the A–Z rail. */
const val WORK_GROUP = "▣"

/** Rail entry for the favorites list, shown first. */
const val FAVORITES_GROUP = "★"

data class AppLists(
    val favorites: List<AppEntry> = emptyList(),
    val visible: List<AppEntry> = emptyList(),
    val hidden: List<AppEntry> = emptyList(),
    val groups: List<LetterGroup> = emptyList(),
    /** Every installed app regardless of hidden/focus state (for settings pickers). */
    val all: List<AppEntry> = emptyList(),
)

data class HomeUiState(
    val loaded: Boolean = false,
    val settings: Settings = Settings(),
    val apps: AppLists = AppLists(),
    val notifications: Map<NotificationSource, NotificationState> = emptyMap(),
    val media: MediaState? = null,
    val focus: FocusState = FocusState(false),
)

sealed interface Overlay {
    data object None : Overlay
    data object Search : Overlay
    data object Settings : Overlay
    data class Actions(val app: AppEntry) : Overlay
    data class Rename(val app: AppEntry) : Overlay
    /** Short pause before opening an app marked as distracting. */
    data class Nudge(val app: AppEntry, val open: () -> Unit) : Overlay
    /** Choosing what focus hides, before starting it for the first time. */
    data class FocusSetup(val minutes: Int) : Overlay
    /** Mono's swipe-down panel. */
    data object Panel : Overlay
}

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val repo: AppRepository,
    private val settingsRepo: SettingsRepository,
    private val notificationStore: NotificationStore,
    private val mediaRepo: MediaRepository,
    private val backup: BackupManager,
    private val wallpapers: WallpaperSetter,
) : ViewModel() {

    /** Re-evaluates focus every minute while Home is observed (cheap; no background work). */
    private val minuteTicker = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(60_000L - System.currentTimeMillis() % 60_000L)
        }
    }

    private val focusState: StateFlow<FocusState> = combine(settingsRepo.settings, minuteTicker) { s, _ -> Focus.state(s) }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, FocusState(false))

    /** Packages hidden right now because focus is on. */
    private val focusHidden = combine(settingsRepo.settings, focusState) { s, f -> if (f.active) s.focusApps else emptySet() }
        .distinctUntilChanged()

    private val appLists = combine(repo.apps, focusHidden) { all, focusHide ->
        val visible = all.filterNot { it.isHidden || it.packageName in focusHide }
        val personal = visible.filterNot { it.isWorkProfile }
        val work = visible.filter { it.isWorkProfile }
        val favorites = visible.filter { it.isFavorite }.sortedBy { it.favoriteOrder ?: Int.MAX_VALUE }
        val groups = buildList {
            add(LetterGroup(FAVORITES_GROUP, favorites))
            addAll(LetterIndex.group(personal))
            if (work.isNotEmpty()) add(LetterGroup(WORK_GROUP, LetterIndex.group(work).flatMap { it.apps }))
        }
        AppLists(
            favorites = favorites,
            visible = visible,
            hidden = all.filter { it.isHidden }.sortedBy { it.displayLabel.lowercase() },
            groups = groups,
            all = all.sortedBy { it.displayLabel.lowercase() },
        )
    }.flowOn(Dispatchers.Default)

    val state: StateFlow<HomeUiState> = combine(
        appLists,
        settingsRepo.settings,
        notificationStore.bySource,
        mediaRepo.state,
        focusState,
    ) { lists, settings, notifs, media, focus ->
        val focusHide = if (focus.active) settings.focusApps else emptySet()
        HomeUiState(
            loaded = true,
            settings = settings,
            apps = lists,
            notifications = notifs.filterKeys { it.packageName !in settings.mutedPackages && it.packageName !in focusHide },
            media = media.takeIf { settings.showMediaCard },
            focus = focus,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, HomeUiState())

    private val _overlay = MutableStateFlow<Overlay>(Overlay.None)
    val overlay: StateFlow<Overlay> = _overlay.asStateFlow()

    /** Bumped when Home should return to its resting state (Home pressed, app opened). */
    private val _resetTick = MutableStateFlow(0)
    val resetTick: StateFlow<Int> = _resetTick.asStateFlow()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    val searchResults: StateFlow<List<AppEntry>> = combine(_query, appLists) { q, lists ->
        if (q.isBlank()) {
            lists.visible.filter { it.launchCount > 0 }
                .sortedWith(compareByDescending<AppEntry> { it.launchCount }.thenByDescending { it.lastLaunched })
                .take(MAX_FAVORITES)
        } else {
            FuzzyMatcher.rank(q, lists.visible, { it.displayLabel }, { it.launchCount })
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // --- overlays -------------------------------------------------------------------------

    fun show(overlay: Overlay) {
        if (overlay == Overlay.Search) _query.value = ""
        _overlay.value = overlay
    }

    fun closeOverlay() {
        _overlay.value = when (val o = _overlay.value) {
            is Overlay.Rename -> Overlay.Actions(o.app)
            else -> Overlay.None
        }
    }

    /** Home button while already on Home: reset to a clean screen. */
    fun onHomePressed() {
        _overlay.value = Overlay.None
        _query.value = ""
        _resetTick.value++
    }

    /** Leaving Home (e.g. an app opened): drop transient overlays but keep Settings open. */
    fun onStop() {
        if (_overlay.value != Overlay.Settings) _overlay.value = Overlay.None
        _resetTick.value++
    }

    fun setQuery(q: String) {
        _query.value = q
    }

    // --- apps -----------------------------------------------------------------------------

    fun launch(app: AppEntry, bounds: Rect? = null, options: Bundle? = null): Boolean {
        if (isDistracting(app)) {
            _overlay.value = Overlay.Nudge(app) { launchNow(app, bounds, options) }
            return true
        }
        return launchNow(app, bounds, options)
    }

    private fun isDistracting(app: AppEntry) = app.packageName in state.value.settings.distractingApps

    /** Runs [open] straight away, or after the pause if the app is marked as distracting. */
    private fun withPause(app: AppEntry, open: () -> Unit) {
        if (isDistracting(app)) _overlay.value = Overlay.Nudge(app, open) else open()
    }

    /** Opens without the distraction pause. */
    private fun launchNow(app: AppEntry, bounds: Rect? = null, options: Bundle? = null): Boolean {
        val ok = repo.launch(app, bounds, options)
        if (ok && _overlay.value != Overlay.Settings) _overlay.value = Overlay.None
        return ok
    }

    fun launchTopResult(): Boolean = searchResults.value.firstOrNull()?.let { launch(it) } ?: false

    fun openAppInfo(app: AppEntry) = repo.openAppInfo(app)
    fun uninstall(app: AppEntry) = repo.uninstall(app)

    suspend fun shortcuts(app: AppEntry): List<ShortcutInfo> = withContext(Dispatchers.IO) { repo.shortcuts(app) }
    fun launchShortcut(app: AppEntry, shortcut: ShortcutInfo) = withPause(app) {
        repo.launchShortcut(shortcut)
        _overlay.value = Overlay.None
    }

    fun toggleFavorite(app: AppEntry, onFull: () -> Unit = {}) = viewModelScope.launch {
        if (app.isFavorite) repo.removeFavorite(app) else if (!repo.addFavorite(app)) onFull()
    }

    fun reorderFavorites(order: List<AppKey>) = viewModelScope.launch { repo.reorderFavorites(order) }

    fun setHidden(app: AppEntry, hidden: Boolean) = viewModelScope.launch { repo.setHidden(app, hidden) }

    // --- focus & distraction ------------------------------------------------------------

    fun toggleDistracting(packageName: String) = updateSettings { s ->
        s.copy(distractingApps = if (packageName in s.distractingApps) s.distractingApps - packageName else s.distractingApps + packageName)
    }

    fun toggleFocusApp(packageName: String) = updateSettings { s ->
        s.copy(focusApps = if (packageName in s.focusApps) s.focusApps - packageName else s.focusApps + packageName)
    }

    fun setWidget(id: Int) = updateSettings { it.copy(widgetId = id) }

    /** Starts focus, or asks which apps to hide first if none are chosen yet. */
    fun startFocus(minutes: Int) {
        if (state.value.settings.focusApps.isEmpty()) {
            _overlay.value = Overlay.FocusSetup(minutes)
            return
        }
        if (_overlay.value is Overlay.FocusSetup) _overlay.value = Overlay.None
        updateSettings { it.copy(focusUntil = System.currentTimeMillis() + minutes * 60_000L) }
    }

    /** Ends focus now; a running schedule resumes with its next window. */
    fun endFocus() = updateSettings { Focus.end(it) }

    fun rename(app: AppEntry, label: String?) = viewModelScope.launch {
        repo.rename(app, label)
        _overlay.value = Overlay.None
    }

    // --- notifications & media ------------------------------------------------------------

    fun openNotification(app: AppEntry) = withPause(app) {
        if (notificationStore.open(app.notificationSource)) {
            notificationStore.dismissIfAutoCancel(app.notificationSource)
            _overlay.value = Overlay.None
        } else {
            launchNow(app)
        }
    }

    fun dismissNotification(app: AppEntry) = notificationStore.dismiss(app.notificationSource)

    fun toggleMute(packageName: String) = updateSettings { s ->
        s.copy(mutedPackages = if (packageName in s.mutedPackages) s.mutedPackages - packageName else s.mutedPackages + packageName)
    }

    fun mediaPlayPause() = mediaRepo.playPause()
    fun mediaNext() = mediaRepo.next()
    fun mediaPrevious() = mediaRepo.previous()

    // --- settings, onboarding, backup -----------------------------------------------------

    fun updateSettings(transform: (Settings) -> Settings) = viewModelScope.launch { settingsRepo.update(transform) }

    fun completeOnboarding(favorites: List<AppKey>) = viewModelScope.launch {
        repo.setFavorites(favorites)
        settingsRepo.update { it.copy(onboardingDone = true) }
    }

    fun exportBackup(uri: Uri, done: (Result<Unit>) -> Unit) = viewModelScope.launch { done(backup.export(uri)) }
    fun importBackup(uri: Uri, done: (Result<Unit>) -> Unit) = viewModelScope.launch { done(backup.import(uri)) }

    fun applyWallpaper(wallpaper: Wallpaper, target: WallpaperTarget, done: (Result<Unit>) -> Unit) = viewModelScope.launch {
        val result = wallpapers.apply(wallpaper, target)
        if (result.isSuccess) {
            val systemId = wallpapers.homeSystemId()
            settingsRepo.update {
                val applied = it.copy(wallpaperId = wallpaper.id)
                if (target == WallpaperTarget.LOCK) applied else applied.copy(homeWallpaperId = wallpaper.id, homeWallpaperSystemId = systemId)
            }
        }
        done(result)
    }
}
