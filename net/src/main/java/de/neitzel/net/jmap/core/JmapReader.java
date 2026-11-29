package de.neitzel.net.jmap.core;

import de.neitzel.net.jmap.JmapClient;
import de.neitzel.net.jmap.JmapInvocation;
import de.neitzel.net.jmap.JmapRequest;
import de.neitzel.net.jmap.JmapSession;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CancellationException;

import static de.neitzel.net.jmap.core.JmapReadResult.Status;

/**
 * Standard JMAP Core {@code Foo/query} and {@code Foo/get} for one selected
 * object type and account ({@code urn:ietf:params:jmap:core}, RFC 8620 §§5.1,
 * 5.5). Extension capabilities define their own supported types and methods.
 * Each call creates an independent asynchronous operation.
 */
public final class JmapReader {
    /** JMAP transport used for this account binding. */
    private final JmapClient client;
    /** Advertised endpoints, accounts and capabilities for the active binding. */
    private final JmapSession session;
    /** Selected account identifier in the discovered session. */
    private final String accountId;
    /** Capability URIs included in each method request. */
    private final List<String> using;
    /** JMAP type prefix for query and Get invocations. */
    private final String objectType;

    /**
     * Selects the account and capability for Standard JMAP Core object methods (RFC 8620 §§2, 5).
     * @param client authenticated transport kept open throughout each read
     * @param session Session publishing the endpoint, capabilities and limits
     * @param accountId wire {@code accountId} in the Session
     * @param capability capability URI for the object type, included in wire {@code using}
     * @param objectType wire type name preceding {@code /query} or {@code /get}
     * @throws IllegalArgumentException if the selected account or capability is unavailable, or the type is blank
     * @throws NullPointerException for a null argument
     */
    public JmapReader(JmapClient client, JmapSession session, String accountId, String capability, String objectType) {
        this(client, session, accountId, capability, objectType, List.of());
    }

    /**
     * Selects a Standard JMAP object and additional account capabilities for wire
     * {@code using}. For example, Quota/get returns only data types recognized by the client (RFC 9425 §4.1).
     * @param client transport kept open throughout reads
     * @param session authenticated Session (RFC 8620 §2)
     * @param accountId selected wire accountId
     * @param capability required object capability URI
     * @param objectType wire collection name
     * @param recognized additional account capability URIs to include on each call
     * @throws IllegalArgumentException for unavailable capabilities, account or blank type
     */
    public JmapReader(JmapClient client, JmapSession session, String accountId, String capability, String objectType,
                      List<String> recognized) {
        this.client = Objects.requireNonNull(client);
        this.session = Objects.requireNonNull(session);
        this.accountId = Objects.requireNonNull(accountId);
        var capabilities = new LinkedHashSet<String>();
        capabilities.add(Objects.requireNonNull(capability));
        capabilities.addAll(List.copyOf(recognized));
        using = List.copyOf(capabilities);
        this.objectType = Objects.requireNonNull(objectType);
        var account = session.accounts().get(accountId);
        if (account == null || !account.capabilities().keySet().containsAll(using)) {
            throw new IllegalArgumentException("Account or capability unavailable");
        }
        if (objectType.isBlank()) throw new IllegalArgumentException("Empty JMAP object type");
    }

    /**
     * Scans Standard JMAP Core {@code Foo/query} from the selected starting point
     * (RFC 8620 §5.5). A short page advances by its actual number of IDs. An empty
     * page consistent with the reported {@code total}, or reaching that total, ends the scan. Overlap, a changed state,
     * and method errors leave a distinguishable partial result.
     * @param query filter, sort, paging and total preferences
     * @return cancellable Java operation delivering ordered IDs
     * @throws NullPointerException for a null query
     */
    public JmapRead query(JmapQuery query) {
        return query(query, false);
    }

    /**
     * Reads one Standard JMAP Core query page (RFC 8620 §5.5). The caller owns
     * the continuation, including extension-specific anchor rules. COMPLETE
     * means the requested page was delivered, independently of the server's total.
     * @param query starting position or anchor, filter, order and requested limit
     * @return cancellable page read with ordered wire IDs and queryState
     */
    public JmapRead queryPage(JmapQuery query) {
        return query(query, true);
    }

