"""Verify the ComponentData instance slot and reject an overwrite counterexample."""

import argparse
from pathlib import Path
import re
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "injection/src/main/java/de/neitzel/injection/ComponentData.java"
SCOPE = SOURCE.with_name("Scope.java")
METHOD = "de.neitzel.injection.ComponentData.setInstance(@Nullable Object)"
OPENJML_VERSION = "21.0.30"


def verify(launcher, lombok, source, directory, expected_exit, summary):
    """Verify the production method and check the reported proof result."""
    command = [str(launcher), "--esc", "--progress", "--check-feasibility=precondition,exit",
               "--timeout-method=30", "--method=setInstance", "-proc:none",
               "--class-path", str(lombok), str(source), str(SCOPE)]
    result = subprocess.run(command, cwd=directory, text=True, stdout=subprocess.PIPE,
                            stderr=subprocess.STDOUT, timeout=100)
    print(result.stdout, end="", flush=True)
    if (result.returncode != expected_exit
            or f"Starting proof of {METHOD} with prover" not in result.stdout
            or not re.search(rf"(?m)^\s*{summary}:\s+1\s*$", result.stdout)):
        raise SystemExit(f"Unexpected OpenJML result for setInstance: exit {result.returncode}")
    return result.stdout


def main():
    """Check the instance-slot contract and remove its overwrite guard in a temporary copy."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("openjml", type=Path, help="path to the release's openjml launcher")
    parser.add_argument("lombok", type=Path, help="path to the Maven build's Lombok JAR")
    args = parser.parse_args()
    launcher = args.openjml.resolve()
    lombok = args.lombok.resolve(strict=True)
    version = subprocess.check_output([str(launcher), "--version"], text=True, timeout=15).strip()
    if version != f"openjml {OPENJML_VERSION}":
        raise SystemExit(f"Expected openjml {OPENJML_VERSION}, got {version}")
    print(version, flush=True)

    source = SOURCE.read_text(encoding="utf-8")
    guard = (
        "        if (this.instance != null) {\n"
        "            throw new IllegalStateException(\"Instance already set for singleton: \" + type.getName());\n"
        "        }\n"
    )
    if source.count(guard) != 1:
        raise SystemExit("Cannot locate the singleton guard for the counterexample")
    with tempfile.TemporaryDirectory(prefix="injection-openjml-") as directory:
        # verifies: INJECT-03/B
        verify(launcher, lombok, SOURCE, directory, 0, "Valid")
        # verifies: INJECT-03/C
        counterexample = Path(directory) / SOURCE.name
        counterexample.write_text(source.replace(guard, "", 1), encoding="utf-8")
        diagnostic = verify(launcher, lombok, counterexample, directory, 6, "Invalid")
        if "ExceptionalPostcondition:" not in diagnostic and "Assignable:" not in diagnostic:
            raise SystemExit("Expected a failed exception contract or frame")


if __name__ == "__main__":
    main()
