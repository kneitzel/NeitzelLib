package de.neitzel.net.jmap.mail;

import de.neitzel.net.jmap.*;
import de.neitzel.net.jmap.core.*;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;

/** Standard JMAP Mail MIME import, thread and message projections (urn:ietf:params:jmap:mail, RFC 8621 §§3–4). */
public final class MailArchive {
    /** Mail account to which the operation is bound. */
    private final MailAccount account;
    /** Reader bound to Email objects in the selected account. */
    private final JmapReader emails;
    /** Reader bound to Thread objects in the selected account. */
    private final JmapReader threads;

    /** Binds mail reads and import to the selected authenticated Mail account.
     * @param account account publishing the standard mail capability */
    public MailArchive(MailAccount account) {
        this.account = Objects.requireNonNull(account);
        emails =
                new JmapReader(
                        account.client(),
                        account.session(),
                        account.accountId(),
                        MailAccount.CAPABILITY,
                        "Email");
        threads =
                new JmapReader(
                        account.client(),
                        account.session(),
                        account.accountId(),
                        MailAccount.CAPABILITY,
                        "Thread");
    }

    /** Uploads raw RFC 5322 bytes through the Standard JMAP Core uploadUrl (RFC 8620 §6.1).
     * @param mime regular file containing the complete MIME message
     * @return verified blob metadata, exceptional for upload failures before any Email/import */
    public CompletableFuture<JmapBlob> upload(Path mime) {
        return account.client()
                .upload(account.session(), account.accountId(), "message/rfc822", mime);
    }

    /** Imports an uploaded message into one mailbox via Email/import (RFC 8621 §4.8).
     * Import executes once. An inconclusive response requires reconciliation before any new attempt.
     * @param blob previously uploaded binary reference in this account
     * @param mailboxId destination wire Mailbox.id
     * @param state optional Email collection ifInState precondition
     * @return created Email/Thread/blob IDs, explicit error, or unknown outcome
     * @throws IllegalArgumentException for a different account, empty destination or read-only account */
    public CompletableFuture<EmailImportResult> importBlob(
            JmapBlob blob, String mailboxId, String state) {
        if (!account.accountId().equals(blob.accountId())
                || mailboxId.isBlank()
                || account.session().accounts().get(account.accountId()).readOnly())
            throw new IllegalArgumentException(
                    "Import requires a writable account and a destination");
        var args = new LinkedHashMap<String, Object>();
        args.put("accountId", account.accountId());
        if (state != null) args.put("ifInState", state);
        args.put(
                "emails",
                Map.of(
                        "message",
                        Map.of("blobId", blob.blobId(), "mailboxIds", Map.of(mailboxId, true))));
        var request =
                new JmapRequest(
                        List.of(MailAccount.CAPABILITY),
                        List.of(new JmapInvocation("Email/import", args, "import")),
                        null);
        if (!request.fits(account.session()))
            throw new IllegalArgumentException("Import exceeds session limits");
        return account.client()
                .execute(account.session(), request)
                .handle(
                        (response, error) -> {
                            if (error != null) {
                                Throwable cause =
                                        error instanceof CompletionException
                                                ? error.getCause()
                                                : error;
                                if (cause instanceof JmapRequestException problem
                                        && problem.status() >= 400 && problem.status() < 500)
                                    return new EmailImportResult(
                                            EmailImportResult.Status.REJECTED,
                                            Map.of(
                                                    "type",
                                                    problem.type(),
                                                    "status",
                                                    problem.status()),
                                            null);
                                if (cause instanceof JmapHttpException http && http.status() >= 400 && http.status() < 500)
                                    return new EmailImportResult(
                                            EmailImportResult.Status.REJECTED,
                                            Map.of("type", "http", "status", http.status()),
                                            null);
                                return unknown();
                            }
                            if (response.methodResponses().size() != 1) return unknown();
                            var row = response.methodResponses().getFirst();
                            if (!row.callId().equals("import")) return unknown();
                            var data = row.arguments();
                            if (row.name().equals("error")
                                    && data.get("type") instanceof String type)
                                return type.equals("serverPartialFail")
                                        ? unknown()
                                        : new EmailImportResult(
                                                EmailImportResult.Status.REJECTED, data, null);
                            if (!row.name().equals("Email/import")
                                    || !account.accountId().equals(data.get("accountId"))
                                    || !(data.get("newState") instanceof String next))
                                return unknown();
                            var created = entry(data, "created");
                            var rejected = entry(data, "notCreated");
                            if (created == null || rejected == null) return unknown();
                            if (created.isEmpty() && rejected.get("type") instanceof String)
                                return new EmailImportResult(
                                        EmailImportResult.Status.REJECTED, rejected, next);
                            if (rejected.isEmpty()
                                    && created.get("id") instanceof String
                                    && created.get("blobId") instanceof String
                                    && created.get("threadId") instanceof String
                                    && created.get("size") instanceof BigDecimal size
                                    && size.signum() >= 0
                                    && size.stripTrailingZeros().scale() <= 0)
                                return new EmailImportResult(
                                        EmailImportResult.Status.CREATED, created, next);
                            return unknown();
                        });
    }

