package de.neitzel.lib.nativecheck.quarkus;

import de.neitzel.quarkus.util.LoggingRequestFilter;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;
import org.eclipse.microprofile.rest.client.annotation.ClientHeaderParam;
import org.eclipse.microprofile.rest.client.annotation.RegisterProvider;
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;
import org.eclipse.microprofile.rest.client.inject.RestClient;

/** Provides REST endpoints that call a controlled HTTP peer via two client registrations. */
@Path("/fixture")
public class FilterResource {

    /** Client with the library's filter registered explicitly. */
    @Inject
    @RestClient
    FilteredClient filtered;

    /** Client with no logging provider. */
    @Inject
    @RestClient
    PlainClient plain;

    /** Creates the REST resource. */
    public FilterResource() {
    }

    /**
     * Returns the inbound marker so the caller can verify that the filter forwarded the request.
     * @param marker the request-specific value
     * @return the request-specific value
     */
    @GET
    @Path("/inbound")
    public String inbound(@HeaderParam("X-Probe") String marker) {
        return marker;
    }

    /**
     * Calls the remote peer using the filtered client.
     * @param marker the value forwarded to the peer
     * @return the peer's response
     */
    @GET
    @Path("/filtered")
    public String filtered(@HeaderParam("X-Probe") String marker) {
        return filtered.call(marker, "outbound-query-" + marker);
    }

    /**
     * Calls the remote peer using the control client.
     * @param marker the value forwarded to the peer
     * @return the peer's response
     */
    @GET
    @Path("/plain")
    public String plain(@HeaderParam("X-Probe") String marker) {
        return plain.call(marker, "outbound-query-" + marker);
    }

    /** Remote endpoint using the explicitly registered request filter. */
    @RegisterRestClient(configKey = "filtered")
    @RegisterProvider(LoggingRequestFilter.class)
    @ClientHeaderParam(name = "X-Filtered-Probe", value = "outbound-private-fixture")
    @ClientHeaderParam(name = "Authorization", value = "Bearer outbound-auth-fixture")
    @ClientHeaderParam(name = "Cookie", value = "fixture=outbound-cookie-fixture")
    public interface FilteredClient {

        /**
         * Calls the filtered peer endpoint.
         * @param marker the value forwarded to the peer
         * @param query a fixture-only query value
         * @return the peer's response
         */
        @GET
        @Path("/filtered")
        String call(@HeaderParam("X-Probe") String marker, @QueryParam("probe") String query);
    }

    /** Control registration for the same peer without the request filter. */
    @RegisterRestClient(configKey = "plain")
    @ClientHeaderParam(name = "X-Plain-Probe", value = "outbound-private-fixture")
    @ClientHeaderParam(name = "Authorization", value = "Bearer outbound-auth-fixture")
    @ClientHeaderParam(name = "Cookie", value = "fixture=outbound-cookie-fixture")
    public interface PlainClient {

        /**
         * Calls the unfiltered peer endpoint.
         * @param marker the value forwarded to the peer
         * @param query a fixture-only query value
         * @return the peer's response
         */
        @GET
        @Path("/plain")
        String call(@HeaderParam("X-Probe") String marker, @QueryParam("probe") String query);
    }
}
