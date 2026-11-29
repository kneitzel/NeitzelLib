package de.neitzel.net.jmap;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/** Wire limits from the Session's Core capability (RFC 8620 §2). */
record RequestLimits(long calls, long bytes) {
    static RequestLimits from(JmapSession session) {
        var core = session.capabilities().get(JmapSession.CORE);
        return new RequestLimits(limit(core, "maxCallsInRequest"), limit(core, "maxSizeRequest"));
    }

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

    String exceeded(JmapRequest request) {
        if (request.methodCalls().size() > calls) return "maxCallsInRequest";
        if (bytes != Long.MAX_VALUE && request.json().getBytes(StandardCharsets.UTF_8).length > bytes) {
            return "maxSizeRequest";
        }
        return null;
    }
}
