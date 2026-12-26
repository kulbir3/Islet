package com.islet.android.ui

import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.islet.android.Prefs
import com.islet.android.R
import com.islet.android.youtube.YoutubeServices
import com.islet.android.youtube.YtSong
import kotlinx.coroutines.launch

/**
 * Three tabs: Home (the island and its set-up), YouTube Music (search) and Library.
 * Downloads and a playlist open on top of the tabs, and the player with lyrics over everything.
 */
@Composable
fun IsletApp() {
    val context = LocalContext.current
    val services = remember { YoutubeServices.get(context) }
    val library: LibraryViewModel = viewModel()

    var tab by rememberSaveable { mutableIntStateOf(0) }
    // null, "downloads", or "playlist:<id>"
    var overlay by rememberSaveable { mutableStateOf<String?>(null) }
    var showPlayer by rememberSaveable { mutableStateOf(false) }
    // Which chip the Library shows: Songs, Playlists, Albums or Artists
    var librarySection by rememberSaveable { mutableIntStateOf(LibrarySection.SONGS) }
    var songToAdd by remember { mutableStateOf<YtSong?>(null) }

    val playlists by library.playlists.collectAsStateWithLifecycle()
    val albums by library.albums.collectAsStateWithLifecycle()
    val artists by library.artists.collectAsStateWithLifecycle()
    val activeCount by library.activeDownloads.collectAsStateWithLifecycle()
    val now by services.player.now.collectAsStateWithLifecycle()
    val tint = rememberCoverColor(now?.artworkUrl)

    LaunchedEffect(now?.videoId) {
        val track = now ?: return@LaunchedEffect
        if (Prefs.lyricsPrefetch(context)) {
            services.lyrics.prefetch(track.artist, track.title, track.album, track.durationMs)
        }
    }

    LaunchedEffect(now?.videoId, now?.isPlaying) {
        val started = now ?: return@LaunchedEffect
        while (true) {
            val current = services.player.now.value
            if (current == null || current.videoId != started.videoId || !current.isPlaying) break
            services.listeningStats.record(current, services.player.positionMs())
            kotlinx.coroutines.delay(1_000)
        }
        services.listeningStats.save()
    }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val showMessage: (String) -> Unit = { text -> scope.launch { snackbar.showSnackbar(text) } }

    // Downloads and playback both show a notification, which needs permission on Android 13+
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun askForNotifications() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // The first time, ask to read the music on the phone, so the songs show up. Then the notifications.
    val audio = rememberAudioPermission(onResult = {
        library.refreshLocal()
        askForNotifications()
    })
    LaunchedEffect(Unit) {
        if (!audio.granted && !Prefs.askedAudioPermission(context)) audio.request() else askForNotifications()
    }

    // Back from another app or the system settings: songs may have been added or removed meanwhile
    LifecycleResumeEffect(Unit) {
        library.refreshLocal()
        onPauseOrDispose { }
    }

    BackHandler(enabled = overlay != null && !showPlayer) { overlay = null }
    BackHandler(enabled = overlay == null && !showPlayer && tab != 0) { tab = 0 }

    val navItems = listOf(
        NavItem("Home") { color -> Icon(Icons.Rounded.Home, contentDescription = null, tint = color) },
        NavItem("YouTube Music") { _ ->
            Icon(
                painterResource(R.drawable.ic_ytmusic),
                contentDescription = null,
                tint = Color.Unspecified,
                modifier = Modifier.size(26.dp)
            )
        },
        NavItem("Library", badge = activeCount) { color -> Icon(Icons.Rounded.LibraryMusic, contentDescription = null, tint = color) }
    )

    // The bars float over the screens; this is how tall they are, so the lists can leave room at the end
    val density = LocalDensity.current
    var barHeight by remember { mutableStateOf(0.dp) }

    Box(Modifier.fillMaxSize().background(IsletColors.Midnight)) {
        CompositionLocalProvider(LocalBarClearance provides barHeight) {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = IsletColors.Text
        ) { padding ->
            Box(Modifier.padding(padding).fillMaxSize()) {
                AnimatedContent(
                    targetState = overlay ?: "tab$tab",
                    transitionSpec = { screenTransition(initialState, targetState) },
                    label = "screen",
                    modifier = Modifier.fillMaxSize()
                ) { current ->
                // Opaque, so the screen underneath doesn't show through while they move
                Box(Modifier.fillMaxSize().background(IsletColors.Midnight)) {
                when {
                    current == "downloads" -> DownloadsScreen(
                        onMessage = showMessage,
                        onBack = { overlay = null },
                        onAddToPlaylist = { songToAdd = it }
                    )
                    current == "settings" -> SettingsScreen(onBack = { overlay = null })
                    current == "wrapped" -> ListeningWrappedScreen(stats = services.listeningStats, onBack = { overlay = null })
                    current != null && current.startsWith("playlist:") -> PlaylistScreen(
                        id = current.removePrefix("playlist:"),
                        onBack = { overlay = null },
                        onMessage = showMessage,
                        onAddToPlaylist = { songToAdd = it }
                    )
                    current != null && current.startsWith("album:") -> {
                        val name = current.removePrefix("album:")
                        val album = albums.firstOrNull { it.name == name }
                        CollectionScreen(
                            title = name,
                            subtitle = album?.let { "${it.artist} · ${it.songs.size} songs" }.orEmpty(),
                            songs = album?.songs.orEmpty(),
                            onBack = { overlay = null },
                            onAddToPlaylist = { songToAdd = it }
                        )
                    }
                    current != null && current.startsWith("artist:") -> {
                        val name = current.removePrefix("artist:")
                        val artist = artists.firstOrNull { it.name == name }
                        CollectionScreen(
                            title = name,
                            subtitle = artist?.let { "${it.songs.size} songs" }.orEmpty(),
                            songs = artist?.songs.orEmpty(),
                            onBack = { overlay = null },
                            onAddToPlaylist = { songToAdd = it }
                        )
                    }
                    current == "tab0" -> HomeScreen(
                        onOpenSearch = { tab = 1 },
                        onOpenLibrary = { section, sort ->
                            sort?.let(library::setSort)
                            librarySection = section
                            tab = 2
                            overlay = null
                        },
                        onOpenAlbum = { overlay = "album:$it" },
                        onOpenArtist = { overlay = "artist:$it" },
                        onAddToPlaylist = { songToAdd = it }
                    )
                    current == "tab1" -> SearchScreen(showMessage, onAddToPlaylist = { songToAdd = it })
                    else -> LibraryScreen(
                        section = librarySection,
                        onSectionChange = { librarySection = it },
                        onOpenPlaylist = { overlay = "playlist:$it" },
                        onOpenDownloads = { overlay = "downloads" },
                        onOpenSettings = { overlay = "settings" },
                        onOpenWrapped = { overlay = "wrapped" },
                        onOpenAlbum = { overlay = "album:$it" },
                        onOpenArtist = { overlay = "artist:$it" },
                        onOpenSearch = { tab = 1 },
                        onAddToPlaylist = { songToAdd = it },
                        onMessage = showMessage
                    )
                }
                }
                }
            }
        }

        }

        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = barHeight))

        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().onSizeChanged { barHeight = with(density) { it.height.toDp() } }
                .navigationBarsPadding().padding(horizontal = 12.dp).padding(bottom = 8.dp)
        ) {
            now?.let {
                MiniPlayer(it, services.player, onOpen = { showPlayer = true })
                Spacer(Modifier.height(8.dp))
            }
            FloatingNavBar(selected = tab, items = navItems, tint = tint) { index ->
                tab = index
                overlay = null
            }
        }

        // The player rises from the bottom and sinks back, on PixelPlay's timing and curve
        AnimatedVisibility(
            visible = showPlayer,
            enter = slideInVertically(tween(420, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f))) { it } + fadeIn(tween(200)),
            exit = slideOutVertically(tween(360, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f))) { it } + fadeOut(tween(240))
        ) {
            NowPlayingScreen(
                onClose = { showPlayer = false },
                onAddToPlaylist = { songToAdd = it }
            )
        }

        songToAdd?.let { song ->
            AddToPlaylistDialog(
                song = song,
                playlists = playlists,
                onPick = { playlist ->
                    showMessage(library.addToPlaylist(playlist.id, song))
                    songToAdd = null
                },
                onCreate = { name ->
                    showMessage(library.addToNewPlaylist(name, song))
                    songToAdd = null
                },
                onDismiss = { songToAdd = null }
            )
        }
    }
}
