# Packaged configuration fixture

This fixture consumes the packaged `core` and `log4j` artifacts. Its process
driver moves the package into a path containing spaces and uses a different
working directory for each case. Distinct test files cover explicit paths,
working-directory precedence, artifact neighbors, Log4j's system property,
the consumer's fallback resource and the missing-resource diagnostic.
Each logging success requires a marker in the file written by a real
Log4j 1 FileAppender with the configured layout.

The consumer owns `log4j.default.properties` and the named resources under
`example/configuration/`. Its reachability metadata includes the selected
Log4j appender and layout with their JavaBeans lookups, a SQL file, a text
file and the base name of the translations. The library registers the
well-known Log4j fallback path. The process calls `Query.setQueryResource`
and checks the SQL contents, German message and text.

## Run

Use JDK 25, Maven Wrapper 3.9.11, and Python 3. From the library
checkout, install the two built artifacts in a dedicated Maven repository.

```sh
repo=$(mktemp -d)
./mvnw -B -ntp -Dmaven.repo.local="$repo" -pl core,log4j -am install
./mvnw -B -ntp -Dmaven.repo.local="$repo" -f native-tests/pom.xml \
  -Pconfiguration-fixture -pl fixtures/configuration-app clean package
python3 native-tests/fixtures/configuration-app/check.py --java-home "$JAVA_HOME"
```

For the native probe, set `GRAALVM_HOME` and `JAVA_HOME` to GraalVM CE
25.6.5.1 on Linux ARM64 and add `native-tests` to the profiles:

```sh
./mvnw -B -ntp -Dmaven.repo.local="$repo" -f native-tests/pom.xml \
  -Pconfiguration-fixture,native-tests -pl fixtures/configuration-app clean package
python3 native-tests/fixtures/configuration-app/check.py --native
```

Rebuild without the consumer's default resource for the native negative
case, using the same Maven repository and toolchain:

```sh
./mvnw -B -ntp -Dmaven.repo.local="$repo" -f native-tests/pom.xml \
  -Pconfiguration-fixture,native-tests -pl fixtures/configuration-app \
  -Dnative.app.resource.exclude=log4j.default.properties clean package
python3 native-tests/fixtures/configuration-app/check.py --missing-native-default
```

The JVM command covers ordinary JAR neighbors and tests a package with the
application's fallback resource removed. Native neighbors are separate
files placed beside the relocated executable after the resource-fallback
case runs. The native command uses
`--exact-reachability-metadata` at build time and
`-XX:MissingRegistrationReportingMode=Exit` at runtime. Both commands print
an evidence directory with per-process output and the generated appender files.
See the [core configuration contract](../../../core/docs/configuration.md)
and [Log4j configuration contract](../../../log4j/README.md).

## Qualification on 6 December 2026

The three isolated CodeSource variants failed on the original JVM
implementation in both libraries. Those same cases passed after the
lookup was made optional. The first strict Linux ARM64 image resolved
configuration files but exited with code 172 in Log4j's automatic startup.
The first missing reflection entry was
`Thread.getContextClassLoader()` in Log4j's loader. The default-file
lookup and loader metadata now travel in the library JAR. The fixture
supplies the metadata for its appender, layout and resources.

The strict build without the application default printed
`consumer fallback resource not found: /log4j.default.properties` and
exited successfully in a working directory without candidate files.
The valid resource, JAR neighbor and executable neighbor are distinct
process cases. On the qualified Native Image toolchain the regular file
appender worked with a resource, an adjacent file, a working-directory
file, an absolute file and an explicit `log4j.configuration` property.
The final run passed 11 ordinary JVM cases and 10 strict native cases
with the application default present, plus the separate native build
without it. The native executable SHA-256 was
`5ab6386797bf296ee5e8dc0f6d98b9e185c039fab4cde001f5f0fa267acdfc76`.
The 64-bit AArch64 ELF used `libz.so.1`, `libc.so.6` and the Linux
ARM64 loader. A subsequent `package -DskipNativeBuild=true` removed the
old executable before Maven skipped compilation.

Local evidence is in `/tmp/ticket12-{core-red-relative,log4j-red,green}.log`,
`/tmp/ticket12-native-red-strict.log`,
`/tmp/ticket12-native-missing-default.log`, and
`/tmp/ticket12-validation-final.log`.
