package com.islet.android.ui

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
import com.islet.android.Permissions
import com.islet.android.Prefs
import com.islet.android.R
import com.islet.android.youtube.YoutubeServices
import com.islet.android.youtube.YtAlbum
import com.islet.android.youtube.YtArtist
import com.islet.android.youtube.YtSong
import kotlinx.coroutines.launch

/**
 * Three tabs: Home (the music saved on the phone), YouTube Music (search) and Library.
 * Downloads, a playlist and Settings open on top of the tabs, and the player with lyrics over
 * everything.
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
    var songToAdd by remember { mutableStateOf<YtSong?>(null) }
    // YouTube Music pages opened on top of the tabs: one artist, or one album or playlist
    var openArtist by remember { mutableStateOf<YtArtist?>(null) }
    var openPlaylistId by rememberSaveable { mutableStateOf<String?>(null) }
    // The month's recap, opened from the card on Home
    var showRecap by rememberSaveable { mutableStateOf(false) }

    val playlists by library.playlists.collectAsStateWithLifecycle()
    val activeCount by library.activeDownloads.collectAsStateWithLifecycle()
    val now by services.player.now.collectAsStateWithLifecycle()
    val tint = rememberCoverColor(now?.artworkUrl)
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val showMessage: (String) -> Unit = { text -> scope.launch { snackbar.showSnackbar(text) } }

    // Reading the music already on the phone needs a permission, and so does the music notification
    var audioGranted by remember { mutableStateOf(Permissions.canReadAudio(context)) }

    // The music permission and the notification one are asked for together, like PixelPlay does
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        val granted = results[Permissions.audioPermission()] ?: audioGranted
        audioGranted = granted
        if (granted) services.deviceMusic.refresh()
    }

    // Ask once by itself; the cards on Home and Library can ask again afterwards
    LaunchedEffect(Unit) {
        val needsAudio = !audioGranted && !Prefs.askedForAudio(context)
        val needsNotifications = Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        if (audioGranted) services.deviceMusic.refresh()
        if (needsAudio || needsNotifications) {
            if (needsAudio) Prefs.markAskedForAudio(context)
            permissions.launch(
                buildList {
                    if (needsAudio) add(Permissions.audioPermission())
                    if (needsNotifications) add(Manifest.permission.POST_NOTIFICATIONS)
                }.toTypedArray()
            )
        }
    }

    // A permission turned on in the system settings is picked up when the app comes back
    LifecycleResumeEffect(Unit) {
        val granted = Permissions.canReadAudio(context)
        audioGranted = granted
        if (granted) services.deviceMusic.refresh()
        onPauseOrDispose { }
    }

    BackHandler(
        enabled = !showPlayer && (showRecap || overlay != null || openPlaylistId != null || openArtist != null || tab != 0)
    ) {
        when {
            showRecap -> showRecap = false
            overlay != null -> overlay = null
            openPlaylistId != null -> openPlaylistId = null
            openArtist != null -> openArtist = null
            else -> tab = 0
        }
    }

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

    Box(Modifier.fillMaxSize().background(IsletColors.Midnight)) {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                Column(Modifier.padding(horizontal = 12.dp).padding(bottom = 8.dp)) {
                    now?.let {
                        MiniPlayer(it, services.player, onOpen = { showPlayer = true })
                        Spacer(Modifier.height(8.dp))
                    }
                    FloatingNavBar(selected = tab, items = navItems, tint = tint) { index ->
                        tab = index
                        overlay = null
                    }
                }
            }
        ) { padding ->
            Box(Modifier.padding(padding).fillMaxSize()) {
                val current = overlay
                val artist = openArtist
                val albumId = openPlaylistId
                when {
                    showRecap -> RecapScreen(onBack = { showRecap = false })
                    current == "settings" -> SettingsScreen(onBack = { overlay = null })
                    current == "downloads" -> DownloadsScreen(
                        onMessage = showMessage,
                        onBack = { overlay = null },
                        onAddToPlaylist = { songToAdd = it }
                    )
                    current != null && current.startsWith("playlist:") -> PlaylistScreen(
                        id = current.removePrefix("playlist:"),
                        onBack = { overlay = null },
                        onMessage = showMessage,
                        onAddToPlaylist = { songToAdd = it }
                    )
                    albumId != null -> RemotePlaylistScreen(
                        playlistId = albumId,
                        onBack = { openPlaylistId = null },
                        onMessage = showMessage,
                        onAddToPlaylist = { songToAdd = it }
                    )
                    artist != null -> ArtistScreen(
                        artist = artist,
                        onBack = { openArtist = null },
                        onMessage = showMessage,
                        onOpenAlbum = { openPlaylistId = it.id }
                    )
                    tab == 0 -> HomeScreen(
                        onOpenDownloads = { overlay = "downloads" },
                        onOpenLibrary = { tab = 2 },
                        onOpenSearch = { tab = 1 },
                        onAddToPlaylist = { songToAdd = it },
                        needsAudioAccess = !audioGranted,
                        onAllowAudio = { permissions.launch(arrayOf(Permissions.audioPermission())) },
                        onOpenSettings = { Permissions.openAppSettings(context) },
                        onOpenRecap = { showRecap = true }
                    )
                    tab == 1 -> YoutubeMusicScreen(
                        onMessage = showMessage,
                        onAddToPlaylist = { songToAdd = it },
                        onOpenArtist = { openArtist = it },
                        onOpenAlbum = { openPlaylistId = it.id },
                        onOpenOwnPlaylist = { overlay = "playlist:$it" },
                        onOpenPlaylistLink = { openPlaylistId = it },
                        onOpenLibrary = { tab = 2 }
                    )
                    else -> LibraryScreen(
                        onOpenPlaylist = { overlay = "playlist:$it" },
                        onOpenDownloads = { overlay = "downloads" },
                        onOpenSettings = { overlay = "settings" },
                        onAddToPlaylist = { songToAdd = it },
                        needsAudioAccess = !audioGranted,
                        onAllowAudio = { permissions.launch(arrayOf(Permissions.audioPermission())) },
                        onOpenAppSettings = { Permissions.openAppSettings(context) }
                    )
                }
            }
        }

        if (showPlayer) {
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
