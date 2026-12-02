"""Sandboxed runner for model-generated Python.

Chaquopy executes this in the app process. It is not a security boundary: it exists to
capture output, enforce a deadline, keep relative writes inside the run folder, and stop
accidental network access.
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


class _Timeout(Exception):
    pass


def _peak_memory_exceeded():
    try:
        import resource

        # ru_maxrss is kilobytes on Linux and Android.
        return resource.getrusage(resource.RUSAGE_SELF).ru_maxrss > MAX_RSS_KB
    except Exception:
        return False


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


def _block_network():
    try:
        import socket

        def _denied(*args, **kwargs):
            raise OSError("network access is disabled inside run_python")

        socket.socket = _denied
        socket.create_connection = _denied
        socket.getaddrinfo = _denied
    except Exception:
        pass


def _clip(text):
    if len(text) <= MAX_OUTPUT:
        return text
    head = MAX_OUTPUT // 2
    tail = MAX_OUTPUT - head
    omitted = len(text) - MAX_OUTPUT
    return text[:head] + "\n... [%d characters omitted] ...\n" % omitted + text[-tail:]


def run(code, workdir, timeout_s):
    """Executes `code` and returns a JSON string: ok, output, error, duration_ms."""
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
        _block_network()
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

    # Packages imported by the model would make the next run slower and less predictable.
    for name in set(sys.modules) - before_modules:
        if name.startswith(("matplotlib", "PIL")):
            sys.modules.pop(name, None)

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
