package de.neitzel.net.jmap.sieve;

import de.neitzel.net.jmap.*;
import de.neitzel.net.jmap.core.*;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

/** Standard JMAP SieveScript operations on one selected account (RFC 9661). */
public final class SieveAccount {
    /** Session and account capability for Standard JMAP SieveScript (RFC 9661 §1.2.1). */
    public static final String CAPABILITY = "urn:ietf:params:jmap:sieve";

    /** Authenticated transport supplied by the caller. */
    private final JmapClient client;

    /** Verified Session publishing the Sieve endpoint and capability. */
    private final JmapSession session;

    /** Account binding for all blob references and method calls. */
    private final String accountId;

    /** Core reader bound to this account and SieveScript data type. */
    private final JmapReader reader;

    /** Server-reported Sieve capability parameters for the selected account. */
    private final Map<String, Object> limits;

    /**
     * Selects the authenticated account containing the user's Standard Sieve scripts.
     *
     * @param client authenticated transport kept open throughout the operations
     * @param session discovered Standard JMAP Session for this transport
     * @param accountId wire account ID
     * @throws IllegalArgumentException if the server or account lacks the Sieve capability
     */
    public SieveAccount(JmapClient client, JmapSession session, String accountId) {
        if (!session.capabilities().containsKey(CAPABILITY))
            throw new IllegalArgumentException("Server does not advertise Standard Sieve");
        reader = new JmapReader(client, session, accountId, CAPABILITY, "SieveScript");
        this.client = client;
        this.session = session;
        this.accountId = accountId;
        limits = session.accounts().get(accountId).capabilities().get(CAPABILITY);
    }

    /**
     * Reads all metadata using a single Standard SieveScript/get (RFC 9661 §2.3).
     *
     * @return cancellable complete readback; incomplete or malformed responses complete
     *     exceptionally
     */
    public CompletableFuture<SieveScripts> scripts() {
        var read = reader.getAll(null);
        var result =
                read.result()
                        .thenApply(
                                response -> {
                                    if (response.status() != JmapReadResult.Status.COMPLETE
                                            || response.state() == null)
                                        throw new CompletionException(
                                                new IOException("Incomplete SieveScript/get"));
                                    var records = new ArrayList<SieveScript>();
                                    for (var row : response.objects().values()) {
                                        if (!(row.get("blobId") instanceof String blob)
                                                || !(row.get("isActive") instanceof Boolean active)
                                                || (row.get("name") != null
                                                        && !(row.get("name") instanceof String)))
                                            throw new CompletionException(
                                                    new IOException(
                                                            "Incomplete SieveScript metadata"));
                                        records.add(
                                                new SieveScript(
                                                        (String) row.get("id"),
                                                        (String) row.get("name"),
                                                        blob,
                                                        active));
                                    }
                                    return new SieveScripts(response.state(), records);
                                })
                        .toCompletableFuture();
        result.whenComplete(
                (v, e) -> {
                    if (result.isCancelled()) read.cancel();
                });
        return result;
    }

    /**
     * Validates existing script octets without storing or activating a script (Standard
     * SieveScript/validate, RFC 9661 §2.6).
     *
     * @param blob upload metadata issued for this account
     * @return cancellable content verdict, including the server's optional line diagnostic, or
     *     method rejection
     * @throws IllegalArgumentException if the blob belongs to another account
     */
    public CompletableFuture<SieveValidation> validate(JmapBlob blob) {
        checkAccount(blob);
        var call =
                new JmapInvocation(
                        "SieveScript/validate",
                        Map.of("accountId", accountId, "blobId", blob.blobId()),
                        "validate");
        var pending =
                client.execute(session, new JmapRequest(List.of(CAPABILITY), List.of(call), null));
        var result =
                pending.thenApply(
                        response -> {
                            var replies = response.methodResponses();
                            if (replies.size() != 1
                                    || !replies.getFirst().callId().equals(call.callId()))
                                throw invalidValidation();
                            var reply = replies.getFirst();
                            var args = reply.arguments();
                            if (reply.name().equals("error")) {
                                if (!(args.get("type") instanceof String type))
                                    throw invalidValidation();
                                return new SieveValidation(
                                        SieveValidation.Status.REJECTED,
                                        type,
                                        (String) args.get("description"));
                            }
                            if (!reply.name().equals(call.name())
                                    || !accountId.equals(args.get("accountId"))
                                    || !args.containsKey("error")) throw invalidValidation();
                            if (args.get("error") == null)
                                return new SieveValidation(
                                        SieveValidation.Status.VALID, null, null);
                            if (!(args.get("error") instanceof Map<?, ?> error)
                                    || !"invalidSieve".equals(error.get("type")))
                                throw invalidValidation();
                            return new SieveValidation(
                                    SieveValidation.Status.INVALID,
                                    "invalidSieve",
                                    (String) error.get("description"));
                        });
        result.whenComplete(
                (v, e) -> {
                    if (result.isCancelled()) pending.cancel(true);
                });
        return result;
    }

    /**
     * Classifies an incomplete or uncorrelated validation reply as a protocol failure.
     *
     * @return exception suitable for completing the validation future exceptionally
     */
    private static CompletionException invalidValidation() {
        return new CompletionException(new IOException("Invalid SieveScript/validate response"));
    }

