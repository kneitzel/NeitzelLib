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

## Health and direct MX diagnostics

Call `liveness()` and `readiness()` independently. They record the status
of the selected HTTP origin. Readiness returns 503 when the backing store
is unavailable. A load-balanced origin measures the path through that load
balancer. A node origin measures the selected node.

For an explicitly configured domain or recipient, `diagnoseDelivery(target,
stages)` streams Stalwart's direct MX connection test from the server's
network. The credential needs `liveDeliveryTest`. The callback runs off the
UI thread. Record its stage, observed time, optional server duration and
reason. A domain tests the direct route; a recipient address can additionally
test RCPT TO. An accepted recipient provides an SMTP-stage observation. The
diagnostic bypasses relays and sends no message. An end-of-stream before
the explicit completion event is an interrupted observation. HTTP 403, a
reported SMTP rejection, timeout and cancellation can be displayed separately.
[Stalwart 1.2.1 diagnostic implementation](https://github.com/stalwartlabs/stalwart/blob/v1.2.1/crates/http/src/api/diagnose.rs)
