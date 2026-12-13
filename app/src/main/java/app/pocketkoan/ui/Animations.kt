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
