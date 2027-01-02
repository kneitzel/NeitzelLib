# Command lines, resources and images

[Handbook](../../README.md) · [Integration paths](../../integration.md) · [Packages](../../packages.md#core) · [Build and diagnosis](../../operations.md)

**`de.neitzel.lib:core`** · [Module POM](../../../core/pom.xml)

Use the small building blocks independently. A batch importer can parse arguments, load its own properties and SQL, and create previews without starting JavaFX.

## Integration
<!-- doc: id=core.use kind=task audience=developer -->
<!-- relates: CORE-01 CORE-02 CORE-03 CORE-04 CORE-05 CORE-06 CORE-07 CORE-08 CORE-09 CORE-10 CORE-11 CORE-12 CORE-13 CORE-14 CORE-15 -->

1. Pass a null array to `ArgumentProvider` for an empty sequence. Use `hasNext()` to check availability. A null result from `peek()` while an element is available means the element itself is null. Call `next()` once to consume it.
2. Construct `Configuration` with the destination `Properties`. Prefer an explicit path for a service. To reload from a blank slate, create a fresh properties object and validate it before swapping the active configuration.
3. Supply nonblank SQL and a connection to `Query`. Set the SQL before calling `replace`. For `withStream`, also configure a row factory and consume the stream inside the handler. Use `execute` for statements that need no row mapping. For previews use `ImageScaler.fitOpaque` with positive bounds and a chosen background.

Use `Parser.addParameter` with a nonblank name and a callback. Omit aliases
when there are none. Each supplied alias must be nonblank. A help option
uses the built-in handler even if you supply a callback. Descriptions are
optional. Use nonnegative value counts and let the default option accept
at least one value. A minimum of one alone is enough for a single value.

If registration throws `IllegalArgumentException`, correct the definition
and retry. The previous names, aliases and positional handler still work.
After success, editing the definition has no effect on the registered option.

When using `Parser.parse`, pass an array of non-null strings. A missing or
empty array does nothing. A null element now rejects the entire input before
the first callback, even in a required value position. The exception names the
zero-based index. Callers that previously passed null through to a callback
must represent missing values explicitly. An empty string remains a value.
The parser snapshots the array so changes from a callback cannot replace
later tokens. Other syntax errors can still follow earlier callbacks.

For present text, use `Strings.expandEnvironmentVariablesIn(text)` and
`Strings.truncate(text, maxLength)`. Both return strings you can use directly
on success. For optional text, use `Strings.expandEnvironmentVariables` or
`Strings.limitCharNumber` and check for null before using the result. Plain
configuration and message lookups can return null for a missing key and no
fallback. Configuration methods that remove quotes require a fallback and
process it like a stored value.

## Functional specification

[CORE-01 – CORE-15](../../SPECIFICATION.md#core) · [Assessed outcomes](../../VERIFICATION.md#core)

## Implementation
<!-- doc: id=core.structure kind=implementation audience=developer -->
<!-- relates: CORE-01 CORE-02 CORE-03 CORE-04 CORE-05 CORE-06 CORE-07 CORE-08 CORE-09 CORE-10 CORE-11 CORE-12 CORE-13 CORE-14 CORE-15 -->

Each of the eight packages has its own JSpecify `@NullMarked` default.
When adding a package, declare its default explicitly. For a nullable result,
store it locally and check the value before dereferencing it.

| Package | Contract to check at the boundary |
| --- | --- |
| commandline | `ArgumentProvider` is an `Iterator<@Nullable String>`. Its elements may be null even when available. `Parser.parse` accepts a nullable array of non-null strings. |
| config | Missing keys may return a nullable fallback. Empty numeric and date values can return null. |
| desktop | A snapshot can lack an application or a window. A window may lack a title. |
| image | The legacy scaling methods may return null for missing or invalid data. |
| io | StringEncoder maps absent data to empty text. TempDirectory accepts a missing prefix. |
| sound | Supply a tone name. An unknown name raises an exception. |
| sql | JDBC getters can return null for SQL NULL. Check the mapped value even when the row exists. |
| util | The nullable string helpers preserve null. Use the non-null string helpers for present input. Array membership accepts nullable elements. |

Run `./mvnw -pl core clean verify` from the repository root with JDK 25.
The standard Maven compiler runs NullAway through Error Prone for marked code
in both source and test compilation. The full reactor uses the same settings
for core. No profile or Python installation is needed for either build.
If a diagnostic flags a nullable result, check the contract and handle the
absent case before using the value.

To verify the build configuration independently on Linux, run
`python3 scripts/check-core-nullaway.py`. The [check](../../../scripts/check-core-nullaway.py)
first copies the reactor POMs and core sources to a temporary directory.
An unchecked call to `provider.peek().length()` must fail in `clean compile`
with a NullAway diagnostic. The same code with a local null guard must compile.

After removing the probe, the script builds a fresh JAR in the isolated copy
and stages it in a temporary Maven repository. The checkout’s build output
is left untouched.
A separate consumer can compile without NullAway. After explicitly enabling
the checker, the consumer must get diagnostics for unchecked `peek()`,
`Snapshot.window()`, nullable string transformations and nullable fallback
lookups. The guarded variant compiles while directly using the non-null
string, configuration and formatting results. These examples exercise
specific contracts across the JAR boundary.

Use `./mvnw -pl core dependency:tree -Dscope=runtime` to confirm that JSpecify
reaches consumers and that neither compiler tool is a runtime dependency.

`Configuration.load` resolves a relative file in the working directory first. When absent, it also checks beside the defining artifact if the class loader has a local origin. `FileUtils` selects the reader before the values are merged. `Query` binds statement parameters and scopes stream consumption to its handler. Image fitting uses Java desktop image types. Native foreground detection is optional and environment dependent.

`ApplicationDirectories` resolves an application-specific directory without creating it. Use a single application name. `Parser` validates all keys before indexing a single immutable registration by name and alias. The registration retains the callback reference. `XmlUtils` checks XML structure. The core also contains collection, string, timing, regionalization and tone helpers. See the [package inventory](../../packages.md#core) for those smaller utilities.

## Operations
<!-- doc: id=core.operate kind=troubleshooting audience=operator,developer -->
<!-- relates: CORE-01 CORE-02 CORE-03 CORE-04 CORE-05 CORE-06 CORE-07 CORE-08 CORE-09 CORE-10 CORE-11 CORE-12 CORE-13 CORE-14 CORE-15 -->

Run the importer from a temporary working directory with an explicit properties file. Change the directory and repeat with the same absolute path. If values seem stale, inspect the logged path and encoding, then compare the supplied properties before and after the load. A missing file can leave a previously loaded value intact. Keep database connection ownership in the caller. If execution raises `IllegalStateException` for query configuration, supply nonblank SQL or configure the row factory named by the message and retry.

Run `./mvnw -pl core -am test` from the repository root. Inspect [the run conditions](../../operations.md#read-the-evidence) before comparing results.

For the optional CORE-15 proof on Linux x86_64, unpack the
[OpenJML 21.0.30 Ubuntu 24.04 release](https://github.com/OpenJML/OpenJML/releases/tag/21.0.30)
outside the checkout. The archive SHA-256 is
`e1abe989d7e14c0d2b50e67fa15199e880fc83b67249e78594541b8e4d271c9a`.
Use Python 3 and the JSpecify JAR from the regular Maven build. If the
Maven cache is elsewhere, pass `--jspecify-jar /path/to/jspecify.jar`.

```sh
python3 scripts/check-core-openjml.py /path/to/openjml-21.0.30/openjml
```

The script uses the release's bundled JDK 21 and solver to prove the char, int and long
overloads from source. For each signature it expects a failed postcondition
in a separate check of a temporary copy that skips the last element. It
exits successfully only when every expected result matches. The proofs
cover non-null inputs. Maven
and NullAway continue to use JDK 25. OpenJML 21.0.30 cannot consume the
Java 25 class files produced by that build.

Run the same script with `--strings` for the CORE-14 truncation proof.
It also needs the project's Lombok annotation JAR from the Maven cache
(`--lombok-jar /path/to/lombok.jar` overrides that location). The check
uses the bundled `String` contracts for UTF-16 length and prefix and proves
identity for fitting strings and the negative-limit exception for non-null
inputs. Feasibility is checked at the precondition and exit. Full
per-call feasibility checking reported infeasible internal call points
for this method. The isolated counterexample returns a suffix of the correct
length and must fail the prefix postcondition.

## Verification by rule
<!-- doc: id=core.check kind=reference audience=developer -->
<!-- relates: CORE-01 CORE-02 CORE-03 CORE-04 CORE-05 CORE-06 CORE-07 CORE-08 CORE-09 CORE-10 CORE-11 CORE-12 CORE-13 CORE-14 CORE-15 -->

| Rule | Code | Assertion | Scope or additional check |
| --- | --- | --- | --- |
| CORE-01 | [ArgumentProvider](../../../core/src/main/java/de/neitzel/core/commandline/ArgumentProvider.java#L14) | [ArgumentProviderTest](../../../core/src/test/java/de/neitzel/core/commandline/ArgumentProviderTest.java#L13-L41) | Distinguish an available null element from exhaustion. |
| CORE-02 | [Configuration](../../../core/src/main/java/de/neitzel/core/config/Configuration.java#L216) | [ConfigurationLocationTest](../../../core/src/test/java/de/neitzel/core/config/ConfigurationLocationTest.java#L36-L47) | Class loaders with missing and non-file locations. |
| CORE-03 | [Query](../../../core/src/main/java/de/neitzel/core/sql/Query.java#L227) | [QueryContractTest](../../../core/src/test/java/de/neitzel/core/sql/QueryContractTest.java#L77) | The connection is application owned. |
| CORE-04 | [ImageScaler](../../../core/src/main/java/de/neitzel/core/image/ImageScaler.java#L34) | [ImageScalerTest](../../../core/src/test/java/de/neitzel/core/image/ImageScalerTest.java#L29-L46) | Exercise the real input image formats separately. |
| CORE-05 | [ForegroundDetector](../../../core/src/main/java/de/neitzel/core/desktop/ForegroundDetector.java#L74) | [ForegroundDetectorTest](../../../core/src/test/java/de/neitzel/core/desktop/ForegroundDetectorTest.java#L65-L86) (8c1a893, Ubuntu 26.04 ARM64, Temurin 25.0.5.1+2, Xvfb with Openbox) · A focused external fixture matched its expected X11 identity. Inventory was nonempty and title removal did not change the window diagnostic. | The check covers an isolated X11 desktop. Other desktop environments need separate qualification. |
| CORE-06 | [ApplicationDirectories](../../../core/src/main/java/de/neitzel/core/config/ApplicationDirectories.java#L31) | [ApplicationDirectoriesTest](../../../core/src/test/java/de/neitzel/core/config/ApplicationDirectoriesTest.java#L22-L31) | Simulated platforms only. |
| CORE-07 | [Parser](../../../core/src/main/java/de/neitzel/core/commandline/Parser.java#L158) | [ParserTest](../../../core/src/test/java/de/neitzel/core/commandline/ParserTest.java#L71) | Confirm the parser callback order. |
| CORE-08 | [XmlUtils](../../../core/src/main/java/de/neitzel/core/util/XmlUtils.java#L231) | [XmlAndFileReaderTest](../../../core/src/test/java/de/neitzel/core/util/XmlAndFileReaderTest.java#L28-L33) | The check does not validate an application schema. |
| CORE-09 | [FileUtils](../../../core/src/main/java/de/neitzel/core/io/FileUtils.java#L305) | [FileUtilsEncodingTest](../../../core/src/test/java/de/neitzel/core/io/FileUtilsEncodingTest.java#L54-L79) | Compare the explicit fallback with auto-detection. |
| CORE-10 | [Parser](../../../core/src/main/java/de/neitzel/core/commandline/Parser.java#L158) | [ParserTest](../../../core/src/test/java/de/neitzel/core/commandline/ParserTest.java#L19-L66) | Check the index and absence of callbacks on invalid input. |
| CORE-11 | [Package defaults](#implementation) | [NullContractTest](../../../core/src/test/java/de/neitzel/core/util/NullContractTest.java#L20) · [Compiler and consumer](../../../scripts/check-core-nullaway.py#L78) | Check package annotations, the standard build and guarded access from another project. |
| CORE-12 | [Registration](../../../core/src/main/java/de/neitzel/core/commandline/Parser.java#L69) | [ParserRegistrationTest](../../../core/src/test/java/de/neitzel/core/commandline/ParserRegistrationTest.java#L24) | Verify rejected replacements, omitted aliases and dispatch after mutation. |
| CORE-13 | [Query](../../../core/src/main/java/de/neitzel/core/sql/Query.java#L104) | [Query preconditions](../../../core/src/test/java/de/neitzel/core/sql/QueryContractTest.java#L171) | Validation runs before any JDBC call. |
| CORE-14 | [Strings](../../../core/src/main/java/de/neitzel/core/util/Strings.java#L52) · [Configuration](../../../core/src/main/java/de/neitzel/core/config/Configuration.java#L71) · [RegionalizationMessage](../../../core/src/main/java/de/neitzel/core/util/RegionalizationMessage.java#L57) | [String and message contracts](../../../core/src/test/java/de/neitzel/core/util/NullContractTest.java#L37) · [Configuration fallbacks](../../../core/src/test/java/de/neitzel/core/config/ConfigurationContractTest.java#L22) · [NullAway consumer](../../../scripts/check-core-nullaway.py#L140) | Includes custom lookups, missing keys and nullable versus non-null results. |
| CORE-15 | [ArrayUtils.contains](../../../core/src/main/java/de/neitzel/core/util/ArrayUtils.java#L36) | [Runtime test](../../../core/src/test/java/de/neitzel/core/util/ArrayUtilsTest.java#L16) · [Proof and counterexample](../../../scripts/check-core-openjml.py#L87) | [The Linux OpenJML check](../../operations.md#run-the-openjml-source-checks) runs separately from the Java 25 build. |

## Further reading

[Configuration files and application resources](configuration.md) · [Native application configuration directories](application-directories.md) · [Opaque image fitting](image-fitting.md) · [Foreground desktop observations](foreground-detection.md)
