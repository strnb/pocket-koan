package app.pocketkoan.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import app.pocketkoan.R

/**
 * One-tap home-screen widget that starts a new chat.
 *
 * The tap opens `MainActivity` directly with [ACTION_NEW_CHAT]. The activity creates the
 * chat itself, because Android 10+ blocks a background activity start from a broadcast
 * receiver: doing the work in the receiver meant the chat was created and nothing opened.
 *
 * MainActivity must handle the action in `onCreate` and `onNewIntent`.
 */
class NewChatWidget : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val views = RemoteViews(context.packageName, R.layout.widget_new_chat)
        val tapIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, app.pocketkoan.MainActivity::class.java)
                .setAction(ACTION_NEW_CHAT)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        views.setOnClickPendingIntent(R.id.widget_root, tapIntent)
        views.setOnClickPendingIntent(R.id.widget_new_chat_button, tapIntent)
        appWidgetManager.updateAppWidget(appWidgetIds, views)
    }

    companion object {
        /** Action handed to MainActivity when the widget is tapped. */
        const val ACTION_NEW_CHAT = "app.pocketkoan.widget.NEW_CHAT"
    }
}