    /**
     * Checks that the upload metadata names the current account.
     *
     * @param blob completed Core upload
     * @throws IllegalArgumentException for another account
     */
    private void checkAccount(JmapBlob blob) {
        if (!accountId.equals(blob.accountId()))
            throw new IllegalArgumentException("Blob belongs to another account");
    }

    /**
     * Creates one initially inactive Standard SieveScript from previously uploaded octets (RFC 9661
     * §§2.2, 2.4). The fixed creation key is {@code script}.
     *
     * @param name user-visible Net-Unicode name, or null for the server default
     * @param blob upload metadata issued for this account
     * @param ifInState optional SieveScript/get state precondition
     * @return single-dispatch SetResponse with created or notCreated; an inconclusive write
     *     completes exceptionally
     * @throws IllegalArgumentException for an incompatible account, missing write access, invalid
     *     name or limit violation
     */
    public CompletableFuture<JmapSetResult> create(String name, JmapBlob blob, String ifInState) {
        checkAccount(blob);
        var fields = new LinkedHashMap<String, Object>();
        if (name != null) {
            if (name.isEmpty()
                    || name.codePoints()
                            .anyMatch(
                                    c ->
                                            Character.isISOControl(c)
                                                    || c == 0x2028
                                                    || c == 0x2029
                                                    || (c >= 0xd800 && c <= 0xdfff))
                    || !java.text.Normalizer.isNormalized(name, java.text.Normalizer.Form.NFC))
                throw new IllegalArgumentException("Invalid Sieve script name");
            checkLimit("maxSizeScriptName", name.getBytes(StandardCharsets.UTF_8).length);
            fields.put("name", name);
        }
        checkLimit("maxSizeScript", blob.size());
        fields.put("blobId", blob.blobId());
        return new JmapSet(Map.of("script", fields), Map.of(), List.of(), ifInState)
                .apply(client, session, accountId, CAPABILITY, "SieveScript");
    }

    /**
     * Applies a numerical limit advertised by this Sieve account.
     *
     * @param key account capability limit name
     * @param size measured script or name length in octets
     * @throws IllegalArgumentException when the advertised limit is exceeded
     */
    private void checkLimit(String key, long size) {
        if (limits.get(key) instanceof Number max
                && new BigDecimal(max.toString()).compareTo(BigDecimal.valueOf(size)) < 0)
            throw new IllegalArgumentException("Sieve script exceeds " + key);
    }

    /**
     * Switches the active Standard Sieve script with onSuccessActivateScript (RFC 9661 §2.4). Sends
     * once, then reads the actual activation state after an acknowledged, refused or indeterminate
     * reply. A server can acknowledge the method while ignoring a nonexistent ID.
     *
     * @param id existing account-scoped script ID
     * @param ifInState optional SieveScript/get state precondition
     * @return activation reply and the independently observed scripts, including an unavailable
     *     readback
     * @throws IllegalArgumentException before dispatch for invalid IDs, missing write access or
     *     limits
     */
    public CompletableFuture<SieveActivation> activate(String id, String ifInState) {
        if (id == null || id.isBlank() || id.startsWith("#"))
            throw new IllegalArgumentException("Expected an existing Sieve script ID");
        return change(Map.of("onSuccessActivateScript", id), ifInState);
    }

    /**
     * Deactivates the currently active Standard Sieve script with onSuccessDeactivateScript and
     * obtains a separate Get readback (RFC 9661 §2.4).
     *
     * @param ifInState optional SieveScript/get state precondition
     * @return activation reply and observed scripts; a complete readback with no active script
     *     confirms deactivation
     * @throws IllegalArgumentException before dispatch for missing write access or limits
     */
    public CompletableFuture<SieveActivation> deactivate(String ifInState) {
        return change(Map.of("onSuccessDeactivateScript", true), ifInState);
    }

    /**
     * Dispatches one Standard Sieve activation command followed by an independent Get.
     *
     * @param extension activation or deactivation method argument
     * @param ifInState optional script state at the time of user confirmation
     * @return evidence from both calls even when their outcomes differ
     */
    private CompletableFuture<SieveActivation> change(
            Map<String, Object> extension, String ifInState) {
        return new JmapSet(Map.of(), Map.of(), List.of(), ifInState)
                .apply(client, session, accountId, CAPABILITY, "SieveScript", List.of(), extension)
                .handle(
                        (ack, error) -> {
                            Throwable cause =
                                    error instanceof CompletionException ? error.getCause() : error;
                            String rejection =
                                    switch (cause) {
                                        case JmapSetMethodException method -> method.type();
                                        case JmapRequestException problem -> problem.type();
                                        case JmapHttpException http -> "HTTP " + http.status();
                                        case null, default -> null;
                                    };
                            var reply =
                                    ack != null
                                            ? SieveActivation.Reply.ACKNOWLEDGED
                                            : rejection != null
                                                    ? SieveActivation.Reply.REJECTED
                                                    : SieveActivation.Reply.UNKNOWN;
                            return scripts()
                                    .handle(
                                            (observed, readError) ->
                                                    new SieveActivation(
                                                            reply, ack, rejection, observed));
                        })
                .thenCompose(future -> future);
    }
}
