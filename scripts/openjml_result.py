"""Interpret a single method proof from the pinned OpenJML command line."""

import re
import subprocess

SUMMARY_ROW = re.compile(r"(?m)^[ \t]*(Valid|Invalid|Infeasible|Timeout|Error):[ \t]+(\d+)[ \t]*$")


def run_openjml(command, description, timeout, directory=None):
    """Run the command or report a launcher failure or process timeout."""
    try:
        return subprocess.run(command, cwd=directory, text=True, stdout=subprocess.PIPE,
                              stderr=subprocess.STDOUT, timeout=timeout)
    except subprocess.TimeoutExpired as error:
        if error.stdout:
            print(error.stdout.decode(errors="replace"), end="", flush=True)
        raise SystemExit(f"OpenJML process timeout for {description} ({timeout} s)") from error
    except OSError as error:
        raise SystemExit(f"OpenJML infrastructure failure for {description}: {error}") from error


def require_version(launcher, expected):
    """Check that the tool matches the version used for the proof."""
    result = run_openjml([str(launcher), "--version"], "version check", timeout=15)
    version = result.stdout.strip()
    if result.returncode or version != f"openjml {expected}":
        raise SystemExit(f"OpenJML setup failure: expected openjml {expected}, "
                         f"got {version!r} (exit {result.returncode})")
    print(version, flush=True)


def verify(command, method, source, directory, *, selector=None, counterexample=None):
    """Require one completed proof or a counterexample of the specified kind."""
    result = run_openjml([*command, f"--method={selector or method}", str(source)],
                         method, timeout=90, directory=directory)
    print(result.stdout, end="", flush=True)
    summary = dict((kind, int(count)) for kind, count in SUMMARY_ROW.findall(result.stdout))

    if summary.get("Timeout"):
        raise SystemExit(f"OpenJML proof timeout for {method}")
    if result.returncode not in (0, 6) or summary.get("Error"):
        raise SystemExit(f"OpenJML tool or compilation failure for {method} (exit {result.returncode})")
    if summary.get("Infeasible"):
        raise SystemExit(f"OpenJML assumptions infeasible for {method}")
    if (f"Starting proof of {method} with prover " not in result.stdout
            or f"Completed proof of {method} with prover " not in result.stdout
            or len(summary) != 5 or sum(summary.values()) == 0):
        raise SystemExit(f"No completed OpenJML proof for {method}")

    expected_exit, expected_result = (0, "Valid") if counterexample is None else (6, "Invalid")
    if result.returncode != expected_exit or sum(summary.values()) != 1 or summary[expected_result] != 1:
        raise SystemExit(f"OpenJML expected one {expected_result.lower()} result for {method} "
                         f"(exit {result.returncode}, summary {summary})")
    if counterexample is not None and f"({counterexample}:" not in result.stdout:
        raise SystemExit(f"Wrong OpenJML counterexample diagnosis for {method}, expected {counterexample}")
