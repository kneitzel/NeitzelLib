package de.neitzel.net.jmap.core;

import de.neitzel.net.jmap.*;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/**
 * Reconciles an account-scoped ID index via Standard JMAP Core Changes,
 * QueryChanges and StateChange events (RFC 8620 §§5.2, 5.6, 7.3).
 * Checkpoints bind the server, identity, account, capability, type and query.
 * A consumer can durably accept each verified page before a later page fails.
 */
public final class JmapDeltaSync {
    /** JMAP transport used for this account binding. */
    private final JmapClient client;
    /** Advertised endpoints, accounts and capabilities for the active binding. */
    private final JmapSession session;
    /** Selected account identifier in the discovered session. */
    private final String accountId;
    /** Object capability required by the selected JMAP data type. */
    private final String capability;
    /** JMAP object type used when constructing method names. */
    private final String type;
    /** Core reader bound to this account and type. */
    private final JmapReader reader;
    /** Capability URIs included in the checkpoint's synchronization scope. */
    private final Set<String> recognized;
    /** Capability URIs included in each method request. */
    private final List<String> using;

    /**
     * Selects a single JMAP data type and account.
     * @param client connected transport
     * @param session discovered Session
     * @param accountId selected wire accountId
     * @param capability required object capability
     * @param type bare JMAP object name
     * @throws IllegalArgumentException for an unavailable account or capability
     */
    public JmapDeltaSync(
            JmapClient client,
            JmapSession session,
            String accountId,
            String capability,
            String type) {
        this(client,session,accountId,capability,type,List.of());
    }

    /**
     * Selects additional data capabilities that can affect collection membership. RFC 9425
     * filters Quota objects and types by the capabilities requested in wire using.
     * @param client authenticated transport
     * @param session discovered Session (RFC 8620 §2)
     * @param accountId selected wire accountId
     * @param capability main capability for this collection
     * @param type wire object type
     * @param recognized additional data capability URIs understood by the client
     * @throws IllegalArgumentException if the account or required capabilities are unavailable
     */
    public JmapDeltaSync(JmapClient client, JmapSession session, String accountId, String capability,
                         String type, List<String> recognized) {
        this.reader = new JmapReader(client, session, accountId, capability, type, recognized);
        var extra = new LinkedHashSet<>(recognized);
        extra.remove(capability);
        this.recognized = Set.copyOf(extra);
        extra.add(capability);
        this.using = List.copyOf(extra);
        this.client = client;
        this.session = session;
        this.accountId = accountId;
        this.capability = capability;
        this.type = type;
    }

    /**
     * Fetches Standard JMAP Core Type/changes pages and checkpoints each newState.
     * A missing/incompatible state or cannotCalculateChanges starts a full reload;
     * registry types without a qualified changes contract use query/get on every run.
     * @param previous last accepted checkpoint or null
     * @param commit called for each verified page; return after committing your index
     * @return cancellable future of the most recent accepted checkpoint
     */
    public CompletableFuture<JmapDeltaCheckpoint> objects(
            JmapDeltaCheckpoint previous, Consumer<JmapDeltaCheckpoint> commit) {
        Objects.requireNonNull(commit);
        return job(() -> objectsNow(previous, commit));
    }

