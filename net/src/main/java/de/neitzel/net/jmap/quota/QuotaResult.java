package de.neitzel.net.jmap.quota;

import de.neitzel.net.jmap.core.JmapReadResult;

import java.util.*;

/** Standard JMAP Quota/get response including per-ID misses and method errors (RFC 9425 §4.2). */
public final class QuotaResult {
    private final JmapReadResult outcome;
    private final Map<String, Quota> quotas;

    QuotaResult(JmapReadResult outcome) {
        this.outcome = outcome;
        var values = new LinkedHashMap<String, Quota>();
        outcome.objects().forEach((id, row) -> values.put(id, Quota.from(row)));
        quotas = Collections.unmodifiableMap(values);
    }

    /**
     * Returns typed Standard Quota/get list members (RFC 9425 §4.1).
     * @return immutable map keyed by wire id in response/request order
     */
    public Map<String, Quota> quotas() {
        return quotas;
    }

    /**
     * Identifies the observed Standard Quota collection state (RFC 8620 §5.1).
     * @return opaque wire state or null if no page was accepted
     */
    public String state() {
        return outcome.state();
    }

    /**
     * Exposes the Standard JMAP Get result, including status, notFound IDs and original method error.
     * @return immutable wire outcome, including unknown quota properties (RFC 9425 §4.2)
     */
    public JmapReadResult outcome() {
        return outcome;
    }
}
