# Configuration files and application resources

`Configuration.load(name)` reads a properties file from the supplied path.
A relative name first identifies a file in the process working directory.
If that file is missing, the same name is tried beside the artifact that
supplied the `Configuration` class. For example, with
`tool/lib/core-1.0.10.jar` on the classpath, the neighbor is
`tool/lib/settings.properties`. An absolute path identifies the file
directly.

The neighbor lookup requires a local file URL for the library artifact.
A class loader without a code source, without a location, or with a
non-file location still supports absolute and working-directory-relative
paths. In the archived Linux ARM64 GraalVM experiment, the runtime used
the relocated executable as the artifact location and found the neighboring
file alongside it. When no configuration file is
available, the missing-file diagnostic records the attempted path and
existing configuration values are retained.
Applications can use [application configuration directories](application-directories.md)
to choose an explicit file path.

## File encoding

`Configuration.load(name)` enables UTF-8 detection and uses the JVM's default
charset as the fallback. Use `load(name, encoding, acceptUTF8)` to specify the
fallback or turn detection off. The loader uses `FileUtils.createUniversalFileReader`.

| File contents | Reader with `acceptUTF8=true` |
| --- | --- |
| Valid UTF-8 with a UTF-8 byte order mark (BOM) | Reads UTF-8 and skips the mark |
| UTF-8 BOM followed by malformed bytes | Throws `IOException`. The configuration loader logs the error. |
| Valid UTF-8 with multibyte characters and without a BOM | Reads UTF-8 even if the bytes also decode in the fallback charset |
| Empty, ASCII-only or malformed UTF-8 without a BOM | Uses the supplied fallback charset |

With detection off, the reader uses the supplied charset. Selecting UTF-8,
including by an alias such as `UTF8`, still skips a UTF-8 BOM. When using
`FileUtils.createUniversalFileReader` without a charset argument, the fallback
is ISO-8859-15.

`FileUtils.isUTF8(file)` validates the complete byte sequence. Empty and
ASCII-only files pass validation. For example, the bytes `C3 A9` pass and
decode to `é` in UTF-8. Use an explicit charset with detection disabled
when the file's encoding is already known.

`ConvertedEncodingFileReader` uses the same detection rule to decide when
to convert to the target charset. It reads fallback files directly in the
target charset and deletes the temporary copy of a converted file on close.

## Integer and date properties

Subclasses read typed properties with `getIntegerProperty` and
`getLocalDateProperty`.

| Stored value | Integer getter | Date getter |
| --- | --- | --- |
| Key absent | Supplied default | Supplied default |
| Empty value, such as `limit=` | `null` | `null` |
| Parsable value | Parsed integer | Date resolved using the supplied pattern |
| Unparsable value | `NumberFormatException` | `DateTimeParseException` |

The typed setters write an empty value for `null`. It still reads as
`null` after saving and reloading the properties. The date getter uses
the pattern formatter's default resolver. With `yyyy-MM-dd`, for
example, `2026-02-31` resolves to `2026-02-28`.

## Application resources

`Query.setQueryResource` reads a classpath SQL resource by name.
`RegionalizationMessage` loads a resource bundle selected by its caller.
The consumer owns SQL files, translations and any other dynamically named
resources. For GraalVM builds, register the actual SQL and text paths and
the application bundle base names in the consumer's reachability metadata.
The [archived configuration fixture](https://github.com/kneitzel/NeitzelLib/blob/f233ee45cbff94f9420cfbef21bff99950f55155/native-tests/fixtures/configuration-app/README.md)
shows this with a SQL resource, a German bundle and a separate text resource.
