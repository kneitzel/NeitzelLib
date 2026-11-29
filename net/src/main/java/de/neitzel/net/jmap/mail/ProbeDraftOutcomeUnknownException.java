package de.neitzel.net.jmap.mail;

import de.neitzel.net.jmap.core.JmapSetOutcomeUnknownException;

import java.io.IOException;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import lombok.Getter;
import lombok.experimental.Accessors;

/**
 * Inconclusive Standard JMAP Mail Email/set creation ({@code urn:ietf:params:jmap:mail}, RFC 8621
 * §4.6). The original Message-ID and sender mailbox are available even when the server committed
 * the draft but the connection closed before the response arrived. The cause is the underlying
 * {@link JmapSetOutcomeUnknownException}, including any serverPartialFail requirement for full
 * resynchronization (RFC 8620 §3.6.2).
 */
@Accessors(fluent = true)
public final class ProbeDraftOutcomeUnknownException extends IOException {
    /** Serialization version of this exception. */
    private static final long serialVersionUID = 1L;

    /** Mail account used to recover the sender's unconfirmed draft. */
    private final transient MailAccount sender;
    /** Sender address used to reconcile the missing draft result. */
    private final transient String from;

    /** Sender-side target Mailbox.id for the inconclusive Email/set.
     * -- GETTER --
     * Returns the original wire Mailbox.id from Email.mailboxIds (Standard JMAP Mail, {@code
     * urn:ietf:params:jmap:mail}, RFC 8621 §4.1.1).
     *
     * @return sender-side draft mailbox used for the inconclusive create
     */
    @Getter
    private final String draftsMailboxId;

    /** Single wire Email.messageId value sent in the inconclusive Email/set.
     * -- GETTER --
     * Returns the generated wire Email.messageId used in the attempted creation (Standard JMAP
     * Mail, {@code urn:ietf:params:jmap:mail}, RFC 8621 §4.1.3).
     *
     * @return single Message-ID value without angle brackets
     */
    @Getter
    private final String messageId;

    /**
     * Retains the sender and marker needed to reconcile a possibly created draft.
     * @param cause underlying failure
     * @param sender sender account binding
     * @param draftsMailboxId selected sender's Drafts mailbox ID
     * @param messageId immutable Message-ID used for reconciliation
     * @param from expected sender address
     */
    ProbeDraftOutcomeUnknownException(
            JmapSetOutcomeUnknownException cause,
            MailAccount sender,
            String draftsMailboxId,
            String messageId,
            String from) {
        super("Probe draft creation outcome unknown", cause);
        this.sender = sender;
        this.draftsMailboxId = draftsMailboxId;
        this.messageId = messageId;
        this.from = from;
    }

    /**
     * Searches the original sender account with Standard JMAP Mail Email/query and Email/get
     * ({@code urn:ietf:params:jmap:mail}, RFC 8621 §§4.2, 4.4). An exact Message-ID and current
     * membership of the target draft mailbox are required before a handle can be returned. Each
     * invocation is read-only. A caller may repeat an empty observation until its deadline.
     *
     * @return confirmed draft for submission or targeted cleanup, empty if it is not visible yet,
     *     exceptionally completed when the read fails or multiple drafts match
     * @throws IllegalStateException when the live sender binding was lost through serialization
     */
    public CompletableFuture<Optional<ProbeEmail>> findDraft() {
        if (sender == null) throw new IllegalStateException("A live sender binding is required");
        return sender.findDraft(draftsMailboxId, messageId, from);
    }
}
