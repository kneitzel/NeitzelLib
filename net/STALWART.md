# Stalwart management access

The `de.neitzel.net.stalwart.http` package targets the authenticated HTTP API
of Stalwart 1.2.1. Supply a trusted origin and an authorization provider that
reads the current credential. A Stalwart API key can be supplied as the full
Bearer header. For a native OAuth client, match a single-use callback state
before calling `exchangeCode` with the original PKCE verifier and redirect
URI. Pass the refresh token to `refresh` and replace stored credentials on
success. A rejection classified by `requiresSignIn` requires interactive login.

```java
try (var access = new StalwartAccess(serverOrigin, Duration.ofSeconds(10), credentialProvider)) {
    var info = access.account().join();
    var schema = access.schema().join();
    var decision = StalwartAccessDecision.forWrite(session.accounts().get(accountId),
            grantedScopes, info, "sysDomainUpdate", schema);
    // Enable the editor when decision == StalwartAccessDecision.AVAILABLE.
}
```

Use `Optional.empty()` for the scopes of an API key or an unknown OAuth grant.
For OAuth with known grants supply the actual granted scope set. Each
`schema()` call checks the server's current redirect and reuses the verified
document for the matching revision. Use a new adapter when switching servers
or identities. Unknown revisions allow read-only inspection. Keep all I/O off
the JavaFX application thread and close the adapter when its profile closes.

See the [Stalwart source for 1.2.1](https://github.com/stalwartlabs/stalwart/tree/v1.2.1/crates/http/src)
and the [versioned schema assets](https://github.com/stalwartlabs/stalwart/tree/v1.2.1/resources/schema).
