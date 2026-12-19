# HTTP request logging filters

[Handbook](../README.md) · [Integration paths](../integration.md) · [Packages](../packages.md#quarkus) · [Build and diagnosis](../operations.md)

**`de.neitzel.lib:quarkus`** · [Module POM](../../quarkus/pom.xml)

Use the Quarkus dependency for server-side REST requests, outbound REST Client calls or Vert.x routes. Select and verify each path independently in the consumer.

## Integration
<!-- doc: id=quarkus.use kind=task audience=developer -->
<!-- relates: HTTP-01 HTTP-02 HTTP-03 -->

1. Add the module and the appropriate application extensions. Check the indexed provider registrations in the built artifact. The REST filter runs before matching.
2. For an outbound client, check provider discovery and register `LoggingRequestFilter` explicitly where needed. For Reactive Routes, verify that the route filter passes control onward.
3. Send synthetic requests with distinct path, query and header markers to a local test endpoint. Inspect the intended logging categories separately.

## Functional specification

| ID | Starting state and action | Expected result |
| --- | --- | --- |
| HTTP-01 | Log a REST request containing a header value and a query token. | Method, path and header name are visible while the tested values stay absent. |
| HTTP-02 | Log an outbound client call with query and header markers. | The outbound metadata excludes the tested query and header values. |
| HTTP-03 | Run the route filter with headers or an empty header set. | The handler continues to the next route. |

## Implementation
<!-- doc: id=quarkus.structure kind=implementation audience=developer -->
<!-- relates: HTTP-01 HTTP-02 HTTP-03 -->

`IncomingRequestFilter` handles server requests. `LoggingRequestFilter` handles outbound requests. `GlobalRouteLogging` uses a route filter and calls the next handler. The JAR carries a Jandex index for discovery. The path itself is observable, so keep private values out of path segments.

## Operations
<!-- doc: id=quarkus.operate kind=troubleshooting audience=operator,developer -->
<!-- relates: HTTP-01 HTTP-02 HTTP-03 -->

If the consumer produces no events, check the installed extensions, provider registration and log level. If a marker appears twice, compare the selected categories and registration paths. Confirm application-wide behavior with a running consumer before assuming all other access logs follow the same policy.

Run `./mvnw -pl quarkus -am test` from the repository root. Inspect [the run conditions](../operations.md#read-the-evidence) before comparing results.

## Verification by rule
<!-- doc: id=quarkus.check kind=reference audience=developer -->
<!-- relates: HTTP-01 HTTP-02 HTTP-03 -->

| Rule | Code | Assertion | Scope or additional check |
| --- | --- | --- | --- |
| HTTP-01 | [IncomingRequestFilter](../../quarkus/src/main/java/de/neitzel/quarkus/util/IncomingRequestFilter.java#L40) | [RequestLoggingTest](../../quarkus/src/test/java/de/neitzel/quarkus/util/RequestLoggingTest.java#L31-L80) | Mock request context. |
| HTTP-02 | [LoggingRequestFilter](../../quarkus/src/main/java/de/neitzel/quarkus/util/LoggingRequestFilter.java#L31) | [RequestLoggingTest](../../quarkus/src/test/java/de/neitzel/quarkus/util/RequestLoggingTest.java#L31-L80) | Mock client context. |
| HTTP-03 | [GlobalRouteLogging](../../quarkus/src/main/java/de/neitzel/quarkus/util/GlobalRouteLogging.java#L31) | [RequestLoggingTest](../../quarkus/src/test/java/de/neitzel/quarkus/util/RequestLoggingTest.java#L31-L80) | Mock routing context. |

## Further reading

[Module guide](../../quarkus/README.md)
