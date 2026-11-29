package de.neitzel.net.jmap.mail;

import de.neitzel.net.jmap.JmapClient;
import de.neitzel.net.jmap.JmapSession;
import de.neitzel.net.jmap.core.JmapQuery;
import de.neitzel.net.jmap.core.JmapReadResult;
import de.neitzel.net.jmap.core.JmapReader;
import de.neitzel.net.jmap.core.JmapSet;
import de.neitzel.net.jmap.core.JmapSetOutcomeUnknownException;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import lombok.Getter;
import lombok.experimental.Accessors;

/** Standard JMAP Mail operations on one explicitly selected account under RFC 8621 §§2, 4. */
public final class MailAccount {
    /** Standard JMAP Mail capability URI for Mailbox and Email methods (RFC 8621 §1.3). */
    public static final String CAPABILITY = "urn:ietf:params:jmap:mail";

    /**
     * Provides the Java transport bound to this account.
     *
     * @return client used by this account and its Standard JMAP Submission extension
     */
    @Getter
    @Accessors(fluent = true)
    private final JmapClient client;

    /**
     * Provides the Standard JMAP Session from RFC 8620 §2.
     *
     * @return authenticated Session associated with this account
     */
    @Getter
    @Accessors(fluent = true)
    private final JmapSession session;

    /**
     * Returns wire accountId for Standard JMAP Mail and Submission operations (RFC 8620 §§2, 5).
     *
     * @return opaque selected account identifier
     */
    @Getter
    @Accessors(fluent = true)
    private final String accountId;

    /**
     * Selects one Standard JMAP Mail account advertised by the authenticated Session (RFC 8620 §2).
     *
     * @param client origin-scoped transport kept open by the caller
     * @param session authenticated Session that advertises the target
     * @param accountId wire accountId for Mailbox and Email operations
     * @throws UnsupportedOperationException when the selected account lacks the mail capability
     */
    public MailAccount(JmapClient client, JmapSession session, String accountId) {
        this.client = Objects.requireNonNull(client);
        this.session = Objects.requireNonNull(session);
        this.accountId = Objects.requireNonNull(accountId);
        var selected = session.accounts().get(accountId);
        if (selected == null || !selected.capabilities().containsKey(CAPABILITY)) {
            throw new UnsupportedOperationException("Account does not advertise " + CAPABILITY);
        }
    }

    /**
     * Selects the mailbox with a given wire role using Mailbox/query (Standard JMAP Mail, {@code
     * urn:ietf:params:jmap:mail}, RFC 8621 §2.3).
     *
     * @param role mailbox role such as drafts or inbox
     * @return unique matching wire mailbox ID, empty if this role is absent
     */
    public CompletableFuture<Optional<String>> mailboxByRole(String role) {
        var query = new JmapQuery(2).filter(Map.of("role", role)).calculateTotal(true);
        return reader("Mailbox")
                .query(query)
                .result()
                .thenApply(
                        result -> {
                            requireComplete(result);
                            if (result.ids().size() > 1) throw invalid("Ambiguous mailbox role");
                            return result.ids().stream().findFirst();
                        })
                .toCompletableFuture();
    }

    /**
     * Creates one Standard JMAP Mail Email using Email/set ({@code urn:ietf:params:jmap:mail}, RFC
     * 8621 §§4.1, 4.6). Sets mailboxIds, from, to, subject, a newly generated messageId and a
     * minimal fixed text body. Requires write access to the selected draft mailbox. An inconclusive
     * write completes exceptionally with {@link ProbeDraftOutcomeUnknownException}, which retains
     * the original account, mailbox and correlation header for read-only reconciliation.
     *
     * @param draftsMailboxId target wire Mailbox.id for the outgoing probe
     * @param from sender address for wire Email.from
     * @param to intended recipient address for wire Email.to
     * @return handle for the created Email, or a ProbeCreationException on object-level refusal
     */
    public CompletableFuture<ProbeEmail> createProbe(
            String draftsMailboxId, String from, String to) {
        String marker = ProbeMarker.create().messageId();
        var draft =
                Map.of(
                        "mailboxIds",
                        Map.of(draftsMailboxId, true),
                        "from",
                        List.of(Map.of("email", from)),
                        "to",
                        List.of(Map.of("email", to)),
                        "subject",
                        ProbeEmail.subjectFor(marker),
                        "messageId",
                        List.of(marker),
                        "keywords",
                        Map.of("$draft", true),
                        "textBody",
                        List.of(Map.of("partId", "text", "type", "text/plain")),
                        "bodyValues",
                        Map.of("text", Map.of("value", "JMAP delivery check.")));
        return new JmapSet(Map.of("probe", draft), Map.of(), List.of(), null)
                .apply(client, session, accountId, CAPABILITY, "Email")
                .thenApply(
                        result -> {
                            var failure = result.notCreated().get("probe");
                            if (failure != null)
                                throw new CompletionException(new ProbeCreationException(failure));
                            return new ProbeEmail(
                                    this,
                                    (String) result.created().get("probe").get("id"),
                                    marker,
                                    from,
                                    true);
                        })
                .exceptionallyCompose(
                        failure -> {
                            var cause =
                                    failure instanceof CompletionException
                                            ? failure.getCause()
                                            : failure;
                            if (cause instanceof JmapSetOutcomeUnknownException unknown) {
                                return CompletableFuture.failedFuture(
                                        new ProbeDraftOutcomeUnknownException(
                                                unknown, this, draftsMailboxId, marker, from));
                            }
                            return CompletableFuture.failedFuture(cause);
                        });
    }

