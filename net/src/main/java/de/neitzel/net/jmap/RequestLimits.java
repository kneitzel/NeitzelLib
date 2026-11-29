package de.neitzel.net.jmap;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Wire limits from the Session's Core capability (RFC 8620 §2).
 * @param calls maximum number of method calls in one request
 * @param bytes maximum serialized UTF-8 request size
 */
record RequestLimits(long calls, long bytes) {
    /**
     * Reads the Core limits that constrain one request envelope.
     * @param session discovered endpoints, accounts and capabilities
     * @return effective call-count and byte limits
     */
    static RequestLimits from(JmapSession session) {
        var core = session.capabilities().get(JmapSession.CORE);
        return new RequestLimits(limit(core, "maxCallsInRequest"), limit(core, "maxSizeRequest"));
    }

    /**
     * Checks an advertised integer limit.
     * @param core advertised Core capability arguments
     * @param name name of the advertised Core limit
     * @return configured value or the unbounded sentinel for an omitted limit
     * @throws IllegalArgumentException if the limit is present but is not a positive exact integer
     */
    private static long limit(Map<String, Object> core, String name) {
        Object value = core.get(name);
        if (value == null) return Long.MAX_VALUE;
        if (value instanceof BigDecimal number) {
            try {
                long limit = number.longValueExact();
                if (limit > 0) return limit;
            } catch (ArithmeticException invalid) {
                throw new IllegalArgumentException("Invalid Session limit: " + name);
            }
        }
        throw new IllegalArgumentException("Invalid Session limit: " + name);
    }

    /**
     * Checks the number of calls and serialized UTF-8 length.
     * @param request prepared request
     * @return name of the exceeded limit, or null when the request fits
     */
    String exceeded(JmapRequest request) {
        if (request.methodCalls().size() > calls) return "maxCallsInRequest";
        if (bytes != Long.MAX_VALUE && request.json().getBytes(StandardCharsets.UTF_8).length > bytes) {
            return "maxSizeRequest";
        }
        return null;
    }
}
