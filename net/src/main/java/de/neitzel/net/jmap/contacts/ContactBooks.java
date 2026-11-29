package de.neitzel.net.jmap.contacts;

import de.neitzel.net.jmap.*;
import de.neitzel.net.jmap.core.*;

import java.util.*;
import java.util.concurrent.CompletableFuture;

/** Account-scoped Standard JMAP Contacts client for AddressBook and ContactCard (RFC 9610). */
public final class ContactBooks {
    /** Standard JMAP Contacts capability URI (RFC 9610 §1.4.1). */
    public static final String CAPABILITY = "urn:ietf:params:jmap:contacts";

    /** JMAP transport used for this account binding. */
    private final JmapClient client;
    /** Advertised endpoints, accounts and capabilities for the active binding. */
    private final JmapSession session;
    /** Selected account identifier in the discovered session. */
    private final String accountId;
    /** Reader bound to the AddressBook collection. */
    private final JmapReader books;
    /** Reader bound to the ContactCard collection. */
    private final JmapReader cards;

    /** Binds all operations to one authenticated contacts account.
     * @param client connected transport
     * @param session discovered JMAP Session (RFC 8620 §2)
     * @param accountId explicit wire accountId
     * @throws IllegalArgumentException if the required account or capability is missing */
    public ContactBooks(JmapClient client, JmapSession session, String accountId) {
        if (!session.capabilities().containsKey(CAPABILITY))
            throw new IllegalArgumentException("Contacts unavailable");
        books = new JmapReader(client, session, accountId, CAPABILITY, "AddressBook");
        cards = new JmapReader(client, session, accountId, CAPABILITY, "ContactCard");
        this.client = client;
        this.session = session;
        this.accountId = accountId;
    }

    /** Reads AddressBook/get and per-book myRights (RFC 9610 §2.1).
     * @param ids wire IDs or null for all visible books
     * @return typed address books, notFound and method outcome */
    public CompletableFuture<JmapRecords<AddressBook>> addressBooks(List<String> ids) {
        return JmapRecords.project(
                ids == null ? books.getAll(null) : books.get(ids, null),
                row -> new AddressBook(this, row));
    }

    /** Reads full JSContact cards with ContactCard/get (RFC 9610 §3.1).
     * @param ids account-local card IDs
     * @return immutable cards and notFound or method error */
    public CompletableFuture<JmapRecords<ContactCard>> cards(List<String> ids) {
        return JmapRecords.project(cards.get(ids, null), row -> new ContactCard(this, row));
    }

    /** Searches the selected address book with ContactCard/query (RFC 9610 §3.3).
     * @param book address book returned by this account
     * @return cancellable scan of matching card IDs
     * @throws IllegalStateException when myRights.mayRead is absent
     * @throws IllegalArgumentException for a book from another binding
     */
    public JmapRead cardsIn(AddressBook book) {
        require(book, "mayRead");
        return cards.query(new JmapQuery(128).filter(Map.of("inAddressBook", book.id())));
    }

    /** Creates a Standard AddressBook after checking account-level mayCreateAddressBook (RFC 9610 §§1.4.1, 2.3).
     * @param name wire display name
     * @return object-level set result for creation ID new
     * @throws IllegalStateException if the account disallows creation
     * @throws IllegalArgumentException when the selected account is read-only
     */
    public CompletableFuture<JmapSetResult> createBook(String name) {
        if (!Boolean.TRUE.equals(
                session.accounts()
                        .get(accountId)
                        .capabilities()
                        .get(CAPABILITY)
                        .get("mayCreateAddressBook")))
            throw new IllegalStateException("AddressBook creation is disabled");
        return set(
                "AddressBook",
                new JmapSet(Map.of("new", Map.of("name", name)), Map.of(), List.of(), null));
    }

    /** Patches only AddressBook.name (RFC 9610 §2.3). The server decides whether this metadata edit is allowed.
     * @param book address book obtained from this account
     * @param name new display name
     * @param state optional ifInState concurrency guard
     * @return object-level Set result
     * @throws IllegalArgumentException when the book belongs to another binding or the account is read-only
     */
    public CompletableFuture<JmapSetResult> renameBook(
            AddressBook book, String name, String state) {
        sameAccount(book);
        return set(
                "AddressBook",
                new JmapSet(Map.of(), Map.of(book.id(), Map.of("name", name)), List.of(), state));
    }

