# Packaged FX resources

This fixture consumes the packaged NeitzelLib FX JAR and supplies its own
stylesheet and UTF-8 message catalogs. The gate runs the filter popup,
localized controls, and an actual floating docking window on Linux ARM64.

Use the [Linux ARM64 toolchain and display setup](../fx-reference-app/README.md).
From the NeitzelLib root, build both artifacts against the same isolated
Maven cache:

```sh
native_m2=$(mktemp -d)
./mvnw -B -ntp -Dmaven.repo.local="$native_m2" -pl fx -am -DskipTests clean install
./mvnw -B -ntp -Dmaven.repo.local="$native_m2" -f native-tests/pom.xml \
  -Pnative-fx,resources-fixture -pl fixtures/fx-resources -am clean package
bash native-tests/fixtures/fx-resources/verify.sh \
  "$native_m2/de/neitzel/lib/fx/1.0.10/fx-1.0.10.jar"
```

The FX module contributes metadata for the built-in filter's FXML and
controller, the module's stylesheets and JavaFX's companion BSS lookups,
the docking bundle, and the known library message families. The application
contributes metadata for its own stylesheet and catalog families. The fixture
checks both inputs' packed resources before launching the exact-mode binary
from a clean directory under Xvfb.
The image includes JVM format data for `de,de-CH,en,fr`, since the filter
formats numbers in messages even when the operand is text.

The process opens the real FXML-backed editor twice and verifies the unchanged
filter after Cancel and the edited filter after Apply. It switches live labels
from English to Swiss German, checking library German and app English
fallbacks. It checks applied CSS on the filter popup, grid header, icon-only
dock tab and application label while changing theme. The missing theme test
requires the failed stylesheet URI in the diagnostic and preserves the
previous theme. The docking test moves content into a visible floating window,
captures an application-owned in-memory snapshot, releases the original
content, restores the snapshot into an empty manager, and closes the restored
window.

A passing run prints `FX resource contract passed`. Stdout, stderr and the
FX JAR, fixture JAR and executable checksums are recorded under
`target/resources-run.*/`.
