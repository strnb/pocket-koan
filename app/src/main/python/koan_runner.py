"""Sandboxed runner for model-generated Python.

Chaquopy executes this in the app process, so this is **not** a security boundary.
It is defence in depth: it captures output, enforces a deadline and memory ceiling,
keeps relative writes inside the chosen working folder, and blocks the common ways
of starting network or shell access. A determined payload can still reach the JVM
through Chaquopy; see docs/security-plan.md.

The interpreter namespace is persistent per session. The deadline is enforced twice:
a cooperative ``sys.settrace`` hook for Python bytecode, and a watchdog thread that
raises ``TimeoutError`` asynchronously in the executing thread. The async exception
cannot interrupt a C call that never checks pending exceptions (``time.sleep``, one
huge ``pow``), so the caller stops waiting after a short grace period and reports a
timeout while the daemon thread finishes on its own.
"""

import ctypes
import io
import json
import os
import sys
import threading
import time
import traceback

MAX_OUTPUT = 32_000
HEAD_OUTPUT = 8_000
OUTPUT_FILE = "output.txt"

# Live progress for the chat notification: stdout/stderr lines are mirrored here.
PROGRESS_MAX_BYTES = 8 * 1024
PROGRESS_INTERVAL_S = 0.5

# Soft ceiling for the whole app process. Peak RSS is only readable, not settable, so this
# aborts a runaway allocation instead of letting the system kill the app mid-chat.
MAX_RSS_KB = 900 * 1024

DEFAULT_TIMEOUT_S = 60.0
MAX_TIMEOUT_S = 300.0

# How long to wait past the deadline for the async exception to land before returning.
# A C call such as time.sleep cannot be interrupted, so waiting forever would defeat the
# timeout. The abandoned daemon thread raises TimeoutError when the call finally returns.
ASYNC_GRACE_S = 0.5

TIMEOUT_MESSAGE = "TimeoutError: execution exceeded the time limit"

# Modules that give a way out. subprocess is not blocked at import time because SymPy
# imports it; its functions are disabled instead (see _install_guards). numpy is allowed.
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

MODULE_CANDIDATES = (
    "numpy",
    "sympy",
    "mpmath",
    "sqlite3",
    "zlib",
    "hashlib",
    "ctypes",
    "tomllib",
    "json",
    "csv",
    "statistics",
    "fractions",
    "decimal",
    "itertools",
    "collections",
    "random",
    "re",
    "datetime",
)

_SESSIONS = {}
_AVAILABLE_MODULES = None
_LOCK = threading.Lock()
_MODULES_LOCK = threading.Lock()
# Cancellation: the UI thread signals the current run and injects an exception into its
# worker. The event is what actually wakes a sleeping or looping run promptly.
_STATE_LOCK = threading.Lock()
_RUNNING = {}
_CANCELLED = set()
_CANCEL_EVENT = threading.Event()
_REAL_SLEEP = time.sleep
CANCELLED_MESSAGE = "CancelledError: stopped by the user"


class _Cancelled(BaseException):
    """User-requested stop; BaseException so ``except Exception`` cannot swallow it."""


class _Timeout(BaseException):
    """Cooperative timeout; BaseException so user ``except Exception`` cannot eat it."""


class _ProgressSink:
    """Mirrors the last 8 KB of output to a file the JVM polls for notification text.

    The file is rewritten, never appended, so it cannot grow while a chatty script runs.
    Writing at most every PROGRESS_INTERVAL_S keeps the I/O cost off the hot print path.
    """

    def __init__(self, path):
        self._path = path
        self._buffer = b""
        self._lock = threading.Lock()
        self._last = 0.0

    def feed(self, text):
        if not self._path or not text:
            return
        data = text.encode("utf-8", "replace")
        with self._lock:
            self._buffer = (self._buffer + data)[-PROGRESS_MAX_BYTES:]
            now = time.monotonic()
            if now - self._last >= PROGRESS_INTERVAL_S:
                self._write(now)

    def flush(self):
        if not self._path:
            return
        with self._lock:
            self._write(time.monotonic())

    def _write(self, now):
        try:
            with open(self._path, "wb") as handle:
                handle.write(self._buffer)
        except OSError:
            pass
        self._last = now


