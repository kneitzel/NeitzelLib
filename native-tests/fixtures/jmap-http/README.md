# Packaged JMAP and Stalwart HTTP checks

The driver launches an independent Python server on two ephemeral loopback
ports. Separate JVM and Native Image processes use the packaged `net` module
for these HTTP/1.1 exchanges with and without TLS.

- `JmapClient` discovers through a relative redirect and selects credentials
  independently for a second origin. The server sees a request without
  credentials before a second client supplies that origin's own credential.
  The probe checks malformed discovery, the redirect limit, HTTP 401, and
  the distinction between an HTTP 400 problem and an HTTP 200 method error.
- The client uploads binary bytes and replaces an existing local file with
  the downloaded bytes. The server checks the expanded URI for a UTF-8
  filename with reserved characters and delivers those same bytes.
- `StalwartAccess` reads account permissions, follows the gzip schema redirect
  and verifies the digest. The driver atomically replaces the schema file
  while the client is running. `StalwartDirectory` uses the received schema
  to request `enable` and then `isEnabled` in real `x:Domain/get` requests.
  The driver checks schema cache use by counting wire requests. The client
  rejects a bad digest, a foreign schema redirect and an account HTTP 401.
  `StalwartManagement` also reads the projected settings singleton.
- The driver generates a TLS certificate for `localhost` and two disposable
  PKCS12 truststores. A valid chain and matching SAN allow communication.
  An unrelated truststore and a trusted certificate reached through an IP
  outside its SAN both fail before either HTTP handler receives a request.

## Build and run

Use JDK 25, Maven Wrapper, Python 3 and OpenSSL. Run from the repository root.

```sh
repo=$(mktemp -d)
fixture=native-tests/fixtures/jmap-http
./mvnw -B -ntp -Dmaven.repo.local="$repo" -pl net -am install
./mvnw -B -ntp -Dmaven.repo.local="$repo" -f native-tests/pom.xml \
  -Pjmap-http-fixture -pl fixtures/jmap-http clean package
python3 "$fixture/check.py" --jvm-only
```

On Linux ARM64, build with GraalVM CE 25.6.5.1 as `JAVA_HOME` and
`GRAALVM_HOME` and put its `bin` on `PATH` for Maven. The driver copies the
complete native output to a path containing spaces, uses a separate working
directory and requires strict missing-registration reporting. Pass the
independent JVM to compare both runtimes.

```sh
./mvnw -B -ntp -Dmaven.repo.local="$repo" -f native-tests/pom.xml \
  -Pjmap-http-fixture,native-tests -pl fixtures/jmap-http clean package
python3 "$fixture/check.py" --java /path/to/jdk-25/bin/java
```

For the negative control, exclude the packaged net metadata. HTTPS discovery
by hostname must then fail in the strict image at the JDK resolver service
lookup before reaching TLS. The application supplies no replacement resolver.

```sh
./mvnw -B -ntp -Dmaven.repo.local="$repo" -f native-tests/pom.xml \
  -Pjmap-http-fixture,native-tests,jmap-http-omit-net-metadata \
  -pl fixtures/jmap-http clean package
python3 "$fixture/check.py" --native-only --scheme https --missing-resolver \
  --java /path/to/jdk-25/bin/java
```

## Classpath and metadata

The driver prepends the fixture JAR to the dependency classpath Maven records
in `target/runtime-classpath`. That file contains `de.neitzel.lib:net:1.0.10`,
Gson 2.15.0, Error Prone
Annotations 2.50.0, JavaMail 1.6.2, Activation 1.1, SLF4J API 2.0.20 and
JetBrains Annotations 26.1.0. The Python server, certificate and schema files
are external to the image. HTTP and TLS use the JDK's HTTP client and JSSE.

The [net metadata](../../../net/src/main/resources/META-INF/native-image/de.neitzel.lib/net/reachability-metadata.json)
registers the optional `InetAddressResolverProvider` service path when
`InetAddress` is reached. The image uses the JDK's built-in resolver when
that classpath resource is absent. This lookup is shared with the IMAPS
consumer. No extra TLS provider or reflective DTO registration is needed
for the tested wire paths.

The original strict executable failed at runtime at `LinkedHashMap#<init>()`
while Gson looked up a serializer for a JMAP request's collection classes. The request
now constructs a JSON tree from the immutable wire values. It still uses
the established Gson writer for the same UTF-8 bytes and request limits.
`JmapBatchTest` verifies property and element order, escaped text, exact
numbers and nulls, and omitted, empty and populated creation ID maps.

## Qualification

The HTTP and HTTPS contracts passed on Linux ARM64 with Temurin
25.0.5.1+2 and GraalVM CE 25.6.5.1+2.1 using strict missing-registration
reporting. The live schema replacement changed the requested property and
the typed activation value in the directory result. Both certificate
failures were rejected by JMAP discovery and by Stalwart account access.
The shared resolver entry also passed the packaged IMAPS regression on both
runtimes.
Omitting the net metadata reproduced the strict resolver failure with exit
status 172, before TLS or HTTP processing.
