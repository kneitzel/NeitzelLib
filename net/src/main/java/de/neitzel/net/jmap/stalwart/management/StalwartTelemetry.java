package de.neitzel.net.jmap.stalwart.management;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.ToNumberPolicy;
import com.google.gson.reflect.TypeToken;
import de.neitzel.net.jmap.JmapClient;
import de.neitzel.net.jmap.JmapSession;
import de.neitzel.net.jmap.core.JmapQuery;
import de.neitzel.net.jmap.core.JmapReadResult;
import de.neitzel.net.jmap.core.JmapReader;
import de.neitzel.net.stalwart.http.StalwartAccess;
import de.neitzel.net.stalwart.http.StalwartAccessDecision;
import de.neitzel.net.stalwart.http.StalwartAccountInfo;
import de.neitzel.net.stalwart.http.StalwartHttpException;
import de.neitzel.net.jmap.core.JmapRead;
import java.util.concurrent.atomic.AtomicReference;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;
import java.util.function.Supplier;
import de.neitzel.net.jmap.stalwart.management.TelemetrySnapshot.Source;
import de.neitzel.net.jmap.stalwart.management.TelemetrySnapshot.Status;

/**
 * Observes passive telemetry from one configured Stalwart 1.2.1 node or
 * load-balanced endpoint. Historical objects use {@code urn:stalwart:jmap},
 * live streams use authenticated HTTP, and Prometheus has separate credentials.
 * See the <a href="https://stalw.art/docs/telemetry/">Stalwart telemetry guide</a>.
 */
public final class StalwartTelemetry {
    /** JSON codec for this wire format. */
    private static final Gson JSON = new GsonBuilder().setObjectToNumberStrategy(ToNumberPolicy.BIG_DECIMAL).create();
    /** Runtime type of a decoded list of telemetry events. */
    private static final TypeToken<List<Map<String,Object>>> EVENTS = new TypeToken<>() { };
    /** JMAP transport used for this account binding. */
    private final JmapClient client;
    /** Advertised endpoints, accounts and capabilities for the active binding. */
    private final JmapSession session;
    /** Selected account identifier in the discovered session. */
    private final String accountId;
    /** Administrative HTTP binding for sources outside JMAP. */
    private final StalwartAccess http;
    /** Server-reported identity, edition and effective permissions. */
    private final StalwartAccountInfo info;
    /** Node identifier attached to each telemetry observation. */
    private final String node;

    /**
     * Binds the independent telemetry APIs to one active profile.
     * @param client JMAP transport for the selected server
     * @param session discovered JMAP Session
     * @param accountId selected administrative account ID
     * @param http Stalwart HTTP adapter for the observation endpoint
     * @param info effective permissions and edition from GET /api/account
     * @param node human-readable identifier of the measurement endpoint
     */
    public StalwartTelemetry(JmapClient client, JmapSession session, String accountId, StalwartAccess http,
                             StalwartAccountInfo info, String node) {
        this.client = Objects.requireNonNull(client);
        this.session = Objects.requireNonNull(session);
        this.accountId = Objects.requireNonNull(accountId);
        this.http = Objects.requireNonNull(http);
        this.info = Objects.requireNonNull(info);
        this.node = Objects.requireNonNull(node);
    }

