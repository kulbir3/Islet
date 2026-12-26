package com.islet.android.ui

import kotlinx.coroutines.delay
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.activity.compose.BackHandler
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Slider
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.islet.android.backup.IsletBackupManager
import com.islet.android.IslandMode
import com.islet.android.IslandSupport
import com.islet.android.IslandTheme
import com.islet.android.Permissions
import com.islet.android.Prefs
import com.islet.android.youtube.YoutubeServices
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Everything you can set: the island, and the permissions it needs. Opened from the gear in the Library. */
@Composable
private fun SettingsCategoryScreen(category: SettingsCategory, onBack: () -> Unit, vm: LibraryViewModel) {
    val context = LocalContext.current

    var enabled by remember { mutableStateOf(Prefs.enabled(context)) }
    var mode by remember { mutableStateOf(Prefs.mode(context)) }
    var theme by remember { mutableStateOf(Prefs.theme(context)) }
    var overlayOk by remember { mutableStateOf(Permissions.overlayGranted(context)) }
    var listenerOk by remember { mutableStateOf(Permissions.listenerEnabled(context)) }

    val audio = rememberAudioPermission(onResult = { vm.refreshLocal() })
    var minSeconds by remember { mutableStateOf(Prefs.minSongSeconds(context)) }
    var prefetchLyrics by remember { mutableStateOf(Prefs.lyricsPrefetch(context)) }
    var backupMessage by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val result = withContext(Dispatchers.IO) { IsletBackupManager.export(context, uri) }
            backupMessage = result.fold({ "Backup exported: $it entries." }, { "Export failed: " + it.message })
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val result = withContext(Dispatchers.IO) { IsletBackupManager.import(context, uri) }
            result.fold({ count -> vm.refreshLocal(); backupMessage = "Restored $count entries. Restart Islet to refresh all lists." }, { backupMessage = "Import failed: " + it.message })
        }
    }

    var detection by remember { mutableStateOf<IslandSupport.Detection?>(null) }
    LaunchedEffect(Unit) { detection = withContext(Dispatchers.IO) { IslandSupport.detect() } }

    // Coming back from the system settings: look at the permissions again and wake the island
    LifecycleResumeEffect(Unit) {
        overlayOk = Permissions.overlayGranted(context)
        listenerOk = Permissions.listenerEnabled(context)
        Prefs.poke(context)
        onPauseOrDispose { }
    }

    LazyColumn(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(IsletColors.Accent.copy(alpha = 0.14f), IsletColors.Midnight), endY = 800f)),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp + LocalBarClearance.current),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "title") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircleButton(onClick = onBack, size = 44.dp) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                Spacer(Modifier.size(14.dp))
                ScreenTitle(category.title)
            }
        }

        // The island
        if (category == SettingsCategory.Island) {
        item(key = "h_island") { Heading("Island") }
        item(key = "switch") {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(IsletColors.Card).padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Show the island", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (enabled) "At the top of the screen while music plays" else "Off",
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
                    colors = SwitchDefaults.colors(checkedThumbColor = IsletColors.OnAccent, checkedTrackColor = IsletColors.Accent)
                )
            }
        }
        if (enabled) {
            item(key = "mode") {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(IsletColors.Card).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("When to show it", style = MaterialTheme.typography.titleMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(IslandMode.entries.toList()) { option ->
                            PillChip(option.label, selected = option == mode, onClick = {
                                mode = option
                                Prefs.setMode(context, option)
                            })
                        }
                    }
                    Text(
                        when {
                            mode == IslandMode.ALWAYS -> "Islet's island shows on this phone even if it has its own."
                            detection == null -> "Checking this phone…"
                            else -> detection?.explanation.orEmpty()
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        item(key = "themes") {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(IsletColors.Card).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Island theme", style = MaterialTheme.typography.titleMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(IslandTheme.entries.toList()) { option ->
                        PillChip(option.label, selected = option == theme, onClick = {
                            theme = option
                            Prefs.setTheme(context, option)
                        })
                    }
                }
                Text(
                    "The same four looks as Islet on the PC. The change shows the next time the island appears.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // What it needs
        }
        if (category == SettingsCategory.Island) {
        item(key = "h_permissions") { Heading("Permissions") }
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
        }
        if (category == SettingsCategory.Library) {
        item(key = "audio") {
            SetupCard(
                title = "Music files",
                body = "Lets Islet list all the songs on your phone, in every folder, and read their covers. Without it only the songs Islet downloaded show.",
                done = audio.granted,
                action = if (audio.canAskAgain) "Allow" else "Open settings"
            ) { audio.allow() }
        }

        item(key = "h_library") { Heading("Library") }
        item(key = "hidden_songs") {
            val hiddenPrefs = remember(context) {
                context.getSharedPreferences("islet_song_settings", android.content.Context.MODE_PRIVATE)
            }
            var hiddenCount by remember {
                mutableStateOf(hiddenPrefs.getStringSet("hidden_songs", emptySet()).orEmpty().size)
            }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(IsletColors.Card)
                    .clickable {
                        hiddenPrefs.edit().remove("hidden_songs").apply()
                        hiddenCount = 0
                        vm.refreshLocal()
                    }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Hidden songs", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (hiddenCount == 0) "No songs are hidden" else "$hiddenCount songs hidden from your Library",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (hiddenCount > 0) {
                    Text("Restore all", color = IsletColors.Accent, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        item(key = "minlength") {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(IsletColors.Card).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Hide short audio", style = MaterialTheme.typography.titleMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf(0 to "Show all", 30 to "Under 30 s", 60 to "Under 60 s")) { (seconds, label) ->
                        PillChip(label, selected = seconds == minSeconds, onClick = {
                            minSeconds = seconds
                            Prefs.setMinSongSeconds(context, seconds)
                            vm.refreshLocal()
                        })
                    }
                }
                Text(
                    "Clips, voice notes and ringtones shorter than this are left out of your songs. Ringtones, notification sounds and alarms are always left out.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        }
        if (category == SettingsCategory.Equalizer) {
        item(key = "equalizer") {
            val audioPrefs = remember(context) {
                context.getSharedPreferences(com.islet.android.AudioEffectsController.PREFS, android.content.Context.MODE_PRIVATE)
            }
            var eqEnabled by remember { mutableStateOf(audioPrefs.getBoolean("equalizer_enabled", false)) }
            var bands by remember {
                mutableStateOf(audioPrefs.getString("band_levels", "0,0,0,0,0").orEmpty().split(',').mapNotNull { it.toIntOrNull() }.let { values -> (0..4).map { values.getOrElse(it) { 0 } } })
            }
            var bassEnabled by remember { mutableStateOf(audioPrefs.getBoolean("bass_enabled", false)) }
            var bassStrength by remember { mutableIntStateOf(audioPrefs.getInt("bass_strength", 0)) }
            var virtualizerEnabled by remember { mutableStateOf(audioPrefs.getBoolean("virtualizer_enabled", false)) }
            var virtualizerStrength by remember { mutableIntStateOf(audioPrefs.getInt("virtualizer_strength", 0)) }
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(IsletColors.Card).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Equalizer", style = MaterialTheme.typography.titleMedium)
                        Text("Adjust the sound of Islet playback", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = eqEnabled, onCheckedChange = {
                        eqEnabled = it
                        audioPrefs.edit().putBoolean("equalizer_enabled", it).apply()
                        com.islet.android.AudioEffectsController.notifyService(context)
                    })
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val presets = listOf(
                        "Flat" to listOf(0, 0, 0, 0, 0),
                        "Bass" to listOf(8, 6, 2, 0, 1),
                        "Vocal" to listOf(-2, 1, 5, 4, 1),
                        "Treble" to listOf(0, 1, 2, 6, 8),
                        "Rock" to listOf(5, 3, -1, 3, 6)
                    )
                    items(presets) { (name, levels) ->
                        PillChip(name, bands == levels, {
                            bands = levels
                            eqEnabled = true
                            audioPrefs.edit().putBoolean("equalizer_enabled", true)
                                .putString("band_levels", levels.joinToString(",")).apply()
                            com.islet.android.AudioEffectsController.notifyService(context)
                        })
                    }
                }
                val bandNames = listOf("Bass", "Low", "Mid", "High", "Treble")
                bandNames.forEachIndexed { index, label ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Text("${bands[index]} dB", style = MaterialTheme.typography.labelMedium, color = IsletColors.Accent)
                    }
                    Slider(
                        value = bands[index].toFloat(),
                        onValueChange = { value ->
                            bands = bands.toMutableList().also { it[index] = value.toInt() }
                            audioPrefs.edit().putString("band_levels", bands.joinToString(",")).apply()
                            com.islet.android.AudioEffectsController.notifyService(context)
                        },
                        valueRange = -15f..15f,
                        enabled = eqEnabled
                    )
                }
                HorizontalDivider(color = IsletColors.CardHigh)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Bass boost", modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Switch(checked = bassEnabled, onCheckedChange = {
                        bassEnabled = it
                        audioPrefs.edit().putBoolean("bass_enabled", it).apply()
                        com.islet.android.AudioEffectsController.notifyService(context)
                    })
                }
                Slider(
                    value = bassStrength.toFloat(),
                    onValueChange = {
                        bassStrength = it.toInt()
                        audioPrefs.edit().putInt("bass_strength", bassStrength).apply()
                        com.islet.android.AudioEffectsController.notifyService(context)
                    },
                    valueRange = 0f..1000f,
                    enabled = bassEnabled
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Virtualizer", modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Switch(checked = virtualizerEnabled, onCheckedChange = {
                        virtualizerEnabled = it
                        audioPrefs.edit().putBoolean("virtualizer_enabled", it).apply()
                        com.islet.android.AudioEffectsController.notifyService(context)
                    })
                }
                Slider(
                    value = virtualizerStrength.toFloat(),
                    onValueChange = {
                        virtualizerStrength = it.toInt()
                        audioPrefs.edit().putInt("virtualizer_strength", virtualizerStrength).apply()
                        com.islet.android.AudioEffectsController.notifyService(context)
                    },
                    valueRange = 0f..1000f,
                    enabled = virtualizerEnabled
                )
                Text(
                    "Audio effects depend on the Android device and its audio driver. Some effects may not be available.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        }
        if (category == SettingsCategory.Playback) {
        item(key = "transitions") {
            val transitionPrefs = remember(context) {
                context.getSharedPreferences("islet_playback", android.content.Context.MODE_PRIVATE)
            }
            var fadeEnabled by remember { mutableStateOf(transitionPrefs.getBoolean("fade_enabled", false)) }
            var fadeDuration by remember { mutableIntStateOf(transitionPrefs.getInt("fade_duration_ms", 2500)) }
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(IsletColors.Card).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Track transitions", style = MaterialTheme.typography.titleMedium)
                        Text("Fade out the current song and fade in the next one.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = fadeEnabled, onCheckedChange = {
                        fadeEnabled = it
                        transitionPrefs.edit().putBoolean("fade_enabled", it).apply()
                    })
                }
                Text("Fade duration: ${"%.1f".format(fadeDuration / 1000f)} seconds", style = MaterialTheme.typography.bodySmall)
                Slider(
                    value = fadeDuration.toFloat(),
                    onValueChange = {
                        fadeDuration = it.toInt()
                        transitionPrefs.edit().putInt("fade_duration_ms", fadeDuration).apply()
                    },
                    valueRange = 250f..8000f,
                    enabled = fadeEnabled
                )
                Text("This is a fade transition, not overlapping playback.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item(key = "playback_controls") {
            val playbackPrefs = remember(context) {
                context.getSharedPreferences("islet_playback", android.content.Context.MODE_PRIVATE)
            }
            var speed by remember { mutableStateOf(playbackPrefs.getFloat("playback_speed", 1f)) }
            var timerEnd by remember { mutableStateOf(playbackPrefs.getLong("sleep_timer_end_at", 0L)) }
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(IsletColors.Card).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Playback speed", style = MaterialTheme.typography.titleMedium)
                Text("${"%.2f".format(speed)}×", style = MaterialTheme.typography.bodySmall, color = IsletColors.Accent)
                Slider(
                    value = speed,
                    onValueChange = {
                        speed = it
                        playbackPrefs.edit().putFloat("playback_speed", it).apply()
                        com.islet.android.AudioEffectsController.notifyService(context)
                    },
                    valueRange = 0.5f..2f
                )
                Text("Sleep timer", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(15, 30, 45, 60).forEach { minutes ->
                        PillChip("${minutes}m", false, {
                            timerEnd = System.currentTimeMillis() + minutes * 60_000L
                            playbackPrefs.edit().putLong("sleep_timer_end_at", timerEnd).apply()
                        })
                    }
                }
                if (timerEnd > System.currentTimeMillis()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Timer set for ${((timerEnd - System.currentTimeMillis()) / 60_000L).coerceAtLeast(1)} min",
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(onClick = {
                            timerEnd = 0L
                            playbackPrefs.edit().remove("sleep_timer_end_at").apply()
                        }) { Text("Cancel") }
                    }
                } else {
                    Text("Playback will pause when the timer ends.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item(key = "replaygain") {
            val playbackPrefs = remember(context) {
                context.getSharedPreferences("islet_playback", android.content.Context.MODE_PRIVATE)
            }
            var replayGainEnabled by remember { mutableStateOf(playbackPrefs.getBoolean("replaygain_enabled", false)) }
            var albumGain by remember { mutableStateOf(playbackPrefs.getBoolean("replaygain_album_mode", false)) }
            var preamp by remember { mutableStateOf(playbackPrefs.getFloat("replaygain_preamp_db", 0f)) }
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(IsletColors.Card).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("ReplayGain", style = MaterialTheme.typography.titleMedium)
                        Text("Normalize loudness using ReplayGain tags in local audio files.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = replayGainEnabled, onCheckedChange = {
                        replayGainEnabled = it
                        playbackPrefs.edit().putBoolean("replaygain_enabled", it).apply()
                        com.islet.android.AudioEffectsController.notifyService(context)
                    })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Album gain", style = MaterialTheme.typography.bodyMedium)
                        Text("Use album tags when available; otherwise use track gain.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = albumGain, onCheckedChange = {
                        albumGain = it
                        playbackPrefs.edit().putBoolean("replaygain_album_mode", it).apply()
                        com.islet.android.AudioEffectsController.notifyService(context)
                    }, enabled = replayGainEnabled)
                }
                Text("Pre-amp: ${"%.1f".format(preamp)} dB", style = MaterialTheme.typography.bodySmall)
                Slider(
                    value = preamp,
                    onValueChange = {
                        preamp = it
                        playbackPrefs.edit().putFloat("replaygain_preamp_db", it).apply()
                        com.islet.android.AudioEffectsController.notifyService(context)
                    },
                    valueRange = -12f..12f,
                    enabled = replayGainEnabled
                )
                Text("ReplayGain is read from local audio files. YouTube streams without these tags play at normal volume.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        }
        if (category == SettingsCategory.Lyrics) {
        item(key = "lyrics_prefetch") {

            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(IsletColors.Card).padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Prepare lyrics in the background", style = MaterialTheme.typography.titleMedium)
                    Text("Look up and save lyrics before opening the player. Saved lyrics work offline.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = prefetchLyrics,
                    onCheckedChange = {
                        prefetchLyrics = it
                        Prefs.setLyricsPrefetch(context, it)
                    },
                    colors = SwitchDefaults.colors(checkedThumbColor = IsletColors.OnAccent, checkedTrackColor = IsletColors.Accent)
                )
            }
        }
        item(key = "clear_lyrics") {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(IsletColors.Card)
                    .clickable { YoutubeServices.get(context).lyrics.clearCache() }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Clear saved lyrics", style = MaterialTheme.typography.titleMedium)
                    Text("Remove cached lyrics and timing adjustments from this phone.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        }
        if (category == SettingsCategory.Backup) {
        item(key = "h_backup") { Heading("Import & export") }
        item(key = "backup_export") { BackupActionCard("Export backup", "Save playlists, liked songs, listening recap and settings.", "Export") { exportLauncher.launch("Islet-backup.json") } }
        item(key = "backup_import") { BackupActionCard("Import backup", "Restore data from an Islet Android backup. Existing backed-up data will be replaced.", "Import") { importLauncher.launch(arrayOf("application/json", "text/json", "application/octet-stream")) } }
        item(key = "backup_note") { Text("Downloaded audio files and Android permissions are not included.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        if (category == SettingsCategory.About) {
        item(key = "h_about") { Heading("About") }
        item(key = "about") {
            val version = remember {
                runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
            }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(IsletColors.Card).padding(16.dp)) {
                Text("Islet for Android", style = MaterialTheme.typography.titleMedium)
                Text("Version $version", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        }
    }

    backupMessage?.let { message ->
        AlertDialog(onDismissRequest = { backupMessage = null }, containerColor = IsletColors.Card, title = { Text("Backup") }, text = { Text(message) }, confirmButton = { TextButton(onClick = { backupMessage = null }) { Text("OK") } })
    }
}

// region Hub

/** The settings are grouped like PixelPlay's: a list of categories, each opening its own page. */
private enum class SettingsCategory(val title: String, val subtitle: String, val icon: ImageVector, val tint: Color) {
    Library("Music Management", "Library access, hidden songs and short clips", Icons.Rounded.LibraryMusic, Color(0xFF0B4F7D)),
    Island("Island", "The dynamic island, its themes and permissions", Icons.Rounded.Smartphone, Color(0xFF7A4A66)),
    Playback("Playback", "Transitions, speed, volume levelling and sleep timer", Icons.Rounded.PlayCircle, Color(0xFF6A3A4C)),
    Equalizer("Equalizer", "Adjust audio frequencies and presets", Icons.Rounded.GraphicEq, Color(0xFF7A5612)),
    Lyrics("Lyrics", "Fetching, saved lyrics and pronunciation", Icons.Rounded.MusicNote, Color(0xFF165A5F)),
    Backup("Backup & Restore", "Export and recover your playlists and liked songs", Icons.Rounded.Backup, Color(0xFF3B4A7A)),
    About("About", "App info, version and credits", Icons.Rounded.Info, Color(0xFF4A5560))
}

@Composable
fun SettingsScreen(onBack: () -> Unit, vm: LibraryViewModel = viewModel()) {
    var category by remember { mutableStateOf<SettingsCategory?>(null) }
    BackHandler(enabled = category != null) { category = null }

    // Moving between the list and a page slides sideways and fades, the way PixelPlay's settings do
    AnimatedContent(
        targetState = category,
        transitionSpec = {
            if (targetState != null) {
                (slideInHorizontally(tween(320)) { it / 4 } + fadeIn(tween(320))) togetherWith
                    (slideOutHorizontally(tween(320)) { -it / 6 } + fadeOut(tween(200)))
            } else {
                (slideInHorizontally(tween(320)) { -it / 6 } + fadeIn(tween(320))) togetherWith
                    (slideOutHorizontally(tween(320)) { it / 4 } + fadeOut(tween(200)))
            }
        },
        label = "settings"
    ) { page ->
        if (page == null) {
            SettingsHub(onBack = onBack, onOpen = { category = it })
        } else {
            SettingsCategoryScreen(page, onBack = { category = null }, vm = vm)
        }
    }
}

@Composable
private fun SettingsHub(onBack: () -> Unit, onOpen: (SettingsCategory) -> Unit) {
    LazyColumn(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(IsletColors.Accent.copy(alpha = 0.14f), IsletColors.Midnight), endY = 800f)),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp + LocalBarClearance.current),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "title") {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
                CircleButton(onClick = onBack, size = 44.dp) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                Spacer(Modifier.size(14.dp))
                ScreenTitle("Settings")
            }
        }
        itemsIndexed(SettingsCategory.entries.toList(), key = { _, c -> c.name }) { index, category ->
            // Each card comes in a little after the one above it
            var shown by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                delay(40L * index)
                shown = true
            }
            AnimatedVisibility(
                visible = shown,
                enter = fadeIn(tween(280)) + slideInVertically(tween(320)) { it / 3 }
            ) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(IsletColors.Card)
                        .clickable { onOpen(category) }.padding(horizontal = 16.dp, vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(56.dp).clip(CircleShape).background(category.tint), contentAlignment = Alignment.Center) {
                        Icon(category.icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                        Text(category.title, style = MaterialTheme.typography.titleLarge)
                        Text(
                            category.subtitle,
                            color = IsletColors.TextDim,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

// endregion

@Composable
private fun BackupActionCard(title: String, description: String, action: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(IsletColors.Card).clickable(onClick = onClick).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(title, style = MaterialTheme.typography.titleMedium); Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Spacer(Modifier.size(12.dp))
        Box(Modifier.clip(CircleShape).background(IsletColors.Accent).padding(horizontal = 16.dp, vertical = 10.dp)) { Text(action, color = IsletColors.OnAccent, style = MaterialTheme.typography.labelLarge) }
    }
}

@Composable
private fun Heading(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 8.dp, start = 4.dp))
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
            Box(Modifier.clip(CircleShape).background(IsletColors.Accent).clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 10.dp)) {
                Text(action, color = IsletColors.OnAccent, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
