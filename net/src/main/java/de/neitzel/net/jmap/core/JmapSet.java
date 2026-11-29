package de.neitzel.net.jmap.core;

import de.neitzel.net.jmap.JmapClient;
import de.neitzel.net.jmap.JmapHttpException;
import de.neitzel.net.jmap.JmapInvocation;
import de.neitzel.net.jmap.JmapRequest;
import de.neitzel.net.jmap.JmapRequestException;
import de.neitzel.net.jmap.JmapSession;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.stream.Collectors;

/**
 * One immutable Standard JMAP Core create/update/destroy operation under
 * RFC 8620 §5.3 ({@code urn:ietf:params:jmap:core}). The object type supplies its
 * capability, additional fields and permission rules. The client sends one
 * request and leaves the decision to reconcile or retry to the application.
 */
public final class JmapSet {
    /** Immutable wire arguments passed to the method. */
    private final Map<String,Object> arguments;
    /** Number of per-object operations counted against the Set limit. */
    private final long objects;

    /**
     * Constructs the wire argument maps for one Standard JMAP Core {@code /set} (RFC 8620 §5.3).
     * @param create wire {@code create}, keyed by client creation ID
     * @param update wire {@code update}, keyed by server ID with PatchObject values, including null removal values
     * @param destroy wire {@code destroy}, IDs to delete
     * @param ifInState optional wire {@code ifInState} revision, null to omit the precondition
     * @throws IllegalArgumentException when an input value cannot be encoded as JSON
     * @throws NullPointerException for a missing collection or null destroy ID
     */
    public JmapSet(Map<String, ? extends Map<String, ?>> create, Map<String, ? extends Map<String, ?>> update,
                   List<String> destroy, String ifInState) {
        var args = new LinkedHashMap<String,Object>();
        if (!create.isEmpty()) args.put("create", create);
        if (!update.isEmpty()) args.put("update", update);
        if (!destroy.isEmpty()) args.put("destroy", List.copyOf(destroy));
        if (ifInState != null) args.put("ifInState", ifInState);
        arguments = new JmapInvocation("set", args, "set").arguments();
        objects = (long) create.size() + update.size() + destroy.size();
    }

    /**
     * Encodes literal property names into one Standard JMAP Core PatchObject key
     * (RFC 8620 §5.3 and RFC 6901 §4), without the initial slash.
     * @param segments property names in path order
     * @return slash-separated, escaped wire key for {@code update}
     * @throws IllegalArgumentException for a missing path
     * @throws NullPointerException if any name is null
     */
    public static String path(String... segments) {
        if (segments.length == 0) throw new IllegalArgumentException("Expected a property path");
        return Arrays.stream(segments).map(key -> key.replace("~","~0").replace("/","~1"))
                .collect(Collectors.joining("/"));
    }

    /**
     * Prepares the Standard JMAP Core {@code Type/set} invocation for a larger
     * caller-managed batch (RFC 8620 §§3.2, 5.3).
     * @param accountId wire account receiving the changes
     * @param objectType exact JMAP object type without the method suffix
     * @param callId wire correlation ID assigned by the caller
     * @return invocation with independent immutable arguments
     */
    public JmapInvocation invocation(String accountId, String objectType, String callId) {
        var scoped = new LinkedHashMap<>(arguments);
        scoped.put("accountId", Objects.requireNonNull(accountId));
        return new JmapInvocation(Objects.requireNonNull(objectType) + "/set", scoped, callId);
    }

    /**
     * Sends a single Standard JMAP Core {@code Type/set} (RFC 8620 §5.3) with its
     * advertised account capability. A {@link JmapSetMethodException} identifies
     * a method rejection. A {@link JmapSetOutcomeUnknownException} requires
     * reconciliation after an inconclusive response; no write is replayed.
     * @param client connected Java transport
     * @param session discovered Session including account capabilities and server limits
     * @param accountId selected wire account ID
     * @param capability required object capability for this account
     * @param objectType exact wire object type without the method suffix
     * @return future containing all per-object results, exceptionally completed for an inconclusive or rejected call
     * @throws IllegalArgumentException before sending when capability, account write access or request limits prevent the operation
     */
    public CompletableFuture<JmapSetResult> apply(JmapClient client, JmapSession session, String accountId,
                                                   String capability, String objectType) {
        return apply(client, session, accountId, capability, objectType, List.of(), Map.of());
    }

