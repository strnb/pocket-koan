package app.pocketkoan.tools

import android.content.Context
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import java.io.File
import kotlinx.coroutines.Dispatchers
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
     */
    suspend fun run(
        code: String,
        workdir: File,
        timeoutSeconds: Int,
        cwd: File? = null,
        session: String = "default",
    ): PythonResult

    /**
     * Names of the standard modules that import successfully in the bundled interpreter.
     * The result is cached after the first call and is empty when Python cannot be started.
     */
    suspend fun availableModules(): List<String>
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
    ): PythonResult = withContext(Dispatchers.IO) {
        val seconds = timeoutSeconds.coerceIn(1, 300)
        // The JVM timeout is a backstop: the Python watchdog handles normal cases.
        withTimeout((seconds + 20) * 1000L) {
            startOnce()
            val raw = Python.getInstance()
                .getModule("koan_runner")
                .callAttr(
                    "run",
                    code,
                    workdir.absolutePath,
                    seconds.toDouble(),
                    cwd?.absolutePath ?: "",
                    session,
                )
                .toString()
            parse(raw, session)
        }
    }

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
}
