package app.pocketkoan.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pocketkoan.AppContainer
import app.pocketkoan.R
import app.pocketkoan.ui.share.ShareViewModel
import app.pocketkoan.ui.share.SharedText

/**
 * Confirmation screen for an incoming share: shows the shared text and sends it only
 * after the user taps Send. Nothing is stored or sent while the user is deciding.
 */
@Composable
fun ShareLanding(
    container: AppContainer,
    shared: SharedText,
    onReady: (String) -> Unit,
    onCancel: () -> Unit,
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
    ) {
        Text(
            text = stringResource(R.string.share_confirm_title),
            style = MaterialTheme.typography.titleLarge,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.share_confirm_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        Surface(
            modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            shape = MaterialTheme.shapes.medium,
        ) {
            Text(
                text = vm.message,
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp),
                style = MaterialTheme.typography.bodyMedium,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (state.failed) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.share_send_failed),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(
                onClick = onCancel,
                enabled = !state.sending,
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.share_cancel))
            }
            Button(
                onClick = { vm.confirm() },
                enabled = !state.sending,
                modifier = Modifier.weight(1f),
            ) {
                if (state.sending) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    Text(stringResource(R.string.share_send))
                }
            }
        }
        if (state.sending) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.share_saving),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
