package app.pocketkoan.ui.files

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import app.pocketkoan.AppContainer
import app.pocketkoan.files.MimeTypes
import java.io.File
import kotlinx.coroutines.launch

/** Where a saved file ended up, or why it did not. */
sealed interface SaveOutcome {
    data class Saved(
        val name: String,
        val location: String,
        val fellBackToDownloads: Boolean = false,
    ) : SaveOutcome
    data class Failed(val reason: String) : SaveOutcome
}

/**
 * Copies a project file to the folder from Settings, asking for the legacy storage
 * permission first on Android 8–9. Shared by the Files screen and chat cards.
 */
@Composable
fun rememberSaveToPhone(
    container: AppContainer,
    onOutcome: (SaveOutcome) -> Unit,
): (File) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // A path, not a File: the permission dialog can recreate the activity.
    var pendingPath by rememberSaveable { mutableStateOf<String?>(null) }

    fun save(file: File) {
        scope.launch {
            val tree = container.settings.exportTreeUri.takeIf { it.isNotBlank() }?.let(Uri::parse)
            val result = runCatching {
                container.exports.save(file, file.name, MimeTypes.of(file), tree)
            }
            result.getOrNull()?.let { saved ->
                // A folder that disappeared is useless as a setting; reset it.
                if (saved.fellBackToDownloads) container.settings.exportTreeUri = ""
            }
            val outcome = result.fold(
                onSuccess = {
                    SaveOutcome.Saved(it.displayName, it.location, it.fellBackToDownloads)
                },
                onFailure = { SaveOutcome.Failed(it.message ?: context.getString(app.pocketkoan.R.string.save_failed)) },
            )
            onOutcome(outcome)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val file = pendingPath?.let(::File)
        pendingPath = null
        if (granted && file != null) save(file)
    }

    return { file ->
        val needsPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE,
            ) != PackageManager.PERMISSION_GRANTED
        if (needsPermission) {
            pendingPath = file.absolutePath
            permissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            save(file)
        }
    }
}
