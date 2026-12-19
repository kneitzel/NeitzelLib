# Legacy Log4j configuration lookup

[Handbook](../README.md) · [Integration paths](../integration.md) · [Packages](../packages.md#log4j) · [Build and diagnosis](../operations.md)

**`de.neitzel.lib:log4j`** · [Module POM](../../log4j/pom.xml)

Use this module only when maintaining an existing Log4j 1 integration. The application supplies its logging configuration and owns the destination files.

## Integration
<!-- doc: id=log4j.use kind=task audience=developer -->
<!-- relates: LOG-01 LOG-02 -->

1. Check whether `log4j.configuration` already delegates configuration to Log4j. Otherwise provide a properties file and classpath fallback to `Log4jUtils.setLog4jConfiguration`.
2. For default lookup, put `log4j.properties` in the working directory or next to the library artifact. Package `/log4j.default.properties` if the application needs a classpath fallback.
3. Emit a synthetic marker and check the intended appender in a fresh process. Keep the verification independent of earlier logging initialization.

## Functional specification

| ID | Starting state and action | Expected result |
| --- | --- | --- |
| LOG-01 | Supply an explicit configuration file. | The chosen appender receives the test marker. |
| LOG-02 | Neither the requested file nor fallback resource exists. | The warning identifies both missing sources. |

## Implementation
<!-- doc: id=log4j.structure kind=implementation audience=developer -->
<!-- relates: LOG-01 LOG-02 -->

The helper checks the explicit configuration first. A missing relative file can resolve near the artifact when the class loader has a local origin. A missing classpath fallback produces a warning and leaves the existing setup in place.

## Operations
<!-- doc: id=log4j.operate kind=troubleshooting audience=operator,developer -->
<!-- relates: LOG-01 LOG-02 -->

Inspect the process working directory, class origin and packaged fallback in sequence. Check that the selected appender can write to its destination. The module configures an existing backend. Review the backend and its deployment separately.

Run `./mvnw -pl log4j -am test` from the repository root. Inspect [the run conditions](../operations.md#read-the-evidence) before comparing results.

## Verification by rule
<!-- doc: id=log4j.check kind=reference audience=developer -->
<!-- relates: LOG-01 LOG-02 -->

| Rule | Code | Assertion | Scope or additional check |
| --- | --- | --- | --- |
| LOG-01 | [Log4jUtils](../../log4j/src/main/java/de/neitzel/log4j/Log4jUtils.java#L60) | [Log4jLocationTest](../../log4j/src/test/java/de/neitzel/log4j/Log4jLocationTest.java#L36-L60) | Run in an isolated logging context. |
| LOG-02 | [Log4jUtils](../../log4j/src/main/java/de/neitzel/log4j/Log4jUtils.java#L60) | [Log4jConfigurationTest](../../log4j/src/test/java/de/neitzel/log4j/Log4jConfigurationTest.java#L74-L89) | Check the caller’s initial configuration. |

## Further reading

[Module guide](../../log4j/README.md)
