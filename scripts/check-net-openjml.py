"""Verify the dependency interval used by the JMAP batch planner."""

import argparse
from pathlib import Path
import re
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "net/src/main/java/de/neitzel/net/jmap/BatchIntervals.java"
OPENJML_VERSION = "21.0.30"
METHOD = "de.neitzel.net.jmap.BatchIntervals.groupStart(int[],int)"


def verify(launcher, source, directory, expected_exit, summary):
    """Verify one selected method and require its expected prover result."""
    command = [str(launcher), "--esc", "--progress", "--check-feasibility=precondition,exit",
               "--timeout-method=30", "--method=groupStart", str(source)]
    result = subprocess.run(command, cwd=directory, text=True, stdout=subprocess.PIPE,
                            stderr=subprocess.STDOUT, timeout=90)
    print(result.stdout, end="", flush=True)
    if (result.returncode != expected_exit
            or f"Starting proof of {METHOD} with prover" not in result.stdout
            or not re.search(rf"(?m)^\s*{summary}:\s+1\s*$", result.stdout)):
        raise SystemExit(f"Unexpected OpenJML result for groupStart: exit {result.returncode}")
    return result.stdout


def main():
    """Prove closure and progress, then test ignoring the earlier boundary."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("openjml", type=Path, help="path to the release's openjml launcher")
    launcher = parser.parse_args().openjml.resolve()
    version = subprocess.check_output([str(launcher), "--version"], text=True, timeout=15).strip()
    if version != f"openjml {OPENJML_VERSION}":
        raise SystemExit(f"Expected openjml {OPENJML_VERSION}, got {version}")
    print(version, flush=True)

    source = SOURCE.read_text(encoding="utf-8")
    return_statement = "return start;"
    if source.count(return_statement) != 1:
        raise SystemExit("Cannot locate the group start for the counterexample")
    with tempfile.TemporaryDirectory(prefix="net-openjml-") as directory:
        # verifies: NETWORK-13/B
        verify(launcher, SOURCE, directory, 0, "Valid")
        # verifies: NETWORK-13/C
        counterexample = Path(directory) / SOURCE.name
        counterexample.write_text(source.replace(return_statement, "return end - 1;", 1),
                                  encoding="utf-8")
        diagnostic = verify(launcher, counterexample, directory, 6, "Invalid")
        if "Postcondition:" not in diagnostic:
            raise SystemExit("Expected a failed group closure postcondition")


if __name__ == "__main__":
    main()
