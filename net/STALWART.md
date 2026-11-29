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
