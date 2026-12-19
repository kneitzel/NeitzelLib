# Packaged local DataGrid contract

This Linux ARM64 fixture runs a local DataGrid from the packaged FX JAR. The
ordinary FXML grid reads a JavaBean, including the column ID fallback. The
second FXML grid reads a Record and uses typed row and filter editor factories.
A filter popup and paging and group heading buttons exercise actual displayed
controls. Selection retains its stable key when the row is hidden or off-page.

The first process saves column order, width, filter and collapsed group choice
with `JsonGridSetupStore`. A second process starts with the ungrouped FXML
defaults in a separate working directory and restores the selected grouping
and setup from that file. The Maven dependency check
keeps the JDBC adapter and H2 off the application's runtime classpath.

## Build and run

Use the GraalVM, JavaFX, StaticFX and Xvfb toolchain from the
[native FX reference fixture](../fx-reference-app/README.md#toolchain).
Build the current Designer Maven plugin from the Designer checkout into the
same isolated Maven repository as the current NeitzelLib artifacts.

```sh
grid_m2=$(mktemp -d)
./mvnw -B -ntp -Dmaven.repo.local="$grid_m2" \
  -pl designer-maven-plugin -am clean install
```

From the NeitzelLib checkout, install the packaged FX and Gson artifacts and
then build and run the fixture.

```sh
./mvnw -B -ntp -Dmaven.repo.local="$grid_m2" -pl fx,gson -am -DskipTests clean install
./mvnw -B -ntp -Dmaven.repo.local="$grid_m2" -f native-tests/pom.xml \
  -Pnative-fx,local-grid-fixture,designer-bindings -pl fixtures/local-grid -am clean package
bash native-tests/fixtures/local-grid/verify.sh
```

The check inspects the packaged, generated binding metadata for both row
types. It then starts two strict native processes and retains their stdout,
stderr, the stored setup file and hashes under `target/local-grid-run.*/`.
The application metadata carries the optional logging service resource.
The HEBI and Designer processors emit the FXML and row-accessor metadata,
respectively. The library provides its own styles and localized resources.

For the negative control, omit `designer-bindings` from the package command
and run the resulting `target/app/local-grid` directly under Xvfb with
`-XX:MissingRegistrationReportingMode=Exit -Dprism.order=sw save <storage-dir>`.
The UI should fail before it can read a row key. The regular verification
command also rejects the missing generated entries in the packaged JAR.

To verify the portable query contract on the JVM and in the native Jupiter
runner with the same installed library artifacts, select its three tests.

```sh
./mvnw -B -ntp -Dmaven.repo.local="$grid_m2" -f native-tests/pom.xml \
  -Pnative-tests -pl contracts '-Dtest=GridQueryContractTest' clean verify
```
