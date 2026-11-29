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

## Passive telemetry

Bind `StalwartTelemetry` to the active JMAP account, HTTP adapter, account
introspection and a node label. Select a registry source and pass its time
window in a `JmapQuery` supported by that object. Log observations contain
timestamp, event, level and details. Enterprise traces retain their events.
Enterprise metric rows distinguish Counter/Gauge count and Histogram count
and sum, with wire timestamp and nodeId when supplied. The snapshot also
records the local receipt time and measurement endpoint. Keep personal data
in traces and logs inside the authorized session.

```java
var telemetry = new StalwartTelemetry(client, session, accountId, access, info, "mail-1");
var logs = telemetry.history(TelemetrySnapshot.Source.LOG, new JmapQuery(50)).join();
var prometheus = telemetry.scrape(scrapeCredentialProvider).join();
var stream = telemetry.live(TelemetrySnapshot.Source.LIVE_TRACE, events -> display(events));
```

`history` partitions Get requests and follows server query pages. Use an
appropriate server-side time filter when reading high-volume sources.
The status distinguishes an accessible empty interval, an explicit
missing file tracer, permission denial, an unsupported edition, a data gap
and unknown availability. A failed connection to the metrics exporter
does not establish that the exporter was intentionally disabled. The
scrape uses only its explicit Authorization header. For text exposition
without a declared unit, `unit` is null. Counter and histogram components
keep their metric family and full sample name. Report `GAP` after a broken
live stream; a later subscription starts a fresh observation.

[Stalwart passive telemetry](https://stalw.art/docs/telemetry/)
and [Prometheus exposition formats](https://prometheus.io/docs/instrumenting/exposition_formats/).
