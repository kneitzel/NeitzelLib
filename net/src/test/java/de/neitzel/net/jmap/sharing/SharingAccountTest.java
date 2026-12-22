package de.neitzel.net.jmap.sharing;

import static org.junit.jupiter.api.Assertions.*;

import de.neitzel.net.jmap.core.*;
import de.neitzel.net.jmap.fixture.StandardServer;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.*;

/** Checks principal discovery and change tracking for sharing notifications. */
class SharingAccountTest {
    /** Creates an isolated test instance for JUnit. */
    SharingAccountTest() {}

    /** Capability URI advertised by this fixture. */
    static final String CAP = "urn:ietf:params:jmap:principals";

    /**
     * Checks individual and group projections while preserving missing IDs and permission denials.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Test
    void resolvesIndividualsAndGroupsWithOriginalNotFoundAndForbidden() throws Exception {
        try (var wire = new StandardServer(Map.of(CAP, Map.of("currentUserPrincipalId", "p1")))) {
            var api = new SharingAccount(wire.client, wire.session, "a");
            assertEquals("p1", api.currentUserPrincipalId());
            assertThrows(
                    IllegalArgumentException.class,
                    () -> new SharingAccount(wire.client, wire.session, "b"));
            wire.reply =
                    (name, args) ->
                            switch (name) {
                                case "Principal/get" ->
                                        Map.of(
                                                "accountId",
                                                "a",
                                                "state",
                                                "p",
                                                "list",
                                                List.of(
                                                        Map.of(
                                                                "id",
                                                                "p1",
                                                                "type",
                                                                "individual",
                                                                "name",
                                                                "Person",
                                                                "capabilities",
                                                                Map.of(),
                                                                "x-addition",
                                                                "kept"),
                                                        Map.of(
                                                                "id",
                                                                "p2",
                                                                "type",
                                                                "group",
                                                                "name",
                                                                "Group",
                                                                "capabilities",
                                                                Map.of())),
                                                "notFound",
                                                List.of("hidden"));
                                case "Principal/query" ->
                                        Map.of(
                                                "accountId",
                                                "a",
                                                "position",
                                                0,
                                                "total",
                                                1,
                                                "ids",
                                                List.of("p2"),
                                                "queryState",
                                                "q");
                                default -> Map.of("type", "forbidden");
                            };
            var found = api.principals(List.of("p1", "p2", "hidden")).join();
            assertEquals("individual", found.records().get("p1").type());
            assertEquals("group", found.records().get("p2").type());
            assertEquals("kept", found.records().get("p1").fields().get("x-addition"));
            assertEquals(List.of("hidden"), found.outcome().notFound());
            assertEquals(
                    List.of("p2"),
                    api.queryPrincipals(new JmapQuery(10).filter(Map.of("type", "group")))
                            .result()
                            .toCompletableFuture()
                            .join()
                            .ids());
            assertEquals(
                    "forbidden",
                    api.notifications(List.of("n1"))
                            .join()
                            .outcome()
                            .methodError()
                            .arguments()
                            .get("type"));
        }
    }

    /**
     * Checks notification resynchronization and retention of unknown rights and extension fields.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Tag("NETWORK-10")
    @Test
    void reloadsShareNotificationChangesAndPreservesUnknownRightsAndWireProperties()
            throws Exception {
        try (var wire = new StandardServer(Map.of(CAP, Map.of("currentUserPrincipalId", "p1")))) {
            var api = new SharingAccount(wire.client, wire.session, "a");
            wire.reply =
                    (name, args) ->
                            switch (name) {
                                case "ShareNotification/query" ->
                                        Map.of(
                                                "accountId",
                                                "a",
                                                "queryState",
                                                "q",
                                                "position",
                                                0,
                                                "total",
                                                0,
                                                "ids",
                                                List.of());
                                case "ShareNotification/changes" ->
                                        Map.of(
                                                "accountId",
                                                "a",
                                                "oldState",
                                                "initial",
                                                "newState",
                                                "next",
                                                "hasMoreChanges",
                                                false,
                                                "created",
                                                List.of("n1"),
                                                "updated",
                                                List.of(),
                                                "destroyed",
                                                List.of());
                                default ->
                                        args.getAsJsonArray("ids").isEmpty()
                                                ? Map.of(
                                                        "accountId",
                                                        "a",
                                                        "list",
                                                        List.of(),
                                                        "notFound",
                                                        List.of(),
                                                        "state",
                                                        "initial")
                                                : Map.of(
                                                        "accountId",
                                                        "a",
                                                        "state",
                                                        "next",
                                                        "notFound",
                                                        List.of(),
                                                        "list",
                                                        List.of(
                                                                Map.of(
                                                                        "id",
                                                                        "n1",
                                                                        "created",
                                                                        "2026-11-29T10:00:00Z",
                                                                        "changedBy",
                                                                        Map.of("name", "Alice"),
                                                                        "objectType",
                                                                        "Calendar",
                                                                        "objectAccountId",
                                                                        "remote",
                                                                        "objectId",
                                                                        "cal",
                                                                        "name",
                                                                        "Shared",
                                                                        "newRights",
                                                                        Map.of(
                                                                                "mayRead", true,
                                                                                "future", false),
                                                                        "x-future",
                                                                        List.of("extension"))));
                            };
            var sync = api.notificationChanges();
            var initial = sync.objects(null, ignored -> {}).join();
            var next = sync.objects(initial, ignored -> {}).join();
            assertEquals(List.of("n1"), next.updated());
            var note = api.notifications(next.updated()).join().records().get("n1");
            assertEquals("remote", note.objectAccountId());
            assertEquals("cal", note.objectId());
            assertEquals(Map.of("mayRead", true, "future", false), note.newRights());
            assertNull(note.oldRights());
            assertEquals(List.of("extension"), note.fields().get("x-future"));
        }
    }
}
