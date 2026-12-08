package com.daur.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daur.app.backup.DriveBackup
import com.daur.app.data.Settings
import com.daur.app.util.Fmt
import com.google.android.gms.auth.api.identity.Identity
import kotlinx.coroutines.launch

/**
 * Returns a function that opens Google's sign-in and Drive permission screen. When the person
 * agrees, [onToken] gets an access token. Problems are shown as a toast.
 */
@Composable
fun rememberGoogleSignIn(onToken: suspend (String) -> Unit): () -> Unit {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val callback by rememberUpdatedState(onToken)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        try {
            val r = Identity.getAuthorizationClient(ctx).getAuthorizationResultFromIntent(res.data)
            val token = r.accessToken
            if (token != null) scope.launch { callback(token) } else Toasts.show("Google didn't give Drive access")
        } catch (e: Exception) {
            Toasts.show(DriveBackup.describe(e))
        }
    }
    return {
        Identity.getAuthorizationClient(ctx)
            .authorize(DriveBackup.request(null))
            .addOnSuccessListener { r ->
                val pending = r.pendingIntent
                if (r.hasResolution() && pending != null) {
                    launcher.launch(IntentSenderRequest.Builder(pending.intentSender).build())
                } else {
                    val token = r.accessToken
                    if (token != null) scope.launch { callback(token) }
                }
            }
            .addOnFailureListener { e -> Toasts.show(DriveBackup.describe(e)) }
    }
}

private fun driveLine(s: Settings, busy: Boolean): String = when {
    busy -> "Working…"
    s.driveStatus.isNotEmpty() -> s.driveStatus
    s.driveLastMs > 0 -> "Last backup " + (if (Fmt.isToday(s.driveLastMs)) "today, " + Fmt.time(s.driveLastMs) else Fmt.dateTime(s.driveLastMs)) +
        ". Backs up every day and after every run."
    else -> "First backup after your first run. Then every day and after every run."
}

/** The Google Drive part of Profile › Backup. */
@Composable
fun DriveBackupRows(s: Settings) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val busy by DriveBackup.busy.collectAsStateWithLifecycle()
    val signIn = rememberGoogleSignIn { token ->
        try {
            val email = DriveBackup.connect(ctx, token, backupNow = true)
            Toasts.show("Backing up to $email")
        } catch (e: Exception) {
            Toasts.show(DriveBackup.describe(e))
        }
    }

    if (s.driveEmail.isEmpty()) {
        SettingRow(
            "Google Drive",
            "Sign in once. Daur then saves your runs to a 'Daur backups' folder in your Drive every day and after every run.",
        ) {
            SmallActionButton("Sign in", signIn)
        }
    } else {
        SettingRow("Google Drive · " + s.driveEmail, driveLine(s, busy), divider = false) {}
        Row(Modifier.padding(bottom = 14.dp)) {
            SmallActionButton("Back up now", {
                scope.launch {
                    when (DriveBackup.backup(ctx)) {
                        DriveBackup.Outcome.OK -> Toasts.show("Backed up to Google Drive")
                        DriveBackup.Outcome.NOTHING -> Toasts.show("Nothing to back up yet")
                        DriveBackup.Outcome.SIGN_IN -> signIn()
                        DriveBackup.Outcome.RETRY -> Toasts.show("Not backed up. Will try again when online.")
                    }
                }
            })
            Spacer(Modifier.width(8.dp))
            SmallActionButton("Restore", { scope.launch { Toasts.show(DriveBackup.restoreLatest(ctx)) } }, strong = false)
            Spacer(Modifier.width(8.dp))
            SmallActionButton("Sign out", {
                DriveBackup.signOut(ctx)
                Toasts.show("Signed out. Drive backups stopped.")
            }, strong = false)
        }
        if (s.driveStatus.startsWith("Sign in")) {
            Row(Modifier.padding(bottom = 14.dp)) { SmallActionButton("Sign in again", signIn) }
        }
    }
}
