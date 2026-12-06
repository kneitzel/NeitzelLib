# Packaged IMAPS and MIME checks

The probe calls the packaged `net` module's public `ImapAccountMonitor`
constructor, `addFolder`, listener, `check` and `close` methods. An independent
GreenMail JVM binds only `127.0.0.1` on an OS-selected port. The driver creates
disposable PKCS12 truststores using the chosen JDK's `keytool`. The accepting
store contains the server certificate. The rejecting store contains a
different certificate. The consumer enables server name verification against
the test certificate's `localhost` DNS SAN in both cases.

After the monitor opens and checks an empty inbox, a second IMAPS client
appends a generated message while the monitor remains connected. The probe
checks the new-message event, UTF-8 text and decoded binary attachment on the
delivered JavaMail message. It also reparses the retrieved wire message with
`MimeMessage` to exercise Activation's reflective mailcap handlers with a MIME
stream. The IMAP provider can supply a multipart from its own body structure
without making that same conversion. The driver checks the acknowledged
`LOGOUT` and uses a separate connection to verify the server's `\Seen` flag.

## Build and run

Use JDK 25, Maven Wrapper and Python 3. From the repository root, install the
library into an isolated repository and run the JVM baseline.

```sh
repo=$(mktemp -d)
fixture=native-tests/fixtures/imap-mail
./mvnw -B -ntp -Dmaven.repo.local="$repo" -pl net -am install
./mvnw -B -ntp -Dmaven.repo.local="$repo" -f native-tests/pom.xml \
  -Pimap-mail-fixture -pl fixtures/imap-mail clean package
python3 "$fixture/check.py" --jvm-only
```

For the native comparison on Linux ARM64, run Maven with `JAVA_HOME` and
`GRAALVM_HOME` set to GraalVM CE 25.6.5.1 and its `bin` on `PATH`.
The driver copies the complete image into a directory containing spaces and
runs it from a different working directory. Use an independent JDK 25 for
the comparison and server.

```sh
./mvnw -B -ntp -Dmaven.repo.local="$repo" -f native-tests/pom.xml \
  -Pimap-mail-fixture,native-tests -pl fixtures/imap-mail clean package
python3 "$fixture/check.py" --java /path/to/jdk-25/bin/java
```

For the negative image, exclude only the `net` metadata file during Native
Image compilation. The fixture checks that the image reaches the monitor but
exits with a strict missing registration error at the JavaMail resource lookup.

```sh
./mvnw -B -ntp -Dmaven.repo.local="$repo" -f native-tests/pom.xml \
  -Pimap-mail-fixture,native-tests,imap-mail-omit-metadata \
  -pl fixtures/imap-mail clean package
python3 "$fixture/check.py" --native-only --missing-metadata --java /path/to/jdk-25/bin/java
```

## Classpath and metadata

The consumer classpath consists of the fixture, `de.neitzel.lib:net:1.0.10`,
JavaMail 1.6.2, Activation 1.1, Gson 2.15.0, Error Prone Annotations 2.50.0,
SLF4J API 2.0.20 and JetBrains Annotations 26.1.0. Maven records the resolved
classpath in `target/runtime-classpath`. GreenMail Standalone 2.1.16 uses a
separate test-server classpath. [GreenMail documentation](https://greenmail-mail-test.github.io/greenmail/).

The probe checks the actual `IMAPSSLStore` created by JavaMail, its
`(Session, URLName)` construction path, and the mailcap-selected handlers for
multipart and text content. The [net metadata](../../../net/src/main/resources/META-INF/native-image/de.neitzel.lib/net/reachability-metadata.json)
holds the three constructor registrations and Activation 1.1's reflective
lookup of its own `MailcapCommandMap` class. Initializing Java's `DataFlavor`
also looks up `java.awt.Image` by name while creating standard flavors, even
during plain-text and multipart processing. The image registers that lookup.
No GUI is used in the test. The module registers these resource paths.

| Resource | Purpose |
| --- | --- |
| `META-INF/javamail.default.address.map` and `META-INF/javamail.default.providers` | JavaMail defaults loaded by the session |
| `META-INF/javamail.address.map` and `META-INF/javamail.providers` | Known optional overrides probed by JavaMail, absent on this consumer classpath |
| `META-INF/mailcap` | JavaMail content-handler definitions loaded by Activation |
| `META-INF/services/java.net.spi.InetAddressResolverProvider` | Optional resolver probe when JavaMail connects by hostname, absent here so DNS uses the built-in resolver |

The Native Build Tools metadata repository 1.0.23 supplies the Activation
defaults including `META-INF/mailcap.default`. Native Image processes the
dependency's `javax.mail.Provider` service descriptor at build time.
The tests assert the default address and provider files, both mailcap loads,
both handlers, and the IMAPS provider from the actual runtime trace.

## Qualification

The separate consumer processes passed on Linux ARM64 with Temurin
25.0.5.1+2 and GraalVM CE 25.6.5.1+2.1 using strict missing-registration
reporting. The driver verified an acknowledgment for the monitor's
`STORE ... +FLAGS (\Seen)` and `LOGOUT` commands, and confirmed the inbox
flag through a later independent session.
The targeted omission build exited with status 172 at
`META-INF/javamail.default.address.map` before reaching TLS negotiation.