    /**
     * Resumes object changes from a matching checkpoint, reloading when the cursor cannot be used.
     * @param current last confirmed checkpoint, if available
     * @param commit consumer persisting each accepted checkpoint
     * @return latest accepted object checkpoint
     * @throws Exception if the underlying request fails or is interrupted
     */
    private JmapDeltaCheckpoint objectsNow(
            JmapDeltaCheckpoint current, Consumer<JmapDeltaCheckpoint> commit) throws Exception {
        if (!matches(current, null) || current.state() == null || type.startsWith("x:"))
            return reload(null, commit);
        var seen = new HashSet<String>();
        do {
            var row = invoke("changes", Map.of("sinceState", current.state(), "maxChanges", 256));
            if (fallback(row)) return reload(null, commit);
            var args = check(row, "changes");
            require(current.state().equals(args.get("oldState")), "Unexpected oldState");
            String state = string(args.get("newState"));
            boolean more = bool(args.get("hasMoreChanges"));
            require(
                    !more || !current.state().equals(state) && seen.add(state),
                    "Changes cursor did not advance");
            List<String> created = ids(args.get("created")),
                    updated = ids(args.get("updated")),
                    destroyed = ids(args.get("destroyed"));
            // RFC 8620 §5.2 permits an ID to occur in multiple change groups.
            var changed = new LinkedHashSet<>(created);
            changed.addAll(updated);
            changed.removeAll(destroyed);
            var index = new LinkedHashSet<>(current.ids());
            index.removeAll(destroyed);
            index.addAll(changed);
            current = snapshot(null, state, List.copyOf(index), List.copyOf(changed), false);
            accept(current, commit);
            if (!more) return current;
        } while (true);
    }

    /**
     * Updates an ordered Standard JMAP query with Type/queryChanges (RFC 8620 §5.6),
     * applying removals followed by indexed additions. Query identity includes filter and sort.
     * @param requested query to synchronize, starting at position zero without an anchor
     * @param previous ordered checkpoint or null
     * @param commit receives the verified replacement or query delta result
     * @return cancellable future of the updated ordered index
     * @throws IllegalArgumentException for an anchored or partial query
     */
    public CompletableFuture<JmapDeltaCheckpoint> query(
            JmapQuery requested,
            JmapDeltaCheckpoint previous,
            Consumer<JmapDeltaCheckpoint> commit) {
        var definition = definition(requested);
        Objects.requireNonNull(commit);
        return job(
                () -> {
                    if (!matches(previous, definition)
                            || previous.state() == null
                            || type.startsWith("x:")) return reload(requested, commit);
                    var params = new LinkedHashMap<>(definition);
                    params.put("sinceQueryState", previous.state());
                    var response = invoke("queryChanges", params);
                    if (fallback(response)) return reload(requested, commit);
                    var args = check(response, "queryChanges");
                    require(
                            previous.state().equals(args.get("oldQueryState")),
                            "Unexpected oldQueryState");
                    var index = new ArrayList<>(previous.ids());
                    index.removeAll(ids(args.get("removed")));
                    var added = new ArrayList<String>();
                    require(args.get("added") instanceof List<?>, "Missing queryChanges additions");
                    int previousPosition = -1;
                    for (var item : (List<?>) args.get("added")) {
                        if (!(item instanceof Map<?, ?> row)
                                || !(row.get("index") instanceof BigDecimal n))
                            throw new IOException("Invalid queryChanges entry");
                        String id = string(row.get("id"));
                        int position = n.intValueExact();
                        require(
                                position > previousPosition
                                        && position <= index.size()
                                        && !index.contains(id),
                                "Invalid queryChanges position or ID");
                        previousPosition = position;
                        index.add(position, id);
                        added.add(id);
                    }
                    var result =
                            snapshot(
                                    definition,
                                    string(args.get("newQueryState")),
                                    index,
                                    added,
                                    false);
                    accept(result, commit);
                    return result;
                });
    }

