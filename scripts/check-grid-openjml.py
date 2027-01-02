"""Verify paging arithmetic and reject constructor and offset counterexamples."""

import argparse
from pathlib import Path
import tempfile

from openjml_result import require_version, verify

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "data-grid/src/main/java/de/neitzel/grid/PageRequest.java"
OPENJML_VERSION = "21.0.30"
PAGED = "de.neitzel.grid.PageRequest.Paged"


def main():
    """Prove each production method and check its mutation in isolation."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("openjml", type=Path, help="path to the release's openjml launcher")
    launcher = parser.parse_args().openjml.resolve()
    require_version(launcher, OPENJML_VERSION)
    command = [str(launcher), "--esc", "--progress", "--check-feasibility=all", "--timeout-method=30"]

    source = SOURCE.read_text(encoding="utf-8")
    guard = "            Math.multiplyExact(pageIndex, (long) pageSize);\n"
    offset = "return Math.multiplyExact(pageIndex, (long) pageSize);"
    if source.count(guard) != 1:
        raise SystemExit("Cannot locate the constructor overflow check for the counterexample")
    if source.count(offset) != 1:
        raise SystemExit("Cannot locate the offset calculation for the counterexample")

    constructor_method = f"{PAGED}.Paged(long,int)"
    offset_method = f"{PAGED}.offset()"
    with tempfile.TemporaryDirectory(prefix="grid-openjml-") as directory:
        # verifies: GRID-06/B
        verify(command, constructor_method, SOURCE, directory, selector="Paged(long,int)")
        verify(command, offset_method, SOURCE, directory, selector="offset()")
        # verifies: GRID-06/C
        mutated = Path(directory) / SOURCE.name
        mutated.write_text(source.replace(guard, "", 1), encoding="utf-8")
        verify(command, constructor_method, mutated, directory,
               selector="Paged(long,int)", counterexample="InvariantExit")
        # verifies: GRID-06/D
        mutated.write_text(source.replace(offset, "return 0;", 1), encoding="utf-8")
        verify(command, offset_method, mutated, directory, selector="offset()", counterexample="Postcondition")


if __name__ == "__main__":
    main()
