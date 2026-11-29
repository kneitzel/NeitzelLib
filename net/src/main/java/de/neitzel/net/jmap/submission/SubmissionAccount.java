package de.neitzel.net.jmap.submission;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

import de.neitzel.net.jmap.JmapInvocation;
import de.neitzel.net.jmap.JmapRequest;
import de.neitzel.net.jmap.core.JmapReadResult;
import de.neitzel.net.jmap.core.JmapReader;
import de.neitzel.net.jmap.core.JmapSet;
import de.neitzel.net.jmap.core.JmapSetResult;
import de.neitzel.net.jmap.mail.MailAccount;
import de.neitzel.net.jmap.mail.ProbeEmail;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import javax.mail.internet.AddressException;
import javax.mail.internet.InternetAddress;
import lombok.Getter;
import lombok.experimental.Accessors;

/** Standard JMAP Submission Identity and EmailSubmission operations under RFC 8621 §§6–7. */
public final class SubmissionAccount {
    /** Standard JMAP Submission capability URI (RFC 8621 §1.3.2). */
    public static final String CAPABILITY = "urn:ietf:params:jmap:submission";

    /** Mail account to which the operation is bound. */
    private final MailAccount account;

    /**
     * Selects a sender account with Standard JMAP Mail and Submission capabilities (RFC 8621 §§1.3,
     * 1.4).
     *
     * @param account authenticated mail account used for outgoing drafts
     * @throws UnsupportedOperationException when the selected account lacks the submission
     *     capability
     */
    public SubmissionAccount(MailAccount account) {
        this.account = Objects.requireNonNull(account);
        if (!account.session()
                .accounts()
                .get(account.accountId())
                .capabilities()
                .containsKey(CAPABILITY)) {
            throw new UnsupportedOperationException("Account does not advertise " + CAPABILITY);
        }
    }

    /**
     * Projected Standard JMAP Identity from Identity/get, {@code urn:ietf:params:jmap:submission},
     * RFC 8621 §6.
     */
    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    public final class Identity {
        /** Account binding that authorized this identity. */
        private final SubmissionAccount issuer = SubmissionAccount.this;
        /**
         * Reads wire Identity.id (Standard JMAP Submission, {@code
         * urn:ietf:params:jmap:submission}, RFC 8621 §6).
         *
         * @return sender account's opaque identity ID
         */
        @Getter @Accessors(fluent = true)
        private final String id;
        /**
         * Reads wire Identity.email (Standard JMAP Submission, {@code
         * urn:ietf:params:jmap:submission}, RFC 8621 §6).
         *
         * @return exact server-provided sender address
         */
        @Getter @Accessors(fluent = true)
        private final String email;

        /**
         * Checks an address against this identity's mailbox or domain pattern.
         * @param address sender mailbox to authorize
         * @return whether this identity can submit for the address
         */
        private boolean permits(String address) {
            int split = address.lastIndexOf('@');
            int ownSplit = email.lastIndexOf('@');
            if (split <= 0
                    || ownSplit <= 0
                    || !email.substring(ownSplit + 1)
                            .equalsIgnoreCase(address.substring(split + 1))) return false;
            if (!email.startsWith("*@"))
                return email.substring(0, ownSplit).equals(address.substring(0, split));
            try {
                var mailbox = new InternetAddress(address, true);
                mailbox.validate();
                return !mailbox.isGroup() && address.equals(mailbox.getAddress());
            } catch (AddressException invalid) {
                return false;
            }
        }
    }

    /**
     * Requests all Identities using Identity/get with only id and email. Standard JMAP Submission,
     * {@code urn:ietf:params:jmap:submission}, RFC 8621 §6.1.
     *
     * @return immutable list of identities bound to this authenticated sender account
     */
    public CompletableFuture<List<Identity>> identities() {
        var call =
                new JmapInvocation(
                        "Identity/get",
                        Map.of(
                                "accountId",
                                account.accountId(),
                                "properties",
                                List.of("id", "email")),
                        "identities");
        return account.client()
                .execute(
                        account.session(),
                        new JmapRequest(List.of(CAPABILITY), List.of(call), null))
                .thenApply(
                        response -> {
                            if (response.methodResponses().isEmpty())
                                throw invalid("Missing Identity/get response");
                            var result = response.methodResponses().getFirst();
                            if (!call.callId().equals(result.callId()))
                                throw invalid("Unexpected Identity/get call ID");
                            if ("error".equals(result.name()))
                                throw invalid(
                                        "Identity/get error: " + result.arguments().get("type"));
                            if (!call.name().equals(result.name())
                                    || !account.accountId()
                                            .equals(result.arguments().get("accountId"))
                                    || !(result.arguments().get("list") instanceof List<?> rows))
                                throw invalid("Invalid Identity/get response");
                            var identities = new ArrayList<Identity>();
                            for (var row : rows) {
                                if (!(row instanceof Map<?, ?> values)
                                        || !(values.get("id") instanceof String id)
                                        || !(values.get("email") instanceof String email))
                                    throw invalid("Invalid Identity object");
                                identities.add(new Identity(id, email));
                            }
                            return List.copyOf(identities);
                        });
    }