    /**
     * Queries and projects Stalwart 1.2.1 x:Log, x:Trace or x:Metric using
     * {@code urn:stalwart:jmap}; the source identifies both required permissions.
     * Trace/Metric require Enterprise and their respective history stores.
     * Logs use exclusive file-offset anchors. At most 32 log pages are read per invocation;
     * reaching this bound or revisiting IDs returns the available records with GAP status.
     * @param source historical registry source
     * @param query caller's filter, time window, order and page size
     * @return observation with status, node, edition and projected wire rows
     * @throws IllegalArgumentException if source is not historical
     */
    public CompletableFuture<TelemetrySnapshot> history(Source source, JmapQuery query) {
        var projection = switch (source) {
            case LOG -> List.of("id","timestamp","level","event","details");
            case TRACE -> List.of("id","timestamp","from","to","size","events");
            case METRIC -> List.of("id","@type","timestamp","nodeId","metric","count","sum");
            default -> throw new IllegalArgumentException("Expected historical telemetry source");
        };
        var denied = gate(source);
        if (denied != null) return CompletableFuture.completedFuture(snapshot(source,denied,List.of()));
        var account = session.accounts().get(accountId);
        if (account == null || !account.capabilities().containsKey(StalwartAccessDecision.CAPABILITY)) {
            return CompletableFuture.completedFuture(snapshot(source,Status.UNSUPPORTED,List.of()));
        }
        var reader = new JmapReader(client,session,accountId,StalwartAccessDecision.CAPABILITY,source.wire());
        var terminal = new CompletableFuture<TelemetrySnapshot>();
        var active = new AtomicReference<JmapRead>();
        terminal.whenComplete((value,error) -> {
            if (terminal.isCancelled() && active.get() != null) active.get().cancel();
        });
        if (source == Source.LOG) {
            logPage(reader, query, projection, new java.util.LinkedHashSet<>(), 0, active, terminal);
            return terminal;
        }
        var first = reader.query(query);
        active.set(first);
        first.result().thenCompose(ids -> {
            if (terminal.isDone()) return CompletableFuture.<TelemetrySnapshot>failedFuture(new java.util.concurrent.CancellationException());
            var status = classify(ids);
            if (status != Status.AVAILABLE || ids.ids().isEmpty()) {
                return CompletableFuture.completedFuture(snapshot(source,status == Status.AVAILABLE ? Status.EMPTY : status,List.of()));
            }
            var fetch = reader.get(ids.ids(),projection);
            active.set(fetch);
            if (terminal.isCancelled()) fetch.cancel();
            return fetch.result().thenApply(records -> {
                var rows = List.copyOf(records.objects().values());
                var outcome = classify(records);
                return snapshot(source,records.notFound().isEmpty() ? outcome : Status.GAP,rows);
            });
        }).whenComplete((value,error) -> {
            if (error == null) terminal.complete(value);
            else terminal.completeExceptionally(error);
        });
        return terminal;
    }

    // Stalwart 1.2.1 uses exclusive file-offset anchors. Its total is the configured
    // maximum and a short page can be followed by another page.
    /**
     * Loads the next log page while retaining confirmed IDs and honoring cancellation.
     * @param reader log reader for the selected account
     * @param query query whose ordered result is being read
     * @param projection wire properties requested for each record
     * @param ids ordered object identifiers
     * @param pages number of log pages processed so far
     * @param active currently cancellable read
     * @param result future collecting the completed log snapshot
     */
    private void logPage(JmapReader reader, JmapQuery query, List<String> projection,
                         java.util.LinkedHashSet<String> ids, int pages,
                         AtomicReference<JmapRead> active, CompletableFuture<TelemetrySnapshot> result) {
        if (result.isDone()) return;
        var page = reader.queryPage(query);
        active.set(page);
        if (result.isCancelled()) page.cancel();
        page.result().thenAccept(retrieved -> {
            if (result.isDone()) return;
            var status = classify(retrieved);
            boolean overlap = !java.util.Collections.disjoint(ids, retrieved.ids());
            ids.addAll(retrieved.ids());
            if (retrieved.methodError() != null) {
                result.complete(snapshot(Source.LOG, status, List.of()));
            } else if (status == Status.AVAILABLE && !retrieved.ids().isEmpty() && !overlap && pages < 31) {
                logPage(reader, query.fromAnchor(retrieved.ids().getLast(), 0), projection, ids,
                        pages + 1, active, result);
            } else if (ids.isEmpty()) {
                result.complete(snapshot(Source.LOG, status == Status.AVAILABLE ? Status.EMPTY : status, List.of()));
            } else {
                boolean complete = status == Status.AVAILABLE && retrieved.ids().isEmpty();
                var fetch = reader.get(List.copyOf(ids), projection);
                active.set(fetch);
                if (result.isCancelled()) fetch.cancel();
                fetch.result().whenComplete((records, failure) -> {
                    if (failure != null) result.completeExceptionally(failure);
                    else {
                        var outcome = classify(records);
                        if (outcome == Status.AVAILABLE && (!complete || !records.notFound().isEmpty()))
                            outcome = Status.GAP;
                        result.complete(snapshot(Source.LOG, outcome, List.copyOf(records.objects().values())));
                    }
                });
            }
        }).exceptionally(error -> { result.completeExceptionally(error); return null; });
    }

