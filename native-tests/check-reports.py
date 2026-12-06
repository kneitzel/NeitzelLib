"""Require fresh successful case reports from each requested runtime."""

import argparse
from fnmatch import fnmatchcase
from pathlib import Path
import shutil
import sys
import xml.etree.ElementTree as ET


PACKAGE = "de.neitzel.lib.nativecheck"
CONTRACTS = {
    (f"{PACKAGE}.GroupingContractTest", "groupsRowsByCategory"),
    (f"{PACKAGE}.GroupingContractTest", "preservesExpectedRuntimeValue"),
    (f"{PACKAGE}.GridQueryContractTest", "publishesFilteredPagesWithStableKeys"),
    (f"{PACKAGE}.GridQueryContractTest", "publishesAnEmptyFilteredPage"),
    (f"{PACKAGE}.GridQueryContractTest", "suppressesLatePagesAfterANewerRequest"),
}
DISTRIBUTION = {
    (f"{PACKAGE}.PackagedAppIT", "readsValueFromPackagedApp"),
    (f"{PACKAGE}.PackagedAppIT", "terminatesTimedOutProcessTree"),
}
FX_DISTRIBUTION = {
    (f"{PACKAGE}.PackagedFxAppIT", "submitsTextInPackagedFxWindow"),
    (f"{PACKAGE}.PackagedFxAppIT", "reportsJavaFxEventFailure"),
}
JDBC_CONTRACTS = {
    ("de.neitzel.fx.example.grid.JdbcProductTest", "everyOperatorAndUnicodeExactChecklistAndOrderingAgree"),
    ("de.neitzel.fx.example.grid.JdbcProductTest", "unsupportedAndInvalidSemanticsFailBeforeBorrowing"),
    ("de.neitzel.fx.example.grid.JdbcProductTest", "snapshotContainsCountAndRowsDespiteConcurrentWriter"),
    ("de.neitzel.fx.example.grid.JdbcProductTest", "allWarningClosesResourcesAndRecountsOnApproval"),
    ("de.neitzel.fx.example.grid.JdbcProductTest", "failuresCancellationAndExecutorRejectionReleaseResources"),
    ("de.neitzel.fx.example.grid.JdbcProductTest", "queuedCancellationAndUnqualifiedCollationAreRejected"),
    ("de.neitzel.fx.example.grid.JdbcProductTest", "mutationKeysAndTimings"),
}
SUITES = {
    "jdbc-contracts": (JDBC_CONTRACTS, {"jvm": "surefire-reports", "native": "native-test-reports"}),
    "contracts": (
        CONTRACTS,
        {"jvm": "surefire-reports", "native": "native-test-reports"},
    ),
    "distribution-it": (DISTRIBUTION, {"distribution": "failsafe-reports"}),
    "fx-distribution-it": (FX_DISTRIBUTION, {"distribution": "failsafe-reports"}),
}


def selected_cases(cases, selection):
    """Match the documented Surefire or Failsafe class or Class#method selection."""
    if selection in ("", "${test}", "${it.test}"):
        return cases
    pattern, _, method_pattern = selection.partition("#")
    result = {
        (owner, name) for owner, name in cases
        if (fnmatchcase(owner, pattern) or fnmatchcase(owner.rsplit(".", 1)[-1], pattern))
        and fnmatchcase(name, method_pattern or "*")
    }
    if not result:
        raise ValueError(f"No required test matches selection {selection!r}")
    return result


def start_run(marker, run_id, folders):
    """Discard previous reports and JUnit discovery IDs before selecting tests."""
    marker.parent.mkdir(parents=True, exist_ok=True)
    for folder in (*folders, "maven-surefire-plugin-test-ids", "process-logs"):
        path = marker.parent / folder
        if path.exists():
            shutil.rmtree(path)
    marker.write_text(run_id + "\n", encoding="utf-8")


def verify_reports(folder, cases, marker, run_id, runtime):
    """Read the selected engine's XML and reject stale, missing or unexecuted cases."""
    reports = sorted(folder.glob("TEST-*.xml"))
    if not reports:
        raise ValueError(f"Missing {runtime} XML under {folder}")
    found = set()
    for report in reports:
        if report.stat().st_mtime_ns < marker.stat().st_mtime_ns:
            raise ValueError(f"Stale {runtime} XML {report}")
        for suite in ET.parse(report).getroot().iter("testsuite"):
            case_reports = suite.findall("testcase")
            if not case_reports:
                continue
            for case_report in case_reports:
                case = (case_report.get("classname"), case_report.get("name", "").removesuffix("()"))
                skipped = case_report.find("skipped") is not None
                failed = any(case_report.find(status) is not None for status in ("error", "failure"))
                if failed:
                    raise ValueError(f"Failed {runtime} case: {case[0]}#{case[1]}")
                if skipped and case in cases:
                    raise ValueError(f"Skipped mandatory {runtime} case: {case[0]}#{case[1]}")
                if skipped:
                    continue
                if case in found and case in cases:
                    raise ValueError(f"Duplicate {runtime} result: {case[0]}#{case[1]}")
                found.add(case)
            identity = suite.find("properties/property[@name='native.tests.run']")
            if identity is None or identity.get("value") != run_id:
                raise ValueError(f"Wrong run ID in {runtime} XML {report}")
    missing = cases - found
    if missing:
        formatted = ", ".join(f"{owner}#{name}" for owner, name in sorted(missing))
        raise ValueError(f"Missing mandatory {runtime} cases: {formatted}")
    for owner, name in sorted(cases):
        print(f"[native-test] PASS run={run_id} runtime={runtime} case={owner}#{name}")


def main():
    """Dispatch the Maven initialize/verify hooks."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("step", choices=("start", "verify"))
    parser.add_argument("target", type=Path)
    parser.add_argument("suite", choices=SUITES)
    parser.add_argument("run_id")
    parser.add_argument("selection")
    args = parser.parse_args()
    cases, reports = SUITES[args.suite]
    marker = args.target / "native-test-run.txt"
    try:
        cases = selected_cases(cases, args.selection)
        if args.step == "start":
            start_run(marker, args.run_id, reports.values())
        else:
            if marker.read_text(encoding="utf-8").strip() != args.run_id:
                raise ValueError(f"No fresh start marker for run {args.run_id}")
            for runtime, folder in reports.items():
                verify_reports(args.target / folder, cases, marker, args.run_id, runtime)
    except (OSError, ValueError, ET.ParseError) as error:
        print(f"[native-test] {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