    /**
     * Searches this recipient account using Email/query with wire inMailbox and the unique subject,
     * then verifies each candidate via Email/get, projected to id, mailboxIds and immutable
     * messageId. Standard JMAP Mail, {@code urn:ietf:params:jmap:mail}, RFC 8621 §§4.1.2.5, 4.1.3,
     * 4.2, 4.4. Requires read access to the selected destination. No keywords or message contents
     * are changed.
     *
     * @param mailboxId wire Mailbox.id at the destination (normally the inbox)
     * @param original probe bearing the generated Message-ID
     * @return confirmed recipient-side Email handles, empty when no exact header was found
     */
    public CompletableFuture<List<ProbeEmail>> findReceived(String mailboxId, ProbeEmail original) {
        return findMatches(mailboxId, original.messageId(), original.from(), false);
    }

    /**
     * Verifies delivery of a locally generated SMTP probe in this Standard JMAP account.
     * Uses Email/query by subject followed by Email/get with exact messageId and mailboxIds
     * comparison (RFC 8621 §§4.2, 4.4, urn:ietf:params:jmap:mail).
     * @param mailboxId destination mailbox ID in this account
     * @param marker locally generated marker used by the sending transport
     * @return verified recipient-side Email handles, empty when no exact match is visible
     */
    public CompletableFuture<List<ProbeEmail>> findReceived(String mailboxId, ProbeMarker marker) {
        return findMatches(mailboxId,marker.messageId(),null,false);
    }

    /**
     * Searches for an exact draft marker in the sender's mailbox.
     * @param mailboxId mailbox to search
     * @param marker unique delivery probe Message-ID
     * @param from expected sender address
     * @return the uniquely matched draft, or an empty optional when no draft matches
     */
    CompletableFuture<Optional<ProbeEmail>> findDraft(
            String mailboxId, String marker, String from) {
        return findMatches(mailboxId, marker, from, true)
                .thenApply(
                        matches -> {
                            if (matches.size() > 1) throw invalid("Ambiguous probe draft");
                            return matches.stream().findFirst();
                        });
    }

    /**
     * Filters candidate messages by mailbox, marker and sender, with optional draft matching.
     * @param mailboxId mailbox to search
     * @param marker unique delivery probe Message-ID
     * @param from sender to match, or null when the marker alone identifies the SMTP probe
     * @param draft whether only draft messages qualify
     * @return exactly matched probe messages
     */
    private CompletableFuture<List<ProbeEmail>> findMatches(
            String mailboxId, String marker, String from, boolean draft) {
        var filter = Map.of("inMailbox", mailboxId, "subject", ProbeEmail.subjectFor(marker));
        var email = reader("Email");
        return email.query(new JmapQuery(64).filter(filter).calculateTotal(true))
                .result()
                .thenCompose(
                        candidates -> {
                            requireComplete(candidates);
                            return email.get(
                                            candidates.ids(),
                                            List.of("id", "mailboxIds", "messageId"))
                                    .result();
                        })
                .thenApply(
                        contents -> {
                            requireComplete(contents);
                            var matches = new ArrayList<ProbeEmail>();
                            contents.objects()
                                    .forEach(
                                            (id, row) -> {
                                                if (List.of(marker).equals(row.get("messageId"))
                                                        && row.get("mailboxIds")
                                                                instanceof Map<?, ?> memberships
                                                        && Boolean.TRUE.equals(
                                                                memberships.get(mailboxId))) {
                                                    matches.add(
                                                            new ProbeEmail(
                                                                    this, id, marker, from, draft));
                                                }
                                            });
                            return List.copyOf(matches);
                        })
                .toCompletableFuture();
    }

    /**
     * Binds a Core reader to the selected Mail data type.
     * @param type Mail object type to query
     * @return account-scoped reader
     */
    private JmapReader reader(String type) {
        return new JmapReader(client, session, accountId, CAPABILITY, type);
    }

    /**
     * Rejects a partial read before using it as probe evidence.
     * @param result mailbox or message read used as evidence
     */
    private static void requireComplete(JmapReadResult result) {
        if (result.status() == JmapReadResult.Status.METHOD_ERROR) {
            throw invalid("JMAP method error: " + result.methodError().arguments().get("type"));
        }
        if (result.status() != JmapReadResult.Status.COMPLETE)
            throw invalid("Incomplete JMAP read: " + result.status());
    }

    /**
     * Classifies an unusable mail response as an asynchronous I/O failure.
     * @param message diagnostic for the invalid response
     * @return failure for the current operation
     */
    private static CompletionException invalid(String message) {
        return new CompletionException(new IOException(message));
    }
}
