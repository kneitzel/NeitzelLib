# Native Person Desk dependency injection

This Linux ARM64 fixture opens the Person Desk from the regular Maven
`fx-example` JAR. It copies the compiled Desk classes, FXML and generated DI
index and metadata into the fixture's packaged JAR. The fixture uses the
exact-version OpenJFX and StaticFX dependencies from the [JavaFX native
toolchain](../fx-reference-app/README.md#toolchain). Staging the Desk classes
keeps the desktop launcher's manifest classpath out of the Native Image build.

Use one isolated Maven repository for the matching NeitzelFXDesigner and
NeitzelLib checkouts. From NeitzelFXDesigner, install the current Maven plugin.

```sh
desk_m2=$(mktemp -d)
./mvnw -B -ntp -Dmaven.repo.local="$desk_m2" -pl designer-maven-plugin -am clean install
```

From NeitzelLib, build the original Desk application, then the fixture.

```sh
./mvnw -B -ntp -Dmaven.repo.local="$desk_m2" -pl fx-example -am -DskipTests clean install
./mvnw -B -ntp -Dmaven.repo.local="$desk_m2" -f native-tests/pom.xml \
  -Pnative-fx,desk-fixture -pl fixtures/person-desk -am clean package
bash native-tests/fixtures/person-desk/verify.sh
```

The check requires the packaged component index and matching DI registrations,
the HEBI controller contribution and the Designer binding contribution. It
compares the packaged FXML against the unchanged inputs from `fx-example`.
The fixture metadata covers fixed FX resource lookups and the JavaFX properties
of the Table's programmatically created scroll panes. The Computed binding sees
those controls at runtime. All DI metadata comes from the original application
build.

The executable calls `DeskApp.dependencies(person)` and passes the resulting
dependencies to `ViewLoader` for the original `Desk.fxml`. It shows a Stage
under Xvfb, edits the name and checks the Model and computed greeting. It then
edits the age using the injected converter, rejects an invalid age and checks
recovery. The address heading and street converter check effects from setter
and field injection. The checker records stdout, stderr and SHA-256 values
under `target/desk-run.*`. It builds with exact metadata and runs with
`MissingRegistrationReportingMode=Exit`.

For the equivalent JVM check on the packed fixture after a build, run
the following from the module directory.

```sh
xvfb-run -a java --enable-native-access=ALL-UNNAMED -Dprism.order=sw \
  -cp "target/person-desk-1.jar:$(cat target/runtime-classpath)" \
  de.neitzel.lib.nativedesk.DeskContract
```
