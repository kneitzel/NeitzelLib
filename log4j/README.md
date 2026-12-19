# Legacy Log4j 1 configuration

[Product handbook](../docs/README.md) · [Integration and rules](../docs/modules/log4j.md) · [Code and checks](../docs/modules/log4j.md#verification-by-rule)

Call `Log4jUtils.setLog4jConfiguration()` or supply a configuration file and
fallback resource to the two-argument overload. Resolution uses this order.

1. When `log4j.configuration` is set, Log4j handles the setting itself.
2. Use the supplied file. The default `./log4j.properties` is relative to
   the working directory.
3. For a missing relative file, try the same name beside the library
   artifact that supplied `Log4jUtils`, provided it has a local file
   location. If the class loader has no local location, continue with the
   fallback resource.
4. Load the consumer's classpath resource. The default is
   `/log4j.default.properties`. The library supplies the resource name
   and the consuming application supplies the contents.

If the resource is missing too, Log4j emits a warning naming the attempted
file and resource and leaves its existing configuration alone. The helper
`getLog4jLogfileAtJar(name)` returns a candidate neighbor path or `null`
if no local artifact directory is available.

The archived Linux ARM64 GraalVM fixture resolved relative neighbors
beside the relocated executable as well.

A GraalVM consumer supplies the default file's contents. This library
registers the known default lookup and Log4j's thread context class-loader
access. Applications register any custom fallback path and the appender,
layout and corresponding JavaBeans lookups for the configured types. The
[archived configuration fixture](https://github.com/kneitzel/NeitzelLib/blob/f233ee45cbff94f9420cfbef21bff99950f55155/native-tests/fixtures/configuration-app/README.md)
declares these entries and verifies that a real file appender writes a
marker from a fresh process.
