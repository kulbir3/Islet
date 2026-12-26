package com.islet.android.ui

import com.islet.android.youtube.cover
import com.islet.android.youtube.LocalMusicRepository
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.AnimatedContent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.Subject
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import coil.compose.AsyncImage
import com.islet.android.LyricLine
import com.islet.android.LyricsRomanizer
import com.islet.android.LyricsService
import com.islet.android.youtube.LyricsRepository
import com.islet.android.youtube.PlayerConnection
import com.islet.android.youtube.YoutubeServices
import com.islet.android.youtube.YtSong
import kotlinx.coroutines.delay

/** What the lyrics area is showing. */
private sealed interface LyricsUi {
    data object Loading : LyricsUi
    data class Loaded(val synced: List<LyricLine>, val plain: String?) : LyricsUi
    data class None(val note: String) : LyricsUi
}

/** The colours of the player, all taken from the cover. */
private class PlayerColors(tint: Color, val background: Color) {
    val tonal = lerp(background, Color.White, 0.14f)
    val light = lerp(tint, Color.White, 0.65f)
    val onLight = lerp(tint, Color.Black, 0.8f)
}

private data class ManualSearch(val artist: String, val title: String)

/** The full-screen player: cover, wavy seek bar, controls, and a lyrics page. */
@Composable
fun NowPlayingScreen(onClose: () -> Unit, onAddToPlaylist: (YtSong) -> Unit) {
    val context = LocalContext.current
    val services = remember { YoutubeServices.get(context) }
    val now by services.player.now.collectAsStateWithLifecycle()
    BackHandler(onBack = onClose)

    Surface(Modifier.fillMaxSize(), color = IsletColors.Midnight) {
        val current = now
        if (current == null) {
            // Playback ended while this was open
            LaunchedEffect(Unit) { onClose() }
        } else {
            NowPlayingContent(current, services, onClose, onAddToPlaylist)
        }
    }
}

@Composable
private fun NowPlayingContent(
    now: PlayerConnection.Now,
    services: YoutubeServices,
    onClose: () -> Unit,
    onAddToPlaylist: (YtSong) -> Unit
) {
    val player = services.player
    // A song on the phone with no picture of its own gets one found online; that cover arrives by its song, not by address
    val library by services.localMusic.state.collectAsStateWithLifecycle()
    val localSong = remember(library, now.videoId) {
        (library as? LocalMusicRepository.State.Ready)?.songs?.firstOrNull { it.key == now.videoId }
    }
    val coverModel: Any? = now.artworkUrl?.takeIf { it.isNotBlank() } ?: localSong?.cover
    val tint = rememberCoverColor(coverModel) ?: IsletColors.Accent
    val background by animateColorAsState(lerp(Color(0xFF0C0C0F), tint, 0.5f), tween(600), label = "player background")
    val colors = PlayerColors(tint, background)

    var showLyrics by rememberSaveable { mutableStateOf(false) }
    var showQueue by rememberSaveable { mutableStateOf(false) }
    // The same song has the same lyrics and the same sync offset wherever it plays from
    val lyricKey = remember(now.artist, now.title) { LyricsRepository.keyFor(now.artist, now.title) }
    var offsetMs by remember(lyricKey) { mutableLongStateOf(services.lyrics.offset(lyricKey)) }
    var reload by remember { mutableIntStateOf(0) }
    var manualSearch by remember { mutableStateOf<ManualSearch?>(null) }
    // Set by a manual search: replaces the artist and title that were looked up
    var override by remember(now.videoId) { mutableStateOf<ManualSearch?>(null) }

    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(now.durationMs) }
    LaunchedEffect(now.videoId) {
        while (true) {
            position = player.positionMs()
            player.durationMs().let { if (it > 0) duration = it }
            delay(250)
        }
    }

    val lyrics by produceState<LyricsUi>(LyricsUi.Loading, lyricKey, reload, override) {
        value = LyricsUi.Loading
        val result = services.lyrics.load(
            key = lyricKey,
            artist = override?.artist ?: now.artist,
            title = override?.title ?: now.title,
            album = if (override == null) now.album.takeUnless { it == "YouTube Music" }.orEmpty() else "",
            durationMs = duration.takeIf { it > 0 } ?: now.durationMs,
            force = reload > 0 || override != null,
            // A song that is a file on the phone: its own lyrics tags, or a .lrc file beside it, are tried first
            fileUri = now.videoId.takeIf { it.startsWith("content://") || it.startsWith("file://") }
        )
        value = if (result.isEmpty) LyricsUi.None(result.note) else LyricsUi.Loaded(result.synced, result.plain)
    }

    val asSong = YtSong(now.videoId, now.title, now.artist, now.artworkUrl, duration.coerceAtLeast(now.durationMs))

    Box(Modifier.fillMaxSize().background(colors.background)) {
        if (showLyrics) {
            BackHandler { showLyrics = false }
            LyricsPage(
                now = now,
                colors = colors,
                lyrics = lyrics,
                position = position,
                duration = duration,
                offsetMs = offsetMs,
                onOffset = {
                    offsetMs = it
                    services.lyrics.setOffset(lyricKey, it)
                },
                player = player,
                onBack = { showLyrics = false },
                onRetry = { reload++ },
                onManualSearch = { manualSearch = ManualSearch(override?.artist ?: now.artist, override?.title ?: now.title) }
            )
        } else {
            PlayerPage(
                now = now,
                coverModel = coverModel,
                colors = colors,
                position = position,
                duration = duration,
                player = player,
                onClose = onClose,
                onLyrics = { showLyrics = true },
                onAdd = { onAddToPlaylist(asSong) },
                onQueue = { showQueue = true }
            )
        }
    }

    if (showQueue) QueueSheet(player, tint) { showQueue = false }

    manualSearch?.let { search ->
        ManualSearchDialog(
            initial = search,
            onSearch = {
                override = it
                manualSearch = null
            },
            onDismiss = { manualSearch = null }
        )
    }
}