class _Capture(io.StringIO):
    """Captured output that also feeds the optional progress sink."""

    def __init__(self, sink):
        super().__init__()
        self._sink = sink

    def write(self, text):
        if self._sink is not None:
            self._sink.feed(text)
        return super().write(text)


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


def _install_guards(cancel_event=None):
    """Blocks the obvious escapes and makes time.sleep interruptible by Stop.

    A thread blocked in the real time.sleep ignores Python async exceptions until it
    returns, so a cancelled run used to keep sleeping for up to 300 s. The replacement
    waits on the per-run cancel event in the same call and raises as soon as Stop sets it.
    """
    event = cancel_event if cancel_event is not None else threading.Event()

    def _sleep(seconds):
        try:
            delay = float(seconds)
        except (TypeError, ValueError):
            return _REAL_SLEEP(seconds)
        if delay < 0:
            raise ValueError("sleep length must be non-negative")
        if delay != delay:  # NaN, same outcome as the real sleep
            raise ValueError("Invalid value NaN (not a number)")
        if event.wait(delay):
            raise _Cancelled()

    time.sleep = _sleep

    # Drop whatever was imported before the guard went in, then block future imports.
    for name in list(sys.modules):
        if any(name == m or name.startswith(m + ".") for m in BLOCKED_MODULES):
            sys.modules.pop(name, None)
    if not any(isinstance(finder, _ImportBlocker) for finder in sys.meta_path):
        sys.meta_path.insert(0, _ImportBlocker())

    # Belt and braces: the shell helpers live in os and may already be bound.
    def _denied(*args, **kwargs):
        raise OSError("process execution is disabled inside run_python")

    for name in (
        "system",
        "popen",
        "fork",
        "forkpty",
        "posix_spawn",
        "posix_spawnp",
        "spawnv",
        "spawnve",
        "spawnvp",
        "spawnvpe",
        "spawnl",
        "spawnle",
        "spawnlp",
        "spawnlpe",
        "execv",
        "execve",
        "execvp",
        "execvpe",
        "execl",
        "execle",
        "execlp",
        "execlpe",
    ):
        if hasattr(os, name):
            setattr(os, name, _denied)

    # SymPy imports subprocess at module load, so blocking the import breaks the math
    # stack. Disable the entry points instead: the module is allowed, launching is not.
    try:
        import subprocess

        for name in (
            "Popen",
            "run",
            "call",
            "check_call",
            "check_output",
            "getoutput",
            "getstatusoutput",
        ):
            if hasattr(subprocess, name):
                setattr(subprocess, name, _denied)
    except Exception:
        pass


def _make_tracer(deadline, cancel_event=None):
    """Cooperative watchdog: checks the clock every few hundred line events."""
    counter = [0]

    def tracer(frame, event, arg):
        if event == "line":
            counter[0] += 1
            if counter[0] >= 200:
                counter[0] = 0
                if cancel_event is not None and cancel_event.is_set():
                    raise _Cancelled()
                if time.monotonic() > deadline:
                    raise _Timeout(TIMEOUT_MESSAGE)
                if _peak_memory_exceeded():
                    raise MemoryError("run_python exceeded the memory limit")
        return tracer

    return tracer


def _raise_async_timeout(thread_id):
    """Asks another thread to raise TimeoutError at its next bytecode boundary.

    This is the only in-process way to stop C code that releases the GIL, but it does not
    interrupt the C call itself: the exception is delivered once that call returns.
    """
    api = ctypes.pythonapi.PyThreadState_SetAsyncExc
    count = api(ctypes.c_ulong(thread_id), ctypes.py_object(TimeoutError))
    if count > 1:
        # Thread ids were reused; undo the damage as CPython's documentation requires.
        api(ctypes.c_ulong(thread_id), None)


