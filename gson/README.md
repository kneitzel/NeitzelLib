# Gson helpers

[Product handbook](../docs/README.md) · [Integration and rules](../docs/modules/gson.md) · [Code and checks](../docs/modules/gson.md#verification-by-rule)

This module supplies existing Gson configuration/type adapters and optional DataGrid setup JSON support.

`de.neitzel.gson.grid.GridSetupJson` encodes explicit format-version-1 and format-version-2 documents with independently versioned filter codecs. It depends on neutral `data-grid` contracts, not JavaFX. See [saved setups](../fx/docs/saved-setups.md) for schema behavior, custom codecs and application-owned storage. The `fx` and `data-grid` modules do not depend on this JSON implementation.

Use the repository's declared Java 25/Maven wrapper baseline. Run the Gson tests and affected data-grid/FX integration tests when changing the saved setup schema.

`GridSetupFiles.forApplication(name)` creates the optional application service and
revision-aware JSON file store. It reuses core application-directory resolution;
construction creates no files. FX attachment, failure/conflict recovery and lifecycle
are documented in the [layout/persistence guide](../fx/docs/data-grid-layout.md).

## Excluding fields from JSON output

When constructing `ExcludeFieldsAdapter` with a `GsonBuilder`, configure
the delegate's type adapters and options on the builder first. The constructor
takes a snapshot of those settings. Register the field-excluding adapter on
the same builder after constructing it. Reads use the captured delegate and
the field list applies to writes.

## Native Image

These notes support existing integrations. [Native Image qualification](../README.md#archived-native-image-tests) ended on 10 December 2026.

`GridSetupJson` constructs and parses JSON explicitly. Register custom filter
codecs on the `GridSetupJson` instance before reading or writing a setup.
Codecs that use Gson reflection for their own payload types need application
reachability metadata for those types.

For reflective settings values in `JsonConfiguration`, the application owns
the reachability metadata for its model or supplies an explicit Gson adapter
that avoids reflection. Register the fields Gson enumerates in both the
concrete settings class and each declaring superclass, and the constructor
used for deserialization. `ExcludeFieldsAdapter` first builds a JSON tree with
its delegate and then removes the selected keys. A reflective delegate still
needs access to those fields. This adapter excludes keys from writes. On
reads it delegates to Gson.

The Gson helpers module supplies conditional metadata for the no-argument
`HashMap` constructor that Gson looks up when saving the standard settings
map. Applications using `JsonConfiguration.builder()` with a different concrete
map or custom adapter also own any metadata their supplied types need.

The [archived Gson persistence fixture](https://github.com/kneitzel/NeitzelLib/blob/f233ee45cbff94f9420cfbef21bff99950f55155/native-tests/fixtures/gson-persistence/README.md)
shows application-owned metadata and compares persisted JVM and Native Image
files. See the [GraalVM metadata reference](https://www.graalvm.org/latest/reference-manual/native-image/metadata/).
