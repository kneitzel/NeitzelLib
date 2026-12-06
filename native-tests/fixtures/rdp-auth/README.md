# Packaged RDP authentication contract

This probe starts the public `RdpClient.connect` entry point from the
packaged `rdp` JAR. The Python peer binds to an OS-selected IPv4 loopback
port. It negotiates NLA over the real TLS socket and verifies the authentication
exchange and the first MCS byte. It uses only the project's [public test
PKI](../../../rdp/src/test/resources/tls/README.txt) and disposable fixture
credentials. The local realm and peer cover the exchange up to MCS.

| Case | Expected observation |
| --- | --- |
| TLS trust with an unrelated truststore | Certificate rejection before password acquisition |
| TLS with the test CA and a mismatched endpoint name | Certificate rejection before password acquisition |
| Explicit fingerprint approval with the unrelated truststore | The exact fixture certificate is approved and NTLMv2 reaches MCS |
| NTLMv2 HYBRID and HYBRID_EX with the CA | NTLM proof, transcript MIC, TLS binding, protected credentials and MCS |
| NTLMv2 HYBRID_EX with peer authorization code 5 | Successful credential exchange, then the public authorization reason with code 5 |
| Kerberos with the wrong fixture password | JAAS login fails before the connection sends CredSSP tokens |
| Kerberos with a local password-issued TGT | SPNEGO and Kerberos authenticate the fixture principal, then GSS TLS binding, protected credentials and MCS |

The peer checks the NTLMv2 proof independently of the library, using the
published [fixture NTOWFv2 key][ntowf]. The Kerberos peer uses Python GSSAPI
with the generated service keytab. The KDC log confirms password rejection,
a fresh TGT and a ticket for `TERMSRV/localhost` separately for each runtime. The candidate runs with a password
callback and obtains a fresh TGT on each connection. Client-side keytabs and
existing ticket caches are outside the current RDP login path.

## Reproduce

Use the repository Maven wrapper with Java 25. For the strict build, use
GraalVM CE 25.6.5.1 and select an independent Java 25 for the JVM comparison.
On Debian install `python3-cryptography`, `python3-gssapi`, `krb5-kdc` and
`krb5-admin-server` for the fixture. The script starts its own KDC over
loopback with a temporary krb5.conf, database, stash, replay cache and
keytab. The driver selects these settings explicitly for both peers.

```sh
repo=$(mktemp -d)
./mvnw -B -ntp -Dmaven.repo.local="$repo" -pl rdp -am install
./mvnw -B -ntp -Dmaven.repo.local="$repo" -f native-tests/pom.xml \
  -Prdp-auth-fixture,native-tests -pl fixtures/rdp-auth clean package
/usr/bin/python3 native-tests/fixtures/rdp-auth/check.py --java /path/to/jdk-25/bin/java
```

For a JVM-only run omit `native-tests` in the Maven profiles and pass
`--jvm-only` to the driver. To run TLS and NTLMv2 without provisioning a
Kerberos fixture, pass `--no-kerberos`. That option omits both Kerberos cases.
The driver uses a fresh working directory and moves the native distribution
to a path containing spaces before starting it with strict missing-registration
handling.

A Windows Kerberos connection still needs a reachable KDC, synchronized
clocks, a principal and password for a fresh TGT, and a registered
`TERMSRV/<Windows DNS name>` service principal in the right realm. The same
Windows name must be valid in the TLS certificate. The fixture proves JAAS,
the KDC exchange, JGSS/SPNEGO and the CredSSP hand-off. A live Windows domain
login and desktop activation are separate checks. [MIT KDC configuration][kdc]

## Native Image inputs

`rdp:1.0.10` carries the [reachability metadata][metadata] with the
`Krb5LoginModule` constructor, the `java.base` JAAS security bundle, and the
two constructors resolved reflectively by JGSS for Kerberos and SPNEGO.
These registrations are conditional on the RDP Kerberos path. The optional
JDK `InetAddressResolverProvider` service descriptor lookup has a separate
condition on `InetAddress`. The built-in resolver handles the fixture names.
The [RDP build descriptor][build-descriptor] selects only the JDK's
`sun.security.jgss.SunProvider` through the Native Image
`AdditionalSecurityProviders` build option. Every image that includes
`rdp` has the provider available, while NTLMv2 uses JSSE and the JCA
modules for TLS and its MD5/HMAC/RC4 operations. [GraalVM provider guide][jca]

The strict baseline before adding these inputs stopped at the JAAS bundle
lookup. Once JAAS could authenticate against the KDC, the native path
reported an unsupported GSS mechanism until the named provider was present.
A further strict run identified the resolver SPI lookup while canonicalizing
the TERMSRV service name.

## Qualification

The comparisons use Debian 13.8 ARM64, Temurin 25.0.5.1+2 and GraalVM CE
25.6.5.1+2.1, with MIT Kerberos 1.21.3, Python GSSAPI 1.9.0 and
cryptography 43.0.0. The ephemeral KDC accepts both UDP and TCP on loopback.

| Probe | Temurin JVM | Strict GraalVM Native Image |
| --- | --- | --- |
| Certificate chain, endpoint name and explicit fingerprint approval | Passed | Passed |
| NTLMv2 over HYBRID and HYBRID_EX, including early denial | Passed through CredSSP and MCS hand-off | Passed through CredSSP and MCS hand-off |
| Kerberos JAAS and JGSS with an isolated MIT realm | Passed wrong-password rejection and valid-password CredSSP through MCS hand-off | Passed the same cases with independently observed TGT and TERMSRV service-ticket issuance |

Live Windows domain and desktop tests remain open. The
[graphics fixture](../rdp-graphics/README.md) lists the separate codec and
display results.

[ntowf]: https://learn.microsoft.com/en-us/openspecs/windows_protocols/ms-nlmp/7795bd0e-fd5e-43ec-bd9c-994704d8ee26
[kdc]: https://web.mit.edu/kerberos/krb5-latest/doc/admin/conf_files/kdc_conf.html
[metadata]: ../../../rdp/src/main/resources/META-INF/native-image/de.neitzel.lib/rdp/reachability-metadata.json
[build-descriptor]: ../../../rdp/src/main/resources/META-INF/native-image/de.neitzel.lib/rdp/native-image.properties
[jca]: https://www.graalvm.org/jdk25.6/reference-manual/native-image/dynamic-features/JCASecurityServices/
