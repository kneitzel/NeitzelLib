# Mail, synchronization and Stalwart administration

[Handbook](../README.md) · [Integration paths](../integration.md) · [Packages](../packages.md#net) · [Build and diagnosis](../operations.md)

**`de.neitzel.lib:net`** · [Module POM](../../net/pom.xml)

Use the JMAP client for session discovery and account-scoped calls. Add the Stalwart adapter for its server-specific API. IMAPS monitoring uses its own folder and listener lifecycle.

## Integration
<!-- doc: id=net.use kind=task audience=developer -->
<!-- relates: NETWORK-01 NETWORK-02 NETWORK-03 NETWORK-04 NETWORK-05 NETWORK-06 NETWORK-07 NETWORK-08 NETWORK-09 NETWORK-10 NETWORK-11 NETWORK-12 -->

1. Open a session against the intended server using the application’s credentials. Inspect advertised capabilities, available accounts and request limits. Confirm that the account is suitable for the requested operation.
2. For reads, collect each method response by its call ID. Use a checkpoint per account and query for delta synchronization. Persist the reconstructed objects together with their accepted state.
3. For writes, retain the submitted object IDs and precondition. Handle per-object failures separately. After a lost or malformed reply, read back authoritative state before deciding which changes still need submitting.
4. Before enabling Stalwart actions, check the edition, effective rights and current schema. For IMAPS, attach listeners to the selected folders and close the monitor when the account leaves the application.

## Functional specification

| ID | Starting state and action | Expected result |
| --- | --- | --- |
| NETWORK-01 | Submit a dependent chain exceeding the advertised request limits. | An unsplittable chain is rejected before sending a request. |
| NETWORK-02 | Interrupt synchronization while retrieving the second page of changes. | A subsequent attempt can resume from the completed page. |
| NETWORK-03 | Receive a state conflict or lose the result of a write. | The client distinguishes these outcomes without automatically replaying the write. |
| NETWORK-04 | The server advertises a different schema revision. | Schema lookup follows the new revision. |
| NETWORK-05 | Change one managed property. | The request targets the selected property and handles a registry reply without states. |
| NETWORK-06 | Observe unread mail and close the account monitor. | The monitor delivers the observed event and releases resources. |
| NETWORK-07 | An empty result page contradicts the previously reported total. | The reader reports no progress and preserves the partial result. |
| NETWORK-08 | Change the work email of a contact with several addresses. | The patch targets only the work address and preserves the personal entry. |
| NETWORK-09 | Validate a script with invalid content before activation. | Invalid content is distinguished from request rejection and the old active script survives. |
| NETWORK-10 | Reload a notification with an unfamiliar rights property. | The decoded notification preserves the unknown right. |
| NETWORK-11 | Read the visible quota resources for a supported account. | The adapter reports visible quota data without requiring a vendor-specific capability. |
| NETWORK-12 | The server creates a probe draft but the create response is lost. | Recovery identifies the committed draft through its correlation marker. |

## Implementation
<!-- doc: id=net.structure kind=implementation audience=developer -->
<!-- relates: NETWORK-01 NETWORK-02 NETWORK-03 NETWORK-04 NETWORK-05 NETWORK-06 NETWORK-07 NETWORK-08 NETWORK-09 NETWORK-10 NETWORK-11 NETWORK-12 -->

`JmapClient` handles HTTP and JMAP requests. The batch planner respects dependencies between calls. `JmapDeltaSync` builds checkpoints incrementally and can fall back to a full read when state is unusable. `JmapSet` separates known method errors from an unknown outcome. `StalwartAccess` covers HTTP-specific identity and schema calls. `RegistryWriter` builds targeted registry changes.

The [network guide](../../net/README.md) also covers blob reads, contacts, quota, shared accounts, Sieve scripts, mail import and submission. A delivery probe may send real mail. Keep any such exercise within an explicitly authorized test account.

When importing a message, keep the uploaded blob ID separate from the imported message ID. Use a header projection for a list and stream an attachment on demand. Contact edits should target an individual address key. Validate Sieve content before activating it, then read the current active script. Preserve unrecognized rights fields on refresh. Scope quota results to what the current account can observe.

## Operations
<!-- doc: id=net.operate kind=troubleshooting audience=operator,developer -->
<!-- relates: NETWORK-01 NETWORK-02 NETWORK-03 NETWORK-04 NETWORK-05 NETWORK-06 NETWORK-07 NETWORK-08 NETWORK-09 NETWORK-10 NETWORK-11 NETWORK-12 -->

When progress stops, verify identity, account ID, capability and state token before resetting the local checkpoint. If a server rejects a write, classify the response before retrying. Distinguish the adapter’s tested Stalwart 1.2.1 Community schema from the deployed server. Exercise account permissions in an isolated environment and keep credentials out of reports.

Run `./mvnw -pl net -am test` from the repository root. Inspect [the run conditions](../operations.md#read-the-evidence) before comparing results.

## Verification by rule
<!-- doc: id=net.check kind=reference audience=developer -->
<!-- relates: NETWORK-01 NETWORK-02 NETWORK-03 NETWORK-04 NETWORK-05 NETWORK-06 NETWORK-07 NETWORK-08 NETWORK-09 NETWORK-10 NETWORK-11 NETWORK-12 -->

| Rule | Code | Assertion | Scope or additional check |
| --- | --- | --- | --- |
| NETWORK-01 | [JmapClient](../../net/src/main/java/de/neitzel/net/jmap/JmapClient.java#L165) | [JmapBatchTest](../../net/src/test/java/de/neitzel/net/jmap/JmapBatchTest.java#L102-L115) | The partition and execution calls reject synchronously. |
| NETWORK-02 | [JmapDeltaSync](../../net/src/main/java/de/neitzel/net/jmap/core/JmapDeltaSync.java#L101) | [JmapDeltaTest](../../net/src/test/java/de/neitzel/net/jmap/core/JmapDeltaTest.java#L132-L152) | Persist the application data consistently with its checkpoint. |
| NETWORK-03 | [JmapSet](../../net/src/main/java/de/neitzel/net/jmap/core/JmapSet.java#L112) | [JmapSetTest](../../net/src/test/java/de/neitzel/net/jmap/core/JmapSetTest.java#L135-L145) | Read back uncertain changes before retrying. |
| NETWORK-04 | [StalwartAccess](../../net/src/main/java/de/neitzel/net/stalwart/http/StalwartAccess.java#L108) | [StalwartAccessTest](../../net/src/test/java/de/neitzel/net/stalwart/http/StalwartAccessTest.java#L80-L117) | Recheck permissions independently. |
| NETWORK-05 | [RegistryWriter](../../net/src/main/java/de/neitzel/net/jmap/stalwart/management/RegistryWriter.java#L92) | [RegistryWriterTest](../../net/src/test/java/de/neitzel/net/stalwart/http/RegistryWriterTest.java#L155-L181) | Check the actual deployed schema before enabling edits. |
| NETWORK-06 | [ImapAccountMonitor](../../net/src/main/java/de/neitzel/net/imap/ImapAccountMonitor.java#L147) | [ImapAccountMonitorTest](../../net/src/test/java/de/neitzel/net/imap/ImapAccountMonitorTest.java#L31-L85) | Server-specific polling behavior still needs integration testing. |
| NETWORK-07 | [JmapReader](../../net/src/main/java/de/neitzel/net/jmap/core/JmapReader.java#L90) | [JmapReaderTest](../../net/src/test/java/de/neitzel/net/jmap/core/JmapReaderTest.java#L124-L134) | Do not treat the list as complete. |
| NETWORK-08 | [ContactBooks](../../net/src/main/java/de/neitzel/net/jmap/contacts/ContactBooks.java#L138) | [ContactBooksTest](../../net/src/test/java/de/neitzel/net/jmap/contacts/ContactBooksTest.java#L21-L146) | Uses scoped account rights. |
| NETWORK-09 | [SieveAccount](../../net/src/main/java/de/neitzel/net/jmap/sieve/SieveAccount.java#L101) | [SieveAccountTest](../../net/src/test/java/de/neitzel/net/jmap/sieve/SieveAccountTest.java#L52-L77) | Validate and activate as separate operations. |
| NETWORK-10 | [SharingAccount](../../net/src/main/java/de/neitzel/net/jmap/sharing/SharingAccount.java#L81) | [SharingAccountTest](../../net/src/test/java/de/neitzel/net/jmap/sharing/SharingAccountTest.java#L107-L195) | Preservation does not authorize an operation. |
| NETWORK-11 | [QuotaAccount](../../net/src/main/java/de/neitzel/net/jmap/quota/QuotaAccount.java#L52) | [QuotaAccountTest](../../net/src/test/java/de/neitzel/net/jmap/quota/QuotaAccountTest.java#L29-L155) | The deployment still controls account visibility. |
| NETWORK-12 | [MailAccount](../../net/src/main/java/de/neitzel/net/jmap/mail/MailAccount.java#L105) | [MailProbeTest](../../net/src/test/java/de/neitzel/net/jmap/mail/MailProbeTest.java#L278-L344) | Use a controlled account for any live probe. |

## Further reading

[Module guide](../../net/README.md) · [Stalwart management access](../../net/STALWART.md)
