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

`Query.setQueryResource` reads a classpath SQL resource by name.
`RegionalizationMessage` loads a resource bundle selected by its caller.
The consumer owns SQL files, translations and any other dynamically named
resources. For GraalVM builds, register the actual SQL and text paths and
the application bundle base names in the consumer's reachability metadata.
The [archived configuration fixture](https://github.com/kneitzel/NeitzelLib/blob/f233ee45cbff94f9420cfbef21bff99950f55155/native-tests/fixtures/configuration-app/README.md)
shows this with a SQL resource, a German bundle and a separate text resource.
