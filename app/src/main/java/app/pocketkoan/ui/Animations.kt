package app.pocketkoan.ui

import android.content.Context
import android.provider.Settings

/**
 * Whether the user turned animations off in the system's accessibility settings.
 *
 * Compose tweens do not read that switch by themselves, so a person who asked the phone to
 * remove animations would still get a slide here. Checked at the moment of the animation,
 * not cached: the setting can change while the app runs.
 */
fun animationsEnabled(context: Context): Boolean = runCatching {
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
}.getOrDefault(true)

/**
 * Whether decorative animations may run: the user's "extra animations" setting and the
 * system animator scale, provided once from the activity. Composables read this instead
 * of animating unconditionally, so turning animations off really removes motion.
 */
val LocalAnimationsEnabled = androidx.compose.runtime.compositionLocalOf { true }
