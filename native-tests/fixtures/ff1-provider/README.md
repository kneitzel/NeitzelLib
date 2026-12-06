# FF1 provider and random generation probe

This fixture consumes the packaged `encryption` JAR. It checks both
encryption and decryption against [NIST FF1-AES samples 1 and 8](https://csrc.nist.gov/csrc/media/projects/cryptographic-standards-and-guidelines/documents/examples/ff1samples.pdf).
Both samples use the decimal domain with alphabet `0123456789`.

| NIST sample | AES key size | Tweak (hex) | Plaintext | Ciphertext |
| --- | --- | --- | --- | --- |
| 1 | 128 bits | empty | `0123456789` | `2433477484` |
| 8 | 256 bits | `39383736353433323130` | `0123456789` | `1001623463` |

The process also calls `FF1Encryption.createNewKey` and
`FF1Encryption.createNewTweak`. It checks exact key lengths for 128, 192 and
256 bits, distinct generated keys and tweaks, and format-preserving round trips
with the generated values. The driver requires different tweak fingerprints
across two launches of each package. It reports no generated keys or raw tweaks.
The sample keys and tweaks are public test inputs.

## Run locally

From the NeitzelLib root, install the library into a separate Maven repository
and package the consumer with JDK 25.

```sh
repo=$(mktemp -d)
fixture=native-tests/fixtures/ff1-provider
./mvnw -B -ntp -Dmaven.repo.local="$repo" -pl encryption -am clean install
./mvnw -B -ntp -Dmaven.repo.local="$repo" -f native-tests/pom.xml \
  -Pff1-provider-fixture -pl fixtures/ff1-provider clean package
python3 "$fixture/check.py" --jvm-only --java /path/to/jdk-25/bin/java
```

With GraalVM 25 selected as Maven's Java, build the executable and compare it to
an independent JDK. The driver relocates both packages and starts them from a
different working directory. The native run uses exact reachability metadata
checking with missing registrations set to exit.

```sh
./mvnw -B -ntp -Dmaven.repo.local="$repo" -f native-tests/pom.xml \
  -Pff1-provider-fixture,native-tests -pl fixtures/ff1-provider clean package
python3 "$fixture/check.py" --java /path/to/jdk-25/bin/java
```

Besides the fixture JAR, Maven resolves `de.neitzel.lib:encryption:1.0.10`,
`com.idealista:format-preserving-encryption:1.0.0`, SLF4J API 2.0.20 and
JetBrains Annotations 26.1.0. JavaFX and JDBC are absent from this classpath.

## JCA providers and initialization

The FPE library invokes `Cipher.getInstance("AES/CBC/NoPadding")` for FF1's
pseudorandom function. The wrapper invokes `KeyGenerator.getInstance("AES")`
when asked for a new key and uses its class-owned `SecureRandom` for tweaks.
The Temurin JVM's JCA debug log showed the AES cipher and key generator from
SunJCE and SUN NativePRNG opening the Linux random sources. A diagnostic
Native Image build used `-H:+TraceSecurityServices` to confirm that reachability
of these factory paths automatically registers the bundled SunJCE AES and SUN
random services. The wrapper names the JCA algorithms and lets the runtime
select the provider. This consumer needs no extra provider, initialization
override or application-specific reachability metadata. [GraalVM JCA registration](https://www.graalvm.org/jdk25.6/reference-manual/native-image/dynamic-features/JCASecurityServices/)

The accompanying `-H:+PrintClassInitialization` report lists
`FF1Encryption`, SUN's `NativePRNG` and the SunJCE random holder as runtime
initialized. The wrapper constructs its static tweak generator on first class
use and creates the AES key generator when called. The native process checks
generation on every launch with the same executable.

## Qualification

Debian 13.8 ARM64 passed with Temurin 25.0.5.1+2 and GraalVM CE 25.6.5.1+2.1
using Native Build Tools 1.1.20. Both moved packages passed the vectors and
generation checks in two independent runs. A JVM control with a deliberately
altered expected ciphertext failed at the sample 1 encryption assertion.
