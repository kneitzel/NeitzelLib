"""Observe an X11 window and optionally submit text through its focused input."""

import argparse
import os
import re
import subprocess
import sys
import time


def visible_window(process, title):
    """Return the ID of the visible window, or report startup failure within 15 seconds."""
    deadline = time.monotonic() + 15
    while time.monotonic() < deadline:
        if (status := process.poll()) is not None:
            raise RuntimeError(f"Application exited {status} before showing {title!r}")
        match = subprocess.run(
            ["xdotool", "search", "--onlyvisible", "--name", f"^{re.escape(title)}$"],
            stdout=subprocess.PIPE, text=True, timeout=3,
        )
        if match.returncode == 0 and match.stdout.strip():
            return match.stdout.splitlines()[0]
        time.sleep(0.1)
    raise RuntimeError(f"No visible application window named {title!r}")


def drive(command, title, submission):
    """Start the application, observe its window and optionally use its keyboard interaction."""
    process = subprocess.Popen(command, env={**os.environ, "GDK_BACKEND": "x11"})
    try:
        window = visible_window(process, title)
        print(f"Observed X11 window: {title}", file=sys.stderr, flush=True)
        if submission is None:
            return 0
        subprocess.run(["xdotool", "windowfocus", "--sync", window], check=True, timeout=5)
        subprocess.run(["xdotool", "type", "--", submission], check=True, timeout=5)
        subprocess.run(["xdotool", "key", "Return"], check=True, timeout=5)
        return process.wait(timeout=10)
    finally:
        if process.poll() is None:
            process.terminate()
            try:
                process.wait(timeout=2)
            except subprocess.TimeoutExpired:
                process.kill()
                process.wait(timeout=2)


def main():
    """Run with a dedicated X11 display provided by the caller."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--title", required=True)
    parser.add_argument("--submit")
    parser.add_argument("command", nargs="+")
    args = parser.parse_args()
    try:
        return drive(args.command, args.title, args.submit)
    except (OSError, RuntimeError, subprocess.SubprocessError) as error:
        print(f"[fx-window] {error}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
