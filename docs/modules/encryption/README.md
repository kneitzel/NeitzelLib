# Format-preserving wrapper

[Handbook](../../README.md) · [Integration paths](../../integration.md) · [Packages](../../packages.md#encryption) · [Build and diagnosis](../../operations.md)

**`de.neitzel.lib:encryption`** · [Module POM](../../../encryption/pom.xml)

This module is experimental. Keep its sample domain and inputs separate from production data. The behavior below documents the Java wrapper and provides no security qualification.

## Integration
<!-- doc: id=encryption.use kind=task audience=developer -->
<!-- relates: FORMAT-01 FORMAT-02 FORMAT-03 -->

1. Use the existing test fixture with synthetic decimal strings to check compatibility. Keep the configured domain, alphabet, length limits and tweak together when comparing results.
2. Decide explicitly whether short test values should pass through. When enabled the wrapper returns such input verbatim, including characters it would otherwise reject.
3. Treat a domain exception as invalid input. Keep raw values out of logs.
4. Handle a null input as an absent value. Both wrapper calls return null immediately.

## Functional specification

[FORMAT-01 – FORMAT-03](../../SPECIFICATION.md#encryption) · [Assessed outcomes](../../VERIFICATION.md#encryption)

## Implementation
<!-- doc: id=encryption.structure kind=implementation audience=developer -->
<!-- relates: FORMAT-01 FORMAT-02 FORMAT-03 -->

`FF1Encryption` delegates the transformation to the configured library after handling null, the short-input policy and the alphabet. The wrapper reports the first offending position. Domain construction and the matching character transformation belong to the caller.

## Operations
<!-- doc: id=encryption.operate kind=troubleshooting audience=operator,developer -->
<!-- relates: FORMAT-01 FORMAT-02 FORMAT-03 -->

When two fixture runs differ, first compare the configured settings and synthetic input lengths. Preserve the failing case as a non-sensitive test vector. A successful round trip checks interoperability only.

Run `./mvnw -pl encryption -am test` from the repository root. Inspect [the run conditions](../../operations.md#read-the-evidence) before comparing results.

## Verification by rule
<!-- doc: id=encryption.check kind=reference audience=developer -->
<!-- relates: FORMAT-01 FORMAT-02 FORMAT-03 -->

| Rule | Code | Assertion | Scope or additional check |
| --- | --- | --- | --- |
| FORMAT-01 | [FF1Encryption](../../../encryption/src/main/java/de/neitzel/encryption/FF1Encryption.java#L123) | [FF1EncryptionTest](../../../encryption/src/test/java/de/neitzel/encryption/FF1EncryptionTest.java#L36-L47) | The short-input branch runs before alphabet checks. |
| FORMAT-02 | [FF1Encryption](../../../encryption/src/main/java/de/neitzel/encryption/FF1Encryption.java#L159) | [FF1EncryptionTest](../../../encryption/src/test/java/de/neitzel/encryption/FF1EncryptionTest.java#L52-L59) | The message omits the original input. |
| FORMAT-03 | [Encrypt](../../../encryption/src/main/java/de/neitzel/encryption/FF1Encryption.java#L123) · [Decrypt](../../../encryption/src/main/java/de/neitzel/encryption/FF1Encryption.java#L142) | [Absent input test](../../../encryption/src/test/java/de/neitzel/encryption/FF1EncryptionTest.java#L64-L68) | Both guards return before the validation and delegation calls. |

Use the JVM suite to verify the wrapper contracts. Each null guard is a
direct return already exercised by the tests. The invalid-input check
exercises the real Java wrapper and asserts the exact exception type and
message. An OpenJML contract limited to the direct return would duplicate
the null test while leaving the exception path to the JVM suite. The module
therefore uses JVM checks for both paths.
