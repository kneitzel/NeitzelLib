package de.neitzel.net.jmap.mail;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

import de.neitzel.net.jmap.core.JmapSet;
import de.neitzel.net.jmap.core.JmapSetResult;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import lombok.Getter;
import lombok.experimental.Accessors;

/**
 * Java proof of a Standard JMAP Mail Email created for a probe or verified by its immutable
 * Message-ID in a selected recipient mailbox (RFC 8621 §§4.1.2.5, 4.1.3). The handle binds cleanup
 * to one authenticated account and one confirmed Email ID.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
@Accessors(fluent = true)
public final class ProbeEmail {
    /** Account or registry binding that supplied this projection. */
    private final MailAccount owner;
    /**
     * Returns wire Email.id (Standard JMAP Mail, {@code urn:ietf:params:jmap:mail}, RFC 8621
     * §4.1.1).
     *
     * @return confirmed local Email ID in this handle's account
     */
    @Getter
    private final String id;
    /** Unique Message-ID distinguishing this probe from other mail.
     * -- GETTER --
     * Returns the single generated value of wire Email.messageId (Standard JMAP Mail, {@code
     * urn:ietf:params:jmap:mail}, RFC 8621 §4.1.3).
     *
     * @return opaque correlation header value without angle brackets
     */
    @Getter
    private final String messageId;
    /**
     * Returns the configured wire Email.from email address (Standard JMAP Mail, {@code
     * urn:ietf:params:jmap:mail}, RFC 8621 §4.1.3).
     *
     * @return selected sender address for a JMAP-created probe, or null for a recipient verified by an SMTP marker
     */
    @Getter
    private final String from;
    /** Whether the draft originated in this client's probe creation flow. */
    private final boolean created;

    /**
     * Returns the generated wire Email.subject used as a candidate filter (Standard JMAP Mail,
     * {@code urn:ietf:params:jmap:mail}, RFC 8621 §§4.1.3, 4.4).
     *
     * @return subject containing the same unique token as the Message-ID
     */
    public String subject() {
        return subjectFor(messageId);
    }

    /**
     * Builds the delivery-check subject from the message marker's local part.
     * @param marker unique delivery probe Message-ID
     * @return expected probe subject
     */
    static String subjectFor(String marker) {
        return "JMAP delivery check " + marker.substring(0, marker.indexOf('@'));
    }

    /**
     * Tests Java provenance for Standard JMAP EmailSubmission/set ({@code
     * urn:ietf:params:jmap:submission}, RFC 8621 §7.5).
     *
     * @param sender authenticated sender binding to check
     * @return true only for a draft created by this exact binding
     */
    public boolean isDraftOf(MailAccount sender) {
        return created && owner == sender;
    }

    /**
     * Destroys exactly this confirmed Email via Standard JMAP Mail Email/set with wire destroy
     * ({@code urn:ietf:params:jmap:mail}, RFC 8621 §4.6). Requires modification rights on the
     * owning account.
     *
     * @return per-object destroyed or notDestroyed result; an indeterminate write requires
     *     reconciliation
     */
    public CompletableFuture<JmapSetResult> destroy() {
        return new JmapSet(Map.of(), Map.of(), List.of(id), null)
                .apply(
                        owner.client(),
                        owner.session(),
                        owner.accountId(),
                        MailAccount.CAPABILITY,
                        "Email");
    }
}
