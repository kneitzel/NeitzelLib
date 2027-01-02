"""Verify the hit range and clamping used by the JavaFX desktop view."""

import argparse
from pathlib import Path
import re
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "fx-rdp/src/main/java/de/neitzel/fx/rdp/DesktopCoordinates.java"
OPENJML_VERSION = "21.0.30"
COORDINATES = "de.neitzel.fx.rdp.DesktopCoordinates"


def verify(launcher, method, signature, source, directory, expected_exit, summary):
    """Verify one selected method and require its expected prover result."""
    command = [str(launcher), "--esc", "--progress", "--fpreal=false",
               "--check-feasibility=precondition,exit",
               "--timeout-method=30", f"--method={method}", str(source)]
    result = subprocess.run(command, cwd=directory, text=True, stdout=subprocess.PIPE,
                            stderr=subprocess.STDOUT, timeout=90)
    print(result.stdout, end="", flush=True)
    if (result.returncode != expected_exit
            or f"Starting proof of {COORDINATES}.{signature} with prover" not in result.stdout
            or not re.search(rf"(?m)^\s*{summary}:\s+1\s*$", result.stdout)):
        raise SystemExit(f"Unexpected OpenJML result for {method}: exit {result.returncode}")
    return result.stdout


def main():
    """Prove the production range checks and reject the missing upper clamp."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("openjml", type=Path, help="path to the release's openjml launcher")
    launcher = parser.parse_args().openjml.resolve()
    version = subprocess.check_output([str(launcher), "--version"], text=True, timeout=15).strip()
    if version != f"openjml {OPENJML_VERSION}":
        raise SystemExit(f"Expected openjml {OPENJML_VERSION}, got {version}")
    print(version, flush=True)

    source = SOURCE.read_text(encoding="utf-8")
    clamp = "return Math.min(Math.max(pixel, 0), size - 1);"
    if source.count(clamp) != 1:
        raise SystemExit("Cannot locate the upper clamp for the counterexample")
    with tempfile.TemporaryDirectory(prefix="fx-rdp-openjml-") as directory:
        # verifies: DESKTOP-01/B
        verify(launcher, "outside", "outside(double,double,double)", SOURCE, directory, 0, "Valid")
        verify(launcher, "clampPixel", "clampPixel(int,int)", SOURCE, directory, 0, "Valid")
        # verifies: DESKTOP-01/C
        counterexample = Path(directory) / SOURCE.name
        counterexample.write_text(source.replace(clamp, "return Math.max(pixel, 0);", 1),
                                  encoding="utf-8")
        diagnostic = verify(launcher, "clampPixel", "clampPixel(int,int)",
                            counterexample, directory, 6, "Invalid")
        if "Postcondition:" not in diagnostic:
            raise SystemExit("Expected a failed desktop bounds postcondition")


if __name__ == "__main__":
    main()
