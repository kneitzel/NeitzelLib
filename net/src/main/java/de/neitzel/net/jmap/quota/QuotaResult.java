package de.neitzel.net.jmap.quota;

import de.neitzel.net.jmap.core.JmapReadResult;

import java.util.*;
import lombok.Getter;
import lombok.experimental.Accessors;

/** Standard JMAP Quota/get response including per-ID misses and method errors (RFC 9425 §4.2). */
@Accessors(fluent = true)
public final class QuotaResult {
    /**
     * Exposes the Standard JMAP Get result, including status, notFound IDs and original method error.
     * @return immutable wire outcome, including unknown quota properties (RFC 9425 §4.2)
     */
    @Getter
    private final JmapReadResult outcome;
    /**
     * Returns typed Standard Quota/get list members (RFC 9425 §4.1).
     * @return immutable map keyed by wire id in response/request order
     */
    @Getter
    private final Map<String, Quota> quotas;

    /**
     * Decodes the confirmed quota rows while retaining the original Get outcome.
     * @param outcome confirmed records and completion status of the underlying read
     */
    QuotaResult(JmapReadResult outcome) {
        this.outcome = outcome;
        var values = new LinkedHashMap<String, Quota>();
        outcome.objects().forEach((id, row) -> values.put(id, Quota.from(row)));
        quotas = Collections.unmodifiableMap(values);
    }

    /**
     * Identifies the observed Standard Quota collection state (RFC 8620 §5.1).
     * @return opaque wire state or null if no page was accepted
     */
    public String state() {
        return outcome.state();
    }
}