    /**
     * Fetches one page or continues until completion, cancellation or inconsistent state.
     * @param query query arguments including the initial paging cursor
     * @param singlePage whether to stop after the first response
     * @return cancellable query operation
     */
    private JmapRead query(JmapQuery query, boolean singlePage) {
        Objects.requireNonNull(query);
        return new JmapRead(read -> {
            var pages = new Pages();
            Long next = null;
            try {
                while (true) {
                    var page = query.page(next);
                    var response = invoke(read, request("query", page));
                    var stopped = pages.inspect(response, "queryState");
                    if (stopped != null) return pages.finish(stopped);
                    var args = response.arguments();
                    var ids = strings(args.get("ids"));
                    long position = unsigned(args.get("position"));
                    if (!ids.isEmpty() && page.get("position") instanceof Number expected && expected.longValue() >= 0
                            && position != expected.longValue()) return pages.finish(Status.NO_PROGRESS);
                    var unique = new LinkedHashSet<>(ids);
                    if (unique.size() != ids.size() || !java.util.Collections.disjoint(pages.ids, unique)) {
                        return pages.finish(Status.NO_PROGRESS);
                    }
                    if (singlePage) {
                        pages.ids.addAll(unique);
                        return pages.finish(Status.COMPLETE);
                    }
                    next = position + ids.size();
                    Long total = args.get("total") == null ? null : unsigned(args.get("total"));
                    if (next > JmapQuery.MAX_INT || !ids.isEmpty() && total != null && next > total) {
                        throw new IOException("Invalid JMAP query page range");
                    }
                    pages.ids.addAll(unique);
                    if (ids.isEmpty() && total != null && position < total) {
                        return pages.finish(Status.NO_PROGRESS);
                    }
                    if (ids.isEmpty() || next.equals(total)) {
                        return pages.finish(Status.COMPLETE);
                    }
                }
            } catch (CancellationException cancelled) {
                return pages.finish(Status.CANCELLED);
            }
        });
    }

    /**
     * Projects identified objects with Standard JMAP Core {@code Foo/get}
     * (RFC 8620 §§2, 5.1), respecting {@code maxObjectsInGet} and the serialized {@code maxSizeRequest}. Duplicate IDs
     * are fetched once. Only explicitly projected fields plus {@code id} are retained.
     * @param ids wire {@code ids} in requested order. An empty list completes locally
     * @param properties wire {@code properties}. Null requests all fields. An empty list requests only IDs
     * @return cancellable Java operation with confirmed objects and wire {@code notFound} per requested ID
     * @throws NullPointerException for null IDs, the null ID list, or a null property name
     * @throws IllegalArgumentException for an invalid published Get limit
     */
    public JmapRead get(List<String> ids, List<String> properties) {
        var ordered = List.copyOf(new LinkedHashSet<>(ids));
        var projection = properties == null ? null : List.copyOf(properties);
        int chunk = getLimit();
        return new JmapRead(read -> {
            var pages = new Pages();
            try {
                for (int start = 0; start < ordered.size();) {
                    int end = start + Math.min(chunk, ordered.size() - start);
                    var batch = fittingBatch(ordered.subList(start, end), projection);
                    var response = invoke(read, batch.request);
                    var stopped = pages.inspect(response, "state");
                    if (stopped != null) return pages.finish(stopped);
                    pages.acceptObjects(response.arguments(), batch.ids, projection);
                    start += batch.ids.size();
                }
                return pages.finish(Status.COMPLETE);
            } catch (CancellationException cancelled) {
                return pages.finish(Status.CANCELLED);
            }
        });
    }

    /**
     * Requests all records of types supporting unrestricted Standard JMAP Get (RFC 8620 §5.1).
     * Omits wire ids, equivalent to null. A type can reject all-record reads.
     * @param properties projected wire fields or null for all properties
     * @return cancellable representation of the projected records, state and any method error
     */
    public JmapRead getAll(List<String> properties) {
        var projection = properties == null ? null : List.copyOf(properties);
        return new JmapRead(read -> {
            var args = new LinkedHashMap<String, Object>();
            if (projection != null) args.put("properties", projection);
            var pages = new Pages();
            try {
                var response = invoke(read, request("get", args));
                var stopped = pages.inspect(response, "state");
                if (stopped != null) return pages.finish(stopped);
                pages.acceptObjects(response.arguments(), null, projection);
                return pages.finish(Status.COMPLETE);
            } catch (CancellationException cancelled) {
                return pages.finish(Status.CANCELLED);
            }
        });
    }

