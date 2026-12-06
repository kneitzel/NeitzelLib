#!/usr/bin/env python3
"""Compare on-disk Gson contracts across fresh JVM and Native Image processes."""

import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import time
import zipfile


FIXTURE = Path(__file__).resolve().parent
MAIN = "de.neitzel.lib.nativecheck.persistence.PersistenceProbe"
MODEL_METADATA = "META-INF/native-image/de.neitzel.lib/gson-persistence/reachability-metadata.json"
CONFLICT = "conflict Saved grid setup changed in another application instance. Reload or explicitly overwrite."
UUID = rb'[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}'


def environment():
    env = os.environ.copy()
    for variable in ("JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS", "CLASSPATH"):
        env.pop(variable, None)
    return env


def run(runtime, cwd, operation, directory, *arguments):
    return subprocess.run(
        [*runtime, operation, str(directory), *arguments],
        cwd=cwd,
        env=environment(),
        text=True,
        capture_output=True,
        timeout=30,
        check=False,
    )


def expect(result, code, output):
    if (result.returncode, result.stdout.strip(), result.stderr.strip()) != (code, output, ""):
        raise AssertionError(f"Expected exit {code} and {output!r}, got {result}")
    return result.stdout.strip()


def digest(contents):
    return hashlib.sha256(contents).hexdigest()


def check_configuration(runtimes, cwd, root):
    files = []
    for name, runtime in runtimes.items():
        directory = root / f"{name} configuration"
        expect(run(runtime, cwd, "config-write", directory), 0, "config-written")
        contents = (directory / ".qualifier/config.json").read_bytes()
        outer = json.loads(contents)
        assert set(outer) == {"preferences"}, outer
        inner = json.loads(outer["preferences"])
        assert inner == {"density": 7, "locale": "de-DE"}, inner
        files.append(contents)
        for reader in runtimes.values():
            expect(run(reader, cwd, "config-read", directory), 0, "config-read")
    assert len(set(files)) == 1, "Configuration file bytes differ by writer"


def check_grid(runtimes, cwd, root):
    current = (FIXTURE / "expected/current.json").read_bytes().rstrip(b"\n")
    legacy = (FIXTURE / "expected/legacy.json").read_bytes().rstrip(b"\n")
    for writer_name, writer in runtimes.items():
        directory = root / f"{writer_name} grid"
        document = store_path(writer, cwd, directory)
        result = run(writer, cwd, "grid-write", directory, "absent", "initial")
        written = document.read_bytes()
        expect(result, 0, f"written {digest(written)}")
        normalized, count = re.subn(
            rb'(?m)^  "revision": "' + UUID + rb'",',
            b'  "revision": "00000000-0000-0000-0000-000000000000",',
            written,
        )
        assert count == 1 and normalized == current, written.decode()
        for reader in runtimes.values():
            expect(run(reader, cwd, "grid-read", directory, "initial", digest(written)), 0, "grid-read")
            expect(run(reader, cwd, "grid-unknown", directory), 4,
                   "Register a persistence codec for filter: fixture.prefix")
            expect(run(reader, cwd, "grid-write", directory, "absent", "stale"), 3, CONFLICT)
            assert document.read_bytes() == written, "Rejected operation changed the setup"
        updater = next((reader for reader in runtimes.values() if reader != writer), writer)
        result = run(updater, cwd, "grid-write", directory, digest(written), "updated")
        updated = document.read_bytes()
        expect(result, 0, f"written {digest(updated)}")
        assert updated != written
        for reader in runtimes.values():
            expect(run(reader, cwd, "grid-write", directory, digest(written), "stale"), 3, CONFLICT)
            assert document.read_bytes() == updated, "Stale update changed the existing setup"
            expect(run(reader, cwd, "grid-read", directory, "updated", digest(updated)), 0, "grid-read")
        document.write_bytes(legacy)
        for reader in runtimes.values():
            expect(run(reader, cwd, "grid-legacy", directory, digest(legacy)), 0, "grid-read")
        corrupt = b'{"revision":"one","revision":"two"}'
        document.write_bytes(corrupt)
        for reader in runtimes.values():
            expect(run(reader, cwd, "grid-corrupt", directory), 4,
                   "Duplicate JSON property: revision")
            assert document.read_bytes() == corrupt, "Reading damaged data modified it"


def store_path(runtime, cwd, directory):
    result = run(runtime, cwd, "grid-path", directory)
    assert result.returncode == 0 and not result.stderr, result
    basename = result.stdout.strip()
    assert re.fullmatch(r"[a-f0-9]{64}\.json", basename), basename
    return directory / basename


