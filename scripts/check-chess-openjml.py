"""Verify board coordinates and reject an out-of-bounds constructor."""

import argparse
from pathlib import Path
import re
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "chess/src/main/java/de/neitzel/chess/Square.java"
OPENJML_VERSION = "21.0.30"
SQUARE = "de.neitzel.chess.Square"


def verify(launcher, method, signature, source, directory, expected_exit, summary):
    """Verify one selected method and require its expected prover result."""
    command = [str(launcher), "--esc", "--progress", "--check-feasibility=precondition,exit",
               "--timeout-method=30", f"--method={method}", str(source)]
    result = subprocess.run(command, cwd=directory, text=True, stdout=subprocess.PIPE,
                            stderr=subprocess.STDOUT, timeout=90)
    print(result.stdout, end="", flush=True)
    if (result.returncode != expected_exit
            or f"Starting proof of {SQUARE}.{signature}" not in result.stdout
            or not re.search(rf"(?m)^\s*{summary}:\s+1\s*$", result.stdout)):
        raise SystemExit(f"Unexpected OpenJML result for {method}: exit {result.returncode}")
    return result.stdout


def main():
    """Prove coordinate construction and parsing, then test a mutated constructor."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("openjml", type=Path, help="path to the release's openjml launcher")
    launcher = parser.parse_args().openjml.resolve()
    version = subprocess.check_output([str(launcher), "--version"], text=True, timeout=15).strip()
    if version != f"openjml {OPENJML_VERSION}":
        raise SystemExit(f"Expected openjml {OPENJML_VERSION}, got {version}")
    print(version, flush=True)

    source = SOURCE.read_text(encoding="utf-8")
    guard = "if (file < 0 || file >= 8 || rank < 0 || rank >= 8)"
    if source.count(guard) != 1:
        raise SystemExit("Cannot locate the bounds check for the counterexample")
    with tempfile.TemporaryDirectory(prefix="chess-openjml-") as directory:
        # verifies: CHESS-12/B
        verify(launcher, "Square(int,int)", "Square(int,int)", SOURCE, directory, 0, "Valid")
        verify(launcher, "parse", "parse(String)", SOURCE, directory, 0, "Valid")
        # verifies: CHESS-12/C
        counterexample = Path(directory) / SOURCE.name
        counterexample.write_text(source.replace(guard, guard.replace("file >= 8", "file > 8"), 1),
                                  encoding="utf-8")
        diagnostic = verify(launcher, "Square(int,int)", "Square(int,int)", counterexample,
                            directory, 6, "Invalid")
        if "InvariantExit:" not in diagnostic and "ExceptionalPostcondition:" not in diagnostic:
            raise SystemExit("Expected a failed invariant or exception contract at constructor exit")


if __name__ == "__main__":
    main()
