package de.neitzel.net.jmap.stalwart.management;

import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import de.neitzel.net.jmap.*;
import de.neitzel.net.jmap.core.JmapQuery;
import de.neitzel.net.stalwart.http.*;
import java.net.*;
import java.time.Duration;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static de.neitzel.net.jmap.stalwart.management.TelemetrySnapshot.Source.*;
import static de.neitzel.net.jmap.stalwart.management.TelemetrySnapshot.Status.*;

/** Exercises Stalwart telemetry availability, paging, subscriptions and cancellation. */
class StalwartTelemetryTest {
    /** Creates an isolated test instance for JUnit. */
    StalwartTelemetryTest() {}

    /** Loopback HTTP listener serving telemetry requests. */
    HttpServer http;
    /** JMAP client for the telemetry fixture. */
    JmapClient jmap;
    /** Administrative HTTP client pointing at the loopback server. */
    StalwartAccess access;
    /** Advertised endpoints, accounts and capabilities for the active binding. */
    JmapSession session;
    /** Wire response configured for the next request. */
    AtomicReference<String> response = new AtomicReference<>("");
    /** Effective administrative permissions advertised by the fixture. */
    Set<String> permissions = Set.of("sysLogQuery","sysLogGet","sysMetricQuery","sysMetricGet","sysTraceQuery","sysTraceGet","liveTracing","liveMetrics");

    /**
     * Starts a fresh loopback server for each test.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @BeforeEach void start() throws Exception {
        http = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        http.start();
        URI origin = URI.create("http://127.0.0.1:"+http.getAddress().getPort());
        jmap = new JmapClient(origin,Duration.ofSeconds(3),Map.of());
        access = new StalwartAccess(origin,Duration.ofSeconds(3),() -> "Bearer admin");
        session = new JmapSession("user","s",origin.resolve("/api"),"","","",Map.of(JmapSession.CORE,Map.of()),
                Map.of("a",new JmapSession.Account("user",true,false,Map.of(StalwartAccessDecision.CAPABILITY,Map.of()))),Map.of());
        http.createContext("/api", ex -> {
            try(ex) {
                var call = JsonParser.parseString(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8))
                        .getAsJsonObject().getAsJsonArray("methodCalls").get(0).getAsJsonArray();
                String name = call.get(0).getAsString();
                String content = response.get();
                if(content.startsWith("error")) { name = "error"; content=content.substring(5); }
                else if (name.equals("x:Log/query") && call.get(1).getAsJsonObject().has("anchor"))
                    content="{\"accountId\":\"a\",\"queryState\":\"q\",\"ids\":[],\"position\":0}";
                else if (name.endsWith("/query") && !content.contains("queryState")) content="{\"accountId\":\"a\",\"queryState\":\"q\",\"ids\":[\"x\"],\"position\":0,\"total\":1}";
                byte[] data = ("{\"sessionState\":\"s\",\"methodResponses\":[[\""+name+"\","+content+","+call.get(2)+"]]}").getBytes(StandardCharsets.UTF_8);
                ex.sendResponseHeaders(200,data.length); ex.getResponseBody().write(data);
            }
        });
    }
    /** Closes the fixture client and stops its loopback listener. */
    @AfterEach void stop() { access.close(); jmap.close(); http.stop(0); }
    /**
     * Binds telemetry to the fixture edition and permissions.
     * @param edition edition advertised by the fixture
     * @return telemetry client under test
     */
    StalwartTelemetry telemetry(String edition) {
        return new StalwartTelemetry(jmap,session,"a",access,new StalwartAccountInfo(permissions,edition,"en"),"node-a");
    }

    /** Distinguishes an unavailable tracer, an empty period, unknown data and historical samples. */
    @Test void distinguishesAbsentTracerEmptyWindowUnknownAndHistoricalSamples() {
        var telemetry = telemetry("enterprise");
        var q = new JmapQuery(20).calculateTotal(true);
        response.set("error{\"type\":\"invalidArguments\",\"description\":\"No log tracers configured on the server\"}");
        assertEquals(NOT_CONFIGURED,telemetry.history(LOG,q).join().status());
        response.set("{\"accountId\":\"a\",\"queryState\":\"q\",\"ids\":[],\"position\":0,\"total\":0}");
        assertEquals(EMPTY,telemetry.history(LOG,q).join().status());
        response.set("error{\"type\":\"serverFail\"}");
        assertEquals(UNKNOWN,telemetry.history(LOG,q).join().status());
        for (var source : List.of(LOG,TRACE,METRIC)) {
            response.set("{\"accountId\":\"a\",\"list\":[{\"id\":\"x\",\"timestamp\":\"2026-02-12T12:00:00Z\","
                    + "\"metric\":\"smtp.connections\",\"@type\":\"Counter\",\"count\":19,\"nodeId\":3,\"details\":\"record\"}],\"notFound\":[]}");
            var result = telemetry.history(source,q).join();
            assertEquals(AVAILABLE,result.status()); assertEquals("node-a",result.node());
            assertEquals("2026-02-12T12:00:00Z",result.rows().getFirst().get("timestamp"));
            if(source==METRIC) assertEquals("Counter",result.rows().getFirst().get("@type"));
        }
        assertEquals(UNSUPPORTED,telemetry("community").history(METRIC,q).join().status());
    }