    /**
     * Checks the single import's outcome entry in the indicated response field.
     * @param data parsed response arguments
     * @param field response map containing the import creation key
     * @return per-object details or an empty map
     */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> entry(Map<String, Object> data, String field) {
        var raw = data.get(field);
        if (raw == null || raw instanceof Map<?, ?> map && map.isEmpty()) return Map.of();
        if (raw instanceof Map<?, ?> result
                && result.size() == 1
                && result.get("message") instanceof Map<?, ?> value)
            return (Map<String, Object>) value;
        return null;
    }

    /**
     * Marks an import whose application cannot be determined.
     * @return indeterminate import result
     */
    private static EmailImportResult unknown() {
        return new EmailImportResult(EmailImportResult.Status.UNKNOWN, Map.of(), null);
    }

    /** Reads Standard Thread/get with wire id and emailIds (RFC 8621 §3.1).
     * @param ids thread IDs in this account
     * @return cancellable read including message IDs in server order */
    public JmapRead threads(List<String> ids) {
        return threads.get(ids, List.of("id", "emailIds"));
    }

    /** Reads Standard Email/get envelope headers and raw blob reference, omitting body and attachment bytes (RFC 8621 §4.2).
     * @param ids Email IDs
     * @return projected id, threadId, blobId, subject, messageId, from, to and sentAt */
    public JmapRead headers(List<String> ids) {
        return emails.get(
                ids,
                List.of(
                        "id",
                        "threadId",
                        "blobId",
                        "subject",
                        "messageId",
                        "from",
                        "to",
                        "sentAt"));
    }

    /** Reads Standard Email/get MIME structure and attachment metadata (RFC 8621 §§4.1.4, 4.2).
     * @param ids Email IDs
     * @return projected bodyStructure, textBody, htmlBody, attachments and their blob references */
    public JmapRead bodyStructure(List<String> ids) {
        return emails.get(
                ids, List.of("id", "bodyStructure", "textBody", "htmlBody", "attachments"));
    }

    /** Streams an explicitly chosen raw message or MIME part by its Standard JMAP blobId (RFC 8620 §6.2).
     * @param blobId raw Email.blobId or a body part's blobId
     * @param type requested media type
     * @param name filename supplied to the download URL template
     * @param reader consumes the HTTP body before its automatic close
     * @param <T> return type of the streaming consumer
     * @return cancellable read operation with the consumer result */
    public <T> CompletableFuture<T> readBlob(
            String blobId, String type, String name, JmapBlobReader<T> reader) {
        return account.client()
                .readBlob(account.session(), account.accountId(), blobId, type, name, reader);
    }
}
