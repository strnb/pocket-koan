package app.pocketkoan

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import app.pocketkoan.ui.AppNav
import app.pocketkoan.ui.share.ShareIntentReader
import app.pocketkoan.ui.share.SharedText
import app.pocketkoan.ui.theme.PocketKoanTheme

class MainActivity : ComponentActivity() {

    /** Set from an incoming share; the chat picks it up once navigation is ready. */
    private var pendingShare: SharedText? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pendingShare = intent?.let(ShareIntentReader::read)
        val container = (application as PocketKoanApp).container
        setContent {
            PocketKoanTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    AppNav(
                        container = container,
                        hasKey = container.secrets.hasKey(),
                        pendingShare = pendingShare,
                        onSharedConsumed = { pendingShare = null },
                    )
                }
            }
        }
    }

    /** The activity is singleTask, so a second share arrives here, not in onCreate. */
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        ShareIntentReader.read(intent)?.let { shared ->
            pendingShare = shared
            recreate()
        }
    }
}
