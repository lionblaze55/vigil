/*
 * Asking Android for permissions, at the moment they're needed: the microphone for talk, and
 * notifications for listening and recording in the background.
 */
package io.github.lionblaze55.vigil.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch

/** Runs [allowed] once Vigil may use the microphone, asking first if needed. */
@Composable
fun rememberMicPermission(allowed: () -> Unit, denied: () -> Unit): () -> Unit {
    val ctx = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) allowed() else denied()
    }
    return {
        val has = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO)
        if (has == PackageManager.PERMISSION_GRANTED) allowed() else ask.launch(Manifest.permission.RECORD_AUDIO)
    }
}

/**
 * Asks once to show notifications, on Android 13 and newer. Call the result when starting something
 * that runs in the background. It works without the permission too, you just won't see its
 * notification, so nobody waits for the answer.
 */
@Composable
fun rememberNotificationPermission(): () -> Unit {
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    return { if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) }
}
