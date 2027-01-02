"""Verify primitive array searches or string truncation with OpenJML."""

import argparse
from pathlib import Path
import re
import subprocess
import tempfile
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "core/src/main/java/de/neitzel/core/util/ArrayUtils.java"
STRINGS = SOURCE.with_name("Strings.java")
OPENJML_VERSION = "21.0.30"
PRIMITIVE_TYPES = ("char", "int", "long")


def default_jspecify_jar():
    """Resolve the project's JSpecify version in the standard Maven cache."""
    project = ET.parse(ROOT / "core/pom.xml")
    version = project.findtext("{*}properties/{*}jspecify.version")
    return Path.home() / ".m2/repository/org/jspecify/jspecify" / version / f"jspecify-{version}.jar"


def make_counterexample(source, primitive):
    """Shorten the selected loop in a copy so it skips the last array element."""
    declaration = f"public static boolean contains({primitive}[] array, {primitive} ch) {{"
    before, found, after = source.partition(declaration)
    body, end, rest = after.partition("\n    }")
    bound = "index < array.length; index++"
    if not found or not end or body.count(bound) != 1:
        raise SystemExit(f"Cannot locate the {primitive} search loop for the counterexample")
    return before + found + body.replace(bound, "index < array.length - 1; index++") + end + rest


def verify(command, method, source, directory, expected_exit, summary, selector=None):
    """Require the selected proof result, not just a successful tool invocation."""
    result = subprocess.run([*command, f"--method={selector or method}", str(source)], cwd=directory, text=True,
                            stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=90)
    print(result.stdout, end="", flush=True)
    if (result.returncode != expected_exit
            or f"Starting proof of {method}" not in result.stdout
            or not re.search(rf"(?m)^\s*{summary}:\s+1\s*$", result.stdout)):
        raise SystemExit(f"Unexpected OpenJML result for {method}: exit {result.returncode}")
    return result.stdout


def check_strings(launcher, annotation_jar, lombok_jar, directory):
    """Prove truncation and test a suffix of the same length as the required prefix."""
    method = "de.neitzel.core.util.Strings.truncate(String,int)"
    command = [str(launcher), "--esc", "--progress", "--check-feasibility=precondition,exit",
               "--timeout-method=30", "-proc:none", "-cp", f"{annotation_jar}:{lombok_jar}"]
    # verifies: CORE-14/H
    verify(command, method, STRINGS, directory, expected_exit=0, summary="Valid", selector="truncate")
    source = STRINGS.read_text(encoding="utf-8")
    return_line = "        return text.length() <= maxLength ? text : text.substring(0, maxLength);"
    if source.count(return_line) != 1:
        raise SystemExit("Cannot locate the prefix expression for the counterexample")
    suffix_case = ("        if (maxLength == 1 && text.length() == 2"
                   " && text.charAt(0) == 'a' && text.charAt(1) == 'b') return \"b\";")
    counterexample = Path(directory) / STRINGS.name
    counterexample.write_text(source.replace(return_line, f"{suffix_case}\n{return_line}"), encoding="utf-8")
    # verifies: CORE-14/I
    diagnostic = verify(command, method, counterexample, directory,
                        expected_exit=6, summary="Invalid", selector="truncate")
    if "Postcondition:" not in diagnostic:
        raise SystemExit("Expected the suffix to violate the prefix postcondition")


def main():
    """Run the selected proof and counterexample outside the Maven build."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("openjml", type=Path, help="path to the release's openjml launcher")
    parser.add_argument("--jspecify-jar", type=Path, help="override the JSpecify JAR from the Maven cache")
    parser.add_argument("--strings", action="store_true", help="select string truncation instead of array search")
    parser.add_argument("--lombok-jar", type=Path, help="override the annotation JAR for --strings")
    args = parser.parse_args()
    launcher = args.openjml.resolve()
    annotation_jar = (args.jspecify_jar or default_jspecify_jar()).resolve()
    if not annotation_jar.is_file():
        parser.error(f"JSpecify JAR not found at {annotation_jar}; build core or pass --jspecify-jar")

    version = subprocess.check_output([str(launcher), "--version"], text=True, timeout=15).strip()
    if version != f"openjml {OPENJML_VERSION}":
        raise SystemExit(f"Expected openjml {OPENJML_VERSION}, got {version}")
    print(version, flush=True)
    if args.strings:
        project = ET.parse(ROOT / "pom.xml")
        lombok_version = project.findtext("{*}properties/{*}lombok.version")
        default_lombok = (Path.home() / ".m2/repository/org/projectlombok/lombok"
                          / lombok_version / f"lombok-{lombok_version}.jar")
        lombok_jar = (args.lombok_jar or default_lombok).resolve()
        if not lombok_jar.is_file():
            parser.error(f"Lombok JAR not found at {lombok_jar}; build core or pass --lombok-jar")
        with tempfile.TemporaryDirectory(prefix="strings-openjml-") as directory:
            check_strings(launcher, annotation_jar, lombok_jar, directory)
        return
    command = [str(launcher), "--esc", "--progress", "--check-feasibility=all",
               "--timeout-method=30", "-cp", str(annotation_jar)]

    source = SOURCE.read_text(encoding="utf-8")
    with tempfile.TemporaryDirectory(prefix="core-openjml-") as directory:
        counterexample = Path(directory) / SOURCE.name
        for primitive in PRIMITIVE_TYPES:
            method = f"de.neitzel.core.util.ArrayUtils.contains({primitive}[],{primitive})"
            # verifies: CORE-15/B
            verify(command, method, SOURCE, directory, expected_exit=0, summary="Valid")
            # verifies: CORE-15/C
            counterexample.write_text(make_counterexample(source, primitive), encoding="utf-8")
            diagnostic = verify(command, method, counterexample, directory,
                                expected_exit=6, summary="Invalid")
            if "Postcondition:" not in diagnostic:
                raise SystemExit(f"Expected a failed postcondition for {method}")


if __name__ == "__main__":
    main()
