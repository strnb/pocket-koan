"""Sandboxed runner for model-generated Python.

Chaquopy executes this in the app process, so this is **not** a security boundary.
It is defence in depth: it captures output, enforces a deadline and memory ceiling,
keeps relative writes inside the run folder, and blocks the common ways of starting
network or shell access. A determined payload can still reach the JVM through
Chaquopy; see docs/security-plan.md.
"""

import io
import json
import os
import sys
import time
import traceback

MAX_OUTPUT = 32_000

# Soft ceiling for the whole app process. Peak RSS is only readable, not settable, so this
# aborts a runaway allocation instead of letting the system kill the app mid-chat.
MAX_RSS_KB = 900 * 1024

# Modules that give a way out. subprocess is not blocked at import time because SymPy
# imports it; its functions are disabled instead (see _install_guards).
BLOCKED_MODULES = (
    "socket",
    "ssl",
    "http",
    "urllib.request",
    "urllib.error",
    "ftplib",
    "smtplib",
    "telnetlib",
    "multiprocessing",
    "java",
)


class _Timeout(Exception):
    pass


def _peak_memory_exceeded():
    try:
        import resource

        # ru_maxrss is kilobytes on Linux and Android.
        return resource.getrusage(resource.RUSAGE_SELF).ru_maxrss > MAX_RSS_KB
    except Exception:
        return False


class _ImportBlocker:
    """Import hook: refuses the modules named in BLOCKED_MODULES.

    Replacing functions on already-imported modules is unreliable (ssl keeps a reference
    to the real socket class). An import hook sees every future import.
    """

    def find_module(self, name, path=None):
        return self if self._blocked(name) else None

    def find_spec(self, name, path=None, target=None):
        if self._blocked(name):
            raise ImportError("%s is disabled inside run_python" % name)
        return None

    def _blocked(self, name):
        return any(name == module or name.startswith(module + ".") for module in BLOCKED_MODULES)


def _install_guards():
    # Drop whatever was imported before the guard went in, then block future imports.
    for name in list(sys.modules):
        if any(name == m or name.startswith(m + ".") for m in BLOCKED_MODULES):
            sys.modules.pop(name, None)
    if not any(isinstance(finder, _ImportBlocker) for finder in sys.meta_path):
        sys.meta_path.insert(0, _ImportBlocker())

    # Belt and braces: the shell helpers live in os and may already be bound.
    def _denied(*args, **kwargs):
        raise OSError("process execution is disabled inside run_python")

    for name in ("system", "popen", "spawnv", "spawnve", "spawnl", "spawnle",
                 "execv", "execve", "execvp", "execvpe", "execl", "execle"):
        if hasattr(os, name):
            setattr(os, name, _denied)

    # SymPy imports subprocess at module load, so blocking the import breaks the math
    # stack. Disable the entry points instead: the module is allowed, launching is not.
    try:
        import subprocess

        for name in ("Popen", "run", "call", "check_call", "check_output",
                     "getoutput", "getstatusoutput"):
            if hasattr(subprocess, name):
                setattr(subprocess, name, _denied)
    except Exception:
        pass


def _make_tracer(deadline):
    """Cooperative watchdog: checks the clock every few hundred line events."""
    counter = [0]

    def tracer(frame, event, arg):
        if event == "line":
            counter[0] += 1
            if counter[0] >= 200:
                counter[0] = 0
                if time.monotonic() > deadline:
                    raise _Timeout("execution exceeded the time limit")
                if _peak_memory_exceeded():
                    raise MemoryError("run_python exceeded the memory limit")
        return tracer

    return tracer


def _clip(text):
    if len(text) <= MAX_OUTPUT:
        return text
    head = MAX_OUTPUT // 2
    tail = MAX_OUTPUT - head
    omitted = len(text) - MAX_OUTPUT
    return text[:head] + "\n... [%d characters omitted] ...\n" % omitted + text[-tail:]


def run(code, workdir, timeout_s):
    """Executes `code` and returns a JSON string: ok, output, duration_ms."""
    started = time.monotonic()
    deadline = started + float(timeout_s)
    before_modules = set(sys.modules)

    workdir = os.path.abspath(workdir)
    os.makedirs(workdir, exist_ok=True)

    stdout, stderr = sys.stdout, sys.stderr
    capture_out, capture_err = io.StringIO(), io.StringIO()
    previous_home = os.environ.get("HOME")
    previous_cwd = os.getcwd()

    error = None
    try:
        _install_guards()
        os.environ["HOME"] = workdir
        os.chdir(workdir)
        sys.stdout = capture_out
        sys.stderr = capture_err
        sys.settrace(_make_tracer(deadline))

        namespace = {"__name__": "__main__", "__file__": "<run_python>"}
        try:
            exec(compile(code, "<run_python>", "exec"), namespace)
        except _Timeout as timeout:
            error = "TimeoutError: %s" % timeout
        except BaseException:
            error = traceback.format_exc()
        finally:
            sys.settrace(None)
    finally:
        sys.stdout, sys.stderr = stdout, stderr
        os.chdir(previous_cwd)
        if previous_home is None:
            os.environ.pop("HOME", None)
        else:
            os.environ["HOME"] = previous_home

    out = capture_out.getvalue()
    err = capture_err.getvalue()
    pieces = []
    if out:
        pieces.append(out.rstrip())
    if err:
        pieces.append("[stderr]\n" + err.rstrip())
    if error:
        pieces.append("[error]\n" + error.rstrip())

    return json.dumps(
        {
            "ok": error is None,
            "output": _clip("\n".join(pieces)),
            "duration_ms": int((time.monotonic() - started) * 1000),
        }
    )
