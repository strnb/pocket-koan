package app.pocketkoan.tools

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Verifies the on-device Python stack: sympy is installed, output is captured,
 * the timeout stops a runaway loop, and the network is blocked.
 */
@RunWith(AndroidJUnit4::class)
class PythonExecutorTest {

    private val executor = ChaquopyExecutor(ApplicationProvider.getApplicationContext())

    private fun workdir(): File = File(
        ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir,
        "python-test-${System.nanoTime()}",
    ).apply { mkdirs() }

    @Test
    fun solvesADifferentialEquationWithSympy() = runBlocking {
        val result = executor.run(
            code = """
                import sympy as sp
                x = sp.symbols('x')
                y = sp.Function('y')
                solution = sp.dsolve(y(x).diff(x, 2) + 2*y(x).diff(x) + y(x), y(x))
                print(sp.simplify(solution))
            """.trimIndent(),
            workdir = workdir(),
            timeoutSeconds = 60,
        )

        assertThat(result.ok).isTrue()
        assertThat(result.output).contains("exp(-x)")
        assertThat(result.output).contains("C1")
    }

    @Test
    fun printsAndCapturesStandardOutput() = runBlocking {
        val result = executor.run("print(2 ** 256 % 1_000_000_007)", workdir(), 30)

        assertThat(result.ok).isTrue()
        assertThat(result.output.trim()).isEqualTo("792845266")
    }

    @Test
    fun reportsAnExceptionWithTraceback() = runBlocking {
        val result = executor.run("1/0", workdir(), 30)

        assertThat(result.ok).isFalse()
        assertThat(result.output).contains("ZeroDivisionError")
    }

    @Test
    fun stopsAnEndlessLoop() = runBlocking {
        val started = System.currentTimeMillis()
        val result = executor.run(
            "while True:\n    pass",
            workdir(),
            2,
        )
        val elapsed = System.currentTimeMillis() - started

        assertThat(result.ok).isFalse()
        assertThat(result.output).contains("TimeoutError")
        assertThat(elapsed).isLessThan(20_000)
    }

    @Test
    fun blocksNetworkImports() = runBlocking {
        val result = executor.run(
            "import socket\nsocket.create_connection(('example.com', 80), timeout=1)",
            workdir(),
            20,
        )

        assertThat(result.ok).isFalse()
        assertThat(result.output).contains("socket is disabled")
    }

    @Test
    fun blocksSubprocess() = runBlocking {
        val result = executor.run(
            "import subprocess\nsubprocess.run(['ls'])",
            workdir(),
            20,
        )

        assertThat(result.ok).isFalse()
        assertThat(result.output).contains("process execution is disabled")
    }

    @Test
    fun blocksShellEscapesThroughOs() = runBlocking {
        val result = executor.run("import os\nos.system('echo hi')", workdir(), 20)

        assertThat(result.ok).isFalse()
        assertThat(result.output).contains("process execution is disabled")
    }

    @Test
    fun keepsMathAndIoWorking() = runBlocking {
        val result = executor.run(
            "import math, json\nprint(json.dumps({'v': round(math.pi, 3)}))",
            workdir(),
            20,
        )

        assertThat(result.ok).isTrue()
        assertThat(result.output).contains("3.142")
    }

    @Test
    fun keepsRelativeWritesInsideTheWorkFolder() = runBlocking {
        val workdir = workdir()

        val result = executor.run(
            "open('note.txt', 'w').write('hello')",
            workdir,
            20,
        )

        assertThat(result.ok).isTrue()
        assertThat(File(workdir, "note.txt").readText()).isEqualTo("hello")
    }
}
