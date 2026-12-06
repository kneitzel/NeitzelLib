#!/usr/bin/env python3
"""Check JDK desktop and XML providers using independently generated files."""
import argparse
import os
from pathlib import Path
import shutil
import struct
import subprocess
import tempfile
import wave
import zlib


TARGET = Path(__file__).resolve().parent / "target"
PACKAGE = "de.neitzel.lib.nativecheck.desktop."


def png(path):
    def chunk(name, data):
        return struct.pack(">I", len(data)) + name + data + struct.pack(">I", zlib.crc32(name + data))

    header = struct.pack(">IIBBBBB", 4, 2, 8, 6, 0, 0, 0)
    red_row = b"\0" + b"\0\0\0\0" * 2 + b"\xff\0\0\xff" * 2
    path.write_bytes(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header)
                     + chunk(b"IDAT", zlib.compress(red_row * 2)) + chunk(b"IEND", b""))


def run(evidence, java, probe, label, args):
    flags = ["-Djava.awt.headless=true", "-Djna.debug_load.jna=true"]
    if java:
        classpath = os.pathsep.join([str(TARGET / "core-desktop.jar"),
                                      (TARGET / "runtime-classpath").read_text().strip()])
        command = [java, *flags, "-cp", classpath, PACKAGE + probe]
    else:
        directory = evidence / f"moved {label} probe"
        shutil.copytree(TARGET / "app" / probe, directory)
        command = [directory / probe, "-XX:MissingRegistrationReportingMode=Exit", *flags]
    env = {key: value for key, value in os.environ.items()
           if key not in {"JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS", "CLASSPATH", "DISPLAY",
                          "WAYLAND_DISPLAY", "LD_LIBRARY_PATH"}}
    result = subprocess.run([*command, *args], env=env, cwd=evidence, timeout=30,
                            capture_output=True, text=True, encoding="utf-8")
    (evidence / f"{label}.stdout").write_text(result.stdout, encoding="utf-8")
    (evidence / f"{label}.stderr").write_text(result.stderr, encoding="utf-8")
    assert result.returncode == 0 and "PASS " in result.stdout, (
        label, result.returncode, result.stdout, result.stderr)
    assert "jnidispatch" not in result.stderr, (label, "unrelated JNA library load")
    print(result.stdout.strip(), flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--java-home", type=Path)
    mode.add_argument("--native", action="store_true")
    parser.add_argument("case", choices=["image", "xml", "wave", "missing-mixer", "play"])
    args = parser.parse_args()
    evidence = Path(tempfile.mkdtemp(prefix="core-providers-")).resolve()
    print("Evidence: " + str(evidence), flush=True)
    java = args.java_home.resolve() / "bin/java" if args.java_home else None
    invalid = evidence / "unsupported.bin"
    invalid.write_bytes(b"no supported decoder for these bytes\n")
    if args.case == "image":
        reference = evidence / "red image.png"
        png(reference)
        run(evidence, java, "ImageProbe", "image", [reference, invalid])
    elif args.case == "xml":
        valid, malformed = evidence / "valid.xml", evidence / "malformed.xml"
        valid.write_text("<root><message>one &amp; two</message></root>", encoding="utf-8")
        malformed.write_text("<root><message></root>", encoding="utf-8")
        run(evidence, java, "XmlProbe", "xml", [valid, malformed])
    elif args.case == "wave":
        reference = evidence / "three frames.wav"
        with wave.open(str(reference), "wb") as stream:
            stream.setparams((1, 2, 8000, 0, "NONE", "not compressed"))
            stream.writeframes(struct.pack("<hhh", 0, 4096, -4096))
        run(evidence, java, "SoundProbe", "wave", ["decode", reference, invalid])
    else:
        run(evidence, java, "SoundProbe", args.case, [args.case])


if __name__ == "__main__":
    main()
