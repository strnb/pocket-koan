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

    /**
     * Set from an incoming share and read by the composition, so a share that arrives while
     * the app is already open navigates instead of being dropped by `recreate()`.
     */
    private var pendingShare by mutableStateOf<SharedText?>(null)

    /** Set by the widget action and consumed once, so rotation does not create chat after chat. */
    private var deserveNewChat by mutableStateOf(false)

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
        // Keep the chat out of the recent-apps thumbnail and out of screenshots. It is a
        // setting because some users want to screenshot a formula.
        applyHideInRecents(container.settings.hideInRecents)
        setContent {
            // A plain getter over SharedPreferences is not Compose state, so subscribe
            // to the file: otherwise the theme only changes after a restart.
            val prefs = remember { getSharedPreferences("settings", Context.MODE_PRIVATE) }
            var mode by remember { mutableStateOf(ThemeMode.from(prefs.getInt("theme_mode", 0))) }
            // Tracked as state as well as a getter: the gate needs a live value, and the
            // settings switch must redraw the moment it is saved.
            var appLock by remember { mutableStateOf(container.settings.appLock) }
            var dynamicColor by remember { mutableStateOf(container.settings.dynamicColors) }
            var amoled by remember { mutableStateOf(container.settings.amoledTheme) }
            // Decrypting the keystore key on every recomposition costs a cold first frame;
            // re-check when the screen comes back instead (after onboarding, for example).
            var hasKey by remember { mutableStateOf(container.hasCredentials()) }
            val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                    if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                        hasKey = container.hasCredentials()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }
            DisposableEffect(prefs) {
                val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                    when (key) {
                        "theme_mode" -> mode = ThemeMode.from(prefs.getInt(key, 0))
                        "dynamic_colors" -> dynamicColor = prefs.getBoolean(key, false)
                        "amoled_theme" -> amoled = prefs.getBoolean(key, false)
                        "app_lock" -> appLock = prefs.getBoolean(key, false)
                        // The switch used to take effect only after the activity was
                        // recreated; turning it on must protect this window at once and
                        // turning it off must allow screenshots again.
                        "hide_in_recents" -> applyHideInRecents(prefs.getBoolean(key, true))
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
            PocketKoanTheme(
                darkTheme = dark,
                dynamicColor = dynamicColor,
                amoled = amoled,
            ) {
                // Touching the configuration keeps system-theme changes reactive.
                LocalConfiguration.current
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    app.pocketkoan.ui.AppLockGate(
                        lockEnabled = { container.settings.appLock },
                        enabled = appLock,
                    ) {
                        // Decorative motion follows the system animator scale; the
                        // Composables read this local instead of animating unconditionally.
                        val animationsAllowed = app.pocketkoan.ui.animationsEnabled(this@MainActivity)
                        androidx.compose.runtime.CompositionLocalProvider(
                            app.pocketkoan.ui.LocalAnimationsEnabled provides animationsAllowed,
                        ) {
                            AppNav(
                                container = container,
                                hasKey = hasKey,
                                pendingShare = pendingShare,
                                createChatOnOpen = deserveNewChat,
                                onSharedConsumed = { pendingShare = null },
                                onNewChatConsumed = { deserveNewChat = false },
                            )
                        }
                    }
                }
            }
        }
    }

    private fun applyHideInRecents(enabled: Boolean) {
        if (enabled) {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    /** The activity is singleTask, so a second share arrives here, not in onCreate. */
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        when {
            // The widget opens the app; the chat is created from the composition, not in
            // the receiver, which cannot start an activity from the background.
            intent.action == app.pocketkoan.widget.NewChatWidget.ACTION_NEW_CHAT -> {
                deserveNewChat = true
            }
            else -> pendingShare = ShareIntentReader.read(intent) ?: pendingShare
        }
    }
}
