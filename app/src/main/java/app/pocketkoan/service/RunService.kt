package app.pocketkoan.service

import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.IBinder
import android.os.Process
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import app.pocketkoan.PocketKoanApp
import app.pocketkoan.R
import app.pocketkoan.agent.RunState
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** m:ss under an hour, h:mm:ss past it. */
internal fun notificationClock(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0)
    val hours = safe / 3600
    val minutes = (safe % 3600) / 60
    val rest = safe % 60
    return if (hours > 0) {
        String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, rest)
    } else {
        String.format(Locale.ROOT, "%d:%02d", minutes, rest)
    }
}

/**
 * Testable half of the title: [format] is the localized `notif_running` string, so the
 * plain-JVM test can assert the "label · 0:42" shape without Android resources.
 */
internal fun formatRunningTitle(
    label: String,
    elapsedSeconds: Long,
    format: (String, String) -> String,
): String = format(label, notificationClock(elapsedSeconds))

/**
 * Keeps the process alive while an agent turn runs, so switching screens, locking the
 * phone, or leaving the app does not kill the request.
 *
 * It shows one quiet notification and stops as soon as the last run finishes.
 *
 * Several chats can run at once: each tracked session keeps its own start time and state
 * collector, so a chat that finishes after 30 seconds gets its completion notification
 * even while another chat keeps running. The single ongoing notification shows the most
 * recently started running chat.
 */
