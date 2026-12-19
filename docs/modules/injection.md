# Component discovery and lifetimes

[Handbook](../README.md) · [Integration paths](../integration.md) · [Packages](../packages.md#injection) · [Build and diagnosis](../operations.md)

**`de.neitzel.lib:injection`** · [Module POM](../../injection/pom.xml)

Choose scanned components for a local package or an explicit component index for a fixed application. Lookup is type based. Decide which objects may be shared before exposing a service to a controller.

## Integration
<!-- doc: id=injection.use kind=task audience=developer -->
<!-- relates: INJECT-01 INJECT-02 -->

1. Pick a root class in the application package and pass it to `ApplicationContext`, or generate the component index at build time and open it with `ApplicationContext.fromIndex(loader)`.
2. Request shared services with `getComponent`. Request a fresh owner with `createComponent` for state such as a view controller. Keep track of resources that owner opens.
3. When multiple implementations share an interface, request the concrete registered type or narrow registration. Test the packaged class loader with the same component index as the application.

## Functional specification

| ID | Starting state and action | Expected result |
| --- | --- | --- |
| INJECT-01 | Request a fresh component after obtaining the shared instance. | Creation injects a distinct instance and preserves the existing singleton. |
| INJECT-02 | Load with a missing or invalid component index. | Startup reports the index problem. |

## Implementation
<!-- doc: id=injection.structure kind=implementation audience=developer -->
<!-- relates: INJECT-01 INJECT-02 -->

Component discovery builds a type registry before resolving constructor, field and setter dependencies. The creation path fills dependencies on fresh instances while service lookup reuses shared entries. The [JavaFX adapter](fx-injection.md) handles the release boundary for owned UI objects.

## Operations
<!-- doc: id=injection.operate kind=troubleshooting audience=operator,developer -->
<!-- relates: INJECT-01 INJECT-02 -->

A missing index and an unresolved dependency need different fixes. First inspect the built resources and the chosen class loader. If discovery succeeded, inspect the full dependency chain for unregistered or competing types. Regenerate the index after moving components.

Run `./mvnw -pl injection -am test` from the repository root. Inspect [the run conditions](../operations.md#read-the-evidence) before comparing results.

## Verification by rule
<!-- doc: id=injection.check kind=reference audience=developer -->
<!-- relates: INJECT-01 INJECT-02 -->

| Rule | Code | Assertion | Scope or additional check |
| --- | --- | --- | --- |
| INJECT-01 | [ApplicationContext](../../injection/src/main/java/de/neitzel/injection/ApplicationContext.java#L135) | [ApplicationContextInjectionTest](../../injection/src/test/java/de/neitzel/injection/ApplicationContextInjectionTest.java#L79-L91) | Check object identity and injected dependencies separately. |
| INJECT-02 | [ApplicationContext](../../injection/src/main/java/de/neitzel/injection/ApplicationContext.java#L48) | [IndexedApplicationContextTest](../../injection/src/test/java/de/neitzel/injection/IndexedApplicationContextTest.java#L84-L95) | Repeat with the actual distribution class loader. |

## Further reading

[Module guide](../../injection/README.md)
