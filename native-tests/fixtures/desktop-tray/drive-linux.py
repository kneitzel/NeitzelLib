"""Drive an installed XEmbed tray icon and its AWT Quit menu item."""

import pathlib
import re
import subprocess
import sys
import time


def wait_for_line(process, output, expected):
    deadline = time.monotonic() + 10
    while time.monotonic() < deadline:
        if expected in output.read_text(encoding="utf-8").splitlines():
            return
        if process.poll() is not None:
            break
        time.sleep(0.1)
    raise RuntimeError(f"No {expected!r}; application status {process.poll()}")


def x11(*args):
    return subprocess.check_output(args, text=True, timeout=5).strip()


def tray_icon():
    panel = x11("xdotool", "search", "--onlyvisible", "--class", "trayer").splitlines()[-1]
    hierarchy = x11("xwininfo", "-id", panel, "-tree")
    # The isolated tray contains one AWT XEmbed frame.
    match = re.search(r'(0x[\da-f]+) "JavaEmbeddedFrame"', hierarchy)
    if not match:
        raise RuntimeError(f"Could not identify the embedded AWT tray frame:\n{hierarchy}")
    return match.group(1)


def click(window, *, repeat=1, button=1, vertical_fraction=0.5):
    values = dict(line.split("=", 1) for line in
                  x11("xdotool", "getwindowgeometry", "--shell", window).splitlines())
    x = int(values["X"]) + int(values["WIDTH"]) // 2
    y = int(values["Y"]) + int(int(values["HEIGHT"]) * vertical_fraction)
    x11("xdotool", "mousemove", str(x), str(y), "click", "--repeat", str(repeat), str(button))


def click_quit(icon):
    click(icon, button=3)
    menu = x11("xdotool", "search", "--sync", "--onlyvisible", "--name", "^sun-awt-X11-XPopupMenuPeer$")
    # The AWT popup contains Open and Quit with a separator. Quit is the bottom item.
    click(menu, vertical_fraction=0.8)


def main():
    directory = pathlib.Path(sys.argv[1])
    output = directory / "stdout"
    error = directory / "stderr"
    manager = subprocess.Popen(
        ["trayer", "--edge", "top", "--align", "left", "--widthtype", "pixel",
         "--width", "180", "--heighttype", "pixel", "--height", "32"],
        stdout=subprocess.DEVNULL,
        stderr=subprocess.DEVNULL,
    )
    try:
        # The selection owner must be ready before AWT attempts to dock the icon.
        subprocess.run(["xdotool", "search", "--sync", "--onlyvisible", "--class", "trayer"],
                       stdout=subprocess.DEVNULL, check=True, timeout=5)
        with output.open("w") as out, error.open("w") as err:
            process = subprocess.Popen([*sys.argv[2:], "tray"], stdout=out, stderr=err)
        try:
            wait_for_line(process, output, "Tray ready")
            icon = tray_icon()
            click(icon, repeat=2)
            wait_for_line(process, output, "Tray opened")
            click_quit(icon)
            wait_for_line(process, output, "Quit cancelled")
            click_quit(icon)
            wait_for_line(process, output, "Desktop tray tray passed")
            if process.wait(timeout=5) != 0:
                raise RuntimeError("The tray consumer exited unsuccessfully")
        finally:
            if process.poll() is None:
                process.kill()
                process.wait(timeout=5)
            print(output.read_text(encoding="utf-8"), end="")
            print(error.read_text(encoding="utf-8"), end="", file=sys.stderr)
    finally:
        if manager.poll() is None:
            manager.terminate()
            manager.wait(timeout=5)


if __name__ == "__main__":
    main()
