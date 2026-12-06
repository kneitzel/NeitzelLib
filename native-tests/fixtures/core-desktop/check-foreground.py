#!/usr/bin/env python3
"""Exercise real disposable desktop windows through the packaged core detector."""
import argparse
import os
from pathlib import Path
import plistlib
import selectors
import shutil
import signal
import subprocess
import tempfile
import time


ROOT = Path(__file__).resolve().parent
TARGET = ROOT / "target"
PROBE = "de.neitzel.lib.nativecheck.desktop.ForegroundProbe"
MAC_BUNDLE = "de.neitzel.nativecheck.foreground"
JAVA_ENV_OPTIONS = {"JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS", "CLASSPATH"}


def launcher(evidence, java_home):
    jna_dir = evidence / "jna-extraction"
    jna_dir.mkdir()
    flags = ["-Djna.debug_load=true", "-Djna.debug_load.jna=true", f"-Djna.tmpdir={jna_dir}"]
    if java_home:
        classpath = os.pathsep.join([str(TARGET / "core-desktop.jar"),
                                      (TARGET / "runtime-classpath").read_text().strip()])
        return [java_home.resolve() / "bin/java", *flags, "-cp", classpath, PROBE]
    copy = evidence / "moved foreground probe"
    shutil.copytree(TARGET / "app/ForegroundProbe", copy)
    return [copy / "ForegroundProbe", "-XX:MissingRegistrationReportingMode=Exit", *flags]


def run(command, evidence, label, env, args, vm_options=()):
    if vm_options:
        command = [command[0], *vm_options, *command[1:]]
    result = subprocess.run([*command, *args], env=env, cwd=evidence, timeout=15,
                            capture_output=True, text=True, encoding="utf-8")
    (evidence / f"{label}.stdout").write_text(result.stdout, encoding="utf-8")
    (evidence / f"{label}.stderr").write_text(result.stderr, encoding="utf-8")
    return result


def passed(result, label):
    assert result.returncode == 0 and "PASS foreground " in result.stdout, (
        label, result.returncode, result.stdout, result.stderr)
    print("PASS " + label, flush=True)


def linux(command, evidence, env):
    assert env.get("DISPLAY"), "Run this check under xvfb-run -a"
    env.pop("WAYLAND_DISPLAY", None)
    env["XDG_SESSION_TYPE"] = "x11"
    no_display = dict(env)
    no_display.pop("DISPLAY")
    result = run(command, evidence, "no-display", no_display, ["unavailable", "No X11 display"])
    passed(result, "no-display")
    assert "map=" not in result.stdout and "jnidispatch" not in result.stderr

    result = run(command, evidence, "wayland", dict(env, XDG_SESSION_TYPE="wayland"),
                 ["unavailable", "Wayland"])
    passed(result, "wayland")
    assert "map=" not in result.stdout and "jnidispatch" not in result.stderr

    window = evidence / "x11-window"
    subprocess.run(["cc", "-Wall", "-Wextra", "-Werror", str(ROOT / "drivers/x11-window.c"),
                    "-o", window, "-lX11"], check=True, timeout=30)
    for label, count in (("visible-window", 2), ("stale-window-callback", 1)):
        arguments = [window] if count == 2 else [window, "stale"]
        with subprocess.Popen(arguments, env=env, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                              text=True, encoding="utf-8") as display:
            try:
                with selectors.DefaultSelector() as selector:
                    selector.register(display.stdout, selectors.EVENT_READ)
                    assert selector.select(10), "X11 fixture did not create its window"
                identifier = display.stdout.readline().strip()
                assert identifier.isdecimal(), "X11 fixture did not report the focused window ID"
                result = run(command, evidence, label, env,
                             ["x11", identifier, str(display.pid), str(count)])
                passed(result, label)
                assert "libX11.so" in result.stdout and "jna-extraction" in result.stdout
            finally:
                display.stdin.close()
                if display.poll() is None:
                    display.terminate()
                display.wait(timeout=10)

    missing = evidence / "without X11 entry points"
    missing.mkdir()
    subprocess.run(["cc", "-shared", "-fPIC", "-x", "c", "-o", missing / "libX11.so", "-"],
                   input=b"int no_x11_entry_points(void) { return 0; }\n", check=True, timeout=30)
    result = run(command, evidence, "unusable-x11-helper", env, ["unavailable", "Desktop observation"],
                 vm_options=[f"-Djna.library.path={missing}"])
    passed(result, "unusable-x11-helper")
    assert str(missing / "libX11.so") in result.stdout


def mac(command, evidence, env):
    app = evidence / "Core desktop fixture.app/Contents"
    executable = app / "MacOS/ForegroundWindow"
    executable.parent.mkdir(parents=True)
    (app / "Info.plist").write_bytes(plistlib.dumps({
        "CFBundleIdentifier": MAC_BUNDLE,
        "CFBundleName": "Core desktop fixture",
        "CFBundleExecutable": executable.name,
        "CFBundlePackageType": "APPL",
        "CFBundleVersion": "1",
    }))
    subprocess.run(["swiftc", ROOT / "drivers/MacWindow.swift", "-o", executable],
                   check=True, timeout=60)
    subprocess.run(["open", "-n", app.parent, "--args", evidence], check=True, timeout=15)
    pid_file = evidence / "window.pid"
    ready = evidence / "window.ready"
    try:
        deadline = time.monotonic() + 15
        while not ready.is_file() and time.monotonic() < deadline:
            time.sleep(0.1)
        assert ready.is_file(), "LaunchServices did not activate the disposable macOS window"
        result = run(command, evidence, "macos-window", env, ["macos", MAC_BUNDLE])
        passed(result, "macos-window")
    finally:
        if pid_file.is_file():
            try:
                os.kill(int(pid_file.read_text()), signal.SIGTERM)
            except ProcessLookupError:
                pass


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--java-home", type=Path)
    mode.add_argument("--native", action="store_true")
    args = parser.parse_args()
    evidence = Path(tempfile.mkdtemp(prefix="core-foreground-")).resolve()
    print("Evidence: " + str(evidence), flush=True)
    command = launcher(evidence, args.java_home)
    env = {key: value for key, value in os.environ.items() if key not in JAVA_ENV_OPTIONS}
    if os.uname().sysname == "Darwin" and args.java_home:
        mac(command, evidence, env)
    elif os.uname().sysname == "Linux":
        linux(command, evidence, env)
    else:
        parser.error("Use a Linux X11 fixture or a macOS JVM in a graphical session")


if __name__ == "__main__":
    main()
