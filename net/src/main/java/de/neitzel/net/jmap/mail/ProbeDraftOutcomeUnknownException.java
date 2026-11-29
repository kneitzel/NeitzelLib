package de.neitzel.net.jmap.mail;

import de.neitzel.net.jmap.core.JmapSetOutcomeUnknownException;

import java.io.IOException;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * Inconclusive Standard JMAP Mail Email/set creation ({@code urn:ietf:params:jmap:mail}, RFC 8621
 * §4.6). The original Message-ID and sender mailbox are available even when the server committed
 * the draft but the connection closed before the response arrived. The cause is the underlying
 * {@link JmapSetOutcomeUnknownException}, including any serverPartialFail requirement for full
 * resynchronization (RFC 8620 §3.6.2).
 */
public final class ProbeDraftOutcomeUnknownException extends IOException {
    private static final long serialVersionUID = 1L;

    private final transient MailAccount sender;
    private final transient String from;

    /** Sender-side target Mailbox.id for the inconclusive Email/set. */
    private final String draftsMailboxId;

    /** Single wire Email.messageId value sent in the inconclusive Email/set. */
    private final String messageId;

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
     * Returns the original wire Mailbox.id from Email.mailboxIds (Standard JMAP Mail, {@code
     * urn:ietf:params:jmap:mail}, RFC 8621 §4.1.1).
     *
     * @return sender-side draft mailbox used for the inconclusive create
     */
    public String draftsMailboxId() {
        return draftsMailboxId;
    }

    /**
     * Returns the generated wire Email.messageId used in the attempted creation (Standard JMAP
     * Mail, {@code urn:ietf:params:jmap:mail}, RFC 8621 §4.1.3).
     *
     * @return single Message-ID value without angle brackets
     */
    public String messageId() {
        return messageId;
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
