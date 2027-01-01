# Command lines, resources and images

[Handbook](../../README.md) · [Integration paths](../../integration.md) · [Packages](../../packages.md#core) · [Build and diagnosis](../../operations.md)

**`de.neitzel.lib:core`** · [Module POM](../../../core/pom.xml)

Use the small building blocks independently. A batch importer can parse arguments, load its own properties and SQL, and create previews without starting JavaFX.

## Integration
<!-- doc: id=core.use kind=task audience=developer -->
<!-- relates: CORE-01 CORE-02 CORE-03 CORE-04 CORE-05 CORE-06 CORE-07 CORE-08 CORE-09 -->

1. Pass a null array to `ArgumentProvider` for an empty sequence. Use `hasNext()` to check availability. A null result from `peek()` while an element is available means the element itself is null. Call `next()` once to consume it.
2. Construct `Configuration` with the destination `Properties`. Prefer an explicit path for a service. To reload from a blank slate, create a fresh properties object and validate it before swapping the active configuration.
3. Supply SQL and a connection to `Query` through your application. Consume streamed results inside the handler. For previews use `ImageScaler.fitOpaque` with positive bounds and a chosen background.

## Functional specification

[CORE-01 – CORE-09](../../SPECIFICATION.md#core) · [Assessed outcomes](../../VERIFICATION.md#core)

## Implementation
<!-- doc: id=core.structure kind=implementation audience=developer -->
<!-- relates: CORE-01 CORE-02 CORE-03 CORE-04 CORE-05 CORE-06 CORE-07 CORE-08 CORE-09 -->

Only `ArgumentProvider` is marked with JSpecify's `@NullMarked`. Its constructor accepts
both a nullable array and nullable elements. Treat the iterator as
`Iterator<@Nullable String>`. Store the result of `peek()` or `next()` locally and
check it before dereferencing it. In particular, `Parser` remains unchecked.
Its option lookups assume a string, and a required value can reach a callback as null.

Run these commands from the repository root with JDK 25 and Python 3 on Linux.

```sh
./mvnw -pl core clean verify
./mvnw -pl core -Pnullaway clean verify
python3 scripts/check-core-nullaway.py
./mvnw -pl core -Pnullaway dependency:tree -Dscope=runtime
```

The optional profile runs NullAway through Error Prone on marked code only.
The [consumer check](../../../scripts/check-core-nullaway.py) runs a clean verification
build with the profile and stages the JAR and POMs in a temporary Maven repository.
It must report a NullAway error for
an unchecked `peek()` after `hasNext()`, then compile the guarded version.
JSpecify reaches consumers through core. Neither compiler tool belongs on the
runtime path. This check covers the return value across the JAR boundary.
It does not establish full generic type safety.

`Configuration.load` resolves a relative file in the working directory first. When absent, it also checks beside the defining artifact if the class loader has a local origin. `FileUtils` selects the reader before the values are merged. `Query` binds statement parameters and scopes stream consumption to its handler. Image fitting uses Java desktop image types. Native foreground detection is optional and environment dependent.

`ApplicationDirectories` resolves an application-specific directory without creating it. Use a single application name. `Parser` separates option recognition from application callbacks. `XmlUtils` checks XML structure. The core also contains collection, string, timing, regionalization and tone helpers. See the [package inventory](../../packages.md#core) for those smaller utilities.

## Operations
<!-- doc: id=core.operate kind=troubleshooting audience=operator,developer -->
<!-- relates: CORE-01 CORE-02 CORE-03 CORE-04 CORE-05 CORE-06 CORE-07 CORE-08 CORE-09 -->

Run the importer from a temporary working directory with an explicit properties file. Change the directory and repeat with the same absolute path. If values seem stale, inspect the logged path and encoding, then compare the supplied properties before and after the load. A missing file can leave a previously loaded value intact. Keep database connection ownership in the caller.

Run `./mvnw -pl core -am test` from the repository root. Inspect [the run conditions](../../operations.md#read-the-evidence) before comparing results.

## Verification by rule
<!-- doc: id=core.check kind=reference audience=developer -->
<!-- relates: CORE-01 CORE-02 CORE-03 CORE-04 CORE-05 CORE-06 CORE-07 CORE-08 CORE-09 -->

| Rule | Code | Assertion | Scope or additional check |
| --- | --- | --- | --- |
| CORE-01 | [ArgumentProvider](../../../core/src/main/java/de/neitzel/core/commandline/ArgumentProvider.java#L15) | [ArgumentProviderTest](../../../core/src/test/java/de/neitzel/core/commandline/ArgumentProviderTest.java#L13-L41) | Distinguish an available null element from exhaustion. |
| CORE-02 | [Configuration](../../../core/src/main/java/de/neitzel/core/config/Configuration.java#L214) | [ConfigurationLocationTest](../../../core/src/test/java/de/neitzel/core/config/ConfigurationLocationTest.java#L35-L46) | Class loaders with missing and non-file locations. |
| CORE-03 | [Query](../../../core/src/main/java/de/neitzel/core/sql/Query.java#L203) | [QueryContractTest](../../../core/src/test/java/de/neitzel/core/sql/QueryContractTest.java#L52-L68) | The connection is application owned. |
| CORE-04 | [ImageScaler](../../../core/src/main/java/de/neitzel/core/image/ImageScaler.java#L32) | [ImageScalerTest](../../../core/src/test/java/de/neitzel/core/image/ImageScalerTest.java#L20-L37) | Exercise the real input image formats separately. |
| CORE-05 | [ForegroundDetector](../../../core/src/main/java/de/neitzel/core/desktop/ForegroundDetector.java#L72) | [ForegroundDetectorTest](../../../core/src/test/java/de/neitzel/core/desktop/ForegroundDetectorTest.java#L64-L85) (8c1a893, Ubuntu 26.04 ARM64, Temurin 25.0.5.1+2, Xvfb with Openbox) · A focused external fixture matched its expected X11 identity. Inventory was nonempty and title removal did not change the window diagnostic. | The check covers an isolated X11 desktop. Other desktop environments need separate qualification. |
| CORE-06 | [ApplicationDirectories](../../../core/src/main/java/de/neitzel/core/config/ApplicationDirectories.java#L29) | [ApplicationDirectoriesTest](../../../core/src/test/java/de/neitzel/core/config/ApplicationDirectoriesTest.java#L22-L31) | Simulated platforms only. |
| CORE-07 | [Parser](../../../core/src/main/java/de/neitzel/core/commandline/Parser.java#L145) | [ParserTest](../../../core/src/test/java/de/neitzel/core/commandline/ParserTest.java#L19-L39) | Confirm the parser callback order. |
| CORE-08 | [XmlUtils](../../../core/src/main/java/de/neitzel/core/util/XmlUtils.java#L229) | [XmlAndFileReaderTest](../../../core/src/test/java/de/neitzel/core/util/XmlAndFileReaderTest.java#L28-L33) | The check does not validate an application schema. |
| CORE-09 | [FileUtils](../../../core/src/main/java/de/neitzel/core/io/FileUtils.java#L305) | [FileUtilsEncodingTest](../../../core/src/test/java/de/neitzel/core/io/FileUtilsEncodingTest.java#L54-L79) | Compare the explicit fallback with auto-detection. |

## Further reading

[Configuration files and application resources](configuration.md) · [Native application configuration directories](application-directories.md) · [Opaque image fitting](image-fitting.md) · [Foreground desktop observations](foreground-detection.md)
