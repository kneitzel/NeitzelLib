# Native FXML bindings fixture

This fixture loads the packaged Desk and Visits views through `ViewLoader`,
loads a declarative grid for an external Record, and opens an additional view
whose adapter and Registry come from the Designer's Model processor. It
runs on Linux ARM64 with the same GraalVM, OpenJFX, StaticFX and Xvfb setup
as the [native FX reference app](../fx-reference-app/README.md#toolchain).

The separately built model JAR contributes mutable JavaBeans and an immutable
Record. Views identify their JavaBean Model through `<?neitzel-model …?>`.
The Maven profile's `resourceTypes` option supplies the concrete row type for
the grid. The Java binding API stays unchanged.

## Build and run

Use one isolated repository from both checkouts. Build and install Designer's
current Maven plugin and Model metadata processor from the Designer root.

```sh
fxml_m2=$(mktemp -d)
./mvnw -B -ntp -Dmaven.repo.local="$fxml_m2" \
  -pl designer-maven-plugin,designer-model-processor -am clean install
```

From the NeitzelLib root, install the matching FX JAR, then build and check the
consumer.

```sh
./mvnw -B -ntp -Dmaven.repo.local="$fxml_m2" -pl fx -am -DskipTests clean install
./mvnw -B -ntp -Dmaven.repo.local="$fxml_m2" -f native-tests/pom.xml \
  -Pnative-fx,bindings-fixture,designer-bindings -pl fixtures/fxml-bindings-app -am clean package
bash native-tests/fixtures/fxml-bindings-app/verify.sh
```

The bindings profile refreshes its processed resources and generated sources
before compilation, so changing only an FXML document also refreshes HEBI's
metadata on a regular `package` run.

The check inspects the actual packaged Model and app JARs before starting the
executable. The application JAR carries generated metadata from HEBI for FXML controllers
and resources and from the Designer for Neitzel-specific FXML bindings and
generated ViewModels. All three contributions live under
`META-INF/native-image/`.
The external Model JAR ships independent of those processors and supplies an
FXML include. The fixture also carries a narrow configuration for fixed
NeitzelLib Table stylesheet and DataGrid catalog lookups. Those entries are
separate from the generated FXML reflection and Model metadata.

The binary opens a JavaFX stage in Xvfb, invokes the private FXML click
handler through a Button, and checks that the inherited JavaBean name
setter and computed greeting react. It checks read-only nested binding,
invalid and valid conversion, command availability and execution, new rows
in Repeat and Table, detachment on closing the View, and the declarative
Record key and column. The generated Model test runs in the same process.
Each run records standard output, standard error and SHA-256 checksums next
to the build. The expected output is `FXML binding contract passed`.

## Isolate the metadata contribution

Omitting `designer-bindings` from the native build leaves both annotation
processors active. The packaged app still runs on the JVM but fails during
the strict native launch. Run the program directly for this negative control,
because `verify.sh` first requires all three generated entries in the JAR.

```sh
./mvnw -B -ntp -Dmaven.repo.local="$fxml_m2" -f native-tests/pom.xml \
  -Pnative-fx,bindings-fixture -pl fixtures/fxml-bindings-app -am clean package
xvfb-run -a native-tests/fixtures/fxml-bindings-app/target/app/fxml-bindings-app \
  -XX:MissingRegistrationReportingMode=Exit -Dprism.order=sw
```