    /**
     * Classifies a Query or Get outcome using only the method error type for diagnostics.
     * @param result confirmed pages and any method error
     * @return source availability or the cause of the gap
     */
    private static Status classify(JmapReadResult result) {
        if (result.methodError() == null) {
            return result.status() == JmapReadResult.Status.COMPLETE ? Status.AVAILABLE : Status.GAP;
        }
        var error = result.methodError().arguments();
        if ("forbidden".equals(error.get("type"))) return Status.FORBIDDEN;
        if ("unknownMethod".equals(error.get("type"))) return Status.UNSUPPORTED;
        if ("invalidArguments".equals(error.get("type"))
                && "No log tracers configured on the server".equals(error.get("description"))) return Status.NOT_CONFIGURED;
        return Status.UNKNOWN;
    }

    /**
     * Scrapes Stalwart HTTP GET /metrics/prometheus with a separate scrape
     * credential. Rows retain family, sample name, type, optional declared unit,
     * label text, exact sample value and optional timestamp. A missing unit stays null.
     * @param credentials explicit scrape Authorization header supplier; a null value selects anonymous scraping
     * @return a node-stamped snapshot of Prometheus text or OpenMetrics observations
     */
    public CompletableFuture<TelemetrySnapshot> scrape(Supplier<String> credentials) {
        return http.scrapeMetrics(credentials).handle((text,error) -> {
            if (error != null) return snapshot(Source.PROMETHEUS,httpStatus(error),List.of());
            var rows = PrometheusText.read(text);
            return snapshot(Source.PROMETHEUS,rows.isEmpty() ? Status.EMPTY : Status.AVAILABLE,rows);
        });
    }

    /**
     * Subscribes to Stalwart 1.2.1 Enterprise HTTP trace or metric events.
     * Each callback observes one server frame. An interrupted stream returns
     * a final GAP observation; cancellation closes the subscription.
     * @param source LIVE_TRACE or LIVE_METRICS, each with its own permission
     * @param observer receives batches in order on a background thread
     * @return cancellable future of the terminal observation
     * @throws IllegalArgumentException for any other source
     */
    public CompletableFuture<TelemetrySnapshot> live(Source source, Consumer<TelemetrySnapshot> observer) {
        if (source != Source.LIVE_TRACE && source != Source.LIVE_METRICS) throw new IllegalArgumentException("Expected live source");
        Objects.requireNonNull(observer);
        var denied = gate(source);
        if (denied != null) return CompletableFuture.completedFuture(snapshot(source,denied,List.of()));
        Consumer<String> frames = data -> {
            List<Map<String,Object>> rows = JSON.fromJson(data,EVENTS);
            observer.accept(snapshot(source,rows.isEmpty() ? Status.EMPTY : Status.AVAILABLE,rows));
        };
        var stream = source == Source.LIVE_TRACE ? http.liveTracing(frames) : http.liveMetrics(frames);
        var terminal = stream.handle((unused,error) -> {
            var status = error == null ? Status.GAP : httpStatus(error);
            return snapshot(source,status == Status.UNKNOWN ? Status.GAP : status,List.of());
        });
        terminal.whenComplete((result,error) -> { if (terminal.isCancelled()) stream.cancel(true); });
        return terminal;
    }

    /**
     * Checks the source's edition and permission requirements.
     * @param source telemetry source being sampled
     * @return blocking status or null when permitted
     */
    private Status gate(Source source) {
        if (source.enterprise() && !info.edition().equalsIgnoreCase("enterprise")) return Status.UNSUPPORTED;
        return info.permissions().containsAll(source.permissions()) ? null : Status.FORBIDDEN;
    }

    /**
     * Maps an HTTP failure to telemetry availability.
     * @param error failure to classify
     * @return classified source status
     */
    private static Status httpStatus(Throwable error) {
        var cause = error instanceof CompletionException ? error.getCause() : error;
        if (cause instanceof StalwartHttpException http) {
            if (http.status() == 401 || http.status() == 403) return Status.FORBIDDEN;
            if (http.status() == 404) return Status.UNKNOWN;
        }
        return Status.UNKNOWN;
    }

    /**
     * Captures the observation time, node and edition alongside telemetry rows.
     * @param source telemetry source being sampled
     * @param status availability of the sampled source
     * @param rows measurements returned by the source
     * @return node-scoped observation
     */
    private TelemetrySnapshot snapshot(Source source, Status status, List<Map<String,Object>> rows) {
        return new TelemetrySnapshot(source,node,info.edition(),Instant.now(),status,rows);
    }
}
