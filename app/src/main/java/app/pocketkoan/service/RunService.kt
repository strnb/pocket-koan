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
 * True only for the run the service is tracking right now. A late FINISH for an older
 * run in the same chat carries an older token and must not stop the newer run.
 */
internal fun serviceLeaseMatches(
    currentSession: String?,
    currentToken: Long,
    session: String?,
    token: Long,
): Boolean = session != null && session == currentSession && token == currentToken

/** True while a finish handler still belongs to the run generation that started it. */
internal fun finishGenerationIsCurrent(finishGeneration: Int, generation: Int): Boolean =
    finishGeneration == generation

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
 * Keeps the process alive while the one active agent run works, so switching screens,
 * locking the phone, or leaving the app does not kill the request.
 *
 * The app runs one turn at a time; messages sent meanwhile wait in their chat's queue.
 * RunService therefore follows exactly one session: a new START intent replaces the
 * tracked session (the queued next turn), and FINISH is only sent for the session when
 * nothing follows it. That removes the race where finishing one chat could stop the
 * foreground service under the next queued chat.
 *
 * It shows one quiet notification and stops as soon as the run finishes and no next turn
 * has started. A completion notification appears only for a successful run that took
 * longer than [DONE_MIN_MS] while the app was in the background, and it quotes only text
 * produced by that run.
 */
