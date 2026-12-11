package app.pocketkoan.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.pocketkoan.AppContainer
import app.pocketkoan.R
import app.pocketkoan.ui.share.ShareViewModel
import app.pocketkoan.ui.share.SharedText

/**
 * Landing screen for an incoming share: stores the text as a user message, then hands the
 * chat session back to the navigator. Shown for a fraction of a second.
 */
@Composable
fun ShareLanding(
    container: AppContainer,
    shared: SharedText,
    onReady: (String) -> Unit,
) {
    val vm: ShareViewModel = androidx.lifecycle.viewmodel.compose.viewModel(
        key = "share-${shared.text.hashCode()}",
        factory = viewModelFactoryFor { ShareViewModel(container, shared) },
    )
    val state = vm.state
    var handedOver by remember { mutableStateOf(false) }

    LaunchedEffect(state.ready, state.sessionId) {
        val sessionId = state.sessionId
        if (state.ready && sessionId != null && !handedOver) {
            handedOver = true
            onReady(sessionId)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (state.failed) {
            Text(
                text = stringResource(R.string.share_failed),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        } else {
            CircularProgressIndicator(strokeWidth = 2.dp)
            androidx.compose.foundation.layout.Spacer(Modifier.padding(top = 12.dp))
            Text(
                text = stringResource(R.string.share_saving),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            state.projectName?.let { name ->
                Text(
                    text = stringResource(R.string.share_project, name),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