    /**
     * Sends an extended Standard JMAP Core Type/set with type-specific method arguments (RFC 8620 §5.3).
     * Declares each requested capability under wire using and retains all methodResponses. For example,
     * Standard JMAP Submission defines onSuccessUpdateEmail in RFC 8621 §7.5.
     * @param client authenticated Java transport
     * @param session discovered Session with account capabilities and request limits
     * @param accountId selected wire accountId
     * @param capability required account capability for the object type
     * @param objectType wire object type before /set
     * @param additionalCapabilities account capabilities required by the extension's other operations
     * @param extensionArguments additional wire arguments; standard Set fields and result references are reserved
     * @return per-object results and ordered primary and implicit response invocations
     * @throws IllegalArgumentException before sending if capabilities, writability, limits or extension arguments are invalid
     */
    public CompletableFuture<JmapSetResult> apply(JmapClient client, JmapSession session, String accountId,
            String capability, String objectType, List<String> additionalCapabilities, Map<String,?> extensionArguments) {
        var capabilities = new LinkedHashSet<>(List.of(capability));
        capabilities.addAll(additionalCapabilities);
        var account = session.accounts().get(accountId);
        if (account == null || account.readOnly() || !account.capabilities().keySet().containsAll(capabilities)) {
            throw new IllegalArgumentException("JMAP account or write capability unavailable");
        }
        var maximum = session.capabilities().get(JmapSession.CORE).get("maxObjectsInSet");
        if (maximum instanceof java.math.BigDecimal limit && limit.compareTo(java.math.BigDecimal.valueOf(objects)) < 0) {
            throw new IllegalArgumentException("JMAP set exceeds maxObjectsInSet");
        }
        var scoped = new LinkedHashMap<>(invocation(accountId, objectType, "set").arguments());
        for (var entry : extensionArguments.entrySet()) {
            String name = entry.getKey();
            if (name.startsWith("#") || Set.of("accountId","ifInState","create","update","destroy").contains(name)) {
                throw new IllegalArgumentException("Reserved JMAP Set argument");
            }
            scoped.put(name, entry.getValue());
        }
        var call = new JmapInvocation(objectType + "/set", scoped, "set");
        var request = new JmapRequest(List.copyOf(capabilities), List.of(call), null);
        return client.execute(session, request).handle((response, error) -> {
            if (error != null) {
                var cause = error instanceof CompletionException ? error.getCause() : error;
                if (cause instanceof JmapRequestException problem && problem.status() < 500
                        || cause instanceof JmapHttpException http && http.status() >= 400 && http.status() < 500) {
                    throw new CompletionException(cause);
                }
                throw new CompletionException(new JmapSetOutcomeUnknownException());
            }
            var first = response.methodResponses().stream().filter(r -> r.callId().equals(call.callId())).findFirst();
            if (first.isPresent()) {
                var result = first.get();
                if (result.name().equals("error") && result.arguments().get("type") instanceof String type) {
                    if (type.equals("serverPartialFail")) {
                        throw new CompletionException(new JmapSetOutcomeUnknownException(true));
                    }
                    throw new CompletionException(new JmapSetMethodException(type));
                }
                if (result.name().equals(call.name()) && accountId.equals(result.arguments().get("accountId"))) {
                    try {
                        return new JmapSetResult(result.arguments(), call, response.methodResponses());
                    } catch (IllegalArgumentException invalid) {
                        throw new CompletionException(new JmapSetOutcomeUnknownException());
                    }
                }
            }
            throw new CompletionException(new JmapSetOutcomeUnknownException());
        });
    }
}
