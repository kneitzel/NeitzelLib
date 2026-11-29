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

## Read directory records

`de.neitzel.net.jmap.stalwart.directory.StalwartDirectory` binds each read to the
selected management account. Use the verified schema from the same server to
intersect its fields with the read allowlist. The constructor without a schema uses
the 1.2.1 projection. The four collections use `urn:stalwart:jmap`.

| Collection | Wire methods | Required permissions |
| --- | --- | --- |
| `domains()` | `x:Domain/query`, `x:Domain/get` | `sysDomainQuery`, `sysDomainGet` |
| `accounts()` | `x:Account/query`, `x:Account/get` | `sysAccountQuery`, `sysAccountGet` |
| `mailingLists()` | `x:MailingList/query`, `x:MailingList/get` | `sysMailingListQuery`, `sysMailingListGet` |
| `dkimSignatures()` | `x:DkimSignature/query`, `x:DkimSignature/get` | `sysDkimSignatureQuery`, `sysDkimSignatureGet` |

```java
var directory = new StalwartDirectory(client, session, accountId, schema);
var users = directory.accounts();
var scan = users.query(new JmapQuery(64)).result().toCompletableFuture().join();
if (scan.status() == JmapReadResult.Status.COMPLETE) {
    var records = users.get(scan.ids()).result().toCompletableFuture().join();
    // Inspect records.status(), records.notFound() and records.objects().
}
```

Import `StalwartDirectory` from the directory package and `JmapQuery` and
`JmapReadResult` from `de.neitzel.net.jmap.core`. Use the completion stages
asynchronously on the desktop. A call to `cancel()` on either read handle
interrupts the current exchange and preserves confirmed pages.

Account records retain the wire `@type`, including `Resource` and future values.
Each embedded email alias carries its owner, original storage key and target
domain. The alias key remains usable when an earlier entry has been removed.
Domain name aliases are DNS names. Mailing list recipients are literal address
strings. DKIM records expose the algorithm discriminator, selector, rotation
stage and timestamps. Credentials and private keys are excluded from requests.

