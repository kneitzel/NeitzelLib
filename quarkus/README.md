# Quarkus request filters

[Product handbook](../docs/README.md) · [Integration and rules](../docs/modules/quarkus.md) · [Code and checks](../docs/modules/quarkus.md#verification-by-rule)

The `de.neitzel.lib:quarkus` JAR contains three filters for Quarkus REST,
the REST Client and Vert.x Reactive Routes.

| Class | Registration and behavior |
| --- | --- |
| `IncomingRequestFilter` | Jakarta REST discovers its `@Provider` annotation and runs it before matching the resource. |
| `LoggingRequestFilter` | Register it on the REST Client interface with `@RegisterProvider(LoggingRequestFilter.class)`. Quarkus REST Client can also discover `@Provider` globally when its provider autodiscovery is enabled. |
| `GlobalRouteLogging` | The Reactive Routes extension discovers `@RouteFilter(100)`. The filter continues the route chain after logging. |

Each filter logs the method, path and header names. Request query strings
and header values stay out of the log, including authorization and cookies.

The module builds `META-INF/jandex.idx` into its own JAR during
`process-classes`. Quarkus adds the dependency's indexed classes to build-time
discovery, so consumers of this JAR can leave `quarkus.index-dependency` unset.
[Quarkus bean discovery](https://quarkus.io/guides/cdi-reference#bean_discovery) ·
[REST Client providers](https://quarkus.io/guides/rest-client#quarkus-rest-client_quarkus-rest-client-provider-autodiscovery)

The [archived consumer probe](https://github.com/kneitzel/NeitzelLib/blob/f233ee45cbff94f9420cfbef21bff99950f55155/native-tests/fixtures/quarkus-filters/README.md)
checks each filter in its own logging category using real HTTP requests. It
compares a fast-JAR JVM application and a Quarkus native executable on Linux ARM64.
