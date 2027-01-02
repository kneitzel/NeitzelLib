"""Verify chess model coordinates or displayed board orientation."""

import argparse
from pathlib import Path
import re
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "chess/src/main/java/de/neitzel/chess/Square.java"
ORIENTATION = ROOT / "chessfx/src/main/java/de/neitzel/chessfx/BoardOrientation.java"
ORIENTATION_PROOF = ROOT / "scripts/openjml/BoardOrientationProof.java"
OPENJML_VERSION = "21.0.30"
SQUARE = "de.neitzel.chess.Square"
BOARD = "de.neitzel.chessfx.BoardOrientation"


def verify(launcher, method, signature, sources, directory, expected_exit, summary):
    """Verify one selected method and require its expected prover result."""
    command = [str(launcher), "--esc", "--progress", "--check-feasibility=precondition,exit",
               "--timeout-method=30", f"--method={method}", *map(str, sources)]
    result = subprocess.run(command, cwd=directory, text=True, stdout=subprocess.PIPE,
                            stderr=subprocess.STDOUT, timeout=90)
    print(result.stdout, end="", flush=True)
    if (result.returncode != expected_exit
            or f"Starting proof of {signature} with prover" not in result.stdout
            or not re.search(rf"(?m)^\s*{summary}:\s+1\s*$", result.stdout)):
        raise SystemExit(f"Unexpected OpenJML result for {method}: exit {result.returncode}")
    return result.stdout


def verify_square(launcher, directory):
    """Prove coordinate construction and parsing, then test a mutated constructor."""
    source = SOURCE.read_text(encoding="utf-8")
    guard = "if (file < 0 || file >= 8 || rank < 0 || rank >= 8)"
    if source.count(guard) != 1:
        raise SystemExit("Cannot locate the bounds check for the counterexample")
    # verifies: CHESS-12/B
    verify(launcher, "Square(int,int)", f"{SQUARE}.Square(int,int)", [SOURCE], directory, 0, "Valid")
    verify(launcher, "parse", f"{SQUARE}.parse(String)", [SOURCE], directory, 0, "Valid")
    # verifies: CHESS-12/C
    counterexample = Path(directory) / SOURCE.name
    counterexample.write_text(source.replace(guard, guard.replace("file >= 8", "file > 8"), 1),
                              encoding="utf-8")
    diagnostic = verify(launcher, "Square(int,int)", f"{SQUARE}.Square(int,int)", [counterexample],
                        directory, 6, "Invalid")
    if "InvariantExit:" not in diagnostic and "ExceptionalPostcondition:" not in diagnostic:
        raise SystemExit("Expected a failed invariant or exception contract at constructor exit")


def verify_orientation(launcher, directory):
    """Prove exact mappings, both round trips, and rejection of a wrong axis."""
    square_at = f"{BOARD}.squareAt(int,int)"
    sources = [SOURCE, ORIENTATION]
    # verifies: BOARD-05/B
    verify(launcher, "squareAt", square_at, sources, directory, 0, "Valid")
    for method in ("columnOf", "rowOf"):
        verify(launcher, method, f"{BOARD}.{method}({SQUARE})", sources, directory, 0, "Valid")
    signature = f"{BOARD}Proof.roundTripSquare({BOARD},{SQUARE})"
    verify(launcher, "roundTripSquare", signature, [*sources, ORIENTATION_PROOF], directory, 0, "Valid")

    # verifies: BOARD-05/C
    source = ORIENTATION.read_text(encoding="utf-8")
    original = "case BLACK -> new Square(7 - column, row);"
    if source.count(original) != 1:
        raise SystemExit("Cannot locate Black's column mapping for the counterexample")
    counterexample = Path(directory) / ORIENTATION.name
    counterexample.write_text(source.replace(original, "case BLACK -> new Square(column, row);", 1),
                              encoding="utf-8")
    diagnostic = verify(launcher, "squareAt", square_at, [SOURCE, counterexample], directory, 6, "Invalid")
    if "Postcondition:" not in diagnostic:
        raise SystemExit("Expected a failed orientation postcondition")


def main():
    """Select the chess-model proof or the chessfx orientation proof."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("openjml", type=Path, help="path to the release's openjml launcher")
    parser.add_argument("--orientation", action="store_true", help="check the chessfx board orientation")
    args = parser.parse_args()
    launcher = args.openjml.resolve()
    version = subprocess.check_output([str(launcher), "--version"], text=True, timeout=15).strip()
    if version != f"openjml {OPENJML_VERSION}":
        raise SystemExit(f"Expected openjml {OPENJML_VERSION}, got {version}")
    print(version, flush=True)

    with tempfile.TemporaryDirectory(prefix="chess-openjml-") as directory:
        if args.orientation:
            verify_orientation(launcher, directory)
        else:
            verify_square(launcher, directory)


if __name__ == "__main__":
    main()
