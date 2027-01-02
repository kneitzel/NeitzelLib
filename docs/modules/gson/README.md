# JSON adapters and durable grid preferences

[Handbook](../../README.md) · [Integration paths](../../integration.md) · [Packages](../../packages.md#gson) · [Build and diagnosis](../../operations.md)

**`de.neitzel.lib:gson`** · [Module POM](../../../gson/pom.xml)

Use the adapters for application-owned JSON and the grid codecs for saved views. A saved setup is portable across sessions. It does not carry row selection or a previous warning approval.

## Integration
<!-- doc: id=gson.use kind=task audience=developer -->
<!-- relates: JSON-01 JSON-02 JSON-03 -->

1. Configure the delegate `GsonBuilder` before constructing `ExcludeFieldsAdapter`. Register the adapter after it captures the delegate. Keep separate rules for reading and writing.
2. Give the grid a stable setup identity and definition version. Register any custom filter codecs with `GridSetupJson` before opening a file. Save a versioned setup independently of its storage location.
3. Open `GridSetupFiles.forApplication(name)` when using the optional file service. Retain the returned revision and compare it on save. On conflict, read the current copy and reconcile the selections.

## Functional specification

[JSON-01 – JSON-03](../../SPECIFICATION.md#gson) · [Assessed outcomes](../../VERIFICATION.md#gson)

## Implementation
<!-- doc: id=gson.structure kind=implementation audience=developer -->
<!-- relates: JSON-01 JSON-02 JSON-03 -->

The codec checks the document format, filter types and versions. `JsonGridSetupStore` owns the on-disk representation and revision comparison. The [FX integration](../fx/README.md) attaches grid state to the application service. The neutral [grid model](../data-grid/README.md) remains independent of the JSON implementation.

Direct library dependencies · [core](../core/README.md) · [data-grid](../data-grid/README.md)

## Operations
<!-- doc: id=gson.operate kind=troubleshooting audience=operator,developer -->
<!-- relates: JSON-01 JSON-02 JSON-03 -->

Test round trips with a missing numeric value and an explicit width. If a newer file cannot be decoded, preserve it and check the schema and codec registration. For a concurrent edit, compare both versions before saving a replacement. Back up the existing file before an intentional reset.

Run `./mvnw -pl gson -am test` from the repository root. Inspect [the run conditions](../../operations.md#read-the-evidence) before comparing results.

## Verification by rule
<!-- doc: id=gson.check kind=reference audience=developer -->
<!-- relates: JSON-01 JSON-02 JSON-03 -->

| Rule | Code | Assertion | Scope or additional check |
| --- | --- | --- | --- |
| JSON-01 | [ExcludeFieldsAdapter](../../../gson/src/main/java/de/neitzel/gson/adapter/ExcludeFieldsAdapter.java#L82) | [AdapterContractTest](../../../gson/src/test/java/de/neitzel/gson/adapter/AdapterContractTest.java#L33-L43) | Read behavior delegates to the original adapter. |
| JSON-02 | [GridSetupJson](../../../gson/src/main/java/de/neitzel/gson/grid/GridSetupJson.java#L160) | [GridSetupJsonTest](../../../gson/src/test/java/de/neitzel/gson/grid/GridSetupJsonTest.java) and [OpenJML](../../../scripts/check-gson-openjml.py) | The proof covers selection on an integer version. Recheck custom codecs on each application upgrade. |
| JSON-03 | [JsonGridSetupStore](../../../gson/src/main/java/de/neitzel/gson/grid/JsonGridSetupStore.java#L91) | [GridFileStoreTest](../../../gson/src/test/java/de/neitzel/gson/grid/GridFileStoreTest.java#L89-L125) | Exercise the target filesystem independently. |

### Verify the setup version decision

From the repository root on Linux x86_64, run the source proof and its
future-format counterexample with OpenJML 21.0.30.

```bash
python3 scripts/check-gson-openjml.py /path/to/openjml
```

Decoding calls the guard immediately after converting the version to an
integer. The JDK 25 tests cover the full decoder, JSON schemas, codec
callbacks and store behavior.

## Further reading

[Module guide](usage.md) · [Saved DataGrid setups](../fx/saved-setups.md) · [DataGrid layout, grouping and saved application setups](../fx/data-grid-layout.md)
