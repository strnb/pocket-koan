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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.core.view.WindowCompat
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

    /** Set by the widget action: the activity creates the chat once navigation is ready. */
    private var deserveNewChat = false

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
        deserveNewChat = intent?.action == app.pocketkoan.widget.NewChatWidget.ACTION_NEW_CHAT
        val container = (application as PocketKoanApp).container
        setContent {
            // A plain getter over SharedPreferences is not Compose state, so subscribe
            // to the file: otherwise the theme only changes after a restart.
            val prefs = remember { getSharedPreferences("settings", Context.MODE_PRIVATE) }
            var mode by remember { mutableStateOf(ThemeMode.from(prefs.getInt("theme_mode", 0))) }
            DisposableEffect(prefs) {
                val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                    if (key == "theme_mode") {
                        mode = ThemeMode.from(prefs.getInt(key, 0))
                    }
                }
                prefs.registerOnSharedPreferenceChangeListener(listener)
                onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
            }
            val dark = resolveDarkTheme(mode)
            // The app theme can differ from the system one; keep status bar icons readable.
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            PocketKoanTheme(darkTheme = dark) {
                // Touching the configuration keeps system-theme changes reactive.
                LocalConfiguration.current
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    AppNav(
                        container = container,
                        hasKey = container.hasCredentials(),
                        pendingShare = pendingShare,
                        createChatOnOpen = deserveNewChat,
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
        when {
            // The widget opens the app; the chat is created here because a receiver
            // cannot start an activity from the background on Android 10+.
            intent.action == app.pocketkoan.widget.NewChatWidget.ACTION_NEW_CHAT -> {
                deserveNewChat = true
                recreate()
            }
            ShareIntentReader.read(intent)?.let { shared ->
                pendingShare = shared
                recreate()
                true
            } == true -> Unit
        }
    }
}
