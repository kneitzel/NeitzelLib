package de.neitzel.lib.nativecheck.quarkus;

import io.quarkus.vertx.web.Route;
import io.vertx.ext.web.RoutingContext;

/** Registers a Vert.x route independent from the REST resource. */
public class FixtureRoute {

    /** Creates the route bean. */
    public FixtureRoute() {
    }

    /**
     * Returns the request marker so the caller can verify that the route filter continued the chain.
     * @param context the current Vert.x request and response
     */
    @Route(path = "/fixture/route", methods = Route.HttpMethod.GET)
    void route(RoutingContext context) {
        context.response().end(context.request().getHeader("X-Probe"));
    }
}