// region The player page

/** Pulling the page up past its end, or a fast swipe up, opens the queue. */
@Composable
private fun rememberQueueSwipe(onOpen: () -> Unit): NestedScrollConnection {
    val open by rememberUpdatedState(onOpen)
    return remember {
        object : NestedScrollConnection {
            private var pulled = 0f

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y < 0f) {
                    pulled += available.y
                    if (pulled < -150f) {
                        pulled = 0f
                        open()
                    }
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (available.y < -1800f) open()
                pulled = 0f
                return Velocity.Zero
            }
        }
    }
}

@Composable
private fun PlayerPage(
    now: PlayerConnection.Now,
    coverModel: Any?,
    colors: PlayerColors,
    position: Long,
    duration: Long,
    player: PlayerConnection,
    onClose: () -> Unit,
    onLyrics: () -> Unit,
    onAdd: () -> Unit,
    onQueue: () -> Unit
) {
    // Pulling the page up, or a quick swipe up, brings the queue
    val queueSwipe = rememberQueueSwipe(onQueue)
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().nestedScroll(queueSwipe)
            .verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircleButton(onClick = onClose, size = 46.dp, container = colors.tonal) {
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Close", tint = Color.White)
            }
            Text(
                "Now Playing",
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f)
            )
            CircleButton(onClick = onLyrics, size = 46.dp, container = colors.tonal) {
                Icon(Icons.AutoMirrored.Rounded.Subject, contentDescription = "Lyrics", tint = Color.White)
            }
            Spacer(Modifier.width(8.dp))
            CircleButton(onClick = onQueue, size = 46.dp, container = colors.tonal) {
                Icon(Icons.Rounded.QueueMusic, contentDescription = "Queue", tint = Color.White)
            }
            Spacer(Modifier.width(8.dp))
            CircleButton(onClick = onAdd, size = 46.dp, container = colors.tonal) {
                Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = "Add to playlist", tint = Color.White)
            }
        }

        Spacer(Modifier.height(24.dp))
        BigCover(coverModel, now.videoId, now.isPlaying, colors)
        Spacer(Modifier.height(28.dp))

        AnimatedContent(
            targetState = now.title to now.artist,
            transitionSpec = {
                (slideInVertically(tween(380, easing = FastOutSlowInEasing)) { it / 3 } + fadeIn(tween(380))) togetherWith
                    (slideOutVertically(tween(240)) { -it / 3 } + fadeOut(tween(200)))
            },
            label = "title"
        ) { (title, artist) ->
            Column(Modifier.fillMaxWidth()) {
                Text(
                    title,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    artist,
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.White.copy(alpha = 0.72f),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                )
            }
        }

        Spacer(Modifier.height(24.dp))
        SeekBlock(position, duration, now.isPlaying, colors, player)
        Spacer(Modifier.height(16.dp))
        Transport(now.isPlaying, colors, player)
        Spacer(Modifier.height(20.dp))
        Extras(now, colors, player)
    }
}

