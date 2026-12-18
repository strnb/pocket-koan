package app.pocketkoan.tools

import android.content.Context
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

data class PythonResult(
    val ok: Boolean,
    val output: String,
    val durationMs: Long,
    val session: String = "",
)

/** One printed line from a running Python tool, tagged with the caller's folder. */
data class PythonProgress(val scope: String, val line: String)

/**
 * Executes model-generated Python. Implemented by Chaquopy on device.
 *
 * The interpreter namespace is persistent per `session`, so variables and imports survive
 * between calls. The Python runner enforces its own wall-clock and memory limits; [run]
 * adds a JVM-level timeout as a backstop.
 */
interface PythonExecutor {
    /**
     * Runs [code] and returns its captured output.
     *
     * @param workdir Scratch folder for the run; it also becomes `HOME`.
     * @param timeoutSeconds Wall-clock limit in seconds, clamped to 1..300.
     * @param cwd Folder to execute in. The scratch folder is used when null or missing.
     * @param session Namespace name reused between calls; `"new"` starts a fresh namespace.
     * @param onProgress Called with the newest printed line while the run is executing.
     */
    suspend fun run(
        code: String,
        workdir: File,
        timeoutSeconds: Int,
        cwd: File? = null,
        session: String = "default",
        onProgress: (String) -> Unit = {},
    ): PythonResult

    /**
     * Names of the standard modules that import successfully in the bundled interpreter.
     * The result is cached after the first call and is empty when Python cannot be started.
     */
    suspend fun availableModules(): List<String>

    companion object {
        private val _progress = MutableSharedFlow<PythonProgress>(
            extraBufferCapacity = 16,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )

        /**
         * Process-wide stream of Python output. ToolRegistry cannot take a callback, so
         * the executor publishes here and AgentLoop collects it while `run_python` runs.
         */
        val progress: SharedFlow<PythonProgress> = _progress

        internal fun publishProgress(scope: String, line: String) {
            _progress.tryEmit(PythonProgress(scope, line))
        }
    }
}

class ChaquopyExecutor(private val context: Context) : PythonExecutor {

    private val lock = Any()
    private val modulesLock = Any()

    @Volatile
    private var cachedModules: List<String>? = null

    override suspend fun run(
        code: String,
        workdir: File,
        timeoutSeconds: Int,
        cwd: File?,
        session: String,
        onProgress: (String) -> Unit,
    ): PythonResult = withContext(Dispatchers.IO) {
        val seconds = timeoutSeconds.coerceIn(1, 300)
        // Python rewrites this file at least every 500 ms; the poller below reads it.
        // It lives in cacheDir, not workdir, so ToolRegistry does not report it as a
        // file the model created.
        val progressFile = runCatching {
            File.createTempFile("koan-progress", ".txt", context.cacheDir)
        }.getOrNull()
        // The JVM timeout is a backstop: the Python watchdog handles normal cases.
        try {
            withTimeout((seconds + 20) * 1000L) {
                startOnce()
                val scope = cwd?.absolutePath ?: workdir.absolutePath
                val raw = coroutineScope {
                    // The Chaquopy call is blocking native work, so coroutine cancellation
                    // alone never reaches it: Python kept burning CPU for up to five minutes
                    // after Stop. A watcher coroutine is cancelled at once with the scope;
                    // its finally asks the Python worker thread to stop via an async
                    // exception, so the run returns early instead of running to its limit.
                    val token = java.util.UUID.randomUUID().toString()
                    val finished = java.util.concurrent.atomic.AtomicBoolean(false)
                    val watcher = launch {
                        try {
                            kotlinx.coroutines.awaitCancellation()
                        } finally {
                            if (!finished.get()) {
                                runCatching {
                                    Python.getInstance()
                                        .getModule("koan_runner")
                                        .callAttr("cancel", token)
                                }
                            }
                        }
                    }
                    try {
                        val call = async(Dispatchers.IO) {
                            Python.getInstance()
                                .getModule("koan_runner")
                                .callAttr(
                                    "run",
                                    code,
                                    workdir.absolutePath,
                                    seconds.toDouble(),
                                    cwd?.absolutePath ?: "",
                                    session,
                                    progressFile?.absolutePath ?: "",
                                    token,
                                )
                                .toString()
                        }
                        var last = ""
                        while (!call.isCompleted) {
                            delay(PROGRESS_POLL_MS)
                            val line = newestLine(progressFile) ?: continue
                            if (line == last) continue
                            last = line
                            onProgress(line)
                            PythonExecutor.publishProgress(scope, line)
                        }
                        // Catch a line printed just before the process ended.
                        newestLine(progressFile)?.takeIf { it != last }?.let { line ->
                            onProgress(line)
                            PythonExecutor.publishProgress(scope, line)
                        }
                        call.await().also { finished.set(true) }
                    } finally {
                        watcher.cancel()
                    }
                }
                parse(raw, session)
            }
        } finally {
            progressFile?.delete()
        }
    }

    /** Newest non-blank line in the progress dump, or null before the first write. */
    private fun newestLine(file: File?): String? = runCatching {
        file?.takeIf { it.exists() }?.readText()
            ?.lineSequence()
            ?.map { it.trim() }
            ?.lastOrNull { it.isNotEmpty() }
    }.getOrNull()

    override suspend fun availableModules(): List<String> = withContext(Dispatchers.IO) {
        cachedModules ?: synchronized(modulesLock) {
            cachedModules ?: loadModules().also { cachedModules = it }
        }
    }

    private fun loadModules(): List<String> = runCatching {
        startOnce()
        Python.getInstance()
            .getModule("koan_runner")
            .callAttr("available_modules")
            .asList()
            .map { it.toString() }
    }.getOrDefault(emptyList())

    private fun parse(raw: String, fallbackSession: String): PythonResult {
        val obj = runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
            ?: return PythonResult(false, raw.take(2_000), 0, fallbackSession)
        return PythonResult(
            ok = (obj["ok"] as? JsonPrimitive)?.booleanOrNull ?: false,
            output = (obj["output"] as? JsonPrimitive)?.contentOrNull ?: "",
            durationMs = (obj["duration_ms"] as? JsonPrimitive)?.longOrNull ?: 0,
            session = (obj["session"] as? JsonPrimitive)?.contentOrNull ?: fallbackSession,
        )
    }

    private fun startOnce() {
        if (Python.isStarted()) return
        synchronized(lock) {
            if (!Python.isStarted()) Python.start(AndroidPlatform(context))
        }
    }

    private companion object {
        const val PROGRESS_POLL_MS = 500L
    }
}
