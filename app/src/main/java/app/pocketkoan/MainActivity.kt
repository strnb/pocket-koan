package app.pocketkoan

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import app.pocketkoan.ui.AppNav
import app.pocketkoan.ui.LocaleSupport
import app.pocketkoan.ui.ThemeMode
import app.pocketkoan.ui.resolveDarkTheme
import app.pocketkoan.ui.share.ShareIntentReader
import app.pocketkoan.ui.share.SharedText
import app.pocketkoan.ui.theme.PocketKoanTheme

class MainActivity : ComponentActivity() {

    /** Set from an incoming share; the chat picks it up once navigation is ready. */
    private var pendingShare: SharedText? = null

    /** Wraps the base context so the chosen app language wins over the system one. */
    override fun attachBaseContext(newBase: Context) {
        val tag = newBase.getSharedPreferences("settings", Context.MODE_PRIVATE)
            .getString("language_tag", "")
            .orEmpty()
        super.attachBaseContext(LocaleSupport.apply(newBase, tag))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pendingShare = intent?.let(ShareIntentReader::read)
        val container = (application as PocketKoanApp).container
        setContent {
            // Reading the mode inside composition means a change re-renders immediately;
            // the Settings screen recreates the activity only for the language.
            val mode = ThemeMode.from(container.settings.themeMode)
            PocketKoanTheme(darkTheme = resolveDarkTheme(mode)) {
                // Touching the configuration keeps system-theme changes reactive.
                LocalConfiguration.current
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
