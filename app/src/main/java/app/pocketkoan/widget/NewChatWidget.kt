package app.pocketkoan.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import app.pocketkoan.PocketKoanApp
import app.pocketkoan.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * One-tap home-screen widget that starts a new chat.
 *
 * A tap creates a session in the most recently used project (creating a
 * "Pocket Koan" project when none exists) and opens that chat in MainActivity.
 * The new session id travels in [EXTRA_SESSION_ID].
 *
 * The orchestrator must register the provider in `AndroidManifest.xml`:
 *
 * ```xml
 * <receiver
 *     android:name=".widget.NewChatWidget"
 *     android:exported="false">
 *     <intent-filter>
 *         <action android:name="android.appwidget.action.APPWIDGET_UPDATE" />
 *     </intent-filter>
 *     <meta-data
 *         android:name="android.appwidget.provider"
 *         android:resource="@xml/widget_new_chat_info" />
 * </receiver>
 * ```
 *
 * The widget launches `app.pocketkoan.MainActivity`, so that class must stay at
 * that name. MainActivity must read [EXTRA_SESSION_ID] from the launch intent and
 * from `onNewIntent` (the activity is `singleTask`) and open that chat.
 */
class NewChatWidget : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val views = RemoteViews(context.packageName, R.layout.widget_new_chat)
        val tapIntent = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, NewChatWidget::class.java).setAction(ACTION_NEW_CHAT),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        views.setOnClickPendingIntent(R.id.widget_root, tapIntent)
        views.setOnClickPendingIntent(R.id.widget_new_chat_button, tapIntent)
        appWidgetManager.updateAppWidget(appWidgetIds, views)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action != ACTION_NEW_CHAT) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.applicationContext as PocketKoanApp
                val project = app.container.projects.latest()
                    ?: app.container.projects.create("Pocket Koan")
                val session = app.container.sessions.create(project.id)
                // Explicit component instead of Class.forName: no reflection, and the
                // orchestrator only has to keep MainActivity at this class name.
                val launch = Intent(Intent.ACTION_MAIN)
                    .setClassName(context.packageName, "app.pocketkoan.MainActivity")
                    .putExtra(EXTRA_SESSION_ID, session.id)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                context.startActivity(launch)
            } catch (_: Exception) {
                // A widget tap stays silent: no toast, no notification, no crash.
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        /** Broadcast sent by the widget when the card or its button is tapped. */
        const val ACTION_NEW_CHAT = "app.pocketkoan.widget.NEW_CHAT"

        /** Session id handed to MainActivity for the chat to open. */
        const val EXTRA_SESSION_ID = "sessionId"
    }
}
