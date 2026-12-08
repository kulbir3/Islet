package com.islet.android.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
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
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PriorityHigh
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.islet.android.DeviceCapabilities
import com.islet.android.IslandTheme
import com.islet.android.Permissions
import com.islet.android.Prefs

/**
 * Settings, reached from the gear in the Library: the island's look, the switch that turns it on,
 * the two system permissions it needs, and whether this phone already has an island of its own.
 */
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val island = remember { DeviceCapabilities.islandSupport() }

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

    Column(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(IsletColors.Accent.copy(alpha = 0.14f), IsletColors.Midnight), endY = 800f)
        )
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 20.dp, top = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircleButton(onClick = onBack, size = 44.dp) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Spacer(Modifier.size(14.dp))
            ScreenTitle("Settings", Modifier.weight(1f))
        }

        Box(
            Modifier.fillMaxSize().padding(top = 14.dp)
                .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)).background(IsletColors.Surface)
        ) {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "island_info") { IslandInfoCard(island) }

                item(key = "theme_title") {
                    Text(
                        "Island theme",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(start = 4.dp, top = 6.dp)
                    )
                }
                item(key = "themes") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(IslandTheme.entries.toList()) { option ->
                            PillChip(option.label, selected = option == theme, onClick = {
                                theme = option
                                Prefs.setTheme(context, option)
                            })
                        }
                    }
                }

                item(key = "switch") {
                    ShowIslandCard(
                        enabled = enabled,
                        available = !island.native,
                        onChange = {
                            enabled = it
                            Prefs.setEnabled(context, it)
                        }
                    )
                }

                item(key = "setup_title") {
                    Text(
                        "Set up",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(start = 4.dp, top = 10.dp)
                    )
                }
                item(key = "overlay") {
                    SetupCard(
                        title = "Display over other apps",
                        body = "Lets Islet draw the island on top of other apps.",
                        done = overlayOk,
                        action = "Allow"
                    ) {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:${context.packageName}")
                            )
                        )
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
        }
    }
}

/** Says whether this phone draws its own island, so the switch below is never a mystery. */
@Composable
private fun IslandInfoCard(island: DeviceCapabilities.IslandSupport) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(IsletColors.Card).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(40.dp).clip(CircleShape)
                .background(IsletColors.Accent.copy(alpha = 0.2f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.Info, contentDescription = null, tint = IsletColors.Accent)
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(
                if (island.native) "Dynamic Island: built in" else "Dynamic Island: Islet's own",
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                island.summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ShowIslandCard(enabled: Boolean, available: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(IsletColors.Card)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text("Show the island", style = MaterialTheme.typography.titleMedium)
            Text(
                when {
                    !available -> "Your phone draws its own island"
                    enabled -> "On while music plays"
                    else -> "Off"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = available && enabled,
            enabled = available,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = IsletColors.OnAccent,
                checkedTrackColor = IsletColors.Accent
            )
        )
    }
}

/** One permission the island needs, with a button to grant it. */
@Composable
private fun SetupCard(title: String, body: String, done: Boolean, action: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(IsletColors.Card).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(40.dp).clip(CircleShape)
                .background(if (done) IsletColors.Green.copy(alpha = 0.2f) else IsletColors.Accent.copy(alpha = 0.2f)),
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
            Text(
                body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Start
            )
        }
        if (!done) {
            Box(
                Modifier.clip(CircleShape).background(IsletColors.Accent).clickable(onClick = onClick)
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Text(action, color = IsletColors.OnAccent, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