@Composable
private fun BigCover(model: Any?, songKey: String, playing: Boolean, colors: PlayerColors) {
    val shape = RoundedCornerShape(32.dp)
    // Paused, the cover draws back a little; playing, it springs out again
    val scale by animateFloatAsState(
        targetValue = if (playing) 1f else 0.9f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "cover scale"
    )
    val corner by animateDpAsState(if (playing) 32.dp else 44.dp, spring(stiffness = Spring.StiffnessLow), label = "cover corner")
    AnimatedContent(
        targetState = songKey to model,
        transitionSpec = {
            (fadeIn(tween(420)) + scaleIn(tween(420, easing = FastOutSlowInEasing), initialScale = 0.9f)) togetherWith
                (fadeOut(tween(260)) + scaleOut(tween(260), targetScale = 1.04f))
        },
        label = "cover"
    ) { (_, cover) ->
        Box(
            Modifier.fillMaxWidth().aspectRatio(1f).graphicsLayer { scaleX = scale; scaleY = scale }
                .clip(RoundedCornerShape(corner)).background(colors.tonal),
            contentAlignment = Alignment.Center
        ) {
            if (cover == null || (cover is String && cover.isBlank())) {
                Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(96.dp))
            } else {
                AsyncImage(model = cover, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
private fun SeekBlock(position: Long, duration: Long, playing: Boolean, colors: PlayerColors, player: PlayerConnection) {
    val fraction = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    Column(Modifier.fillMaxWidth()) {
        WavyProgress(
            progress = fraction,
            playing = playing,
            color = colors.light,
            trackColor = colors.light.copy(alpha = 0.25f),
            onSeek = { f -> if (duration > 0) player.seekTo((f * duration).toLong()) }
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatDuration(position) ?: "0:00", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.72f))
            Text(formatDuration(duration) ?: "–:––", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.72f))
        }
    }
}

/** Wide pills for previous and next, and a big rounded square for play and pause. */
@Composable
private fun Transport(isPlaying: Boolean, colors: PlayerColors, player: PlayerConnection) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Squircle(
            onClick = { player.previous() },
            container = colors.tonal,
            shape = RoundedCornerShape(36.dp),
            modifier = Modifier.weight(1f).height(76.dp)
        ) { Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", tint = Color.White, modifier = Modifier.size(32.dp)) }
        val playCorner by animateDpAsState(if (isPlaying) 28.dp else 44.dp, spring(dampingRatio = Spring.DampingRatioMediumBouncy), label = "play corner")
        val playWeight by animateFloatAsState(if (isPlaying) 1.0f else 1.25f, spring(stiffness = Spring.StiffnessMediumLow), label = "play width")
        val playColor by animateColorAsState(
            if (isPlaying) lerp(colors.light, Color(0xFFFFB3DA), 0.7f) else colors.light,
            tween(350),
            label = "play colour"
        )
        Squircle(
            onClick = { player.togglePlayPause() },
            container = playColor,
            shape = RoundedCornerShape(playCorner),
            modifier = Modifier.weight(playWeight).height(88.dp)
        ) {
            AnimatedContent(
                targetState = isPlaying,
                transitionSpec = {
                    (scaleIn(spring(Spring.DampingRatioMediumBouncy), initialScale = 0.4f) + fadeIn(tween(160))) togetherWith
                        (scaleOut(tween(140), targetScale = 0.4f) + fadeOut(tween(120)))
                },
                label = "play icon"
            ) { playing ->
                Icon(
                    if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = "Play or pause",
                    tint = colors.onLight,
                    modifier = Modifier.size(44.dp)
                )
            }
        }
        Squircle(
            onClick = { player.next() },
            container = colors.tonal,
            shape = RoundedCornerShape(36.dp),
            modifier = Modifier.weight(1f).height(76.dp)
        ) { Icon(Icons.Rounded.SkipNext, contentDescription = "Next", tint = Color.White, modifier = Modifier.size(32.dp)) }
    }
}

