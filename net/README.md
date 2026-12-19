# Network utilities

[Product handbook](../docs/README.md) · [Integration and rules](../docs/modules/net.md) · [Code and checks](../docs/modules/net.md#verification-by-rule)

## Package guide

| Packages under `de.neitzel.net` | Protocol and entry points |
| --- | --- |
| `jmap`, `jmap.core` | Standard JMAP Core (RFC 8620). Start with `JmapClient` and its discovered `JmapSession`. These packages supply batching, query/get, set, changes, events and blob transfer. |
| `jmap.mail`, `jmap.submission` | Standard Mail and Submission (RFC 8621). Mailbox selection, exact receipt verification, MIME import and thread reads use the mail capability. Sending requires the submission capability and a permitted identity. |
| `jmap.quota`, `jmap.sharing`, `jmap.contacts`, `jmap.sieve` | Optional standard extensions for Quota (RFC 9425), Principals and sharing notifications (RFC 9670), Contacts (RFC 9610) and Sieve (RFC 9661). Discover support for the selected account before use. |
| `jmap.stalwart.directory`, `jmap.stalwart.management` | Stalwart registry objects under `urn:stalwart:jmap`. `StalwartDirectory` reads domain relationships. `StalwartManagement`, `RegistryWriter` and `StalwartTelemetry` expose operations with their own rights, schema constraints and outcomes. |
| `stalwart.http` | Stalwart HTTP endpoints for native sign-in, identity and grants, schema, health and server-side MX diagnostics. `StalwartAccess` selects the corresponding HTTP operation. |
| `imap` | [IMAPS folder polling and new-message events](#imaps-account-monitoring) through `ImapAccountMonitor`. |
| `http` | Shared HTTP infrastructure such as the event-stream parser. |

The JavaDoc identifies the protocol origin and applicable capability on the API types.
The Stalwart adapter was qualified against the 1.2.1 Community schema. Read coverage, write qualification, edition and effective account permissions are checked separately. Session acquisition and server-side diagnostics also use Stalwart HTTP endpoints outside the JMAP registry. [Stalwart management examples, schema and permissions](STALWART.md)

## Build and inspect the API

From the NeitzelLib root, run `./mvnw -pl net -am clean verify` to compile the
library, run its tests and attach the API documentation. The build expands Lombok
during `process-classes`, preserving the fluent JMAP accessors and their protocol
descriptions in the generated documentation. To also inspect private members,
run `./mvnw -pl net -am process-classes javadoc:javadoc -Dshow=private`. Generate the test
documentation separately with `./mvnw -pl net -am test-compile javadoc:test-javadoc -Dshow=private`.

## Connect to a JMAP server

Use JDK 25.0.5.1 or a newer Java 25 maintenance update and the `de.neitzel.lib:net` artifact. A server origin, a
deadline and a source of Authorization header values configure the client.
Only origins explicitly present in the credentials map receive a header.
A source can return a fresh token for each request. Use an empty map to
connect anonymously.

```java
URI origin = URI.create("https://mail.example.org");
try (var client = new JmapClient(origin, Duration.ofSeconds(10),
        Map.of(origin, () -> "Bearer " + accessToken))) {
    JmapSession session = client.discover().join();
    String mail = "urn:ietf:params:jmap:mail";
    String accountId = session.primaryAccounts().get(mail);
    if (accountId != null) {
        String jsonResponse = client.callAccount(session, accountId, mail,
                "Mailbox/get", Map.of("properties", List.of("name"))).join();
        // Process the ordered JMAP methodResponses in jsonResponse.
    }
}
```

Import `de.neitzel.net.jmap.JmapClient`, `de.neitzel.net.jmap.JmapSession`,
`java.net.URI`, `java.time.Duration`, `java.util.Map` and `java.util.List`.
The example assumes an access token supplied by the application. For a
known Session URL use `openSession(uri)`. Discovery starts with
`/.well-known/jmap`; the client follows up to five Session redirects.
The Session publishes the API URL and templates. Keep the client open
until its futures complete. Desktop applications can attach asynchronous
continuations to keep the JavaFX application thread responsive.

A future may be cancelled. A deadline produces `TimeoutException`.
A rejected credential produces `JmapHttpException` with HTTP status 401.
`join()` wraps exceptional completion in `CompletionException`, except
for explicit cancellation. Check the returned wire envelope for
method-level errors even after an HTTP success.

The normative wire contract is [RFC 8620 §§2–3](https://www.rfc-editor.org/rfc/rfc8620.html).
Extension capability parameters are available under the advertised URI.

For an account-scoped method, check the selected account’s
`accountCapabilities`. Stalwart 1.2.1 can advertise a method capability
there while omitting it from the server-wide capability map.

## Invoke multiple JMAP methods

Construct a `JmapRequest` with its capability URIs and ordered `JmapInvocation`
objects. Supply an empty final map to request returned `createdIds` or null to
omit that wire field. For example, a query followed by a fetch can run in a
single round trip. This example uses the client, session, account ID and mail
capability from above, plus imports for the three JMAP types below.

```java
var query = new JmapInvocation("Mailbox/query", Map.of("accountId", accountId), "query");
var fetch = new JmapInvocation("Mailbox/get", Map.of("accountId", accountId,
        "#ids", JmapInvocation.resultReference("query", "Mailbox/query", "/ids")), "fetch");
var request = new JmapRequest(List.of(mail), List.of(query, fetch), null);
for (JmapRequest part : request.partition(session)) {
    JmapResponse result = client.execute(session, part).join();
    for (JmapInvocation invocation : result.methodResponses()) {
        // Inspect name(), callId() and arguments() for every response in order.
    }
}
```

Planning validates the complete split before the first send. It respects
the advertised call count and UTF-8 request size, keeping reference chains
in the same request. When a result reference supplies a `#create` or `#emails` map,
the server determines its creation IDs during execution. The planner keeps all
potentially overlapping producers and consumers together, including calls that
reference an initial `createdIds` entry the server could replace. The caller executes the parts sequentially and keeps
each result before continuing, including any completed writes if a later
request fails. Each response has its own Session state and optional creation-ID
map. No completed part is replayed automatically. A structured whole-request
rejection raises `JmapRequestException`. Method errors arrive as invocations
named `error`, alongside other successful and implicit responses.

See [Stalwart management access](STALWART.md) for API keys, OAuth and schema qualification,
and [management reads](STALWART.md#management-objects) for the default domain, tasks and delivery queue.

### Binary files

A client streams files through the Session's published endpoints. Keep the
source stable until the upload future completes. The following example uses
an already selected account, an open client and two local paths:

```java
var blob = client.upload(session, accountId, "application/pdf", source).join();
client.download(session, blob.accountId(), blob.blobId(), blob.type(), "Report.pdf", destination).join();
```

The download writes a temporary sibling and replaces the destination after
receiving the whole body. Keep the returned future to cancel a slow transfer.
A denied upload completes exceptionally with the HTTP status. A busy
upload slot can be retried by the caller after another transfer finishes.
[Standard JMAP Core binary transfers](https://www.rfc-editor.org/rfc/rfc8620.html#section-6)

## Read projected objects with JMAP Query and Get

Use `de.neitzel.net.jmap.core.JmapReader` for a selected account, object type and
capability. In the example below, `mail` is the account's JMAP Mail capability
URI. The sort property belongs to the Mailbox type. All requests use the limits
published by the supplied Session.

```java
var mailboxes = new JmapReader(client, session, accountId, mail, "Mailbox");
var load = mailboxes.query(new JmapQuery(100).sortBy("name", true, null));
var query = load.result().toCompletableFuture().join();
if (query.status() == JmapReadResult.Status.COMPLETE) {
    var records = mailboxes.get(query.ids(), List.of("name", "parentId"))
            .result().toCompletableFuture().join();
    // Check records.status(), then inspect records.objects() and records.notFound().
}
```

Import `JmapReader`, `JmapQuery` and `JmapReadResult` from
`de.neitzel.net.jmap.core`. The example waits on the calling thread.
A UI can subscribe to the returned completion stage and call `load.cancel()`
to interrupt the active exchange. Cancellation retains validated pages with
status `CANCELLED`. A repeated page reports `NO_PROGRESS`. When a revision
changes during a scan, `STATE_CHANGED` returns the earlier data for comparison
and signals that another read or a delta sync is needed. Object types that omit
a revision expose a null `state()`. A rejected filter or unavailable method
returns `METHOD_ERROR` and the server invocation in `methodError()`.

The query may begin at a signed position or relative to an anchor. It advances
by the received ID count even when the server returns short pages and omits
`total`. Get divides explicit IDs by `maxObjectsInGet` and the UTF-8 envelope
limit. A null projection requests all fields. For directory and administrative
records, pass an explicit allowlist of properties.
[Standard object methods in RFC 8620](https://www.rfc-editor.org/rfc/rfc8620.html#section-5)

### Applying changes

Build one `de.neitzel.net.jmap.core.JmapSet` for related creates, updates and
deletions within one account. Standard Mail represents Email keywords as keys
in the `keywords` map. Removing the observed keyword `$flagged` requires a null
patch value. Use a map implementation that accepts null values.

```java
var patch = Collections.singletonMap(JmapSet.path("keywords", "$flagged"), null);
var edit = new JmapSet(Map.of(), Map.of(emailId, patch), List.of(), originalState);
var result = edit.apply(client, session, accountId, "urn:ietf:params:jmap:mail", "Email").join();
var error = result.notUpdated().get(emailId);
```

Inspect each object's success or error including its returned extension
fields. A method-level `stateMismatch` means the precondition failed.
After `JmapSetOutcomeUnknownException`, reread the server before deciding
how to continue. A server-reported `serverPartialFail` sets
`requiresFullResync()`; resynchronize affected data before further mutations.
Successful responses include `newState`. Returned IDs remain the server's IDs,
including those resolved from a local creation reference. Send only capabilities, object types and patch keys
appropriate to the selected account. [Standard JMAP Core Set](https://www.rfc-editor.org/rfc/rfc8620.html#section-5.3)

## Verify delivery with JMAP Mail and Submission

Select the sender and the destination independently, using their authenticated clients, Sessions
and account IDs. The sender requires the mail and submission capabilities. The recipient only
requires mail. The two account IDs may even be identical on different servers.

```java
var sender = new MailAccount(senderClient, senderSession, senderAccountId);
var receiver = new MailAccount(recipientClient, recipientSession, recipientAccountId);
var submissions = new SubmissionAccount(sender);
var drafts = sender.mailboxByRole("drafts").join().orElseThrow();
var inbox = receiver.mailboxByRole("inbox").join().orElseThrow();
var identity = submissions.identityByEmail(senderAddress).join().orElseThrow();
var draft = sender.createProbe(drafts, senderAddress, recipientAddress).join();
var submission = submissions.submit(identity, draft).join();
if (submission.id().isPresent()) {
    // The server accepted this submission. A later check in the destination proves receipt.
    var received = receiver.findReceived(inbox, draft).join();
    for (var copy : received) {
        var deletion = copy.destroy().join();
        // Check destroyed() and notDestroyed() for copy.id().
    }
}
```

If `createProbe(...).join()` throws a `CompletionException` whose cause is
`ProbeDraftOutcomeUnknownException`, the server may already have created the draft.
Call `unknown.findDraft().join()` on that exception to look up the original Message-ID in the
original sender account and draft mailbox. A unique match provides the handle for targeted
cleanup. An empty result can be checked again against the caller's deadline. Each lookup
performs only reads. Starting another creation would allocate a new Message-ID.

The generated subject contains an unpredictable per-probe token. The recipient searches this
subject in the designated mailbox, then projects only ID, mailbox membership and Message-ID.
Only exact header matches still belonging to that mailbox produce a receipt handle. The caller
chooses when to repeat an empty observation and its overall deadline. Reading the proof does
not set the seen keyword. On Stalwart 1.2.1 the live internal delivery test used two separate
accounts and verified this search and cleanup through their respective JMAP Sessions.

`submission.result().notCreated().get("probe")` identifies an object-level refusal.
`submission.result().methodResponses()` also retains the implicit Email/set outcome that clears
the draft flag. A successful submission can have a failed keyword update. Check the returned
per-object result when removing the own draft with `draft.destroy()` or its own submission
history entry with `submission.destroy()`. Servers may expire submission history or forbid
client removal. An inconclusive write requires reconciliation before any new send.
[Standard JMAP Mail and Submission](https://www.rfc-editor.org/rfc/rfc8621.html)

### Incremental synchronization

For Standard JMAP types, `JmapDeltaSync` reconciles a collection with
`Type/changes` or an ordered query with `Type/queryChanges` (RFC 8620).
For example, a mail account can keep its mailbox index as follows:

```java
var sync = new JmapDeltaSync(client, session, accountId, "urn:ietf:params:jmap:mail", "Mailbox");
var baseline = sync.objects(null, store::saveAtomically).join();
var subscription = sync.watch(baseline, Duration.ofSeconds(5), store::saveAtomically);
// Stop observing when the account view closes.
subscription.cancel(true);
```

Here `store` is the caller's checkpoint store. Commit each page with its ID index
and state together. On restart pass the last committed checkpoint. A changed
account, identity, type or query causes a full reload. Reopening the SSE stream
reconciles from the last accepted state. Stalwart registry types use a fresh
read. The callback runs off the UI thread and can use `updated()` to refresh
projected records. A query checkpoint stores ordered membership and does not
track updates that leave the query's ordered membership unchanged.

### Quota

`de.neitzel.net.jmap.quota` implements Standard JMAP Quota (RFC 9425).
Pass the data capabilities that the caller understands. The server uses them to
filter quota objects and their `types` array. For instance, a mail client can
read usage and distinguish an absent warning limit from a zero threshold:

```java
var quotas = new QuotaAccount(client, session, accountId, List.of(MailAccount.CAPABILITY));
var result = quotas.get(null).join();
if (result.outcome().status() == JmapReadResult.Status.COMPLETE) {
    for (var quota : result.quotas().values()) {
        System.out.printf("%s: %d / %d %s%n", quota.name(), quota.used(), quota.hardLimit(), quota.resourceType());
    }
}
```

`query` accepts the standard name, scope, resourceType and type filters.
`synchronization().query(...)` follows Quota/queryChanges; a different set of
recognized data capabilities forces a fresh query. From the repository root,
`./mvnw -pl net -Dtest=QuotaAccountTest test` runs a standalone loopback example
with two quota resources and no vendor credentials. [RFC 9425](https://www.rfc-editor.org/rfc/rfc9425.html)

### Principals and sharing

Standard JMAP sharing uses `urn:ietf:params:jmap:principals` (RFC 9670) on a
specific principal account. These three API types have separate roles:

```java
JmapSession.Account account = session.accounts().get(principalAccountId);
var sharing = new SharingAccount(client, session, principalAccountId);
Principal person = sharing.principals(List.of(personId)).join().records().get(personId);
// DirectoryAccount belongs to the separate Stalwart management API.
sharing.notificationChanges().objects(savedState, page -> {
    var changes = sharing.notifications(page.updated()).join();
    // The consumer commits the new state only after applying its verified records.
    if (changes.outcome().status() != JmapReadResult.Status.COMPLETE)
        throw new IllegalStateException("Incomplete notification page");
    checkpointStore.applyAndCommit(page, changes);
}).join();
```

Use `outcome().notFound()` and `outcome().methodError()` to distinguish a
missing ID from an explicit server refusal. A notification's `objectAccountId`
identifies the affected shared object. It can differ from the account storing
the notification. For multi-page changes, fetch and commit the reported
`updated()` IDs at each checkpoint. Both `Principal.fields()` and
`ShareNotification.fields()` preserve extension fields. Run the neutral example
with `./mvnw -pl net -Dtest=SharingAccountTest test`. [RFC 9670](https://www.rfc-editor.org/rfc/rfc9670.html)

### Contacts

`ContactBooks` binds Standard JMAP AddressBook and JSContact operations to one
account. Read `addressBooks(null)` to enumerate books and their `myRights`.
Pass a returned book to `cardsIn(book)`, then fetch its IDs using `cards(ids)`.
A card retains every JSContact email key, its metadata and unknown properties.
For a targeted edit use the observed ContactCard state:

```java
var read = contacts.cards(List.of(cardId)).join();
var card = read.records().get(cardId);
var change = contacts.updateEmail(book, card, emailKey, newAddress, read.outcome().state()).join();
```

The patch modifies only `emails/{propertyId}/address`. The client checks
membership and the selected book's reported write permission and preserves
the server's individual object errors in the result. The neutral loopback
test runs with `./mvnw -pl net -Dtest=ContactBooksTest test`.
[RFC 9610](https://www.rfc-editor.org/rfc/rfc9610.html)

### Sieve scripts for an end-user account

The `de.neitzel.net.jmap.sieve` package uses Standard JMAP Sieve under
`urn:ietf:params:jmap:sieve` in the Session and the selected account.
Stalwart's administrative registry scripts have separate object types, permissions and effects.
The following example uploads a UTF-8 Sieve file (for example, `keep;`), validates its blob
and creates an inactive script. An explicit second operation activates the created script.
[Standard JMAP Sieve, RFC 9661](https://www.rfc-editor.org/rfc/rfc9661.html)

```java
var sieve = new SieveAccount(client, session, accountId);
var initial = sieve.scripts().join();
var blob = client.upload(session, accountId, "application/sieve", file).join();
var verdict = sieve.validate(blob).join();
if (verdict.status() == SieveValidation.Status.VALID) {
    var saved = sieve.create("Keep mail", blob, initial.state()).join();
    var record = saved.created().get("script");
    if (record != null) {
        var activation = sieve.activate((String) record.get("id"), saved.newState()).join();
        if (activation.readback() != null) {
            Optional<SieveScript> actual = activation.readback().active();
            // An empty Optional means every script in the fresh account readback is inactive.
        }
    }
}
```

`INVALID` carries the server's `invalidSieve` diagnostic. `REJECTED` identifies a method
rejection such as `forbidden`. After a failed validation, `sieve.scripts()` reads the
current active script. Creation errors such as `alreadyExists` or `invalidSieve` appear
under `saved.notCreated().get("script")`. Supply blobs uploaded to the same server and account.

Activation and deactivation report the write reply separately from a subsequent independent
Get. A successful Set can ignore an unknown script ID. Its `updated` map can also contain
the previously active script with `isActive: false`. If transport fails after dispatch,
the library attempts one Get and reports an unknown write outcome. If Get also fails,
`readback()` returns null. Refresh before deciding on another write. A fresh Get provides
the observed server state and may include changes made by another client.

Run the standalone wire qualification with `./mvnw -pl net -Dtest=SieveAccountTest test`.

### MIME import, threads and selective reads

`MailArchive` binds raw MIME and thread operations to a Standard JMAP
`MailAccount`. Upload a file with `upload(path)`, then pass the resulting
blob and the desired mailbox ID to `importBlob(blob, mailboxId, state)`.
Upload failures happen before import. An import rejection retains its error
type and any `existingId`. If the write outcome is unknown, reconcile the
mailbox before another attempt. A server can normalize a message, in which
case the confirmed Email's blob ID differs from the upload ID.

Use `headers(ids)` for header-only reads, `threads(ids)` for ordered thread
membership, or `bodyStructure(ids)` for MIME part metadata. To consume an
attachment without buffering it, pass its blob ID and a sink to
`readBlob(id, type, name, input -> input.transferTo(output))`. The input
stream is valid for the duration of the callback. Run the MIME/attachment
example with `./mvnw -pl net -Dtest=MailArchiveTest test`.
[RFC 8621](https://www.rfc-editor.org/rfc/rfc8621.html#section-4.8)

For Stalwart 1.2.1, `StalwartDirectory.domainZone(domainId)` reads the
server-generated public zone proposal (registry `x:Domain/get`, permission
`sysDomainGet`). Its `DomainZone.zoneFile()` retains the original zone text.
An omitted property is null. A confirmed empty string is preserved. Ordinary
domain listings use their existing lightweight projection.

## JMAP and Stalwart in Native Image

These notes support existing integrations. [Native Image qualification](../README.md#archived-native-image-tests) ended on 10 December 2026.

JMAP requests and responses, blob metadata and the tested Stalwart management
operations use explicit JSON wire values. They require no application DTO
reflection setup. The `net` artifact registers the JDK's optional name
resolver service lookup for hostname-based requests in a strict image. TLS
uses the JDK trust configuration. The
[archived HTTP fixture](https://github.com/kneitzel/NeitzelLib/blob/f233ee45cbff94f9420cfbef21bff99950f55155/native-tests/fixtures/jmap-http/README.md) covers
discovery credentials, error envelopes, blobs, schema changes and TLS
verification on Linux ARM64.

## IMAPS account monitoring

`ImapAccountMonitor` opens an IMAPS store. Leave the protocol unset or blank
to use the default, or set it to `imaps` in any letter case. Other values cause
`IllegalArgumentException` before connecting. Change existing configurations
that specify `imap` to `imaps` or leave the field blank.

Each monitor creates its own JavaMail session from a snapshot of the JVM
`mail.*` settings. Set options such as `mail.imaps.port` before constructing
the monitor. The session sets its own `mail.store.protocol` to `imaps`.

## IMAPS in Native Image

`ImapAccountMonitor` opens an IMAPS store using JavaMail and polls monitored
folders. With the current JavaMail dependency, configure the JVM truststore
and `mail.imaps.ssl.checkserveridentity` for the expected server. Supply the
certificate chain through the environment's normal trust configuration.

The `net` JAR carries conditional Native Image metadata for the packaged
IMAPS store and the tested multipart and plain-text handlers. Applications
with other mail protocols, MIME content handlers or custom providers need
metadata for the additional runtime paths they use. The
[archived IMAPS fixture](https://github.com/kneitzel/NeitzelLib/blob/f233ee45cbff94f9420cfbef21bff99950f55155/native-tests/fixtures/imap-mail/README.md) lists the
qualified JavaMail and Activation resources and shows how to reproduce the
trusted session, certificate rejection, MIME retrieval and close checks.