def _watchdog(thread_id, done, deadline):
    delay = deadline - time.monotonic()
    if delay > 0 and done.wait(delay):
        return
    if done.is_set():
        return
    try:
        _raise_async_timeout(thread_id)
    except Exception:
        pass


def cancel(token):
    """Stops the run registered under `token` as soon as Python reaches bytecode.

    Called from another thread (the Kotlin Stop path). The async exception cannot cut
    a C call that never returns to bytecode, but it unblocks `time.sleep` and loops as
    soon as they hand control back. A token cancelled just before its worker registered
    is remembered and stops it before any user code runs.
    """
    token = str(token or "")
    if not token:
        return False
    with _STATE_LOCK:
        entry = _RUNNING.get(token)
        if entry is None:
            _CANCELLED.add(token)
            return True
        thread_id, state = entry
    state["cancelled"] = True
    try:
        _CANCEL_EVENT.set()
        _raise_async_timeout(thread_id)
    except Exception:
        return False
    return True


def _execute(code, namespace, deadline, capture_out, capture_err, state, ready, token, cancel_event):
    sys.stdout = capture_out
    sys.stderr = capture_err
    sys.settrace(_make_tracer(deadline, cancel_event))
    try:
        if token:
            with _STATE_LOCK:
                _RUNNING[token] = (threading.get_ident(), state)
                cancelled = token in _CANCELLED
            ready.set()
            if cancelled:
                state["cancelled"] = True
                state["error"] = CANCELLED_MESSAGE
                return
        else:
            ready.set()
        exec(compile(code, "<run_python>", "exec"), namespace)
    except _Timeout:
        state["error"] = CANCELLED_MESSAGE if state.get("cancelled") else TIMEOUT_MESSAGE
    except TimeoutError:
        if state.get("cancelled"):
            state["error"] = CANCELLED_MESSAGE
        elif time.monotonic() >= deadline:
            state["error"] = TIMEOUT_MESSAGE
        else:
            state["error"] = traceback.format_exc()
    except _Cancelled:
        state["error"] = CANCELLED_MESSAGE
    except BaseException:
        state["error"] = CANCELLED_MESSAGE if state.get("cancelled") else traceback.format_exc()
    finally:
        state["done"].set()
        sys.settrace(None)
        if token:
            with _STATE_LOCK:
                _RUNNING.pop(token, None)


def _new_namespace():
    return {"__name__": "__main__", "__file__": "<run_python>"}


def _session_namespace(session):
    if session == "new":
        namespace = _new_namespace()
        _SESSIONS["new"] = namespace
        return namespace
    namespace = _SESSIONS.get(session)
    if namespace is None:
        namespace = _new_namespace()
        _SESSIONS[session] = namespace
    return namespace


def _run_directory(workdir, cwd):
    if cwd:
        candidate = os.path.abspath(os.path.expanduser(str(cwd)))
        if os.path.isdir(candidate):
            return candidate
    return workdir


def _limit_output(text, workdir):
    """Keeps large output out of the model context without cutting its middle."""
    if len(text) <= MAX_OUTPUT:
        return text
    try:
        with open(os.path.join(workdir, OUTPUT_FILE), "w", encoding="utf-8") as handle:
            handle.write(text)
        return "%s\n[full output: %s, %d characters]" % (
            text[:HEAD_OUTPUT],
            OUTPUT_FILE,
            len(text),
        )
    except OSError:
        omitted = len(text) - HEAD_OUTPUT
        return "%s\n[%d characters omitted; could not write %s]" % (
            text[:HEAD_OUTPUT],
            omitted,
            OUTPUT_FILE,
        )


