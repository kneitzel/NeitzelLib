#!/usr/bin/env python3
"""Verify the independently packaged baseline or AVC420 JavaFX RDP consumer."""

import argparse
from contextlib import suppress
import hashlib
import os
from pathlib import Path
import shutil
import signal
import subprocess
import sys
import tempfile
import zipfile


FIXTURE = Path(__file__).resolve().parent
FRAMES = "avc420/frames.h264"
PACKAGE = "de.neitzel.rdp"


def verify_inputs(target, codec):
    runtime = (target / "runtime-classpath").read_text().strip().split(os.pathsep)
    expected_avc = codec == "avc420"
    for artifact in ("rdp-h264-", "jcodec-"):
        present = any(Path(jar).name.startswith(artifact) for jar in runtime)
        if present != expected_avc:
            raise RuntimeError(f"Unexpected {artifact} dependency for the {codec} profile")
    archive = target / "rdp-graphics-1.jar"
    avc_entry = "de/neitzel/rdp/RdpAvcGraphicsProbe.class"
    with zipfile.ZipFile(archive) as fixture:
        members = fixture.namelist()
        if (FRAMES in members) != expected_avc or (avc_entry in members) != expected_avc:
            raise RuntimeError(f"Unexpected AVC420 classes or stream in the {codec} fixture JAR")
        if expected_avc:
            source = FIXTURE.parents[2] / "rdp-h264/src/test/resources" / FRAMES
            digest = hashlib.sha256(fixture.read(FRAMES)).hexdigest()
            if digest != hashlib.sha256(source.read_bytes()).hexdigest():
                raise RuntimeError("The packaged AVC420 stream differs from the checked-in fixture")
            print(f"AVC420 fixture SHA-256 {digest}")
    return archive, runtime


def verify_process(command, cwd, codec):
    env = dict(os.environ)
    for name in ("JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS", "CLASSPATH", "LD_LIBRARY_PATH"):
        env.pop(name, None)
    if sys.platform.startswith("linux"):
        command = ["xvfb-run", "-a", *command]
    with subprocess.Popen(command, cwd=cwd, env=env, text=True, start_new_session=True,
                          stdout=subprocess.PIPE, stderr=subprocess.PIPE) as process:
        try:
            stdout, stderr = process.communicate(timeout=60)
        except (subprocess.TimeoutExpired, KeyboardInterrupt):
            with suppress(ProcessLookupError):
                os.killpg(process.pid, signal.SIGTERM)
            try:
                stdout, stderr = process.communicate(timeout=5)
            except subprocess.TimeoutExpired:
                with suppress(ProcessLookupError):
                    os.killpg(process.pid, signal.SIGKILL)
                stdout, stderr = process.communicate()
            print(stdout, end="")
            print(stderr, end="", file=sys.stderr)
            raise
    print(stdout, end="")
    print(stderr, end="", file=sys.stderr)
    expected = f"RDP graphics {codec}: window pixels, detach and socket cancellation verified"
    if process.returncode or expected not in stdout.splitlines():
        raise RuntimeError(f"The {codec} RDP consumer failed with exit status {process.returncode}")
    if codec == "avc420" and "RDP graphics avc420: decoder released" not in stdout.splitlines():
        raise RuntimeError("The AVC420 renderer did not prove decoder release")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("codec", choices=("baseline", "avc420"))
    parser.add_argument("--java", default="java")
    parser.add_argument("--jvm-only", action="store_true")
    args = parser.parse_args()
    target = FIXTURE / "target"
    archive, runtime = verify_inputs(target, args.codec)
    jvm_entry = f"{PACKAGE}.Rdp{'Avc' if args.codec == 'avc420' else ''}GraphicsProbe"
    with tempfile.TemporaryDirectory(prefix="RDP graphics ") as scratch:
        root = Path(scratch)
        home = root / "foreign cwd"
        home.mkdir()
        verify_process([args.java, "-Dprism.order=sw", "-cp", os.pathsep.join(map(str, [archive, *runtime])),
                        jvm_entry], home, args.codec)
        if not args.jvm_only:
            app = root / "moved RDP application"
            shutil.copytree(target / "app", app)
            binary = app / "rdp-graphics"
            verify_process([str(binary), "-XX:MissingRegistrationReportingMode=Exit", "-Dprism.order=sw"],
                           home, args.codec)
            print(f"RDP graphics {args.codec} native binary SHA-256 {hashlib.sha256(binary.read_bytes()).hexdigest()}")


if __name__ == "__main__":
    main()
