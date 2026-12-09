"""Desktop checks for koan_runner.py.

Run with a plain CPython 3.13 on the desktop:

    python app/src/test/python/koan_runner_test.py

Exits 1 when a check fails. No pytest, no device and no Chaquopy needed.
"""

import json
import os
import shutil
import sys
import tempfile
import time

HERE = os.path.dirname(os.path.abspath(__file__))
MAIN_PYTHON = os.path.abspath(os.path.join(HERE, "..", "..", "main", "python"))
sys.path.insert(0, MAIN_PYTHON)
sys.dont_write_bytecode = True

import koan_runner  # noqa: E402

FAILURES = []


def check(name, condition, detail=""):
    print("%s: %s%s" % ("ok" if condition else "FAIL", name, "" if condition else " - " + detail))
    if not condition:
        FAILURES.append(name)


def run(code, workdir, timeout_s=60, cwd=None, session="default"):
    return json.loads(koan_runner.run(code, workdir, timeout_s, cwd, session))


def main():
    root = tempfile.mkdtemp(prefix="koan-runner-test-")
    try:
        # 1. The namespace survives between calls.
        scratch = os.path.join(root, "persist")
        first = run("x = 41", scratch, session="persist")
        second = run("print(x + 1)", scratch, session="persist")
        check("persistence assignment", first["ok"], first["output"])
        check("persistence read", second["ok"] and "42" in second["output"], second["output"])

        # 2. session="new" forgets the namespace.
        third = run("print(x)", scratch, session="new")
        check(
            "new session is fresh",
            not third["ok"] or "42" not in third["output"],
            third["output"],
        )

        # 3. The watchdog stops C code (time.sleep ignores sys.settrace) quickly.
        started = time.monotonic()
        timed = run(
            "import time; time.sleep(5)",
            os.path.join(root, "timeout"),
            1.5,
            session="timeout",
        )
        elapsed = time.monotonic() - started
        check("c-code timeout returns fast", elapsed < 3.0, "%.2fs" % elapsed)
        check("c-code timeout is not ok", not timed["ok"], timed["output"])
        check(
            "c-code timeout message",
            "Timeout" in timed["output"] or "time limit" in timed["output"],
            timed["output"],
        )

        # 4. Large output goes to output.txt instead of the middle of the text.
        overflow_dir = os.path.join(root, "overflow")
        big = run("print('x' * 40000)", overflow_dir, session="overflow")
        output_file = os.path.join(overflow_dir, "output.txt")
        size = os.path.getsize(output_file) if os.path.exists(output_file) else -1
        check("overflow marker", "[full output:" in big["output"], big["output"][-200:])
        check("overflow file", size == 40_000, "size=%d" % size)

        # 5. cwd is honoured.
        project = os.path.join(root, "project")
        os.makedirs(project)
        with open(os.path.join(project, "AGENTS.md"), "w", encoding="utf-8") as handle:
            handle.write("test")
        cwd_result = run(
            "import os\nprint(os.path.exists('AGENTS.md'))",
            os.path.join(root, "cwd"),
            cwd=project,
            session="cwd",
        )
        check(
            "cwd honoured",
            cwd_result["ok"] and "True" in cwd_result["output"],
            cwd_result["output"],
        )

        # 6. Blocked imports still name the module.
        guard = run("import socket", os.path.join(root, "guard"), session="guard")
        check(
            "socket blocked",
            not guard["ok"] and "socket" in guard["output"],
            guard["output"],
        )
    finally:
        shutil.rmtree(root, ignore_errors=True)

    if FAILURES:
        print("\n%d check(s) failed: %s" % (len(FAILURES), ", ".join(FAILURES)))
        return 1
    print("\nall checks passed")
    return 0


if __name__ == "__main__":
    sys.exit(main())