    /**
     * Watches Standard JMAP eventSourceUrl (RFC 8620 §7.3) for this account/type.
     * Reconnects after transport loss and reconciles the last committed state
     * immediately after every successful connection. A changed push state is
     * an invalidation hint, never a replacement checkpoint.
     * @param previous last accepted collection checkpoint, or null
     * @param reconnectDelay positive pause after an interrupted SSE connection
     * @param commit receives verified collection checkpoints on a background thread
     * @return future that runs until cancelled or a non-recoverable error occurs
     * @throws IllegalArgumentException if the reconnect delay is zero or negative
     */
    public CompletableFuture<Void> watch(
            JmapDeltaCheckpoint previous,
            Duration reconnectDelay,
            Consumer<JmapDeltaCheckpoint> commit) {
        if (!reconnectDelay.isPositive())
            throw new IllegalArgumentException("Expected positive reconnect delay");
        Objects.requireNonNull(commit);
        return job(
                () -> {
                    var current = new java.util.concurrent.atomic.AtomicReference<>(previous);
                    Runnable reconcile =
                            () -> {
                                try {
                                    objectsNow(
                                            current.get(),
                                            checkpoint -> {
                                                commit.accept(checkpoint);
                                                current.set(checkpoint);
                                            });
                                } catch (Exception ex) {
                                    throw new CompletionException(ex);
                                }
                            };
                    while (!Thread.currentThread().isInterrupted()) {
                        try {
                            await(
                                    client.stateEvents(
                                            session,
                                            type,
                                            reconcile,
                                            (account, state) -> {
                                                if (accountId.equals(account)
                                                        && (current.get() == null
                                                                || !state.equals(
                                                                        current.get().state())))
                                                    reconcile.run();
                                            }));
                        } catch (JmapHttpException rejected) {
                            if (rejected.status() < 500) throw rejected;
                        } catch (java.io.EOFException
                                | de.neitzel.net.http.ServerSentEvents.DisconnectedException
                                        disconnected) {
                            // Reconnect and reconcile from the durable state after receiving fresh
                            // SSE headers.
                        }
                        Thread.sleep(reconnectDelay);
                    }
                    throw new InterruptedException();
                });
    }

    /**
     * Rebuilds ordered IDs from a consistent read before publishing a replacement checkpoint.
     * @param requested original query, or null for the full collection
     * @param commit consumer persisting each accepted checkpoint
     * @return new full-refresh checkpoint
     * @throws Exception if the underlying request fails or is interrupted
     */
    private JmapDeltaCheckpoint reload(JmapQuery requested, Consumer<JmapDeltaCheckpoint> commit)
            throws Exception {
        var query = requested == null ? new JmapQuery(256).calculateTotal(true) : requested;
        for (int attempt = 0; attempt < 3; attempt++) {
            String before = requested == null ? collectionState() : null;
            var read = reader.query(query);
            JmapReadResult scan;
            try {
                scan = read.result().toCompletableFuture().get();
            } catch (InterruptedException interrupted) {
                read.cancel();
                throw interrupted;
            }
            if (requested == null
                    && scan.methodError() != null
                    && "unknownMethod".equals(scan.methodError().arguments().get("type"))) {
                var result = reloadUsingGet();
                accept(result, commit);
                return result;
            }
            if (scan.status() == JmapReadResult.Status.STATE_CHANGED) continue;
            require(
                    scan.status() == JmapReadResult.Status.COMPLETE,
                    "Incomplete JMAP reconciliation");
            String state = scan.state();
            if (requested == null) {
                state = collectionState();
                if (!Objects.equals(before, state)) continue;
            }
            var checkpoint =
                    snapshot(
                            requested == null ? null : definition(requested),
                            state,
                            scan.ids(),
                            scan.ids(),
                            true);
            accept(checkpoint, commit);
            return checkpoint;
        }
        throw new IOException("JMAP collection changed repeatedly during reconciliation");
    }

    // Some standard data types provide Get and Changes without defining Query.
    /**
     * Rebuilds the full collection through Get when Query is unavailable.
     * @return checkpoint for the returned collection
     * @throws Exception if the underlying request fails or is interrupted
     */
    private JmapDeltaCheckpoint reloadUsingGet() throws Exception {
        var read = reader.getAll(List.of("id"));
        try {
            var result = read.result().toCompletableFuture().get();
            require(result.status() == JmapReadResult.Status.COMPLETE && result.state() != null,
                    "Incomplete unrestricted Get during JMAP reconciliation");
            return snapshot(null, result.state(), result.ids(), result.ids(), true);
        } catch (InterruptedException stopped) {
            read.cancel();
            throw stopped;
        }
    }

