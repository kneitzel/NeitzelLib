# Native Product DataGrid with H2

This fixture stages the original `ProductGridDemo` classes, row and editor FXML,
and H2 2.5.252 metadata from the packaged `fx-example` JAR. The new JAR has its
own native classpath. HEBI generates FXMLLoader registrations from the two
original FXML files. The demo supplies row and editor factories in Java, so
the standard FXMLLoader metadata covers those files. The installed FX JAR
supplies the built-in filter editor, styles and language resources.

Under Xvfb, the fixture opens the original demo with 200 deterministic products
and enters text in the Name filter's built-in FXML editor,
applies a comparison, sorts through the Name header, and uses the next and
previous page buttons. It checks the real H2 query source and the visible FXML
row keys, row order and total against the same query on `MemoryGridSource`.
It also verifies one literal percent match, an empty result, and a delayed
obsolete completion after a newer result has reached the grid. The first
process saves the actual demo's setup. A fresh process opens the default grid
and restores the saved filters and sort order at page one. Clicking Next then
reproduces the second page. Each process closes the demo and its catalog
explicitly, using the same cleanup operations as the desktop launcher. Checks
cover worker termination and pool disposal.

## Build and verify

Use the [native test toolchain](../../README.md#run-locally) on Linux ARM64,
including Xvfb and at least 7 GiB of RAM. This fixture uses a 3200 MiB compiler
heap and two compiler threads. Start in the NeitzelLib root and use an isolated
Maven repository.

```sh
native_m2=$(mktemp -d)
xvfb-run -a ./mvnw -B -ntp -Dmaven.repo.local="$native_m2" \
  -pl fx-example -am -Dtest=ProductGridDemoTest -Dsurefire.failIfNoSpecifiedTests=false clean install
./mvnw -B -ntp -Dmaven.repo.local="$native_m2" -f native-tests/pom.xml \
  -Pnative-fx,product-grid-fixture -pl fixtures/product-grid clean package
bash native-tests/fixtures/product-grid/verify.sh fx-example/target/fx-example-1.0.10.jar
```

If the library version changes, pass `-Dneitzellib.version` for the installed
version and its corresponding producer JAR to the verifier. The fixture
qualifies H2 2.5.252 and checks that version before packaging.

The verifier compares the staged product grid classes and resources, including
the versioned H2 registration, byte for byte with the original JAR. It also
checks the packaged generated reflection metadata. The two processes run from
separate empty directories with strict missing-registration handling.
Process streams, setup, binary linkage and SHA-256 checksums are saved in
`target/product-grid-run.*`. The [native CI job](../../../.github/workflows/native-tests.yml)
archives those files, both JARs and the native application.

## Negative control

Build the fixture with `-Dmaven.compiler.proc=none` added to the clean native
package command above. The original app classes, FXML and H2 metadata stay
on the classpath. Launch the binary directly to observe the missing FXML
controller registration in the application, before running the packaged-artifact
checks.

```sh
binary="$PWD/native-tests/fixtures/product-grid/target/app/product-grid"
work=$(mktemp -d)
(cd "$work" && timeout --kill-after=5s 90s xvfb-run -a "$binary" \
  -XX:MissingRegistrationReportingMode=Exit -Dprism.order=sw save "$work/setup.json")
```

Rebuild without the override and run the verifier to qualify the delivered
metadata. Neither build uses the tracing agent.