Both domain and embedded alias activation use `enable` in 1.2.1. With a
verified 0.16.27 schema the read projection recognizes the older domain field
`isEnabled` and alias field `enabled`. An absent flag remains null. The
version comparison covers these two fields. [1.2.1 schema](https://github.com/stalwartlabs/stalwart/blob/v1.2.1/resources/schema/schema.json.gz) · [0.16.27 schema](https://github.com/stalwartlabs/stalwart/blob/v0.16.27/resources/schema/schema.json.gz)

For the controlled Community 1.2.1 fixture, export `STALWART_FX_FIXTURE` with its
directory path and run `./mvnw -pl net -Dtest=StalwartDirectoryIT test`. This
read-only qualification uses the restricted directory key and the fixture's
local trust anchor. It exercises all four query/get pairs, including missing IDs
when a collection is empty. The offline suite covers populated DKIM keys and
mailing lists, inactive domains, sparse alias keys and resource accounts.

## Management objects

`de.neitzel.net.jmap.stalwart.management.StalwartManagement` binds the Session's
`urn:stalwart:jmap` capability to one account. The following projections were
qualified against the [Stalwart 1.2.1 registry](https://github.com/stalwartlabs/stalwart/tree/v1.2.1/resources/schema).

| Read | Permission | Result |
| --- | --- | --- |
| `settings()` | `sysSystemSettingsGet` | `x:SystemSettings/get` on `singleton`, projected to the default domain ID |
| `queryTasks(query)`, `tasks(ids)` | `sysTaskQuery`, `sysTaskGet` respectively | Task IDs, then typed task records with status and any scheduled time, attempts and failure reason |
| `queryQueue(query)`, `queue(ids)` | `sysQueuedMessageQuery`, `sysQueuedMessageGet` respectively | Queue IDs, then envelope and per-recipient evidence |

Each read is asynchronous and cancellable with `cancel()`. Check `status()` on
the result before treating its values as complete. Get returns projected records
and identifies any missing IDs via `notFound()`. Stalwart may omit `state` from
Get. Optional information stays absent, including a missing per-recipient retry
time. A method error returns its `errorType()` independently for each call.
Transport and malformed-response failures complete the operation exceptionally.

```java
var manager = new StalwartManagement(client, session, accountId);
var query = new JmapQuery(50).filter(Map.of("@type", "DestroyAccount"));
var ids = manager.queryTasks(query).result().toCompletableFuture().join();
if (ids.status() == JmapReadResult.Status.COMPLETE) {
    var jobs = manager.tasks(ids.values()).result().toCompletableFuture().join();
    if (jobs.status() == JmapReadResult.Status.COMPLETE) {
        for (Task task : jobs.values()) {
            // Resolve task.domainId() in the same server/account.
        }
    }
}
```

The `domainId()` projection resolves `domainId` for DnsManagement,
DkimManagement and AcmeRenewal, and `accountDomainId` for DestroyAccount.
The task's status discriminates Pending, Retry, Stalled and Failed. For
delivery diagnosis, look up the envelope address in `QueuedMessage.recipients()`.
The recipient owns its `retryDue()`, retry count and SMTP response or error.
Message-level `nextRetry()` represents the next scheduled attempt for the
message and should not be assigned to each recipient.

The opt-in `ControlledManagementIT` uses a controlled server identified by
`STALWART_TEST_ORIGIN`, two restricted API keys supplied by the environment
(`STALWART_TEST_QUEUE_KEY`, `STALWART_TEST_DIRECTORY_KEY`), and optionally
a trusted PEM certificate in `STALWART_TEST_CA`. Run
`./mvnw -pl net -Dtest=ControlledManagementIT test` from the library root.
The queue-only profile needs both queue permissions in the table. The
directory profile additionally needs the settings and task permissions. Both need
account and schema introspection for the qualification report. No changes are
made on the server.

The isolated Community 1.2.1 server reported schema
`kwT7MmoeiBb3I_igtxtQv6B4rBeqrYXNI0Eb40_edhM`. Its queue was empty, the
directory profile read the configured default domain and one task, and the
queue-only profile received independent `forbidden` results for settings and
tasks. The four domain task kinds and two distinct recipient outcomes are
covered by the wire fixtures in `ManagementTest`.

Directory reads expose the server's method error identifier. Server descriptions
and extension diagnostics are discarded before publishing Query and Get results.
For both operations, `ids()` contains the confirmed IDs in order. For Get it
also includes confirmed missing IDs listed in `notFound()`. Projected collection
properties such as aliases, recipients and group memberships return null when the
schema or the response omits the field. An explicitly returned empty set or map
means the server reported no entries.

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

## Qualified registry writes

Construct `RegistryWriter` from the selected profile's JMAP Session, account,
effective OAuth scopes or API-key context, account introspection and current
schema. Read the target before presenting the change. A qualified revision
and the operation-specific permission must both be present.

```java
var writer = new RegistryWriter(client, session, accountId, scopes, info, schema);
var change = writer.defaultDomain(selectedDomainId).join();
```

Check `status()` on every result. A successful create supplies the ID
assigned by Stalwart. The registry can omit standard JMAP revision fields.
After the write, read back the same target and compare the affected fields.
For an unknown outcome, reconcile before presenting a retry. The adapter
never automatically resubmits a write. For `objectIsLinked`, follow each
returned type/ID in server order (the registry wire type Account becomes x:Account) when the operator has permission to read it.

Alias changes target the original owner's ID and stored key. An edit patches
the known leaves of that entry. Before adding, confirm that the selected key
is absent. Membership and recipient updates change one map key and preserve
the other entries. Unknown schemas, unsupported account variants and fields
outside the qualified write contract return a local refusal.