class RunService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** The single session this service currently follows, and the run it belongs to. */
    private var currentSession: String? = null
    private var currentToken = 0L
    private var trackedJob: Job? = null
    private var latest: RunState? = null
    private var startedAt = 0L
    private var tickerJob: Job? = null
    private var shownText = ""
    private var lastPostAt = 0L

    /** Bumped on every START, so a finish handler cannot stop a run that replaced it. */
    private var generation = 0

    private val commands = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                ACTION_STOP -> stopCurrent()
                ACTION_FINISH -> finish(
                    intent.getStringExtra(EXTRA_SESSION_ID),
                    intent.getLongExtra(EXTRA_RUN_TOKEN, 0L),
                )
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
        // STOP and FINISH travel as broadcasts; this method only starts a tracked run.
        val session = intent?.getStringExtra(EXTRA_SESSION_ID)
        if (session == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        // A blocked POST_NOTIFICATIONS permission makes Android 13+ throw here on some
        // devices. Leaving the service alive without becoming foreground trips the system's
        // five-second rule and kills the app, so a failed start stops the service instead.
        val started = runCatching {
            startForeground(NOTIFICATION_ID, buildNotification(intent.getStringExtra(EXTRA_TEXT)))
        }.isSuccess
        if (!started) {
            stopSelf()
            return START_NOT_STICKY
        }
        generation++
        currentSession = session
        currentToken = intent.getLongExtra(EXTRA_RUN_TOKEN, 0L)
        shownText = ""
        lastPostAt = SystemClock.elapsedRealtime()
        val state = runs()?.state(session)?.value
        latest = state
        startedAt = state?.startedAt?.takeIf { it > 0 } ?: System.currentTimeMillis()
        track(session)
        ensureTicker()
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun runs(): app.pocketkoan.agent.AgentRuns? =
        (application as? PocketKoanApp)?.container?.runs

    /** Follows the current run's state; a new run cancels the previous collector. */
    private fun track(session: String) {
        trackedJob?.cancel()
        val states = runs() ?: return
        trackedJob = scope.launch {
            states.state(session).collect { state ->
                if (currentSession != session) return@collect
                latest = state
                if (state.running && state.startedAt > 0) startedAt = state.startedAt
            }
        }
    }

    /** Posts the running chat's progress at most every five seconds when the title changed. */
    private fun ensureTicker() {
        if (tickerJob?.isActive == true) return
        tickerJob = scope.launch {
            while (isActive) {
                delay(TICK_MS)
                val state = latest ?: continue
                if (!state.running) continue
                val content = contentFor(state)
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

    private fun contentFor(state: RunState): NotificationContent {
        if (privateNotifications()) {
            return NotificationContent(
                title = getString(R.string.app_name),
                body = getString(R.string.chat_thinking),
            )
        }
        val elapsed = if (startedAt > 0) {
            (System.currentTimeMillis() - startedAt).coerceAtLeast(0) / 1000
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

    /** The notification has one Stop button and there is only one run: stop it. */
    private fun stopCurrent() {
        val session = currentSession ?: return
        runs()?.stop(session)
    }

    /**
     * The active run ended and no queued turn follows. Posts the completion notification
     * when the user cannot see the answer, then drops the notification and stops.
     */
    private fun finish(session: String?, token: Long) {
        // A late FINISH for a replaced run must not touch the one now tracked. Session
        // alone is not enough: the next queued run may be in the same chat.
        if (session == null || !serviceLeaseMatches(currentSession, currentToken, session, token)) return
        val finishGeneration = generation
        val container = (application as? PocketKoanApp)?.container
        val started = startedAt
        val state = latest ?: runs()?.state(session)?.value
        scope.launch {
            val elapsedMs = if (started > 0) System.currentTimeMillis() - started else 0L
            val succeeded = state != null && state.error == null && state.stoppedByUser != true
            if (finishGenerationIsCurrent(finishGeneration, generation) && container != null &&
                succeeded && !appInForeground() && elapsedMs > DONE_MIN_MS
            ) {
                // Only an answer produced by this run counts. Earlier the last assistant
                // row of the whole chat was used, so a failed run could announce an old
                // answer as the fresh result.
                val answer = withContext(Dispatchers.IO) {
                    container.sessions.history(session)
                        .lastOrNull { it.role == "assistant" && it.content.isNotBlank() && it.createdAt >= started }
                        ?.content
                }?.lineSequence()
                    ?.map { it.trim() }
                    ?.firstOrNull { it.isNotEmpty() }
                    ?.take(DONE_TEXT_CHARS)
                if (!answer.isNullOrBlank() || privateNotifications()) {
                    runCatching {
                        getSystemService(NotificationManager::class.java)?.notify(
                            DONE_NOTIFICATION_ID,
                            buildNotification(
                                text = answer?.let { getString(R.string.notif_done_text, it) },
                                title = getString(R.string.notif_done_title),
                                ongoing = false,
                            ),
                        )
                    }
                }
            }
            // A newer run arrived while the answer text was being read: leave it in charge.
            if (!finishGenerationIsCurrent(finishGeneration, generation)) return@launch
            trackedJob?.cancel()
            trackedJob = null
            currentSession = null
            latest = null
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
        val shownTitle = if (private) getString(R.string.app_name) else title ?: getString(R.string.app_name)
        val shownText = if (private) {
            // Generic wording in both states: no tool output, no answer preview.
            getString(if (ongoing) R.string.chat_thinking else R.string.notif_done_generic)
        } else {
            text ?: getString(R.string.chat_thinking)
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(shownTitle)
            .setContentText(shownText)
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
        trackedJob?.cancel()
        scope.cancel()
        runCatching { unregisterReceiver(commands) }
        currentSession = null
        currentToken = 0L
        latest = null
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
        private const val EXTRA_RUN_TOKEN = "run_token"
        private const val ACTION_STOP = "app.pocketkoan.action.STOP_RUN"
        private const val ACTION_FINISH = "app.pocketkoan.action.FINISH_RUN"

        private const val TICK_MS = 1_000L
        private const val UPDATE_MS = 5_000L
        private const val DONE_MIN_MS = 30_000L
        private const val DONE_TEXT_CHARS = 120

        /** Starts (or hands over to) the foreground service for the newly started run. */
        fun start(context: Context, text: String, sessionId: String, runToken: Long) {
            val intent = Intent(context, RunService::class.java)
                .putExtra(EXTRA_TEXT, text)
                .putExtra(EXTRA_SESSION_ID, sessionId)
                .putExtra(EXTRA_RUN_TOKEN, runToken)
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }

        /**
         * Tells the service the tracked run is over and nothing follows it. Sent only when
         * no queued turn started, so a FINISH cannot race with a new run's START. The
         * service decides whether a completion notification is warranted and stops itself.
         */
        fun stop(context: Context, sessionId: String, runToken: Long) {
            runCatching {
                context.sendBroadcast(
                    Intent(ACTION_FINISH)
                        .setPackage(context.packageName)
                        .putExtra(EXTRA_SESSION_ID, sessionId)
                        .putExtra(EXTRA_RUN_TOKEN, runToken),
                )
            }
        }
    }
}
