"""Verify the picture and reference pixel budgets used by the H.264 adapter."""

import argparse
from pathlib import Path
import re
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "rdp-h264/src/main/java/de/neitzel/rdp/h264/H264Dimensions.java"
OPENJML_VERSION = "21.0.30"
METHOD = "de.neitzel.rdp.h264.H264Dimensions.fitsBudget(int,int,int,int)"


def verify(launcher, source, directory, expected_exit, summary):
    """Verify one selected method and require its expected prover result."""
    command = [str(launcher), "--esc", "--progress", "--check-feasibility=precondition,exit",
               "--timeout-method=30", "--method=fitsBudget", str(source)]
    result = subprocess.run(command, cwd=directory, text=True, stdout=subprocess.PIPE,
                            stderr=subprocess.STDOUT, timeout=90)
    print(result.stdout, end="", flush=True)
    if (result.returncode != expected_exit
            or f"Starting proof of {METHOD} with prover" not in result.stdout
            or not re.search(rf"(?m)^\s*{summary}:\s+1\s*$", result.stdout)):
        raise SystemExit(f"Unexpected OpenJML result for fitsBudget: exit {result.returncode}")
    return result.stdout


def main():
    """Prove the production budgets and test removing the reference budget."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("openjml", type=Path, help="path to the release's openjml launcher")
    launcher = parser.parse_args().openjml.resolve()
    version = subprocess.check_output([str(launcher), "--version"], text=True, timeout=15).strip()
    if version != f"openjml {OPENJML_VERSION}":
        raise SystemExit(f"Expected openjml {OPENJML_VERSION}, got {version}")
    print(version, flush=True)

    source = SOURCE.read_text(encoding="utf-8")
    reference_check = " && pixels * Math.max(refs, 1) <= MAX_REFERENCE_PIXELS"
    if source.count(reference_check) != 1:
        raise SystemExit("Cannot locate the reference budget check for the counterexample")
    with tempfile.TemporaryDirectory(prefix="h264-openjml-") as directory:
        # verifies: AVC-04/B
        verify(launcher, SOURCE, directory, 0, "Valid")
        # verifies: AVC-04/C
        counterexample = Path(directory) / SOURCE.name
        counterexample.write_text(source.replace(reference_check, "", 1),
                                  encoding="utf-8")
        diagnostic = verify(launcher, counterexample, directory, 6, "Invalid")
        if "Postcondition:" not in diagnostic:
            raise SystemExit("Expected a failed reference budget postcondition")


if __name__ == "__main__":
    main()