def wait_for_lock_contention(lock, writers):
    info = os.fstat(lock.fileno())
    target = f"{os.major(info.st_dev):02x}:{os.minor(info.st_dev):02x}:{info.st_ino}"
    expected = {str(writer.pid) for writer in writers}
    deadline = time.monotonic() + 10
    while time.monotonic() < deadline:
        blocked = set()
        for line in Path("/proc/locks").read_text().splitlines():
            fields = line.split()
            if fields[1:5] == ["->", "POSIX", "ADVISORY", "WRITE"] and fields[6] == target:
                blocked.add(fields[5])
        if expected <= blocked:
            return
        if any(writer.poll() is not None for writer in writers):
            raise AssertionError("A writer exited while the destination lock was still held")
        time.sleep(0.02)
    raise AssertionError(f"Writers {expected} did not both wait on the destination lock {target}")


def competing_writers(pair, cwd, document, prefixes):
    import fcntl

    directory = document.parent
    directory.mkdir()
    writers = []
    try:
        # FileChannel.lock uses a POSIX record lock on Linux. Hold the same lock
        # until the kernel reports that both child processes are waiting on it.
        with document.with_suffix(".json.lock").open("a+b") as lock:
            fcntl.lockf(lock, fcntl.LOCK_EX)
            for runtime, prefix in zip(pair, prefixes):
                writers.append(subprocess.Popen(
                    [*runtime, "grid-write", str(directory), "absent", prefix],
                    cwd=cwd, env=environment(), text=True,
                    stdout=subprocess.PIPE, stderr=subprocess.PIPE,
                ))
            wait_for_lock_contention(lock, writers)
        results = []
        for writer in writers:
            stdout, stderr = writer.communicate(timeout=30)
            results.append(subprocess.CompletedProcess(writer.args, writer.returncode, stdout, stderr))
        return results
    finally:
        for writer in writers:
            if writer.poll() is None:
                writer.kill()
            writer.communicate()


def check_races(runtimes, cwd, root):
    runtime_names = tuple(runtimes)
    pairs = [(name, name) for name in runtime_names]
    if len(runtime_names) == 2:
        pairs.append(runtime_names)
    for left, right in pairs:
        directory = root / f"{left} {right} race"
        document = store_path(runtimes[left], cwd, directory)
        prefixes = ("left", "right")
        results = competing_writers((runtimes[left], runtimes[right]), cwd, document, prefixes)
        assert sorted(result.returncode for result in results) == [0, 3], results
        winner = next(index for index, result in enumerate(results) if result.returncode == 0)
        revision = digest(document.read_bytes())
        expect(results[winner], 0, f"written {revision}")
        expect(results[1 - winner], 3, CONFLICT)
        for reader in runtimes.values():
            expect(run(reader, cwd, "grid-read", directory, prefixes[winner], revision), 0, "grid-read")
        assert not list(directory.glob(".grid-setup-*.tmp")), "A write left temporary data behind"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--java", default="java")
    parser.add_argument("--jvm-only", action="store_true")
    parser.add_argument("--missing-metadata", action="store_true")
    args = parser.parse_args()
    if args.jvm_only and args.missing_metadata:
        parser.error("--missing-metadata requires the native executable")

    target = FIXTURE / "target"
    with tempfile.TemporaryDirectory(prefix="Gson persistence ") as scratch:
        root = Path(scratch)
        cwd = root / "foreign working directory"
        cwd.mkdir()
        if not args.jvm_only:
            native_dir = root / "moved application"
            shutil.copytree(target / "app", native_dir)
            native = (str(native_dir / "gson-persistence"), "-XX:MissingRegistrationReportingMode=Exit")
            with zipfile.ZipFile(target / "gson-persistence.jar") as artifact:
                packaged = MODEL_METADATA in artifact.namelist()
            assert packaged != args.missing_metadata, "Fixture JAR has unexpected consumer metadata"
            if args.missing_metadata:
                result = run(native, cwd, "config-write", root / "missing metadata")
                diagnostic = result.stdout + result.stderr
                assert result.returncode == 172, result
                assert "MissingReflectionRegistrationError" in diagnostic, result
                assert MAIN + "$Preferences#<init>()" in diagnostic, result
                assert not list((root / "missing metadata").glob("**/config.json")), result
                print(diagnostic.strip())
                print("Missing consumer metadata produced the expected strict reflection diagnostic")
                check_grid({"native": native}, cwd, root)
                print("Grid file contract passed without consumer metadata")
                return

        deps = (target / "runtime-classpath").read_text().strip()
        java = shutil.which(args.java)
        if java is None:
            parser.error(f"Java executable not found: {args.java}")
        classpath = os.pathsep.join((str(target / "gson-persistence.jar"), deps))
        runtimes = {"JVM": (java, "-cp", classpath, MAIN)}
        if not args.jvm_only:
            runtimes["native"] = native
        check_configuration(runtimes, cwd, root)
        check_grid(runtimes, cwd, root)
        if not args.jvm_only or Path("/proc/locks").is_file():
            check_races(runtimes, cwd, root)
        else:
            print("Interprocess lock observation requires Linux /proc/locks")
        print(f"Configuration and grid file contracts passed ({', '.join(runtimes)})")


if __name__ == "__main__":
    main()
