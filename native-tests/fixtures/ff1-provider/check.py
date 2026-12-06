"""Run the packaged FF1 probe in independent processes from a foreign directory."""

import argparse
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile


def run(command, cwd, environment):
    """Run one probe and return the fingerprint of its generated tweak."""
    result = subprocess.run(command, cwd=cwd, env=environment, text=True,
                            stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                            timeout=30, check=False)
    lines = result.stdout.splitlines()
    markers = {
        "NIST sample 1 encryption and decryption passed",
        "NIST sample 8 encryption and decryption passed",
        "Generated AES-128/192/256 keys and fresh tweak passed",
    }
    fingerprints = [match[1] for line in lines
                    if (match := re.fullmatch(r"Tweak fingerprint ([0-9a-f]{64})", line))]
    if result.returncode or not markers.issubset(lines) or len(fingerprints) != 1:
        raise RuntimeError(f"FF1 probe failed ({result.returncode}):\n{result.stdout}")
    return fingerprints[0]


def main():
    """Compare JVM and native packages without exposing generated keys or tweaks."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--java", default="java", help="Path to the comparison JVM")
    parser.add_argument("--jvm-only", action="store_true", help="Check just the packaged JVM consumer")
    args = parser.parse_args()
    java = shutil.which(args.java)
    if java is None:
        parser.error(f"Java executable unavailable: {args.java}")
    target = Path(__file__).resolve().parent / "target"
    dependencies = (target / "runtime-classpath").read_text().strip().split(os.pathsep)
    paths = [Path(dependency) for dependency in dependencies]
    forbidden = ("/org/openjfx/", "/com/h2database/", "/de/neitzel/lib/data-grid-jdbc/")
    if any(marker in path.as_posix() for path in paths for marker in forbidden):
        raise RuntimeError("The small FF1 consumer classpath contains JavaFX or JDBC dependencies")
    environment = os.environ.copy()
    for variable in ("JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS", "CLASSPATH"):
        environment.pop(variable, None)

    with tempfile.TemporaryDirectory(prefix="FF1 probe ") as temporary:
        root = Path(temporary)
        cwd = root / "foreign working directory"
        cwd.mkdir()
        jar = shutil.copy2(target / "ff1-provider.jar", root)
        classpath = os.pathsep.join([str(jar), *dependencies])
        runtimes = {"JVM": [java, "-cp", classpath, "de.neitzel.lib.nativecheck.ff1.Ff1Probe"]}
        if not args.jvm_only:
            app = root / "moved application"
            shutil.copytree(target / "app", app)
            runtimes["Strict native"] = [str(app / "ff1-provider"), "-XX:MissingRegistrationReportingMode=Exit"]
        fingerprints = set()
        for runtime, command in runtimes.items():
            for _ in range(2):
                fingerprint = run(command, cwd, environment)
                if fingerprint in fingerprints:
                    raise RuntimeError(f"{runtime} repeated a tweak across independent processes")
                fingerprints.add(fingerprint)
            print(f"{runtime}: FF1 known answers, AES key generation and fresh tweaks passed (two processes)")


if __name__ == "__main__":
    main()