    /** Destroys an empty address book using AddressBook/set (RFC 9610 §2.3).
     * @param book selected address book with myRights.mayDelete
     * @param state optional ifInState concurrency guard
     * @return object-level Set result; addressBookHasContents is preserved
     * @throws IllegalArgumentException when the book belongs to another binding or the account is read-only
     * @throws IllegalStateException when the selected book lacks mayDelete
     */
    public CompletableFuture<JmapSetResult> deleteEmptyBook(AddressBook book, String state) {
        require(book, "mayDelete");
        return set("AddressBook", new JmapSet(Map.of(), Map.of(), List.of(book.id()), state));
    }

    /** Creates a Standard ContactCard in one explicitly selected writable book (RFC 9610 §3.5).
     * @param book destination with myRights.mayWrite
     * @param fields JSContact fields including uid, without id or addressBookIds
     * @return object-level Set result for creation ID new
     * @throws IllegalArgumentException for a foreign book, read-only account or a supplied id/addressBookIds field
     * @throws IllegalStateException when the selected book lacks mayWrite
     */
    public CompletableFuture<JmapSetResult> createCard(AddressBook book, Map<String, ?> fields) {
        require(book, "mayWrite");
        var create = new LinkedHashMap<String, Object>(fields);
        if (create.containsKey("id") || create.containsKey("addressBookIds"))
            throw new IllegalArgumentException("Card ID and destination are assigned separately");
        create.put("addressBookIds", Map.of(book.id(), true));
        return set("ContactCard", new JmapSet(Map.of("new", create), Map.of(), List.of(), null));
    }

    /** Changes one existing JSContact EmailAddress.address with an escaped JMAP patch path (RFC 9610 §3.5, RFC 8620 §5.3).
     * @param book writable address book containing the card
     * @param card card fetched in this account
     * @param propertyId stable JSContact email property ID
     * @param address replacement address
     * @param state optional ContactCard collection state for ifInState
     * @return object-level Set result with any server rejection preserved
     * @throws IllegalArgumentException for an unrelated handle, membership or unknown property ID
     * @throws IllegalStateException when the selected book lacks mayWrite */
    public CompletableFuture<JmapSetResult> updateEmail(
            AddressBook book, ContactCard card, String propertyId, String address, String state) {
        writable(book, card);
        if (!card.emails().containsKey(propertyId))
            throw new IllegalArgumentException("Unknown email property ID");
        var patch = Map.of(JmapSet.path("emails", propertyId, "address"), address);
        return set(
                "ContactCard", new JmapSet(Map.of(), Map.of(card.id(), patch), List.of(), state));
    }

    /** Deletes the complete ContactCard, including its memberships in other books, via ContactCard/set (RFC 9610 §3.5).
     * @param book writable selected address book containing the card
     * @param card card returned by this account
     * @param state optional ifInState guard
     * @return object-level destroyed or notDestroyed result
     * @throws IllegalArgumentException for a foreign book/card, missing membership or a read-only account
     * @throws IllegalStateException when the selected book lacks mayWrite
     */
    public CompletableFuture<JmapSetResult> deleteCard(
            AddressBook book, ContactCard card, String state) {
        writable(book, card);
        return set("ContactCard", new JmapSet(Map.of(), Map.of(), List.of(card.id()), state));
    }

    /**
     * Requires write rights and verifies that the card belongs to this account and book.
     * @param book address book selected for the operation
     * @param card contact card selected for the operation
     * @throws IllegalArgumentException if the card belongs to a different binding or book
     * @throws IllegalStateException if the book does not grant write permission
     */
    private void writable(AddressBook book, ContactCard card) {
        require(book, "mayWrite");
        if (card.owner != this || !card.belongsTo(book.id()))
            throw new IllegalArgumentException("Card does not belong to this address book");
    }

    /**
     * Rejects an address book obtained through another account binding.
     * @param book address book selected for the operation
     * @throws IllegalArgumentException if the book belongs to a different account binding
     */
    private void sameAccount(AddressBook book) {
        if (book.owner != this)
            throw new IllegalArgumentException("Address book belongs to another binding");
    }

    /**
     * Checks that this account owns the book and its myRights grants the requested operation.
     * @param book address book selected for the operation
     * @param right permission key in the address book's myRights map
     * @throws IllegalStateException if the server did not grant the named right
     * @throws IllegalArgumentException if the book belongs to a different account binding
     */
    private void require(AddressBook book, String right) {
        sameAccount(book);
        if (!book.allows(right))
            throw new IllegalStateException("AddressBook does not grant " + right);
    }

    /**
     * Applies one Contacts write in the selected account.
     * @param type Contacts data type to modify
     * @param operation validated write to apply
     * @return future carrying its per-object outcomes
     */
    private CompletableFuture<JmapSetResult> set(String type, JmapSet operation) {
        return operation.apply(client, session, accountId, CAPABILITY, type);
    }
}
