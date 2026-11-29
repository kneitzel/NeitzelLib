package de.neitzel.net.jmap.stalwart.management;

import java.util.Map;
import java.util.List;
import java.util.Objects;
import de.neitzel.net.jmap.JmapInvocation;

/**
 * A time-stamped Java observation of one Stalwart 1.2.1 telemetry source.
 * Log/Trace/Metric use {@code urn:stalwart:jmap}. HTTP streams and scrapes have
 * independent authorization. Rows may contain personal mail metadata.
 * @param source the Stalwart JMAP or HTTP source and associated permission requirements
 * @param node the configured measurement node or load-balancer label
 * @param edition the edition reported by Stalwart GET /api/account
 * @param observedAt local receipt time, distinct from timestamps in individual rows
 * @param status the classified source outcome
 * @param rows immutable source-specific wire or exposition fields in observation order
 */
public record TelemetrySnapshot(Source source,
                                String node,
                                String edition,
                                java.time.Instant observedAt,
                                Status status,
                                java.util.List<java.util.Map<String, Object>> rows) {
    /**
     * Creates a detached Java observation of the Stalwart source.
     * @param source the Stalwart JMAP or HTTP source and associated permission requirements
     * @param node the configured measurement node or load-balancer label
     * @param edition the edition reported by Stalwart GET /api/account
     * @param observedAt local receipt time, distinct from timestamps in individual rows
     * @param status the classified source outcome
     * @param rows immutable source-specific wire or exposition fields in observation order
     * @throws NullPointerException for missing observation metadata or rows
     * @throws IllegalArgumentException for row values outside the JSON model
     */
    public TelemetrySnapshot {
        Objects.requireNonNull(source);
        Objects.requireNonNull(node);
        Objects.requireNonNull(edition);
        Objects.requireNonNull(observedAt);
        Objects.requireNonNull(status);
        rows = rows.stream().map(row -> new JmapInvocation("telemetry",row,"row").arguments()).toList();
    }

    /**
     * Returns the Stalwart JMAP or HTTP source and associated permission requirements for this Stalwart 1.2.1 telemetry observation.
     * @return the Stalwart JMAP or HTTP source and associated permission requirements
     */
    public Source source() { return source; }

    /**
     * Returns the configured measurement node or load-balancer label for this Stalwart 1.2.1 telemetry observation.
     * @return the configured measurement node or load-balancer label
     */
    public String node() { return node; }

    /**
     * Returns the edition reported by Stalwart GET /api/account for this Stalwart 1.2.1 telemetry observation.
     * @return the edition reported by Stalwart GET /api/account
     */
    public String edition() { return edition; }

    /**
     * Returns local receipt time, distinct from timestamps in individual rows for this Stalwart 1.2.1 telemetry observation.
     * @return local receipt time, distinct from timestamps in individual rows
     */
    public java.time.Instant observedAt() { return observedAt; }

    /**
     * Returns the classified source outcome for this Stalwart 1.2.1 telemetry observation.
     * @return the classified source outcome
     */
    public Status status() { return status; }

    /**
     * Returns immutable source-specific wire or exposition fields in observation order for this Stalwart 1.2.1 telemetry observation.
     * @return immutable source-specific wire or exposition fields in observation order
     */
    public java.util.List<java.util.Map<String, Object>> rows() { return rows; }

    /** Java classifications of Stalwart 1.2.1 source availability. */
    public enum Status {
        /** The source supplied observations. */
        AVAILABLE,
        /** An accessible source returned an empty query or scrape. */
        EMPTY,
        /** The account or credential lacks access. */
        FORBIDDEN,
        /** The selected edition or account does not support this source. */
        UNSUPPORTED,
        /** The source explicitly reports a missing tracer or export endpoint. */
        NOT_CONFIGURED,
        /** Available evidence does not establish source availability. */
        UNKNOWN,
        /** An observation was interrupted, results changed during retrieval or records disappeared. */
        GAP
    }
    /** Telemetry contracts of Stalwart 1.2.1; source names are wire object types or HTTP paths. */
    public enum Source {
        /** Stalwart 1.2.1 x:Log; sysLogQuery, sysLogGet. */
        LOG("x:Log", List.of("sysLogQuery", "sysLogGet"), false),
        /** Stalwart 1.2.1 Enterprise x:Trace; sysTraceQuery, sysTraceGet. */
        TRACE("x:Trace", List.of("sysTraceQuery", "sysTraceGet"), true),
        /** Stalwart 1.2.1 Enterprise x:Metric; sysMetricQuery, sysMetricGet. */
        METRIC("x:Metric", List.of("sysMetricQuery", "sysMetricGet"), true),
        /** Stalwart 1.2.1 /metrics/prometheus; separately configured scrape credential. */
        PROMETHEUS("/metrics/prometheus", List.of(), false),
        /** Stalwart 1.2.1 Enterprise /api/live/tracing; liveTracing. */
        LIVE_TRACE("/api/live/tracing", List.of("liveTracing"), true),
        /** Stalwart 1.2.1 Enterprise /api/live/metrics; liveMetrics. */
        LIVE_METRICS("/api/live/metrics", List.of("liveMetrics"), true);

        private final String wire;
        private final List<String> permissions;
        private final boolean enterprise;

        Source(String wire, List<String> permissions, boolean enterprise) {
            this.wire = wire;
            this.permissions = permissions;
            this.enterprise = enterprise;
        }

        /**
         * Returns the Stalwart 1.2.1 registry type or HTTP endpoint for this source.
         * @return exact wire name or path
         */
        public String wire() { return wire; }

        /**
         * Reports the permissions inspected via Stalwart 1.2.1 GET /api/account.
         * @return required effective permissions, empty for separate Prometheus authentication
         */
        public List<String> permissions() { return permissions; }

        /**
         * Identifies sources gated by the Stalwart 1.2.1 Enterprise edition.
         * @return whether an Enterprise endpoint or registry implementation is required
         */
        public boolean enterprise() { return enterprise; }
    }
}
