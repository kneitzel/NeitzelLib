"""Verify the JDBC page boundary and reject an inclusive comparison."""

import argparse
from pathlib import Path
import re
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "data-grid-jdbc/src/main/java/de/neitzel/grid/jdbc/JdbcPaging.java"
OPENJML_VERSION = "21.0.30"
METHOD = "de.neitzel.grid.jdbc.JdbcPaging.hasMore(long,long,int)"


def verify(launcher, source, directory, expected_exit, summary):
    """Verify one selected method and require its expected prover result."""
    command = [str(launcher), "--esc", "--progress", "--check-feasibility=all",
               "--timeout-method=30", "--method=hasMore", str(source)]
    result = subprocess.run(command, cwd=directory, text=True, stdout=subprocess.PIPE,
                            stderr=subprocess.STDOUT, timeout=90)
    print(result.stdout, end="", flush=True)
    if (result.returncode != expected_exit
            or f"Starting proof of {METHOD} with prover" not in result.stdout
            or not re.search(rf"(?m)^\s*{summary}:\s+1\s*$", result.stdout)):
        raise SystemExit(f"Unexpected OpenJML result for hasMore: exit {result.returncode}")
    return result.stdout


def main():
    """Prove the production calculation and check its mutated comparison in isolation."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("openjml", type=Path, help="path to the release's openjml launcher")
    launcher = parser.parse_args().openjml.resolve()
    version = subprocess.check_output([str(launcher), "--version"], text=True, timeout=15).strip()
    if version != f"openjml {OPENJML_VERSION}":
        raise SystemExit(f"Expected openjml {OPENJML_VERSION}, got {version}")
    print(version, flush=True)

    source = SOURCE.read_text(encoding="utf-8")
    comparison = "return count - offset > pageSize;"
    if source.count(comparison) != 1:
        raise SystemExit("Cannot locate the page boundary for the counterexample")
    with tempfile.TemporaryDirectory(prefix="jdbc-openjml-") as directory:
        # verifies: JDBC-03/B
        verify(launcher, SOURCE, directory, 0, "Valid")
        # verifies: JDBC-03/C
        counterexample = Path(directory) / SOURCE.name
        counterexample.write_text(source.replace(comparison, "return count - offset >= pageSize;", 1),
                                  encoding="utf-8")
        diagnostic = verify(launcher, counterexample, directory, 6, "Invalid")
        if "Postcondition:" not in diagnostic:
            raise SystemExit("Expected a failed page boundary postcondition")


if __name__ == "__main__":
    main()
