package app.pocketkoan.ui

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.pocketkoan.R

/** How long the app may stay in the background before it asks again. */
private const val RELOCK_AFTER_MILLIS = 30_000L

/**
 * Asks for the phone's own screen lock before showing the app.
 *
 * `KeyguardManager` is the platform's confirmation dialog: fingerprint, face or PIN,
 * whichever the phone has. No library is needed, and a phone with no lock screen is told so
 * instead of being locked out of its own chats.
 *
 * This is a lock, not encryption: the database stays readable to anyone with root. The
 * settings text says that in as many words.
 */
@Composable
fun AppLockGate(
    /** A getter, not a value: SettingsStore is not Compose state, so the switch used to take
     * effect only after the process restarted. */
    lockEnabled: () -> Boolean,
    /** The setting, as state, so the switch itself redraws once saved. */
    enabled: Boolean,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    // Turning the switch on must not slam the lock screen in the user's face while they are
    // still in Settings; it takes effect on the next return from background.
    var locked by remember { mutableStateOf(enabled) }
    var unavailable by remember { mutableStateOf(false) }
    val backgroundedAt = remember { mutableLongStateOf(0L) }

    val confirm = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) locked = false
        // A cancel keeps the lock up; that is the point of a lock.
    }

    // Re-lock after a real absence, not on every configuration change.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> backgroundedAt.longValue = System.currentTimeMillis()
                Lifecycle.Event.ON_START -> {
                    val away = System.currentTimeMillis() - backgroundedAt.longValue
                    // Read the setting now, not from the captured value.
                    if (lockEnabled() && backgroundedAt.longValue > 0 && away > RELOCK_AFTER_MILLIS) {
                        locked = true
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (!locked) {
        content()
        return
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.lock_title),
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.lock_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))
            if (unavailable) {
                Text(
                    text = stringResource(R.string.lock_unavailable),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(12.dp))
            }
            Button(
                onClick = {
                    val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
                    val intent = keyguard?.createConfirmDeviceCredentialIntent(
                        context.getString(R.string.lock_title),
                        context.getString(R.string.lock_unlock),
                    )
                    if (keyguard?.isDeviceSecure == true && intent != null) {
                        unavailable = false
                        confirm.launch(intent)
                    } else {
                        // No screen lock on the phone: there is nothing to confirm, so
                        // pretending to lock would be a lie.
                        unavailable = true
                        locked = false
                    }
                },
            ) {
                Text(stringResource(R.string.lock_unlock))
            }
        }
    }
}
