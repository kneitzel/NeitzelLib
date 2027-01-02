# Build, verification and incident guide

[Module index](README.md#module-index) · [Integration recipes](integration.md) · [Contributor guidance](../AGENTS.md)

## Reproduce the baseline

Use JDK 25, Maven 3.9.11 or the included wrapper, and a platform-compatible
JavaFX 27.0.1.1 runtime for UI consumers. For application images the JDK must
include JMODs and `jpackage`. Run from the checkout root. Check the
[parent POM](../pom.xml) whenever upgrading.

```sh
java -version
./mvnw -version
./mvnw -pl data-grid-jdbc -am test
./mvnw -pl fx-example -am package
```

The first Maven build runs the source module and its upstream dependencies.
It does not exercise every downstream consumer. The second packages the
reference desktop application for the host. For full reactor verification
use `./mvnw clean verify` on a compatible build machine. Keep an existing
working output directory intact when it contains evidence you still need.
Use a dedicated local Maven repository before running `install` if another
consumer depends on a pinned installation.

### Run without a desktop

With all required artifacts and the wrapper distribution available locally,
run `./mvnw -o -fae -B -ntp -Dglass.platform=Headless test`. This runs the
JVM test phase and builds no desktop distribution. Loopback fixtures still
require local sockets. Distinguish a missing offline dependency from a
failing assertion. Check each reactor result when using `-fae`.

### Verify on a desktop

For a target-platform qualification, use an isolated interactive session.
The opt-in tests can move the pointer, change focus and type into windows.
Review the individual test prerequisites first. Keep real user data out
of the session.

| What to inspect | Rehearsal and guide |
| --- | --- |
| Native focus and window inventory | Use [foreground detection](modules/core/foreground-detection.md#tests-and-observed-evidence). Verify both availability flags. Keep window titles out of logs. |
| Dragging editors and returning keyboard focus | Follow [drag and drop](modules/fx/docking/drag.md), [keyboard access](modules/fx/docking/accessibility.md) and [floating windows](modules/fx/docking/floating.md). Verify selection, caret and typing after each move. |
| Grid gestures | Check grouping, header alignment, resize cancellation and edge scrolling with [DataGrid](modules/fx/data-grid.md). |
| Workspace shutdown | Follow [the reference workspace](modules/fx/docking/workspace.md). Veto one close, inspect preserved editors, then save and restart. |
| Packaged application | Follow [Person Desk](modules/fx-example/usage.md#build-and-run). Launch from the generated image and verify FXML, conversions and component discovery on the target OS. |

## Read the evidence

Each module’s **Verification by rule** table connects a selected behavior to
implementation and assertion locations. These are representative integration
contracts. A green check for a single contract says nothing about unlisted
methods, branch coverage or external infrastructure. Review the initial state,
trigger and final assertion before extending the rule to another case.

The local baseline on 19 December 2026 exercised the offline JVM command on
macOS with JDK 25.0.5.1. Surefire recorded **936 tests**, of which **922 passed**
and **14 were skipped**. No failures or errors occurred. The skipped tests
covered native foreground observation, editor dragging, keyboard operation,
window geometry and focus, grid interaction and the sample workspace. The
corresponding native examples remain unassessed in this run. No live mail
server, remote Windows desktop, third-party engine installation, application
image or cross-platform release was qualified by this check.

To count only reports written during a new run, create a timestamp marker
immediately before testing. Inspect the Maven exit status as well. If a
module fails to build it might never produce an XML report.

```sh
marker=$(mktemp)
./mvnw -o -fae -B -ntp -Dglass.platform=Headless test
result=$?
python3 - "$marker" <<'PY'
from pathlib import Path
import sys
import xml.etree.ElementTree as ET
start = Path(sys.argv[1]).stat().st_mtime_ns
counts = dict.fromkeys(("tests", "failures", "errors", "skipped"), 0)
for report in Path(".").glob("*/target/surefire-reports/TEST-*.xml"):
    if report.stat().st_mtime_ns <= start:
        continue
    suite = ET.parse(report).getroot()
    for field in counts:
        counts[field] += int(suite.get(field, "0"))
    if int(suite.get("skipped", "0")):
        print(report, suite.get("skipped"), "skipped")
print(counts)
assert counts["tests"] and not (counts["failures"] or counts["errors"])
PY
reports=$?
rm "$marker"
test "$result" = 0 && test "$reports" = 0
```

For the library's API documentation run `process-classes` or later before
generating Javadoc so the generated accessors are visible. See the [source
conventions](../README.md#java-source-conventions). Archived Native Image
fixtures remain useful historical examples. Qualification ended on
10 December 2026. A JVM result does not renew that qualification.

## Run the OpenJML source checks

The [OpenJML source verification workflow](../.github/workflows/openjml.yml)
runs on Ubuntu 24.04 x86_64 for pull requests to `main` and pushes to `main`
that change the checked Java sources and their embedded JML, either check
script, the shared result parser, the core POM or the workflow itself.
You can also select **Run workflow** in GitHub Actions. This advisory job
reports its own result. The required CI Quality Gate verifies the Maven
reactor and the source review on their existing workflow.

The job downloads the
[Ubuntu 24.04 x86_64 release of OpenJML 21.0.30](https://github.com/OpenJML/OpenJML/releases/tag/21.0.30)
and checks its SHA-256 against
`e1abe989d7e14c0d2b50e67fa15199e880fc83b67249e78594541b8e4d271c9a`
before extracting it in the runner's temporary directory. It uses the
bundled JDK 21 and Z3 5.1.0, with only the pinned JSpecify annotation JAR on
the array check's extra classpath. Update that artifact pin alongside any
change to the JSpecify version in the core POM. Maven runs with JDK 25 in its
own workflow. The proof job has a twelve-minute limit, including download
and extraction. Check the Actions step times for the observed runtime.

For the same local checks on Linux x86_64, unpack the verified release
outside the checkout. Use the JSpecify JAR from the core Maven build or
supply it explicitly.

```sh
openjml=/path/to/openjml-21.0.30/openjml
python3 scripts/check-core-openjml.py "$openjml"
python3 scripts/check-grid-openjml.py "$openjml"
```

In the log, look for a completed proof with a single valid result for each
selected method and a separate invalid result for its temporary mutation.
The [array checks](modules/core/README.md#operations) cover three primitive
overloads for non-null inputs. The [paging checks](modules/data-grid/README.md#operations)
cover the constructor and offset against the bundled multiplication
contract. The scripts distinguish a missing or incomplete proof, an
unexpected diagnostic, a timeout and a tool failure. Use the individual
module instructions to run additional proofs locally.

## Change a dependency

1. Record the consuming application's current version, dependency tree,
   JDK and platform. Check that the library parent is resolvable in the
   same repository as its artifacts. Preserve a working consumer build.
2. Select one compatible set of artifact versions. Compare direct and
   transitive dependencies with `./mvnw dependency:tree` in the consumer.
   For an FX upgrade, check native classifiers and the classpath or module
   path. Rebuild generated component indexes when application types move.
3. Exercise the boundary that changed. Compare persisted setups against
   copies, open a representative document and repeat a failing action.
   Recheck native behavior when keyboard, focus or geometry is affected.
4. If the upgrade fails, return to the previous coordinated dependencies
   and preserved data. A code rollback cannot reverse a schema migration.
   Keep the failing input and sanitized diagnostic details for reproduction.

## Diagnose an incident

| Symptom | First check | Safe next action |
| --- | --- | --- |
| Configuration unexpectedly keeps old values | Logged path, local artifact directory, encoding and preloaded properties | Load into a fresh object and validate before replacing the active values. |
| Binding displays stale text | Model identity, observable property and binding direction | Reproduce in [the standalone form](modules/fx/quick-start.md), then add the controller and converter back. |
| A page vanishes after a query | Requested versus displayed page, guard result and exact total | Inspect [coordinator recovery](modules/data-grid/usage.md#owner-thread-coordinator) and the last accepted query. |
| Saved grid layout cannot be read | Format and definition versions, registered codecs and last retained revision | Copy the file and reconcile the [storage model](modules/fx/data-grid-layout.md) before resetting. |
| Write acknowledgement lost | Object ID, last state and permission context | [Read back](integration.md#recover-after-an-interrupted-write) before considering a retry. |
| Remote image freezes | Last activation, geometry, attachment and graphics capabilities | Check listener latency, detach stale views and close abandoned sessions. |
| Replay differs from a saved position | Initial position, moves, result and clock snapshot | [Rebuild the history](integration.md#replay-a-move-without-javafx) separately from the UI. |

## Publication boundary

The normal build, local documentation preview and consumer tests are
independent of publication. See [CI and publishing](../README.md#ci-and-publishing)
and [source and distribution review](../RIGHTS.md). Preserve the
[MIT license](../LICENSE.md), existing notices and third-party materials
required for the chosen deliverable. A new release needs its own review.