class RunService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Every chat with a run started in this service, so Stop can end all of them. */
    private val tracked = LinkedHashSet<String>()
    private val trackedJobs = mutableMapOf<String, Job>()
    private val latest = mutableMapOf<String, RunState>()
    private val startedAt = mutableMapOf<String, Long>()
    private var tickerJob: Job? = null
    private var shownText = ""
    private var lastPostAt = 0L
    /** Sessions whose finish broadcast was already handled, so a repeat cannot double-stop. */
    private val finishedSessions = LinkedHashSet<String>()

    /** Bumped on every start, so a finish handler cannot stop a run that replaced it. */
    private var generation = 0

    private val commands = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                ACTION_STOP -> {
                    val target = intent.getStringExtra(EXTRA_SESSION_ID)
                    if (target != null) stopRun(target) else stopAll()
                }
                ACTION_FINISH -> finish(intent.getStringExtra(EXTRA_SESSION_ID))
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createChannel()
        ContextCompat.registerReceiver(
            this,
            commands,
            IntentFilter().apply {
                addAction(ACTION_STOP)
                addAction(ACTION_FINISH)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            val target = intent.getStringExtra(EXTRA_SESSION_ID)
            if (target != null) stopRun(target) else stopAll()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_FINISH) {
            finish(intent.getStringExtra(EXTRA_SESSION_ID))
            return START_NOT_STICKY
        }

        val session = intent?.getStringExtra(EXTRA_SESSION_ID)
        if (session != null) {
            tracked += session
            finishedSessions -= session
        }
        generation++
        // A blocked POST_NOTIFICATIONS permission makes Android 13+ throw here on some
        // devices. Leaving the service alive without becoming foreground trips the system's
        // five-second rule and kills the app, so a failed start stops the service instead.
        val started = runCatching {
            startForeground(NOTIFICATION_ID, buildNotification(intent?.getStringExtra(EXTRA_TEXT)))
        }.isSuccess
        if (!started) {
            stopSelf()
            return START_NOT_STICKY
        }
        shownText = ""
        lastPostAt = SystemClock.elapsedRealtime()
        if (session != null) {
            val state = runs()?.state(session)?.value
            startedAt[session] = state?.startedAt?.takeIf { it > 0 } ?: System.currentTimeMillis()
            track(session)
        }
        ensureTicker()
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun runs(): app.pocketkoan.agent.AgentRuns? =
        (application as? PocketKoanApp)?.container?.runs

    /** Follows one chat's run state; each chat has its own collector so runs do not cancel each other. */
    private fun track(session: String) {
        if (trackedJobs[session]?.isActive == true) return
        val states = runs() ?: return
        trackedJobs[session] = scope.launch {
            states.state(session).collect { state ->
                latest[session] = state
                if (state.running && state.startedAt > 0) startedAt[session] = state.startedAt
            }
        }
    }

    /** One ticker posts the newest running chat at most every five seconds. */
    private fun ensureTicker() {
        if (tickerJob?.isActive == true) return
        tickerJob = scope.launch {
            while (isActive) {
                delay(TICK_MS)
                val active = tracked.lastOrNull { latest[it]?.running == true } ?: continue
                val state = latest[active] ?: continue
                val content = contentFor(active, state)
                if (content.text == shownText) continue
                if (SystemClock.elapsedRealtime() - lastPostAt < UPDATE_MS) continue
                post(content)
            }
        }
    }

    /**
     * Notifications can be read from the shade without unlocking the phone. While the app
     * lock is on they must not carry chat content: Python output, tool names or an answer
     * preview. Progress and completion fall back to generic text and a secret visibility.
     */
    private fun privateNotifications(): Boolean =
        (application as? PocketKoanApp)?.container?.settings?.appLock == true

    private fun contentFor(session: String, state: RunState): NotificationContent {
        if (privateNotifications()) {
            return NotificationContent(
                title = getString(R.string.app_name),
                body = getString(R.string.chat_thinking),
            )
        }
        val anchor = startedAt[session]?.takeIf { it > 0 } ?: state.startedAt
        val elapsed = if (anchor > 0) {
            (System.currentTimeMillis() - anchor).coerceAtLeast(0) / 1000
        } else {
            0
        }
        val label = state.stepLabel
        val title = when {
            label != null -> formatRunningTitle(label, elapsed) { name, clock ->
                getString(R.string.notif_running, name, clock)
            }
            state.step > 0 -> getString(R.string.notif_step, state.step)
            else -> getString(R.string.chat_thinking)
        }
        // The last meaningful line: a Python print, or the tool that is running now.
        val body = state.progressLine?.takeIf { it.isNotBlank() }
            ?: label
            ?: getString(R.string.chat_thinking)
        return NotificationContent(title, body)
    }

    private fun post(content: NotificationContent) {
        runCatching {
            getSystemService(NotificationManager::class.java)
                ?.notify(NOTIFICATION_ID, buildNotification(content.body, content.title))
        }
        shownText = content.text
        lastPostAt = SystemClock.elapsedRealtime()
    }

    private fun stopRun(session: String?) {
        if (session != null) runs()?.stop(session)
    }

    /**
     * The notification has one Stop button, so it must stop every run: with two chats
     * running, stopping only the newest left the other one burning tokens invisibly.
     */
    private fun stopAll() {
        val states = runs() ?: return
        tracked.forEach { id ->
            if (states.state(id).value.running) states.stop(id)
        }
    }

    /**
     * One finished chat. Posts its completion notification when the user cannot see the
     * answer, then drops that session from tracking. The service stays up while any other
     * tracked chat is still running and stops itself once none is left.
     */
    private fun finish(session: String?) {
        // Guard per session: a global latch blocked the second of two concurrent runs and
        // then kept the foreground service alive forever.
        if (session != null && !finishedSessions.add(session)) return
        val startedGeneration = generation
        val container = (application as? PocketKoanApp)?.container
        val started = session?.let { startedAt[it] } ?: 0L
        scope.launch {
            val state = session?.let { runs()?.state(it)?.value }
            val elapsedMs = if (started > 0) System.currentTimeMillis() - started else 0L
            if (
                session != null &&
                container != null &&
                state?.stoppedByUser != true &&
                !appInForeground() &&
                !privateNotifications() &&
                elapsedMs > DONE_MIN_MS
            ) {
                val answer = withContext(Dispatchers.IO) {
                    container.sessions.history(session)
                        .lastOrNull { it.role == "assistant" && it.content.isNotBlank() }
                        ?.content
                }?.lineSequence()
                    ?.map { it.trim() }
                    ?.firstOrNull { it.isNotEmpty() }
                    ?.take(DONE_TEXT_CHARS)
                if (!answer.isNullOrBlank()) {
                    runCatching {
                        getSystemService(NotificationManager::class.java)?.notify(
                            DONE_NOTIFICATION_ID,
                            buildNotification(
                                text = getString(R.string.notif_done_text, answer),
                                title = getString(R.string.notif_done_title),
                                ongoing = false,
                            ),
                        )
                    }
                }
            }
            // A new start bumps the generation; leave the service to it.
            if (startedGeneration != generation) return@launch
            if (session != null) {
                trackedJobs.remove(session)?.cancel()
                latest.remove(session)
                startedAt.remove(session)
                tracked.remove(session)
            }
            if (tracked.any { runs()?.state(it)?.value?.running == true }) return@launch
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    /** True when this process is the one the user is looking at. */
    private fun appInForeground(): Boolean {
        val manager = getSystemService(ActivityManager::class.java) ?: return true
        val process = manager.runningAppProcesses
            ?.firstOrNull { it.pid == Process.myPid() }
            ?: return true
        return process.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }

    private fun buildNotification(text: String? = null, title: String? = null, ongoing: Boolean = true): Notification {
        // Tapping the notification returns to the app instead of doing nothing.
        val open = packageManager.getLaunchIntentForPackage(packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val content = open?.let {
            PendingIntent.getActivity(
                this,
                0,
                it,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }
        val private = privateNotifications()
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(if (private) getString(R.string.app_name) else title ?: getString(R.string.app_name))
            .setContentText(
                if (private) getString(R.string.chat_thinking) else text ?: getString(R.string.chat_thinking),
            )
            .setOngoing(ongoing)
            .setAutoCancel(!ongoing)
            .setSilent(true)
            .setVisibility(
                if (private) {
                    NotificationCompat.VISIBILITY_SECRET
                } else {
                    NotificationCompat.VISIBILITY_PRIVATE
                },
            )
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(content)
            .apply {
                if (ongoing) {
                    // No session extra: the action stops every chat that is still running.
                    addAction(0, getString(R.string.notif_stop), stopIntent())
                }
            }
            .build()
    }

    private fun stopIntent(): PendingIntent = PendingIntent.getBroadcast(
        this,
        0,
        Intent(ACTION_STOP).setPackage(packageName),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                getString(R.string.run_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.run_channel_description)
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            },
        )
    }

    override fun onDestroy() {
        tickerJob?.cancel()
        trackedJobs.values.forEach { it.cancel() }
        scope.cancel()
        runCatching { unregisterReceiver(commands) }
        // Both sets only grow while the service lives; clearing them on the way out keeps a
        // long-lived service from remembering every chat it ever ran.
        tracked.clear()
        trackedJobs.clear()
        latest.clear()
        startedAt.clear()
        finishedSessions.clear()
        super.onDestroy()
    }

    private data class NotificationContent(val title: String, val body: String) {
        /** One string for change detection, so a new title or body both count. */
        val text: String get() = "$title\u0000$body"
    }

    companion object {
        private const val CHANNEL_ID = "agent_runs"
        private const val NOTIFICATION_ID = 1
        private const val DONE_NOTIFICATION_ID = 2
        private const val EXTRA_TEXT = "text"
        private const val EXTRA_SESSION_ID = "session_id"
        private const val ACTION_STOP = "app.pocketkoan.action.STOP_RUN"
        private const val ACTION_FINISH = "app.pocketkoan.action.FINISH_RUN"

        private const val TICK_MS = 1_000L
        private const val UPDATE_MS = 5_000L
        private const val DONE_MIN_MS = 30_000L
        private const val DONE_TEXT_CHARS = 120

        fun start(context: Context, text: String, sessionId: String) {
            val intent = Intent(context, RunService::class.java)
                .putExtra(EXTRA_TEXT, text)
                .putExtra(EXTRA_SESSION_ID, sessionId)
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }

        /**
         * Asks the service to finish one session: it decides whether a completion
         * notification is warranted, drops the session and stops itself only when no
         * tracked run is left. A broadcast, not [Context.stopService], so the final state
         * is still readable and the "stop on task" outcome is kept.
         */
        fun stop(context: Context, sessionId: String) {
            runCatching {
                context.sendBroadcast(
                    Intent(ACTION_FINISH)
                        .setPackage(context.packageName)
                        .putExtra(EXTRA_SESSION_ID, sessionId),
                )
            }
        }
    }
}