    /**
     * Reads collection state through an empty Get request.
     * @return opaque state or null when omitted
     * @throws Exception if the underlying request fails or is interrupted
     */
    private String collectionState() throws Exception {
        var args =
                check(invoke("get", Map.of("ids", List.of(), "properties", List.of("id"))), "get");
        return args.get("state") == null ? null : string(args.get("state"));
    }

    /**
     * Extracts the query definition for a cursor covering the full result set.
     * @param query query whose ordered result is being read
     * @return query arguments used to identify the checkpoint
     * @throws IllegalArgumentException if an anchor or nonzero initial position would omit part of the query
     */
    private static Map<String, Object> definition(JmapQuery query) {
        var args = query.page(null);
        if (args.containsKey("anchor")
                || ((Number) args.getOrDefault("position", 0)).longValue() != 0) {
            throw new IllegalArgumentException("Delta sync requires the complete query");
        }
        var definition = new LinkedHashMap<String, Object>();
        for (String key : List.of("filter", "sort"))
            if (args.containsKey(key)) definition.put(key, args.get(key));
        return new JmapInvocation("query", definition, "index").arguments();
    }

    /**
     * Checks endpoint, account, capability scope, object type and query identity.
     * @param checkpoint last confirmed synchronization cursor and ID set
     * @param query query whose ordered result is being read
     * @return whether the checkpoint applies to this synchronization
     */
    private boolean matches(JmapDeltaCheckpoint checkpoint, Map<String, Object> query) {
        return checkpoint != null
                && session.apiUrl().equals(checkpoint.endpoint())
                && session.username().equals(checkpoint.username())
                && accountId.equals(checkpoint.accountId())
                && capability.equals(checkpoint.capability())
                && recognized.equals(checkpoint.recognizedCapabilities())
                && type.equals(checkpoint.objectType())
                && Objects.equals(query, checkpoint.query());
    }

    /**
     * Binds the confirmed IDs and cursor state to the current session and query.
     * @param query scope of the synchronized query, or null for object changes
     * @param state server's opaque state token
     * @param ids ordered object identifiers
     * @param updated IDs requiring a follow-up Get
     * @param full whether this was a full reload
     * @return resumable checkpoint
     */
    private JmapDeltaCheckpoint snapshot(
            Map<String, Object> query,
            String state,
            List<String> ids,
            List<String> updated,
            boolean full) {
        return new JmapDeltaCheckpoint(
                session.apiUrl(),
                session.username(),
                accountId,
                capability,
                type,
                query,
                state,
                ids,
                updated,
                full, recognized);
    }

    /**
     * Executes a synchronization method in the bound account.
     * @param method expected JMAP method
     * @param arguments named invocation arguments
     * @return correlated method response
     * @throws Exception if the underlying request fails or is interrupted
     */
    private JmapInvocation invoke(String method, Map<String, ?> arguments) throws Exception {
        var args = new LinkedHashMap<String, Object>(arguments);
        args.put("accountId", accountId);
        var call = new JmapInvocation(type + "/" + method, args, "sync");
        var response =
                await(
                        client.execute(
                                session,
                                new JmapRequest(using, List.of(call), null)));
        return response.methodResponses().stream()
                .filter(r -> r.callId().equals("sync"))
                .findFirst()
                .orElseThrow(() -> new IOException("Missing synchronization response"));
    }

    /**
     * Requires the expected response method and account.
     * @param row wire record being decoded
     * @param method expected JMAP method
     * @return validated response arguments
     * @throws IOException if reading or validating the wire data fails
     */
    private Map<String, Object> check(JmapInvocation row, String method) throws IOException {
        require(
                row.name().equals(type + "/" + method)
                        && accountId.equals(row.arguments().get("accountId")),
                "Unexpected JMAP synchronization response");
        return row.arguments();
    }