    /** Exercises log pagination with exclusive anchors when total is unavailable. */
    @Test void readsRealLogPagesWithAnExclusiveAnchorAndNoUsableTotal() {
        http.removeContext("/api");
        var calls=new CopyOnWriteArrayList<String>();
        http.createContext("/api",ex->{
            try(ex){
                var call=JsonParser.parseString(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8))
                        .getAsJsonObject().getAsJsonArray("methodCalls").get(0).getAsJsonArray();
                var name=call.get(0).getAsString();
                var args=call.get(1).getAsJsonObject();
                String body;
                if(name.endsWith("/query")){
                    var anchor=args.has("anchor")?args.get("anchor").getAsString():"start";
                    calls.add(anchor);
                    var ids=switch(anchor){case "start"->"['log1']";case "log1"->"['log2']";default->"[]";};
                    body="{'accountId':'a','position':0,'queryState':'0','total':5000,'ids':"+ids+"}";
                }else{
                    body="{'accountId':'a','list':[{'id':'log1'},{'id':'log2'}],'notFound':[]}";
                }
                var wire=("{'sessionState':'s','methodResponses':[['"+name+"',"+body+","+call.get(2)+"]]}").replace((char)39,(char)34).getBytes(StandardCharsets.UTF_8);
                ex.sendResponseHeaders(200,wire.length);ex.getResponseBody().write(wire);
            }
        });
        var observed=telemetry("community").history(LOG,new JmapQuery(1)).join();
        assertEquals(List.of("start","log1","log2"),calls);
        assertEquals(AVAILABLE,observed.status());
        assertEquals(List.of("log1","log2"),observed.rows().stream().map(row->row.get("id")).toList());
    }

    /** Checks that an explicit permission denial between log pages is reported before a possible gap. */
    @Test void explicitLossOfPermissionBetweenLogPagesTakesPrecedenceOverGaps() {
        http.removeContext("/api");
        var calls = new CopyOnWriteArrayList<String>();
        http.createContext("/api", ex -> {
            try (ex) {
                var row=JsonParser.parseString(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8))
                        .getAsJsonObject().getAsJsonArray("methodCalls").get(0).getAsJsonArray();
                calls.add(row.get(0).getAsString());
                String data = (calls.size()==1
                        ? "['x:Log/query',{'accountId':'a','ids':['x'],'position':0,'queryState':'0'},"
                        : "['error',{'type':'forbidden'},") + row.get(2) + "]";
                var wire = ("{'sessionState':'s','methodResponses':["+data+"]}").replace((char)39,(char)34)
                        .getBytes(StandardCharsets.UTF_8);
                ex.sendResponseHeaders(200,wire.length);ex.getResponseBody().write(wire);
            }
        });
        assertEquals(FORBIDDEN,telemetry("community").history(LOG,new JmapQuery(1)).join().status());
        assertEquals(List.of("x:Log/query","x:Log/query"), calls);
    }

    /** Checks metric-family names, units and the independent credential on the Prometheus endpoint. */
    @Test void preservesPrometheusFamiliesUnitsAndDedicatedCredentials() {
        var auth = new AtomicReference<String>();
        http.createContext("/metrics/prometheus", ex -> {
            try(ex) {
                auth.set(ex.getRequestHeaders().getFirst("Authorization"));
                byte[] text = """
                        # TYPE deliveries counter
                        deliveries_total{node="A B"} 9
                        # TYPE sockets gauge
                        sockets 2
                        # TYPE latency_seconds histogram
                        # UNIT latency_seconds seconds
                        latency_seconds_bucket{le="0.5"} 4
                        latency_seconds_sum 1.75
                        latency_seconds_count 4
                        """.getBytes(StandardCharsets.UTF_8);
                ex.sendResponseHeaders(200,text.length); ex.getResponseBody().write(text);
            }
        });
        var result = telemetry("community").scrape(() -> "Basic separate").join();
        assertEquals("Basic separate",auth.get());
        assertEquals(List.of("counter","gauge","histogram","histogram","histogram"),
                result.rows().stream().map(row -> row.get("kind")).toList());
        assertEquals("seconds",result.rows().getLast().get("unit"));
    }

    /** Checks that invalid text fails parsing while supported nonfinite metric values are retained. */
    @Test void rejectsNonNumericExpositionAndSupportsNonfiniteMeasurements() {
        assertThrows(IllegalArgumentException.class,() -> PrometheusText.read("metric wrong"));
        assertThrows(IllegalArgumentException.class,() -> PrometheusText.read("metric 3 yesterday"));
        assertEquals(List.of("+Inf","-Inf","NaN","-0.5e+2"),
                PrometheusText.read("a +Inf\nb -Inf\nc NaN\nd -0.5e+2 42").stream().map(row -> row.get("value")).toList());
    }

    /**
     * Checks that an established live subscription outlives its initial request timeout.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Test void liveSubscriptionContinuesBeyondTheOpeningRequestTimeout() throws Exception {
        var second = new java.util.concurrent.CountDownLatch(1);
        http.createContext("/api/live/metrics",ex -> {
            try(ex) {
                ex.getResponseHeaders().set("Content-Type","text/event-stream");
                ex.sendResponseHeaders(200,0);
                for(int n=0;n<4;n++) {
                    ex.getResponseBody().write("event: metrics\ndata: [{\"count\":3}]\n\n".getBytes(StandardCharsets.UTF_8));
                    ex.getResponseBody().flush();
                    try { Thread.sleep(110); } catch(InterruptedException stop) { return; }
                }
            }
        });
        try(var shortTimeout = new StalwartAccess(URI.create("http://127.0.0.1:"+http.getAddress().getPort()),
                Duration.ofMillis(200),() -> null)) {
            var count = new java.util.concurrent.atomic.AtomicInteger();
            var telemetry = new StalwartTelemetry(jmap,session,"a",shortTimeout,
                    new StalwartAccountInfo(permissions,"enterprise","en"),"node");
            var stream = telemetry.live(LIVE_METRICS, sample -> { if(count.incrementAndGet()==4) second.countDown(); });
            assertTrue(second.await(2, java.util.concurrent.TimeUnit.SECONDS));
            assertTrue(stream.cancel(true));
        }
    }

    /**
     * Checks that cancellation of historical sampling prevents another page request.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Test void cancellingHistoryStopsPaginationBeforeItCanStartAnotherRequest() throws Exception {
        http.removeContext("/api");
        var pending = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        var nextPage = new java.util.concurrent.CountDownLatch(1);
        http.createContext("/api",ex -> {
            try(ex) {
                var call = JsonParser.parseString(new String(ex.getRequestBody().readAllBytes(),StandardCharsets.UTF_8))
                        .getAsJsonObject().getAsJsonArray("methodCalls").get(0).getAsJsonArray();
                if(pending.getCount()==0) nextPage.countDown();
                pending.countDown();
                try { release.await(2, java.util.concurrent.TimeUnit.SECONDS); } catch(InterruptedException stop){return;}
                byte[] data=("{\"sessionState\":\"s\",\"methodResponses\":[[\"x:Log/query\",{\"accountId\":\"a\","
                        +"\"queryState\":\"q\",\"ids\":[\"x\"],\"position\":0},"+call.get(2)+"]]}").getBytes(StandardCharsets.UTF_8);
                ex.sendResponseHeaders(200,data.length);ex.getResponseBody().write(data);
            }
        });
        var history=telemetry("enterprise").history(LOG,new JmapQuery(1));
        try {
            assertTrue(pending.await(2,java.util.concurrent.TimeUnit.SECONDS));
            assertTrue(history.cancel(true));
        } finally { release.countDown(); }
        assertFalse(nextPage.await(250,java.util.concurrent.TimeUnit.MILLISECONDS));
    }

    /** Checks that a disconnected enterprise live trace is reported as a gap. */
    @Test void reportsGapAfterAnInterruptedEnterpriseLiveTrace() {
        http.createContext("/api/live/tracing",ex -> {
            try(ex) {
                ex.getResponseHeaders().add("Content-Type","text/event-stream");
                byte[] data = "event: trace\ndata: [{\"type\":\"smtp.ehlo\",\"timestamp\":\"2026-02-12T12:00:00Z\"}]\n\n".getBytes(StandardCharsets.UTF_8);
                ex.sendResponseHeaders(200,data.length); ex.getResponseBody().write(data);
            }
        });
        var events = new CopyOnWriteArrayList<TelemetrySnapshot>();
        var end = telemetry("enterprise").live(LIVE_TRACE,events::add).join();
        assertEquals(GAP,end.status());
        assertEquals("smtp.ehlo",events.getFirst().rows().getFirst().get("type"));
        assertEquals("node-a",end.node());
    }
}
