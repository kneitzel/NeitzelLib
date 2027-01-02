"""Verify the pixel count used for desktop graphics buffers."""

import argparse
from pathlib import Path
import re
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "rdp/src/main/java/de/neitzel/rdp/GraphicsDimensions.java"
OPENJML_VERSION = "21.0.30"
METHOD = "de.neitzel.rdp.GraphicsDimensions.pixelCount(int,int,int)"


def verify(launcher, source, directory, expected_exit, summary):
    """Verify one selected method and require its expected prover result."""
    command = [str(launcher), "--esc", "--progress", "--check-feasibility=precondition,exit",
               "--timeout-method=30", "--method=pixelCount", str(source)]
    result = subprocess.run(command, cwd=directory, text=True, stdout=subprocess.PIPE,
                            stderr=subprocess.STDOUT, timeout=90)
    print(result.stdout, end="", flush=True)
    if (result.returncode != expected_exit
            or f"Starting proof of {METHOD} with prover" not in result.stdout
            or not re.search(rf"(?m)^\s*{summary}:\s+1\s*$", result.stdout)):
        raise SystemExit(f"Unexpected OpenJML result for pixelCount: exit {result.returncode}")
    return result.stdout


def main():
    """Prove the production pixel count and test removing its budget comparison."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("openjml", type=Path, help="path to the release's openjml launcher")
    launcher = parser.parse_args().openjml.resolve()
    version = subprocess.check_output([str(launcher), "--version"], text=True, timeout=15).strip()
    if version != f"openjml {OPENJML_VERSION}":
        raise SystemExit(f"Expected openjml {OPENJML_VERSION}, got {version}")
    print(version, flush=True)

    source = SOURCE.read_text(encoding="utf-8")
    return_statement = "return pixels > maxPixels ? 0 : (int) pixels;"
    if source.count(return_statement) != 1:
        raise SystemExit("Cannot locate the pixel budget check for the counterexample")
    with tempfile.TemporaryDirectory(prefix="rdp-openjml-") as directory:
        # verifies: RDP-05/B
        verify(launcher, SOURCE, directory, 0, "Valid")
        # verifies: RDP-05/C
        counterexample = Path(directory) / SOURCE.name
        counterexample.write_text(source.replace(return_statement, "return (int) pixels;", 1),
                                  encoding="utf-8")
        diagnostic = verify(launcher, counterexample, directory, 6, "Invalid")
        if "Postcondition:" not in diagnostic:
            raise SystemExit("Expected a failed pixel budget postcondition")


if __name__ == "__main__":
    main()
