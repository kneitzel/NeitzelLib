# Mail, synchronization and Stalwart administration

[Handbook](../../README.md) · [Integration paths](../../integration.md) · [Packages](../../packages.md#net) · [Build and diagnosis](../../operations.md)

**`de.neitzel.lib:net`** · [Module POM](../../../net/pom.xml)

Use the JMAP client for session discovery and account-scoped calls. Add the Stalwart adapter for its server-specific API. IMAPS monitoring uses its own folder and listener lifecycle.

## Integration
<!-- doc: id=net.use kind=task audience=developer -->
<!-- relates: NETWORK-01 NETWORK-02 NETWORK-03 NETWORK-04 NETWORK-05 NETWORK-06 NETWORK-07 NETWORK-08 NETWORK-09 NETWORK-10 NETWORK-11 NETWORK-12 NETWORK-13 -->

1. Open a session against the intended server using the application’s credentials. Inspect advertised capabilities, available accounts and request limits. Confirm that the account is suitable for the requested operation.
2. For reads, collect each method response by its call ID. Use a checkpoint per account and query for delta synchronization. Persist the reconstructed objects together with their accepted state.
3. For writes, retain the submitted object IDs and precondition. Handle per-object failures separately. After a lost or malformed reply, read back authoritative state before deciding which changes still need submitting.
4. Before enabling Stalwart actions, check the edition, effective rights and current schema. For IMAPS, attach listeners to the selected folders and close the monitor when the account leaves the application.

## Functional specification

[NETWORK-01 – NETWORK-13](../../SPECIFICATION.md#net) · [Assessed outcomes](../../VERIFICATION.md#net)

## Implementation
<!-- doc: id=net.structure kind=implementation audience=developer -->
<!-- relates: NETWORK-01 NETWORK-02 NETWORK-03 NETWORK-04 NETWORK-05 NETWORK-06 NETWORK-07 NETWORK-08 NETWORK-09 NETWORK-10 NETWORK-11 NETWORK-12 NETWORK-13 -->

`JmapClient` handles HTTP and JMAP requests. The batch planner respects dependencies between calls. `JmapDeltaSync` builds checkpoints incrementally and can fall back to a full read when state is unusable. `JmapSet` separates known method errors from an unknown outcome. `StalwartAccess` covers HTTP-specific identity and schema calls. `RegistryWriter` builds targeted registry changes.

The [network guide](usage.md) also covers blob reads, contacts, quota, shared accounts, Sieve scripts, mail import and submission. A delivery probe may send real mail. Keep any such exercise within an explicitly authorized test account.

When importing a message, keep the uploaded blob ID separate from the imported message ID. Use a header projection for a list and stream an attachment on demand. Contact edits should target an individual address key. Validate Sieve content before activating it, then read the current active script. Preserve unrecognized rights fields on refresh. Scope quota results to what the current account can observe.

## Operations
<!-- doc: id=net.operate kind=troubleshooting audience=operator,developer -->
<!-- relates: NETWORK-01 NETWORK-02 NETWORK-03 NETWORK-04 NETWORK-05 NETWORK-06 NETWORK-07 NETWORK-08 NETWORK-09 NETWORK-10 NETWORK-11 NETWORK-12 NETWORK-13 -->

When progress stops, verify identity, account ID, capability and state token before resetting the local checkpoint. If a server rejects a write, classify the response before retrying. Distinguish the adapter’s tested Stalwart 1.2.1 Community schema from the deployed server. Exercise account permissions in an isolated environment and keep credentials out of reports.

Run `./mvnw -pl net -am test` from the repository root. Inspect [the run conditions](../../operations.md#read-the-evidence) before comparing results.

## Verification by rule
<!-- doc: id=net.check kind=reference audience=developer -->
<!-- relates: NETWORK-01 NETWORK-02 NETWORK-03 NETWORK-04 NETWORK-05 NETWORK-06 NETWORK-07 NETWORK-08 NETWORK-09 NETWORK-10 NETWORK-11 NETWORK-12 NETWORK-13 -->

| Rule | Code | Assertion | Scope or additional check |
| --- | --- | --- | --- |
| NETWORK-01 | [JmapClient](../../../net/src/main/java/de/neitzel/net/jmap/JmapClient.java#L165) | [JmapBatchTest](../../../net/src/test/java/de/neitzel/net/jmap/JmapBatchTest.java#L104-L117) | The partition and execution calls reject synchronously. |
| NETWORK-02 | [JmapDeltaSync](../../../net/src/main/java/de/neitzel/net/jmap/core/JmapDeltaSync.java#L101) | [JmapDeltaTest](../../../net/src/test/java/de/neitzel/net/jmap/core/JmapDeltaTest.java#L133-L153) | Persist the application data consistently with its checkpoint. |
| NETWORK-03 | [JmapSet](../../../net/src/main/java/de/neitzel/net/jmap/core/JmapSet.java#L112) | [JmapSetTest](../../../net/src/test/java/de/neitzel/net/jmap/core/JmapSetTest.java#L137-L147) | Read back uncertain changes before retrying. |
| NETWORK-04 | [StalwartAccess](../../../net/src/main/java/de/neitzel/net/stalwart/http/StalwartAccess.java#L108) | [StalwartAccessTest](../../../net/src/test/java/de/neitzel/net/stalwart/http/StalwartAccessTest.java#L82-L119) | Recheck permissions independently. |
| NETWORK-05 | [RegistryWriter](../../../net/src/main/java/de/neitzel/net/jmap/stalwart/management/RegistryWriter.java#L92) | [RegistryWriterTest](../../../net/src/test/java/de/neitzel/net/stalwart/http/RegistryWriterTest.java#L156-L182) | Check the actual deployed schema before enabling edits. |
| NETWORK-06 | [ImapAccountMonitor](../../../net/src/main/java/de/neitzel/net/imap/ImapAccountMonitor.java#L147) | [ImapAccountMonitorTest](../../../net/src/test/java/de/neitzel/net/imap/ImapAccountMonitorTest.java#L33-L87) | Server-specific polling behavior still needs integration testing. |
| NETWORK-07 | [JmapReader](../../../net/src/main/java/de/neitzel/net/jmap/core/JmapReader.java#L90) | [JmapReaderTest](../../../net/src/test/java/de/neitzel/net/jmap/core/JmapReaderTest.java#L126-L136) | Do not treat the list as complete. |
| NETWORK-08 | [ContactBooks](../../../net/src/main/java/de/neitzel/net/jmap/contacts/ContactBooks.java#L138) | [ContactBooksTest](../../../net/src/test/java/de/neitzel/net/jmap/contacts/ContactBooksTest.java#L23-L148) | Uses scoped account rights. |
| NETWORK-09 | [SieveAccount](../../../net/src/main/java/de/neitzel/net/jmap/sieve/SieveAccount.java#L101) | [SieveAccountTest](../../../net/src/test/java/de/neitzel/net/jmap/sieve/SieveAccountTest.java#L54-L79) | Validate and activate as separate operations. |
| NETWORK-10 | [SharingAccount](../../../net/src/main/java/de/neitzel/net/jmap/sharing/SharingAccount.java#L81) | [SharingAccountTest](../../../net/src/test/java/de/neitzel/net/jmap/sharing/SharingAccountTest.java#L109-L197) | Preservation does not authorize an operation. |
| NETWORK-11 | [QuotaAccount](../../../net/src/main/java/de/neitzel/net/jmap/quota/QuotaAccount.java#L52) | [QuotaAccountTest](../../../net/src/test/java/de/neitzel/net/jmap/quota/QuotaAccountTest.java#L31-L157) | The deployment still controls account visibility. |
| NETWORK-12 | [MailAccount](../../../net/src/main/java/de/neitzel/net/jmap/mail/MailAccount.java#L105) | [MailProbeTest](../../../net/src/test/java/de/neitzel/net/jmap/mail/MailProbeTest.java#L280-L346) | Use a controlled account for any live probe. |
| NETWORK-13 | [BatchIntervals](../../../net/src/main/java/de/neitzel/net/jmap/BatchIntervals.java#L17) | [JmapBatchTest](../../../net/src/test/java/de/neitzel/net/jmap/JmapBatchTest.java#L245) and [OpenJML](../../../scripts/check-net-openjml.py) | The proof starts with an existing dependency table. |

### Verify the JMAP dependency range

From the repository root on Linux x86_64, run the source proof and its
boundary counterexample with OpenJML 21.0.30.

```bash
python3 scripts/check-net-openjml.py /path/to/openjml
```

The backward step assumes that each entry names an earliest dependency
from zero through its own index. It returns a nonempty, contiguous
suffix that contains every included call's earliest dependency. Java 25
tests cover how the partitioner builds the table and applies the server
limits. Wire handling and retry behavior have separate integration tests.

## Further reading

[Module guide](usage.md) · [Stalwart management access](stalwart.md)
