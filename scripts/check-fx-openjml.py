"""Verify the floating-point dimensions accepted in a docking snapshot."""

import argparse
from pathlib import Path
import re
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "fx/src/main/java/de/neitzel/fx/docking/DockSnapshotGeometry.java"
OPENJML_VERSION = "21.0.30"
GEOMETRY = "de.neitzel.fx.docking.DockSnapshotGeometry"


def verify(launcher, method, source, directory, expected_exit, summary):
    """Verify one selected method and require its expected prover result."""
    command = [str(launcher), "--esc", "--progress", "--fpreal=false",
               "--check-feasibility=precondition,exit",
               "--timeout-method=30", f"--method={method}", str(source)]
    result = subprocess.run(command, cwd=directory, text=True, stdout=subprocess.PIPE,
                            stderr=subprocess.STDOUT, timeout=90)
    print(result.stdout, end="", flush=True)
    if (result.returncode != expected_exit
            or f"Starting proof of {GEOMETRY}.{method}(double) with prover" not in result.stdout
            or not re.search(rf"(?m)^\s*{summary}:\s+1\s*$", result.stdout)):
        raise SystemExit(f"Unexpected OpenJML result for {method}: exit {result.returncode}")
    return result.stdout


def main():
    """Prove the production predicates and reject zero and infinity counterexamples."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("openjml", type=Path, help="path to the release's openjml launcher")
    launcher = parser.parse_args().openjml.resolve()
    version = subprocess.check_output([str(launcher), "--version"], text=True, timeout=15).strip()
    if version != f"openjml {OPENJML_VERSION}":
        raise SystemExit(f"Expected openjml {OPENJML_VERSION}, got {version}")
    print(version, flush=True)

    source = SOURCE.read_text(encoding="utf-8")
    comparison = "return Double.isFinite(value) && value > 0;"
    if source.count(comparison) != 1:
        raise SystemExit("Cannot locate the dimension predicate for the counterexamples")
    with tempfile.TemporaryDirectory(prefix="fx-openjml-") as directory:
        # verifies: FX-12/B
        verify(launcher, "positive", SOURCE, directory, 0, "Valid")
        verify(launcher, "extent", SOURCE, directory, 0, "Valid")
        # verifies: FX-12/C
        counterexample = Path(directory) / SOURCE.name
        for description, mutation in (
                ("allow zero", "return Double.isFinite(value) && value >= 0;"),
                ("allow infinity", "return value > 0;")):
            print(f"Counterexample: {description}", flush=True)
            counterexample.write_text(source.replace(comparison, mutation, 1), encoding="utf-8")
            diagnostic = verify(launcher, "positive", counterexample, directory, 6, "Invalid")
            if "Postcondition:" not in diagnostic:
                raise SystemExit(f"Expected a failed dimension contract: {description}")


if __name__ == "__main__":
    main()
