# Native H2 product catalog

The packaged consumer builds the original example's `ProductCatalog` and
`Product` from source alongside a small command-line entry point. It resolves
the installed `data-grid-jdbc` and `data-grid` JARs and H2 **2.5.252**. It
creates and populates an in-memory database with 10,000 products through
H2's ordinary `JdbcConnectionPool`. A bounded, sorted JDBC query for a literal
percent sign must return the same page as `MemoryGridSource` and the known
product key 9. The program opens no JavaFX windows and its classpath excludes
JavaFX, JUnit and JTS.

The adjacent `jdbc-contracts` module runs the original seven `JdbcProductTest`
cases on the JVM and in a native JUnit runner. It uses the catalog module and
the real pool. Only the test resource directory supplies the four
instrumented JDBC proxy types with their forwarding method registrations.
The cases cover filter and paging parity, Unicode and literal LIKE operators,
snapshot consistency, counting after approval, configured statement timeout,
injected timeout and mapper errors, cancellation, executor rejection,
connection-state restoration, and catalog executor and pool shutdown after a
fault. They also reject an unqualified collation.

## Build and verify

Use the [native test toolchain](../../README.md#run-locally) on Linux ARM64.
From the NeitzelLib repository root, install the adapter and its reactor
dependencies into an isolated repository, then use that repository for both
native entry points.

```sh
native_m2=$(mktemp -d)
./mvnw -B -ntp -Dmaven.repo.local="$native_m2" -pl data-grid-jdbc -am clean install
./mvnw -B -ntp -q -N -Dmaven.repo.local="$native_m2" help:evaluate \
  -Dexpression=h2.version -Doutput="$native_m2/h2-version.txt"
h2_version=$(cat "$native_m2/h2-version.txt")
./mvnw -B -ntp -Dmaven.repo.local="$native_m2" -f native-tests/pom.xml \
  -Dh2.version="$h2_version" -Pjdbc-fixtures,native-tests -pl jdbc-contracts -am clean verify
bash native-tests/fixtures/jdbc-catalog/verify.sh
```

With only `-Pjdbc-fixtures` the same Maven command runs the JVM tests and
packages the ordinary catalog JAR. Add `-Dtest=JdbcProductTest#mutationKeysAndTimings`
to select a single case in the contract module. A successful native run
requires fresh XML for every selected JVM and native JUnit case. See
`native-tests/jdbc-contracts/target/{surefire-reports,native-test-reports}`.
The packaged consumer verifier runs from an empty directory and records
stdout, stderr and the JAR and binary checksums below its `target/` directory.

## Metadata and negative control

The H2 JAR contributes its JDBC service descriptor, reflection configuration
and resource configuration. Both builds exclude fallback H2 metadata from
the external reachability repository, so the H2 contributions come from the
versioned driver JAR and the
[product application's registration](../../../fx-example/src/main/resources/META-INF/native-image/de.neitzel.lib/fx-example-h2-2.5.252/reachability-metadata.json).
That single entry permits H2's optional Geometry class lookup to report the
class missing. The product build includes only the metadata directory for
the effective driver version. The fixture accepts H2 2.5.252 and fails
early if the version forwarded from the product build changes.

Build the catalog with that application contribution omitted to reproduce
the strict red result. Do this before the positive command if you want to
retain the passing executable and reports at the end.

```sh
./mvnw -B -ntp -Dmaven.repo.local="$native_m2" -f native-tests/pom.xml \
  -Dh2.version="$h2_version" -Pjdbc-fixtures,native-tests -pl fixtures/jdbc-catalog \
  -Dnative.app.resource.exclude='**/fx-example-h2-2.5.252/reachability-metadata.json' clean package
bash native-tests/fixtures/jdbc-catalog/verify.sh
```

The verifier reports exit 172 and a missing reflection registration for
`org.locationtech.jts.geom.Geometry` when H2 binds catalog values. After
building with the application contribution, the same verifier prints
`H2 catalog contract passed`. Neither build runs the GraalVM tracing agent.
