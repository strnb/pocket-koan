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

data class PythonResult(
    val ok: Boolean,
    val output: String,
    val durationMs: Long,
)

/** Executes model-generated Python. Implemented by Chaquopy on device. */
interface PythonExecutor {
    suspend fun run(code: String, workdir: File, timeoutSeconds: Int): PythonResult
}

class ChaquopyExecutor(private val context: Context) : PythonExecutor {

    private val lock = Any()

    override suspend fun run(code: String, workdir: File, timeoutSeconds: Int): PythonResult =
        withContext(Dispatchers.IO) {
            // The JVM timeout is a backstop: the Python watchdog handles normal cases.
            withTimeout((timeoutSeconds + 15) * 1000L) {
                startOnce()
                val raw = Python.getInstance()
                    .getModule("koan_runner")
                    .callAttr("run", code, workdir.absolutePath, timeoutSeconds.toDouble())
                    .toString()
                parse(raw)
            }
        }

    private fun parse(raw: String): PythonResult {
        val obj = runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
        if (obj == null) return PythonResult(false, raw.take(2_000), 0)
        return PythonResult(
            ok = obj["ok"]?.toString()?.toBooleanStrictOrNull() ?: false,
            output = (obj["output"]?.toString() ?: "").removeSurrounding("\""),
            durationMs = obj["duration_ms"]?.toString()?.toLongOrNull() ?: 0,
        )
    }

    private fun startOnce() {
        if (Python.isStarted()) return
        synchronized(lock) {
            if (!Python.isStarted()) Python.start(AndroidPlatform(context))
        }
    }
}