/** Shuffle and repeat, in one pill. */
@Composable
private fun Extras(now: PlayerConnection.Now, colors: PlayerColors, player: PlayerConnection) {
    val repeating = now.repeatMode != Player.REPEAT_MODE_OFF
    Row(
        Modifier.fillMaxWidth().clip(CircleShape).background(Color.Black.copy(alpha = 0.28f)).padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Squircle(
            onClick = { player.toggleShuffle() },
            container = if (now.shuffle) colors.light else colors.tonal,
            shape = CircleShape,
            modifier = Modifier.weight(1f).height(52.dp)
        ) {
            Icon(Icons.Rounded.Shuffle, contentDescription = "Shuffle", tint = if (now.shuffle) colors.onLight else Color.White)
        }
        Squircle(
            onClick = { player.cycleRepeat() },
            container = if (repeating) colors.light else colors.tonal,
            shape = CircleShape,
            modifier = Modifier.weight(1f).height(52.dp)
        ) {
            Icon(
                if (now.repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                contentDescription = "Repeat",
                tint = if (repeating) colors.onLight else Color.White
            )
        }
    }
}

// endregion

// region The lyrics page

@Composable
private fun LyricsPage(
    now: PlayerConnection.Now,
    colors: PlayerColors,
    lyrics: LyricsUi,
    position: Long,
    duration: Long,
    offsetMs: Long,
    onOffset: (Long) -> Unit,
    player: PlayerConnection,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onManualSearch: () -> Unit
) {
    var mode by rememberSaveable { mutableIntStateOf(0) } // 0 synced, 1 static
    val loaded = lyrics as? LyricsUi.Loaded
    val hasSynced = loaded?.synced?.isNotEmpty() == true
    val hasPlain = !loaded?.plain.isNullOrBlank()
    // Show whichever kind exists if the chosen one doesn't
    val showStatic = if (mode == 1) hasPlain || !hasSynced else !hasSynced

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircleButton(onClick = onBack, size = 46.dp, container = Color.Black.copy(alpha = 0.4f)) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Text(
                    "Lyrics",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.size(46.dp))
            }

            Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ModeButton("Synced", selected = !showStatic, enabled = hasSynced, colors = colors, modifier = Modifier.weight(1f)) { mode = 0 }
                ModeButton("Static", selected = showStatic, enabled = hasPlain, colors = colors, modifier = Modifier.weight(1f)) { mode = 1 }
            }

            if (hasSynced && !showStatic) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { onOffset(offsetMs - 500) }) { Text("−0.5 s", color = Color.White) }
                    TextButton(onClick = { onOffset(0) }, enabled = offsetMs != 0L) {
                        Text(
                            if (offsetMs == 0L) "Lyrics sync" else "%+.1f s".format(offsetMs / 1000.0),
                            color = Color.White.copy(alpha = if (offsetMs == 0L) 0.6f else 1f)
                        )
                    }
                    TextButton(onClick = { onOffset(offsetMs + 500) }) { Text("+0.5 s", color = Color.White) }
                }
            }

            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    lyrics is LyricsUi.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = colors.light)
                    }
                    loaded == null -> NoLyrics((lyrics as? LyricsUi.None)?.note.orEmpty(), onManualSearch, onRetry)
                    showStatic -> StaticLyrics(loaded.plain.orEmpty(), onManualSearch)
                    else -> SyncedLyrics(loaded.synced, position + offsetMs, colors, onSeek = { player.seekTo(it - offsetMs) }, onManualSearch = onManualSearch)
                }
            }
        }

        // The play button and a dark bar with the time, floating over the lyrics
        Column(
            Modifier.align(Alignment.BottomCenter).padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Squircle(
                onClick = { player.togglePlayPause() },
                container = colors.light,
                shape = RoundedCornerShape(30.dp),
                modifier = Modifier.size(width = 92.dp, height = 76.dp)
            ) {
                Icon(
                    if (now.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = "Play or pause",
                    tint = colors.onLight,
                    modifier = Modifier.size(40.dp)
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth().clip(CircleShape).background(Color.Black.copy(alpha = 0.78f)).padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(formatDuration(position) ?: "0:00", style = MaterialTheme.typography.bodySmall, color = Color.White)
                WavyProgress(
                    progress = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f,
                    playing = now.isPlaying,
                    color = colors.light,
                    trackColor = Color.White.copy(alpha = 0.2f),
                    modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                    onSeek = { f -> if (duration > 0) player.seekTo((f * duration).toLong()) }
                )
                Text(formatDuration(duration) ?: "–:––", style = MaterialTheme.typography.bodySmall, color = Color.White)
            }
        }
    }
}

