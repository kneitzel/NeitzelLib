"""Verify the integer search and a controlled counterexample with OpenJML."""

import argparse
from pathlib import Path
import re
import subprocess
import tempfile
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "core/src/main/java/de/neitzel/core/util/ArrayUtils.java"
OPENJML_VERSION = "21.0.30"
METHOD = "de.neitzel.core.util.ArrayUtils.contains(int[],int)"


def default_jspecify_jar():
    """Resolve the project's JSpecify version in the standard Maven cache."""
    project = ET.parse(ROOT / "core/pom.xml")
    version = project.findtext("{*}properties/{*}jspecify.version")
    return Path.home() / ".m2/repository/org/jspecify/jspecify" / version / f"jspecify-{version}.jar"


def make_counterexample(source):
    """Shorten the integer loop in a copy so it skips the last array element."""
    declaration = "public static boolean contains(int[] array, int ch) {"
    before, found, after = source.partition(declaration)
    body, end, rest = after.partition("\n    }")
    bound = "index < array.length; index++"
    if not found or not end or body.count(bound) != 1:
        raise SystemExit("Cannot locate the integer search loop for the counterexample")
    return before + found + body.replace(bound, "index < array.length - 1; index++") + end + rest


def verify(command, source, directory, expected_exit, summary):
    """Require the selected proof result, not just a successful tool invocation."""
    result = subprocess.run([*command, str(source)], cwd=directory, text=True,
                            stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=90)
    print(result.stdout, end="", flush=True)
    if (result.returncode != expected_exit
            or f"Starting proof of {METHOD}" not in result.stdout
            or not re.search(rf"(?m)^\s*{summary}:\s+1\s*$", result.stdout)):
        raise SystemExit(f"Unexpected OpenJML result for {source.name}: exit {result.returncode}")
    return result.stdout


def main():
    """Run the proof and the mutating counterexample outside the Maven build."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("openjml", type=Path, help="path to the release's openjml launcher")
    parser.add_argument("--jspecify-jar", type=Path, help="override the JSpecify JAR from the Maven cache")
    args = parser.parse_args()
    launcher = args.openjml.resolve()
    annotation_jar = (args.jspecify_jar or default_jspecify_jar()).resolve()
    if not annotation_jar.is_file():
        parser.error(f"JSpecify JAR not found at {annotation_jar}; build core or pass --jspecify-jar")

    version = subprocess.check_output([str(launcher), "--version"], text=True, timeout=15).strip()
    if version != f"openjml {OPENJML_VERSION}":
        raise SystemExit(f"Expected openjml {OPENJML_VERSION}, got {version}")
    print(version, flush=True)
    command = [str(launcher), "--esc", "--progress", "--check-feasibility=all",
               "--timeout-method=30", f"--method={METHOD}", "-cp", str(annotation_jar)]

    with tempfile.TemporaryDirectory(prefix="core-openjml-") as directory:
        # verifies: CORE-15/B
        verify(command, SOURCE, directory, expected_exit=0, summary="Valid")
        # verifies: CORE-15/C
        counterexample = Path(directory) / SOURCE.name
        counterexample.write_text(make_counterexample(SOURCE.read_text(encoding="utf-8")), encoding="utf-8")
        diagnostic = verify(command, counterexample, directory, expected_exit=6, summary="Invalid")
        if "Postcondition:" not in diagnostic:
            raise SystemExit("Expected a failed postcondition for the counterexample")


if __name__ == "__main__":
    main()
