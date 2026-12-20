# JSON adapters and durable grid preferences

[Handbook](../README.md) · [Integration paths](../integration.md) · [Packages](../packages.md#gson) · [Build and diagnosis](../operations.md)

**`de.neitzel.lib:gson`** · [Module POM](../../gson/pom.xml)

Use the adapters for application-owned JSON and the grid codecs for saved views. A saved setup is portable across sessions. It does not carry row selection or a previous warning approval.

## Integration
<!-- doc: id=gson.use kind=task audience=developer -->
<!-- relates: JSON-01 JSON-02 JSON-03 -->

1. Configure the delegate `GsonBuilder` before constructing `ExcludeFieldsAdapter`. Register the adapter after it captures the delegate. Keep separate rules for reading and writing.
2. Give the grid a stable setup identity and definition version. Register any custom filter codecs with `GridSetupJson` before opening a file. Save a versioned setup independently of its storage location.
3. Open `GridSetupFiles.forApplication(name)` when using the optional file service. Retain the returned revision and compare it on save. On conflict, read the current copy and reconcile the selections.

## Functional specification

| ID | Starting state and action | Expected result |
| --- | --- | --- |
| JSON-01 | Write an object with one excluded field. | The adapter omits that field from output and retains other fields. |
| JSON-02 | Read a setup with a future format or unregistered codec. | Decoding rejects the unsupported input. |
| JSON-03 | Two processes try to replace the same stored revision. | At most one replacement succeeds. |

## Implementation
<!-- doc: id=gson.structure kind=implementation audience=developer -->
<!-- relates: JSON-01 JSON-02 JSON-03 -->

The codec checks the document format, filter types and versions. `JsonGridSetupStore` owns the on-disk representation and revision comparison. The [FX integration](fx.md) attaches grid state to the application service. The neutral [grid model](data-grid.md) remains independent of the JSON implementation.

Direct library dependencies · [core](core.md) · [data-grid](data-grid.md)

## Operations
<!-- doc: id=gson.operate kind=troubleshooting audience=operator,developer -->
<!-- relates: JSON-01 JSON-02 JSON-03 -->

Test round trips with a missing numeric value and an explicit width. If a newer file cannot be decoded, preserve it and check the schema and codec registration. For a concurrent edit, compare both versions before saving a replacement. Back up the existing file before an intentional reset.

Run `./mvnw -pl gson -am test` from the repository root. Inspect [the run conditions](../operations.md#read-the-evidence) before comparing results.

## Verification by rule
<!-- doc: id=gson.check kind=reference audience=developer -->
<!-- relates: JSON-01 JSON-02 JSON-03 -->

| Rule | Code | Assertion | Scope or additional check |
| --- | --- | --- | --- |
| JSON-01 | [ExcludeFieldsAdapter](../../gson/src/main/java/de/neitzel/gson/adapter/ExcludeFieldsAdapter.java#L82) | [AdapterContractTest](../../gson/src/test/java/de/neitzel/gson/adapter/AdapterContractTest.java#L31-L41) | Read behavior delegates to the original adapter. |
| JSON-02 | [GridSetupJson](../../gson/src/main/java/de/neitzel/gson/grid/GridSetupJson.java#L160) | [GridSetupJsonTest](../../gson/src/test/java/de/neitzel/gson/grid/GridSetupJsonTest.java#L72-L90) | Recheck custom codecs on each application upgrade. |
| JSON-03 | [JsonGridSetupStore](../../gson/src/main/java/de/neitzel/gson/grid/JsonGridSetupStore.java#L91) | [GridFileStoreTest](../../gson/src/test/java/de/neitzel/gson/grid/GridFileStoreTest.java#L87-L123) | Exercise the target filesystem independently. |

## Further reading

[Module guide](../../gson/README.md) · [Saved DataGrid setups](../../fx/docs/saved-setups.md) · [DataGrid layout, grouping and saved application setups](../../fx/docs/data-grid-layout.md)
