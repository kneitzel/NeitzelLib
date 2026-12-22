package de.neitzel.net.jmap.contacts;

import static org.junit.jupiter.api.Assertions.*;

import de.neitzel.net.jmap.fixture.StandardServer;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.*;

/** Checks standard Contacts reads and rights-scoped card changes. */
class ContactBooksTest {
    /** Creates an isolated test instance for JUnit. */
    ContactBooksTest() {}

    /**
     * Checks an address-book read and a single-address patch against the book's granted rights.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Tag("NETWORK-08")
    @Test
    void readsNamedBooksAndPatchesExactlyOneAddressWithScopedRights() throws Exception {
        String cap = "urn:ietf:params:jmap:contacts";
        try (var wire = new StandardServer(Map.of(cap, Map.of("mayCreateAddressBook", true)))) {
            var email = new LinkedHashMap<String, Object>();
            email.put("personal", Map.of("address", "p@example.test", "future", 9));
            email.put(
                    "work", Map.of("address", "w@example.test", "contexts", Map.of("work", true)));
            var card =
                    Map.of(
                            "id",
                            "c",
                            "uid",
                            "u",
                            "addressBookIds",
                            Map.of("rw", true, "ro", true),
                            "emails",
                            email,
                            "unknown",
                            "retain");
            wire.reply =
                    (name, args) ->
                            switch (name) {
                                case "AddressBook/get" ->
                                        Map.of(
                                                "accountId",
                                                "a",
                                                "state",
                                                "b",
                                                "notFound",
                                                List.of(),
                                                "list",
                                                List.of(
                                                        Map.of(
                                                                "id",
                                                                "rw",
                                                                "name",
                                                                "Personal",
                                                                "myRights",
                                                                Map.of(
                                                                        "mayRead",
                                                                        true,
                                                                        "mayWrite",
                                                                        true)),
                                                        Map.of(
                                                                "id",
                                                                "ro",
                                                                "name",
                                                                "Directory",
                                                                "myRights",
                                                                Map.of(
                                                                        "mayRead",
                                                                        true,
                                                                        "mayWrite",
                                                                        false))));
                                case "ContactCard/get" ->
                                        Map.of(
                                                "accountId",
                                                "a",
                                                "state",
                                                "s",
                                                "list",
                                                List.of(card),
                                                "notFound",
                                                List.of());
                                case "ContactCard/set" -> {
                                    var patch = args.getAsJsonObject("update").getAsJsonObject("c");
                                    assertEquals(Set.of("emails/work/address"), patch.keySet());
                                    email.put(
                                            "work",
                                            Map.of(
                                                    "address",
                                                    patch.get("emails/work/address").getAsString(),
                                                    "contexts",
                                                    Map.of("work", true)));
                                    yield Map.of(
                                            "accountId",
                                            "a",
                                            "newState",
                                            "s2",
                                            "updated",
                                            Collections.singletonMap("c", null));
                                }
                                default ->
                                        Map.of(
                                                "accountId",
                                                "a",
                                                "queryState",
                                                "q",
                                                "ids",
                                                List.of("c"),
                                                "position",
                                                0,
                                                "total",
                                                1);
                            };
            var books = new ContactBooks(wire.client, wire.session, "a");
            var addresses = books.addressBooks(null).join().records();
            assertEquals(Set.of("rw", "ro"), addresses.keySet());
            var personal = addresses.get("rw");
            assertEquals(
                    List.of("c"),
                    books.cardsIn(personal).result().toCompletableFuture().join().ids());
            var contact = books.cards(List.of("c")).join().records().get("c");
            assertEquals("p@example.test", contact.emails().get("personal").get("address"));
            int before = wire.requests.size();
            assertThrows(
                    IllegalStateException.class,
                    () ->
                            books.updateEmail(
                                    addresses.get("ro"), contact, "work", "no@example.test", "s"));
            assertEquals(before, wire.requests.size());
            assertTrue(
                    books.updateEmail(personal, contact, "work", "new@example.test", "s")
                            .join()
                            .updated()
                            .containsKey("c"));
            var after = books.cards(List.of("c")).join().records().get("c");
            assertEquals("retain", after.fields().get("unknown"));
            assertEquals("p@example.test", after.emails().get("personal").get("address"));
            assertEquals(Map.of("work", true), after.emails().get("work").get("contexts"));
            assertEquals("new@example.test", after.emails().get("work").get("address"));
            assertThrows(
                    IllegalArgumentException.class,
                    () -> new ContactBooks(wire.client, wire.session, "b"));
        }
    }
}