    /**
     * Selects a unique Identity for wire email (Standard JMAP Submission, {@code
     * urn:ietf:params:jmap:submission}, RFC 8621 §6). An exact mailbox takes precedence over a
     * wildcard Identity for its domain. If several Identities use the same address, choose a
     * specific ID from {@link #identities()}.
     *
     * @param email configured sender address
     * @return selected identity, empty if absent, exceptional if ambiguous
     */
    public CompletableFuture<Optional<Identity>> identityByEmail(String email) {
        Objects.requireNonNull(email);
        return identities()
                .thenApply(
                        all -> {
                            var matches = all.stream().filter(i -> i.permits(email)).toList();
                            var exact =
                                    matches.stream()
                                            .filter(i -> !i.email().startsWith("*@"))
                                            .toList();
                            if (!exact.isEmpty()) matches = exact;
                            if (matches.size() > 1)
                                throw invalid("Ambiguous Identity email; select an identity ID");
                            return matches.stream().findFirst();
                        });
    }

    /**
     * Java handle for a single Standard JMAP EmailSubmission/set outcome ({@code
     * urn:ietf:params:jmap:submission}, RFC 8621 §7.5).
     */
    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    public final class Submission {
        /**
         * Provides the wire primary and implicit responses for Standard JMAP EmailSubmission/set
         * ({@code urn:ietf:params:jmap:submission}, RFC 8621 §7.5).
         *
         * @return parsed per-object set result and all invocations in server order
         */
        @Getter @Accessors(fluent = true)
        private final JmapSetResult result;

        /**
         * Obtains the server-assigned wire EmailSubmission.id from created, {@code
         * urn:ietf:params:jmap:submission}, RFC 8621 §7.5.
         *
         * @return submitted object ID, or empty on object-level refusal
         */
        public Optional<String> id() {
            var row = result.created().get("probe");
            return row == null ? Optional.empty() : Optional.of((String) row.get("id"));
        }

        /**
         * Reads deliveryStatus and dsnBlobIds from this accepted EmailSubmission via
         * Standard JMAP Submission (RFC 8621 §§7, 7.2, urn:ietf:params:jmap:submission).
         * The delivered field is recipient-specific. A DSN reference alone does not establish failure.
         * @return projected Get outcome, including missing record or denied access
         * @throws IllegalStateException when no accepted EmailSubmission ID exists
         */
        public CompletableFuture<JmapReadResult> deliveryReport() {
            var ownId=id().orElseThrow(()->new IllegalStateException("No accepted submission to inspect"));
            var read=new JmapReader(account.client(),account.session(),account.accountId(),CAPABILITY,"EmailSubmission",
                    List.of(MailAccount.CAPABILITY)).get(List.of(ownId),List.of("id","deliveryStatus","dsnBlobIds"));
            var future=read.result().toCompletableFuture();
            future.whenComplete((value,error)->{if(future.isCancelled())read.cancel();});
            return future;
        }

        /**
         * Removes only this confirmed EmailSubmission ID via Standard JMAP EmailSubmission/set
         * ({@code urn:ietf:params:jmap:submission}, RFC 8621 §7.5). The server may have already
         * removed the history record or may forbid deleting it. Removal does not recall sent mail.
         *
         * @return server response with destroyed or notDestroyed for this ID
         * @throws IllegalStateException if the submission was refused and there is no created
         *     object
         */
        public CompletableFuture<JmapSetResult> destroy() {
            var ownId =
                    id().orElseThrow(
                                    () ->
                                            new IllegalStateException(
                                                    "No accepted submission to remove"));
            return new JmapSet(Map.of(), Map.of(), List.of(ownId), null)
                    .apply(
                            account.client(),
                            account.session(),
                            account.accountId(),
                            CAPABILITY,
                            "EmailSubmission");
        }
    }

    /**
     * Submits a confirmed outgoing draft with Standard JMAP EmailSubmission/set, using the wire
     * identityId and emailId under creation ID {@code probe} (RFC 8621 §7.5, {@code
     * urn:ietf:params:jmap:submission} and {@code urn:ietf:params:jmap:mail}). Requests clearing
     * the draft keyword with onSuccessUpdateEmail. Sending permission and permission to update
     * keywords are independent. A successful submission is evidence of server acceptance; receipt
     * is checked separately in the destination account.
     *
     * @param identity Identity/get result bound to this sender
     * @param draft Email/set creation whose From address matches the selected identity
     * @return created or notCreated for {@code probe}, plus all ordered implicit responses and
     *     errors
     * @throws IllegalArgumentException before sending when identity, sender address or draft
     *     binding does not match
     */
    public CompletableFuture<Submission> submit(Identity identity, ProbeEmail draft) {
        if (identity.issuer != this
                || !draft.isDraftOf(account)
                || !identity.permits(draft.from())) {
            throw new IllegalArgumentException(
                    "Identity and created Email must belong to the selected sender");
        }
        var create = Map.of("probe", Map.of("identityId", identity.id(), "emailId", draft.id()));
        var clearDraft = Collections.singletonMap("keywords/$draft", null);
        return new JmapSet(create, Map.of(), List.of(), null)
                .apply(
                        account.client(),
                        account.session(),
                        account.accountId(),
                        CAPABILITY,
                        "EmailSubmission",
                        List.of(MailAccount.CAPABILITY),
                        Map.of("onSuccessUpdateEmail", Map.of("#probe", clearDraft)))
                .thenApply(Submission::new);
    }

    /**
     * Wraps malformed submission evidence in an asynchronous I/O failure.
     * @param message diagnostic for the invalid response
     * @return classified response failure
     */
    private static CompletionException invalid(String message) {
        return new CompletionException(new IOException(message));
    }
}
