# Command lines, resources and images

[Handbook](../README.md) · [Integration paths](../integration.md) · [Packages](../packages.md#core) · [Build and diagnosis](../operations.md)

**`de.neitzel.lib:core`** · [Module POM](../../core/pom.xml)

Use the small building blocks independently. A batch importer can parse arguments, load its own properties and SQL, and create previews without starting JavaFX.

## Integration
<!-- doc: id=core.use kind=task audience=developer -->
<!-- relates: CORE-01 CORE-02 CORE-03 CORE-04 CORE-05 CORE-06 CORE-07 CORE-08 CORE-09 -->

1. Traverse `ArgumentProvider` with `hasNext()`. Use `peek()` for lookahead and advance once per consumed argument. Keep the distinction between an omitted option and a supplied null.
2. Construct `Configuration` with the destination `Properties`. Prefer an explicit path for a service. To reload from a blank slate, create a fresh properties object and validate it before swapping the active configuration.
3. Supply SQL and a connection to `Query` through your application. Consume streamed results inside the handler. For previews use `ImageScaler.fitOpaque` with positive bounds and a chosen background.

## Functional specification

| ID | Starting state and action | Expected result |
| --- | --- | --- |
| CORE-01 | Advance an empty or omitted argument list. | `next()` throws `NoSuchElementException`. |
| CORE-02 | Load a file with `source=explicit` and then request an absent file without an available artifact directory. | The previously loaded `source` remains `explicit`. |
| CORE-03 | Stop streaming after the first result. | The query closes the statement and result set when the handler returns. |
| CORE-04 | Fit a smaller transparent image to a larger box with a background. | The result keeps its dimensions and composites transparent pixels onto the background. |
| CORE-05 | Observe an available desktop with another application in focus. | A system snapshot identifies the foreground application and the inventory contains applications. |
| CORE-06 | Resolve the application directory with configured Windows or Linux overrides. | Absolute overrides are honored and relative paths cannot redirect storage to the working directory. |
| CORE-07 | Supply an option alias with a mixed-case argument. | Alias handling preserves the argument’s case. |
| CORE-08 | Check XML with mismatched closing tags. | The well-formedness check rejects the document. |
| CORE-09 | Read a UTF-8 file carrying a byte order mark. | The reader handles the mark when detecting the encoding. |

## Implementation
<!-- doc: id=core.structure kind=implementation audience=developer -->
<!-- relates: CORE-01 CORE-02 CORE-03 CORE-04 CORE-05 CORE-06 CORE-07 CORE-08 CORE-09 -->

`Configuration.load` resolves a relative file in the working directory first. When absent, it also checks beside the defining artifact if the class loader has a local origin. `FileUtils` selects the reader before the values are merged. `Query` binds statement parameters and scopes stream consumption to its handler. Image fitting uses Java desktop image types. Native foreground detection is optional and environment dependent.

`ApplicationDirectories` resolves an application-specific directory without creating it. Use a single application name. `Parser` separates option recognition from application callbacks. `XmlUtils` checks XML structure. The core also contains collection, string, timing, regionalization and tone helpers. See the [package inventory](../packages.md#core) for those smaller utilities.

## Operations
<!-- doc: id=core.operate kind=troubleshooting audience=operator,developer -->
<!-- relates: CORE-01 CORE-02 CORE-03 CORE-04 CORE-05 CORE-06 CORE-07 CORE-08 CORE-09 -->

Run the importer from a temporary working directory with an explicit properties file. Change the directory and repeat with the same absolute path. If values seem stale, inspect the logged path and encoding, then compare the supplied properties before and after the load. A missing file can leave a previously loaded value intact. Keep database connection ownership in the caller.

Run `./mvnw -pl core -am test` from the repository root. Inspect [the run conditions](../operations.md#read-the-evidence) before comparing results.

## Verification by rule
<!-- doc: id=core.check kind=reference audience=developer -->
<!-- relates: CORE-01 CORE-02 CORE-03 CORE-04 CORE-05 CORE-06 CORE-07 CORE-08 CORE-09 -->

| Rule | Code | Assertion | Scope or additional check |
| --- | --- | --- | --- |
| CORE-01 | [ArgumentProvider](../../core/src/main/java/de/neitzel/core/commandline/ArgumentProvider.java#L86) | [ArgumentProviderTest](../../core/src/test/java/de/neitzel/core/commandline/ArgumentProviderTest.java#L13-L20) | Check exhaustion before consuming a token. |
| CORE-02 | [Configuration](../../core/src/main/java/de/neitzel/core/config/Configuration.java#L214) | [ConfigurationLocationTest](../../core/src/test/java/de/neitzel/core/config/ConfigurationLocationTest.java#L33-L44) | Class loaders with missing and non-file locations. |
| CORE-03 | [Query](../../core/src/main/java/de/neitzel/core/sql/Query.java#L203) | [QueryContractTest](../../core/src/test/java/de/neitzel/core/sql/QueryContractTest.java#L50-L66) | The connection is application owned. |
| CORE-04 | [ImageScaler](../../core/src/main/java/de/neitzel/core/image/ImageScaler.java#L32) | [ImageScalerTest](../../core/src/test/java/de/neitzel/core/image/ImageScalerTest.java#L18-L35) | Exercise the real input image formats separately. |
| CORE-05 | [ForegroundDetector](../../core/src/main/java/de/neitzel/core/desktop/ForegroundDetector.java#L72) | [ForegroundDetectorTest](../../core/src/test/java/de/neitzel/core/desktop/ForegroundDetectorTest.java#L62-L83) (8c1a893, Ubuntu 26.04 ARM64, Temurin 25.0.5.1+2, Xvfb with Openbox) · A focused external fixture matched its expected X11 identity. Inventory was nonempty and title removal did not change the window diagnostic. | The check covers an isolated X11 desktop. Other desktop environments need separate qualification. |
| CORE-06 | [ApplicationDirectories](../../core/src/main/java/de/neitzel/core/config/ApplicationDirectories.java#L29) | [ApplicationDirectoriesTest](../../core/src/test/java/de/neitzel/core/config/ApplicationDirectoriesTest.java#L20-L29) | Simulated platforms only. |
| CORE-07 | [Parser](../../core/src/main/java/de/neitzel/core/commandline/Parser.java#L145) | [ParserTest](../../core/src/test/java/de/neitzel/core/commandline/ParserTest.java#L17-L37) | Confirm the parser callback order. |
| CORE-08 | [XmlUtils](../../core/src/main/java/de/neitzel/core/util/XmlUtils.java#L229) | [XmlAndFileReaderTest](../../core/src/test/java/de/neitzel/core/util/XmlAndFileReaderTest.java#L26-L31) | The check does not validate an application schema. |
| CORE-09 | [FileUtils](../../core/src/main/java/de/neitzel/core/io/FileUtils.java#L305) | [FileUtilsEncodingTest](../../core/src/test/java/de/neitzel/core/io/FileUtilsEncodingTest.java#L52-L77) | Compare the explicit fallback with auto-detection. |

## Further reading

[Configuration files and application resources](../../core/docs/configuration.md) · [Native application configuration directories](../../core/docs/application-directories.md) · [Opaque image fitting](../../core/docs/image-fitting.md) · [Foreground desktop observations](../../core/docs/foreground-detection.md)