    /**
     * Reads the maximum Get batch size from Core capabilities.
     * @return maximum number of IDs per Get
     * @throws IllegalArgumentException if the server advertises an invalid maximum batch size
     */
    private int getLimit() {
        Object value = session.capabilities().get(JmapSession.CORE).get("maxObjectsInGet");
        if (value == null) return Integer.MAX_VALUE;
        if (value instanceof BigDecimal number) {
            try {
                long n = number.longValueExact();
                if (n > 0) return (int) Math.min(n, Integer.MAX_VALUE);
            } catch (ArithmeticException ignored) {
                // Report invalid wire values consistently below.
            }
        }
        throw new IllegalArgumentException("Invalid maxObjectsInGet");
    }

    /**
     * IDs assigned to one Get request together with its serialized envelope.
     * @param ids ordered IDs this request must account for
     * @param request corresponding Get request envelope
     */
    private record GetBatch(List<String> ids, JmapRequest request) {}

    /**
     * Finds the largest candidate prefix that fits the request size, retaining a single ID for validation.
     * @param candidates ordered candidate IDs
     * @param projection wire properties requested for each record
     * @return selected Get batch
     */
    private GetBatch fittingBatch(List<String> candidates, List<String> projection) {
        var whole = getBatch(candidates, projection);
        if (candidates.size() == 1 || whole.request.fits(session)) return whole;
        // Serialized size increases with every extra ID; retain the longest fitting prefix.
        int low = 1;
        int high = candidates.size() - 1;
        while (low < high) {
            int mid = low + (high - low + 1) / 2;
            if (getBatch(candidates.subList(0, mid), projection).request.fits(session)) low = mid;
            else high = mid - 1;
        }
        return getBatch(candidates.subList(0, low), projection);
    }

    /**
     * Builds the Get call and retains its candidate IDs for correlation.
     * @param ids ordered object identifiers
     * @param projection wire properties requested for each record
     * @return Get envelope and ID list
     */
    private GetBatch getBatch(List<String> ids, List<String> projection) {
        var args = new LinkedHashMap<String, Object>();
        args.put("ids", ids);
        if (projection != null) args.put("properties", projection);
        return new GetBatch(ids, request("get", args));
    }

    /**
     * Binds the method suffix and arguments to this type, account and capability set.
     * @param suffix type-relative method name
     * @param args mutable named arguments for this invocation
     * @return single-call request envelope
     */
    private JmapRequest request(String suffix, Map<String, Object> args) {
        args.put("accountId", accountId);
        var call = new JmapInvocation(objectType + "/" + suffix, args, "read");
        return new JmapRequest(using, List.of(call), null);
    }

    /**
     * Sends one read and checks its call ID, method and response account.
     * @param read cancellation handle for the current read
     * @param envelope prepared JMAP request
     * @return correlated result or method-level error
     * @throws IOException if reading or validating the wire data fails
     */
    private JmapInvocation invoke(JmapRead read, JmapRequest envelope) throws IOException {
        var call = envelope.methodCalls().getFirst();
        var responses = read.exchange(() -> client.execute(session, envelope)).methodResponses();
        if (responses.isEmpty()) throw new IOException("Missing JMAP method response");
        var response = responses.getFirst();
        if (!response.callId().equals(call.callId())) throw new IOException("Unexpected JMAP method call ID");
        if ("error".equals(response.name()) && response.arguments().get("type") instanceof String) return response;
        if (!call.name().equals(response.name()) || !accountId.equals(response.arguments().get("accountId"))) {
            throw new IOException("Unexpected JMAP method or response account");
        }
        return response;
    }

    /**
     * Requires a non-negative, exactly representable JMAP integer.
     * @param value wire value to inspect
     * @return decoded integer
     * @throws IOException if reading or validating the wire data fails
     */
    private static long unsigned(Object value) throws IOException {
        if (value instanceof BigDecimal number && number.signum() >= 0) {
            try {
                long n = number.longValueExact();
                if (n <= JmapQuery.MAX_INT) return n;
            } catch (ArithmeticException ignored) {
                // Fractional and out-of-range JSON numbers cannot represent positions.
            }
        }
        throw new IOException("Invalid unsigned integer in JMAP method response");
    }

