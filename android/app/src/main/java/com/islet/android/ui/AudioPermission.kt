package com.islet.android.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.islet.android.Permissions
import com.islet.android.Prefs

/** Whether Islet may read the music on the phone, and how to ask for it. */
class AudioPermissionState(
    val granted: Boolean,
    /** False once the system won't show the question again. Then only the app's settings page can change it. */
    val canAskAgain: Boolean,
    val request: () -> Unit,
    val openSettings: () -> Unit
) {
    /** Asks, or opens the settings page when the question can't be asked any more. */
    fun allow() = if (canAskAgain) request() else openSettings()
}

@Composable
fun rememberAudioPermission(onResult: (Boolean) -> Unit = {}): AudioPermissionState {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(Permissions.audioGranted(context)) }
    var canAskAgain by remember { mutableStateOf(Permissions.canAskAudioAgain(context)) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        Prefs.setAskedAudioPermission(context)
        granted = ok
        canAskAgain = Permissions.canAskAudioAgain(context)
        onResult(ok)
    }
    // Back from the app's settings page: the answer may have changed there
    LifecycleResumeEffect(Unit) {
        granted = Permissions.audioGranted(context)
        canAskAgain = Permissions.canAskAudioAgain(context)
        onPauseOrDispose { }
    }

    return AudioPermissionState(
        granted = granted,
        canAskAgain = canAskAgain,
        request = { launcher.launch(Permissions.audioPermission) },
        openSettings = {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
        }
    )
}

/** A card above the songs: only Islet's own folder is shown until access is given. */
@Composable
fun AudioPermissionCard(state: AudioPermissionState, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(IsletColors.Card).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.LibraryMusic, contentDescription = null, tint = IsletColors.Accent, modifier = Modifier.size(28.dp))
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text("Find the songs on your phone", style = MaterialTheme.typography.titleMedium)
            Text(
                "Islet can only see the songs it downloaded. Allow access to the music files to list all of them.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Row(
            Modifier.clip(CircleShape).background(IsletColors.Accent).clickable { state.allow() }.padding(horizontal = 18.dp, vertical = 10.dp)
        ) {
            Text(if (state.canAskAgain) "Allow" else "Open settings", color = IsletColors.OnAccent, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** The whole panel, when there is nothing to show yet because access wasn't given. */
@Composable
fun AudioPermissionPrompt(state: AudioPermissionState) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Rounded.LibraryMusic, contentDescription = null, tint = IsletColors.Accent, modifier = Modifier.size(48.dp))
        Spacer(Modifier.size(12.dp))
        Text("Find the songs on your phone", style = MaterialTheme.typography.titleMedium)
        Text(
            "Allow Islet to read the music files, and your songs show up here, ready to play with no internet. " +
                "It only reads song names, covers and lengths.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.size(16.dp))
        Row(
            Modifier.clip(CircleShape).background(IsletColors.Accent).clickable { state.allow() }.padding(horizontal = 22.dp, vertical = 12.dp)
        ) {
            Text(if (state.canAskAgain) "Allow access" else "Open settings", color = IsletColors.OnAccent, style = MaterialTheme.typography.labelLarge)
        }
    }
}
