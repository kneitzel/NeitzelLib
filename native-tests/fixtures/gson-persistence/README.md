# Packaged Gson persistence checks

This fixture uses the packaged `de.neitzel.lib:gson` module through
`JsonConfiguration`, `ExcludeFieldsAdapter`, `GridSetupJson` and
`JsonGridSetupStore`. The driver starts a new process for each operation from
a foreign working directory. It copies the complete native distribution to a
path containing spaces and uses strict missing-registration reporting.

- Each runtime writes a configuration file. Both runtimes reload each writer's
  file. The driver also inspects the outer settings map and the embedded
  preferences JSON. It checks that the inherited locale and density are
  present and that the session field is absent. The reader checks the
  constructor's default for the omitted field.
- Each runtime saves and reloads a version-two Grid Setup with two columns,
  width intent, sort, a built-in filter, a registered application filter,
  paging and a typed grouping expansion. The only normalized bytes in the
  comparison with [the expected file](expected/current.json) are the UUID of
  the stored revision. The revision returned by the store is the digest of
  the actual file bytes.
- Both runtimes load the [version-one file](expected/legacy.json), reject an
  unregistered filter codec and a duplicate JSON property, and leave the
  updated file unchanged when a writer submits the original revision.
- On Linux, the driver holds the store's POSIX lock and uses `/proc/locks`
  to verify that both child writers are waiting before releasing it. It checks
  JVM, Native Image and mixed writer pairs. The processes share a starting
  revision, exactly one wins, and both runtimes can load the winner.

## Build and run

Use JDK 25, Maven Wrapper and Python 3. From the repository root, install the
library into an isolated repository and run the JVM baseline.

```sh
repo=$(mktemp -d)
fixture=native-tests/fixtures/gson-persistence
./mvnw -B -ntp -Dmaven.repo.local="$repo" -pl gson -am install
./mvnw -B -ntp -Dmaven.repo.local="$repo" -f native-tests/pom.xml \
  -Pgson-persistence-fixture -pl fixtures/gson-persistence clean package
python3 "$fixture/check.py" --jvm-only
```

On Linux ARM64, set `JAVA_HOME` and `GRAALVM_HOME` to GraalVM CE 25.6.5.1
and put its `bin` on `PATH` for Maven. The native profile uses
`--exact-reachability-metadata`. Pass a JDK 25 `java` to the driver to compare
with an independent JVM.

```sh
./mvnw -B -ntp -Dmaven.repo.local="$repo" -f native-tests/pom.xml \
  -Pgson-persistence-fixture,native-tests -pl fixtures/gson-persistence clean package
python3 "$fixture/check.py" --java /path/to/jdk-25/bin/java
```

For the negative control, clean-build with the fixture metadata omitted and
run that image. The driver requires a strict reflection diagnostic for the
consumer's preferences constructor and confirms that no configuration file
was saved. It also checks the Grid Setup contract on that same image.

```sh
./mvnw -B -ntp -Dmaven.repo.local="$repo" -f native-tests/pom.xml \
  -Pgson-persistence-fixture,native-tests -pl fixtures/gson-persistence \
  -Dnative.app.resource.exclude=META-INF/native-image/de.neitzel.lib/gson-persistence/reachability-metadata.json \
  clean package
python3 "$fixture/check.py" --missing-metadata
```

## Metadata ownership

The [fixture metadata](src/main/resources/META-INF/native-image/de.neitzel.lib/gson-persistence/reachability-metadata.json)
belongs to the application. It registers field enumeration on the two classes
used by Gson's reflective delegate and the concrete preferences constructor.
The delegate reads the session field while constructing its write tree. The
outer adapter then removes the field before storing the tree. The Grid Setup
codec builds JSON explicitly and uses no reflection for its custom filter.
A [library entry](../../../gson/src/main/resources/META-INF/native-image/de.neitzel.lib/gson/reachability-metadata.json)
registers the no-argument `HashMap` constructor used by the default
`JsonConfiguration` settings map. Gson dependency metadata is resolved
separately by the native Maven plugin. With Gson 2.15.0, the metadata
repository selects its Gson 2.14.0 entry.

The existing [portable reference app](../../README.md#run-locally) uses
`data-grid` to construct a typed group path without the Gson module or runtime
library. The following command lists its runtime dependencies.

```sh
./mvnw -B -ntp -Dmaven.repo.local="$repo" -f native-tests/pom.xml \
  -pl fixtures/reference-app dependency:tree -Dscope=runtime
```

## Qualification

The file comparisons and Linux lock checks passed on Linux ARM64 with
Temurin 25.0.5.1+2 and GraalVM CE 25.6.5.1+2.1 using Gson 2.15.0. The portable
reference program printed `group=reference-app depth=1` from its moved native
distribution. Its runtime dependency tree contained only `data-grid`, SLF4J
API and JetBrains Annotations. The omitted-metadata image exited with status
172 for the preferences constructor and passed the Grid Setup checks.
