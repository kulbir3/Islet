package com.islet.android.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.islet.android.IslandTheme
import com.islet.android.Permissions
import com.islet.android.Prefs
import com.islet.android.R
import com.islet.android.youtube.PlayerConnection
import com.islet.android.youtube.YoutubeServices

/** Home: a live preview of the island, its theme, and the two permissions it needs. */
@Composable
fun HomeScreen(onOpenDownloads: () -> Unit, onOpenSearch: () -> Unit) {
    val context = LocalContext.current
    val services = remember { YoutubeServices.get(context) }
    val now by services.player.now.collectAsStateWithLifecycle()

    var theme by remember { mutableStateOf(Prefs.theme(context)) }
    var enabled by remember { mutableStateOf(Prefs.enabled(context)) }
    var overlayOk by remember { mutableStateOf(Permissions.overlayGranted(context)) }
    var listenerOk by remember { mutableStateOf(Permissions.listenerEnabled(context)) }

    // Coming back from the system settings: look at the permissions again and wake the island
    LifecycleResumeEffect(Unit) {
        overlayOk = Permissions.overlayGranted(context)
        listenerOk = Permissions.listenerEnabled(context)
        Prefs.poke(context)
        onPauseOrDispose { }
    }

    LazyColumn(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(IsletColors.Accent.copy(alpha = 0.14f), IsletColors.Midnight), endY = 900f)),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "title") {
            Row(verticalAlignment = Alignment.Top) {
                Image(
                    painterResource(R.drawable.islet_logo),
                    contentDescription = "Islet",
                    modifier = Modifier.size(60.dp).clip(RoundedCornerShape(16.dp))
                )
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    ScreenTitle("Islet")
                    Text(
                        "A Dynamic Island for your music",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                CircleButton(onClick = onOpenDownloads, size = 48.dp) {
                    Icon(Icons.Rounded.Download, contentDescription = "Downloads")
                }
            }
        }

        item(key = "preview") {
            IslandPreview(now = now, theme = theme, player = services.player)
        }

        item(key = "themes") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Island theme", style = MaterialTheme.typography.titleMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(IslandTheme.entries.toList()) { option ->
                        PillChip(option.label, selected = option == theme, onClick = {
                            theme = option
                            Prefs.setTheme(context, option)
                        })
                    }
                }
            }
        }

        item(key = "setup_title") {
            Text("Set up", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
        }
        item(key = "overlay") {
            SetupCard(
                title = "Display over other apps",
                body = "Lets Islet draw the island on top of other apps.",
                done = overlayOk,
                action = "Allow"
            ) {
                context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
            }
        }
        item(key = "listener") {
            SetupCard(
                title = "Notification access",
                body = "Lets Islet see what is playing in any music app. It does not read your messages.",
                done = listenerOk,
                action = "Allow"
            ) {
                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
        }
        if (!listenerOk) {
            item(key = "restricted") {
                Text(
                    "If the switch is greyed out (Android 13 and newer, app installed from a file): open this app's info page, " +
                        "tap the three dots at the top, and choose \"Allow restricted settings\". Then try again.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
        item(key = "switch") {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(IsletColors.Card).padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Show the island", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (enabled) "On while music plays" else "Off",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = enabled,
                    onCheckedChange = {
                        enabled = it
                        Prefs.setEnabled(context, it)
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = IsletColors.OnAccent,
                        checkedTrackColor = IsletColors.Accent
                    )
                )
            }
        }

        item(key = "youtube") {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(IsletColors.Card)
                    .clickable(onClick = onOpenSearch).padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("YouTube Music", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Search, play and download songs. The island shows them too.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun SetupCard(title: String, body: String, done: Boolean, action: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(IsletColors.Card).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(if (done) IsletColors.Green.copy(alpha = 0.2f) else IsletColors.Accent.copy(alpha = 0.2f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (done) Icons.Rounded.Check else Icons.Rounded.PriorityHigh,
                contentDescription = if (done) "Done" else "Needs attention",
                tint = if (done) IsletColors.Green else IsletColors.Accent
            )
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!done) {
            Box(
                Modifier.clip(CircleShape).background(IsletColors.Accent).clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Text(action, color = IsletColors.OnAccent, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/**
 * The island as it looks in the chosen theme, on a colourful stage so the glass shows. Tap it to
 * open it, like the real one. Shows what is playing, or a hint when nothing is.
 */
@Composable
private fun IslandPreview(now: PlayerConnection.Now?, theme: IslandTheme, player: PlayerConnection) {
    var open by remember { mutableStateOf(false) }
    val tint = rememberCoverColor(now?.artworkUrl)
    val cover = tint ?: Color(140, 140, 150)

    val spec = spring<androidx.compose.ui.unit.Dp>(dampingRatio = 0.72f, stiffness = 380f)
    val width by animateDpAsState(if (open) 320.dp else 150.dp, spec, label = "width")
    val height by animateDpAsState(if (open) 168.dp else 38.dp, spec, label = "height")
    val radius by animateDpAsState(if (open) 30.dp else 19.dp, spec, label = "radius")

    val fill: Brush = when (theme) {
        IslandTheme.MIDNIGHT -> SolidColor(Color.Black)
        IslandTheme.GRAPHITE -> SolidColor(Color(0xFF1C1C1E))
        IslandTheme.ALBUM_TINT -> SolidColor(lerp(Color(14, 14, 18), cover, 0.32f))
        IslandTheme.GLASS -> glassBrush(cover)
    }
    val shape = RoundedCornerShape(radius)

    Box(
        Modifier.fillMaxWidth().height(210.dp).clip(RoundedCornerShape(32.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF3A1C71), Color(0xFFD76D77), Color(0xFFFFAF7B))))
            .clickable { open = !open },
        contentAlignment = Alignment.TopCenter
    ) {
        Box(
            Modifier.padding(top = 14.dp).width(width).height(height).clip(shape).background(fill)
                .then(if (theme == IslandTheme.GLASS) Modifier.border(1.dp, GlassRim, shape) else Modifier)
        ) {
            if (!open) {
                Row(
                    Modifier.fillMaxSize().padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Cover(now?.artworkUrl, 22, RoundedCornerShape(6.dp))
                    Spacer(Modifier.weight(1f))
                    PlayingBars(playing = now?.isPlaying == true, color = if (tint != null) tint else Color.White)
                }
            } else {
                Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.SpaceBetween) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Cover(now?.artworkUrl, 52, RoundedCornerShape(12.dp))
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(
                                now?.title ?: "Nothing playing",
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                now?.artist ?: "Play a song and it shows up here",
                                color = Color.White.copy(alpha = 0.7f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    if (now != null) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", tint = Color.White,
                                modifier = Modifier.size(32.dp).clip(CircleShape).clickable { player.previous() })
                            Icon(if (now.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = "Play or pause", tint = Color.White,
                                modifier = Modifier.size(44.dp).clip(CircleShape).clickable { player.togglePlayPause() })
                            Icon(Icons.Rounded.SkipNext, contentDescription = "Next", tint = Color.White,
                                modifier = Modifier.size(32.dp).clip(CircleShape).clickable { player.next() })
                        }
                    }
                }
            }
        }
        Text(
            "Tap the island",
            color = Color.White.copy(alpha = 0.75f),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp)
        )
    }
}