@Composable
private fun ModeButton(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    colors: PlayerColors,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val container = if (selected) colors.light else colors.tonal
    val content = if (selected) colors.onLight else Color.White.copy(alpha = if (enabled) 1f else 0.4f)
    Box(
        modifier.height(52.dp).clip(CircleShape).background(container).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text(label, color = content, style = MaterialTheme.typography.labelLarge) }
}

@Composable
private fun NoLyrics(note: String, onManualSearch: () -> Unit, onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("No lyrics found for this song.", color = Color.White.copy(alpha = 0.72f))
        if (note.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(note, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.5f), textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallPill("Search manually", onManualSearch)
            SmallPill("Try again", onRetry)
        }
    }
}

@Composable
private fun StaticLyrics(text: String, onManualSearch: () -> Unit) {
    val songHasKana = remember(text) { LyricsRomanizer.hasKana(text.lineSequence().asIterable()) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 12.dp, bottom = 200.dp)) {
        text.lineSequence().forEach { line ->
            Text(line, color = Color.White.copy(alpha = 0.92f), fontSize = 20.sp, lineHeight = 30.sp)
            LyricsRomanizer.romanize(line, songHasKana)?.let { pronunciation ->
                Text(
                    pronunciation,
                    color = Color.White.copy(alpha = 0.62f),
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            } ?: Spacer(Modifier.height(8.dp))
        }
        TextButton(onClick = onManualSearch) { Text("Wrong lyrics? Search manually", color = Color.White) }
    }
}

@Composable
private fun SyncedLyrics(
    lines: List<LyricLine>,
    positionMs: Long,
    colors: PlayerColors,
    onSeek: (Long) -> Unit,
    onManualSearch: () -> Unit
) {
    val listState = rememberLazyListState()
    val index = LyricsService.indexAt(lines, positionMs)
    // Keep the current line a little below the top
    LaunchedEffect(index) {
        if (index >= 0) listState.animateScrollToItem((index - 2).coerceAtLeast(0))
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 24.dp, bottom = 220.dp)
    ) {
        itemsIndexed(lines) { i, line ->
            val isCurrent = i == index
            Column(
                Modifier.fillMaxWidth().clickable { onSeek(line.timeMs) }.padding(vertical = 10.dp)
            ) {
                Text(
                    text = line.text.ifBlank { "♪" },
                    fontSize = 26.sp,
                    lineHeight = 34.sp,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                    color = if (isCurrent) colors.light else Color.White.copy(alpha = 0.42f)
                )
                line.romanized?.let { pronunciation ->
                    Text(
                        text = pronunciation,
                        fontSize = 15.sp,
                        lineHeight = 21.sp,
                        color = if (isCurrent) Color.White.copy(alpha = 0.82f) else Color.White.copy(alpha = 0.38f),
                        modifier = Modifier.padding(top = 3.dp)
                    )
                }
            }
        }
        item {
            TextButton(onClick = onManualSearch) { Text("Wrong lyrics? Search manually", color = Color.White) }
        }
    }
}

// endregion

@Composable
private fun ManualSearchDialog(initial: ManualSearch, onSearch: (ManualSearch) -> Unit, onDismiss: () -> Unit) {
    var artist by remember { mutableStateOf(initial.artist) }
    var title by remember { mutableStateOf(initial.title) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = IsletColors.Card,
        shape = RoundedCornerShape(32.dp),
        title = { Text("Search lyrics") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, singleLine = true, label = { Text("Song title") })
                OutlinedTextField(value = artist, onValueChange = { artist = it }, singleLine = true, label = { Text("Artist") })
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank(), onClick = { onSearch(ManualSearch(artist.trim(), title.trim())) }) { Text("Search") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