def run(
    code,
    workdir,
    timeout_s=DEFAULT_TIMEOUT_S,
    cwd=None,
    session="default",
    progress_file=None,
    cancel_token=None,
):
    """Executes `code` and returns a JSON string: ok, output, duration_ms, session.

    `workdir` is the scratch folder for this call (created if missing) and becomes HOME.
    `cwd`, when it names an existing directory, is the working directory for the call;
    otherwise the scratch folder is used. `session` names the persistent namespace;
    passing "new" starts from a fresh namespace each time. When `progress_file` (or
    KOAN_PROGRESS_FILE) is set, the last 8 KB of output is mirrored there while the run
    executes, so the app can show live progress.
    """
    started = time.monotonic()
    try:
        timeout = float(timeout_s)
    except (TypeError, ValueError):
        timeout = DEFAULT_TIMEOUT_S
    if timeout <= 0:
        timeout = DEFAULT_TIMEOUT_S
    timeout = min(timeout, MAX_TIMEOUT_S)
    deadline = started + timeout

    workdir = os.path.abspath(os.fspath(workdir))
    os.makedirs(workdir, exist_ok=True)
    session_name = str(session or "default").strip() or "default"

    progress_path = progress_file or os.environ.get("KOAN_PROGRESS_FILE") or ""
    progress = _ProgressSink(progress_path) if progress_path else None

    worker = None
    token = str(cancel_token or "")
    cancel_event = threading.Event()
    global _CANCEL_EVENT
    _CANCEL_EVENT = cancel_event
    with _LOCK:
        namespace = _session_namespace(session_name)
        capture_out, capture_err = _Capture(progress), _Capture(progress)
        previous_stdout, previous_stderr = sys.stdout, sys.stderr
        previous_home = os.environ.get("HOME")
        previous_cwd = os.getcwd()
        state = {"error": None, "done": threading.Event()}
        ready = threading.Event()
        error = None

        try:
            _install_guards(cancel_event)
            os.environ["HOME"] = workdir
            os.chdir(_run_directory(workdir, cwd))
            sys.stdout = capture_out
            sys.stderr = capture_err

            worker = threading.Thread(
                target=_execute,
                args=(code, namespace, deadline, capture_out, capture_err, state, ready, token, cancel_event),
                name="koan-run",
                daemon=True,
            )
            worker.start()
            ready.wait(1.0)

            watchdog = threading.Thread(
                target=_watchdog,
                args=(worker.ident, state["done"], deadline),
                name="koan-watchdog",
                daemon=True,
            )
            watchdog.start()

            wait = max(0.0, deadline - time.monotonic()) + ASYNC_GRACE_S
            worker.join(wait)
            if worker.is_alive():
                error = CANCELLED_MESSAGE if state.get("cancelled") else TIMEOUT_MESSAGE
            else:
                error = state["error"]
        finally:
            time.sleep = _REAL_SLEEP
            sys.stdout, sys.stderr = previous_stdout, previous_stderr
            os.chdir(previous_cwd)
            if previous_home is None:
                os.environ.pop("HOME", None)
            else:
                os.environ["HOME"] = previous_home
            if progress is not None:
                progress.flush()
            if token:
                with _STATE_LOCK:
                    _CANCELLED.discard(token)
                    _RUNNING.pop(token, None)

        pieces = []
        out = capture_out.getvalue()
        err = capture_err.getvalue()
        if out:
            pieces.append(out.rstrip())
        if err:
            pieces.append("[stderr]\n" + err.rstrip())
        if error:
            pieces.append("[error]\n" + error.rstrip())

        return json.dumps(
            {
                "ok": error is None,
                "output": _limit_output("\n".join(pieces), workdir),
                "duration_ms": int((time.monotonic() - started) * 1000),
                "session": session_name,
            }
        )


def available_modules():
    """Returns the standard modules that import successfully; cached after this call."""
    global _AVAILABLE_MODULES
    cached = _AVAILABLE_MODULES
    if cached is not None:
        return list(cached)
    with _MODULES_LOCK:
        if _AVAILABLE_MODULES is None:
            found = []
            for name in MODULE_CANDIDATES:
                try:
                    __import__(name)
                except Exception:
                    continue
                found.append(name)
            _AVAILABLE_MODULES = found
        return list(_AVAILABLE_MODULES)