    /**
     * Recognizes errors for which synchronization can recover with a full read.
     * @param row wire record being decoded
     * @return whether a reload is appropriate
     */
    private static boolean fallback(JmapInvocation row) {
        return row.name().equals("error")
                && List.of("cannotCalculateChanges", "tooManyChanges", "unknownMethod")
                        .contains(row.arguments().get("type"));
    }

    /**
     * Delivers a completed checkpoint unless the worker has been interrupted.
     * @param checkpoint last confirmed synchronization cursor and ID set
     * @param commit consumer persisting each accepted checkpoint
     * @throws InterruptedException if the worker is interrupted
     */
    private static void accept(JmapDeltaCheckpoint checkpoint, Consumer<JmapDeltaCheckpoint> commit)
            throws InterruptedException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
        commit.accept(checkpoint);
    }

    /**
     * Validates an array of string identifiers in a delta response.
     * @param value wire value to inspect
     * @return ordered identifiers
     * @throws IOException if reading or validating the wire data fails
     */
    private static List<String> ids(Object value) throws IOException {
        require(value instanceof List<?>, "Missing JMAP ID list");
        var ids = new ArrayList<String>();
        for (var item : (List<?>) value) ids.add(string(item));
        require(new HashSet<>(ids).size() == ids.size(), "Duplicate ID");
        return ids;
    }

    /**
     * Requires a string in the synchronization response.
     * @param value wire value to inspect
     * @return decoded wire string
     * @throws IOException if reading or validating the wire data fails
     */
    private static String string(Object value) throws IOException {
        if (value instanceof String s) return s;
        throw new IOException("Expected string in JMAP synchronization response");
    }

    /**
     * Requires a boolean in the synchronization response.
     * @param value wire value to inspect
     * @return decoded wire flag
     * @throws IOException if reading or validating the wire data fails
     */
    private static boolean bool(Object value) throws IOException {
        if (value instanceof Boolean b) return b;
        throw new IOException("Expected boolean in JMAP synchronization response");
    }

    /**
     * Reports malformed synchronization data when the given condition fails.
     * @param condition condition required for a valid response
     * @param message diagnostic for the invalid response
     * @throws IOException if the condition is false
     */
    private static void require(boolean condition, String message) throws IOException {
        if (!condition) throw new IOException(message);
    }

    /**
     * Waits for a wire operation and cancels it if the worker is interrupted.
     * @param operation synchronization work on the selected account
     * @param <T> result type of the asynchronous operation
     * @return completed wire result
     * @throws Exception if the underlying request fails or is interrupted
     */
    private static <T> T await(CompletableFuture<T> operation) throws Exception {
        try {
            return operation.get();
        } catch (InterruptedException stopped) {
            operation.cancel(true);
            throw stopped;
        } catch (ExecutionException failed) {
            Throwable cause = failed.getCause();
            while (cause instanceof CompletionException && cause.getCause() != null)
                cause = cause.getCause();
            if (cause instanceof Exception e) throw e;
            throw failed;
        }
    }

    /**
     * Runs a synchronization job on a cancellable virtual thread.
     * @param operation synchronization work on the selected account
     * @param <T> result type of the asynchronous operation
     * @return future linked to the worker
     */
    private static <T> CompletableFuture<T> job(Callable<T> operation) {
        var result = new CompletableFuture<T>();
        var task =
                Thread.ofVirtual()
                        .unstarted(
                                () -> {
                                    try {
                                        if (!result.isDone()) result.complete(operation.call());
                                    } catch (Exception failure) {
                                        result.completeExceptionally(failure);
                                    }
                                });
        result.whenComplete(
                (v, e) -> {
                    if (result.isCancelled()) task.interrupt();
                });
        task.start();
        return result;
    }
}