    /**
     * Checks that a response contains an array of string IDs.
     * @param value wire value to inspect
     * @return ordered IDs
     * @throws IOException if reading or validating the wire data fails
     */
    private static List<String> strings(Object value) throws IOException {
        if (!(value instanceof List<?> list)) throw new IOException("Missing or invalid JMAP ID array");
        var result = new ArrayList<String>(list.size());
        for (Object id : list) {
            if (!(id instanceof String text)) throw new IOException("Invalid JMAP ID");
            result.add(text);
        }
        return result;
    }

    /** Accumulator of validated query or Get pages from one observed state. */
    private static final class Pages {
        /** Starts an accumulator with no confirmed pages. */
        private Pages() {}

        /** Confirmed IDs in wire order. */
        private final LinkedHashSet<String> ids = new LinkedHashSet<>();
        /** Confirmed wire objects indexed by ID. */
        private final Map<String, Map<String, Object>> objects = new LinkedHashMap<>();
        /** Requested IDs the server reported missing. */
        private final List<String> notFound = new ArrayList<>();
        /** Server state token observed for accepted pages. */
        private String state;
        /** Whether this accumulator has accepted an earlier page. */
        private boolean sawPage;
        /** Method error that stopped page accumulation. */
        private JmapInvocation error;

        /**
         * Checks method errors and compares page state with preceding pages.
         * @param response server response to inspect
         * @param stateKey response property carrying the page state
         * @return stopping reason, or null when accumulation may continue
         * @throws IOException if reading or validating the wire data fails
         */
        Status inspect(JmapInvocation response, String stateKey) throws IOException {
            if ("error".equals(response.name())) {
                error = response;
                return Status.METHOD_ERROR;
            }
            Object revision = response.arguments().get(stateKey);
            if (revision != null && !(revision instanceof String)) throw new IOException("Invalid JMAP state");
            if (sawPage && !Objects.equals(state, revision)) return Status.STATE_CHANGED;
            state = (String) revision;
            sawPage = true;
            return null;
        }

        /**
         * Validates projection and exact ID coverage before appending retrieved and missing objects.
         * @param args wire method arguments
         * @param batch IDs covered by this Get call
         * @param projection wire properties requested for each record
         * @throws IOException if reading or validating the wire data fails
         */
        void acceptObjects(Map<String, Object> args, List<String> batch, List<String> projection) throws IOException {
            if (!(args.get("list") instanceof List<?> list)) throw new IOException("Missing JMAP Get list");
            var found = new LinkedHashMap<String, Map<String, Object>>();
            for (Object item : list) {
                if (!(item instanceof Map<?, ?> row) || !(row.get("id") instanceof String id)) {
                    throw new IOException("Invalid JMAP Get record");
                }
                var projected = new LinkedHashMap<String, Object>();
                row.forEach((key, value) -> {
                    if (projection == null || "id".equals(key) || projection.contains(key)) {
                        projected.put((String) key, value);
                    }
                });
                if (found.put(id, java.util.Collections.unmodifiableMap(projected)) != null) {
                    throw new IOException("Duplicate JMAP Get record");
                }
            }
            var missing = args.get("notFound") == null ? List.<String>of() : strings(args.get("notFound"));
            var absent = new HashSet<>(missing);
            if (batch == null) batch = List.copyOf(found.keySet());
            var expected = new HashSet<>(batch);
            if (absent.size() != missing.size() || !expected.containsAll(absent) || !expected.containsAll(found.keySet())
                    || found.size() + absent.size() != batch.size() || !java.util.Collections.disjoint(absent, found.keySet())) {
                throw new IOException("JMAP Get did not account for exactly the requested IDs");
            }
            for (String id : batch) {
                if (absent.contains(id)) notFound.add(id);
                else objects.put(id, found.get(id));
            }
            ids.addAll(batch);
        }

        /**
         * Freezes the pages accepted before termination.
         * @param status reason page accumulation ended
         * @return read result with its completion reason
         */
        JmapReadResult finish(Status status) {
            return new JmapReadResult(status, List.copyOf(ids), objects, notFound, state, error);
        }
    }
}
