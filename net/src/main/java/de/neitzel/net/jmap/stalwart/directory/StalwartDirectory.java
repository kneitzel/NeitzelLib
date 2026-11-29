package de.neitzel.net.jmap.stalwart.directory;

import de.neitzel.net.jmap.JmapClient;
import de.neitzel.net.jmap.JmapSession;
import de.neitzel.net.jmap.core.JmapReader;
import de.neitzel.net.stalwart.http.StalwartAccessDecision;
import de.neitzel.net.stalwart.http.StalwartSchema;
import java.util.Objects;
import lombok.Getter;
import lombok.experimental.Accessors;

/**
 * Stalwart JMAP registry reads for {@code urn:stalwart:jmap}, qualified on
 * Stalwart 1.2.1. A collection is bound to the supplied management account and
 * issues its own query and projected Get. The server enforces effective rights.
 * Embedded {@code x:EmailAlias} objects are read through their owners.
 * @see <a href="https://github.com/stalwartlabs/stalwart/blob/v1.2.1/resources/schema/schema.json.gz">Stalwart 1.2.1 registry definitions</a>
 */
@Accessors(fluent = true)
public final class StalwartDirectory {
    /**
     * Selects Stalwart JMAP 1.2.1 {@code x:Domain/query} and {@code x:Domain/get}, capability
     * {@code urn:stalwart:jmap}, requiring {@code sysDomainQuery} and {@code sysDomainGet} respectively.
     * @return domains with activation and DNS name aliases
     */
    @Getter
    private final DirectoryCollection<DirectoryDomain> domains;
    /** Reader for server-generated domain zone projections. */
    private final DirectoryCollection<DomainZone> zones;
    /**
     * Selects Stalwart JMAP 1.2.1 {@code x:Account/query} and {@code x:Account/get}, capability
     * {@code urn:stalwart:jmap}, requiring {@code sysAccountQuery} and {@code sysAccountGet} respectively.
     * @return users, groups, resources and unknown variants with their embedded address aliases
     */
    @Getter
    private final DirectoryCollection<DirectoryAccount> accounts;
    /** Account-bound mailing-list collection.
     * -- GETTER --
     * Selects Stalwart JMAP 1.2.1 {@code x:MailingList/query} and {@code x:MailingList/get}, capability
     * {@code urn:stalwart:jmap}, requiring {@code sysMailingListQuery} and {@code sysMailingListGet} respectively.
     * @return mailing lists with literal recipients and embedded address aliases
     */
    @Getter
    private final DirectoryCollection<MailingList> mailingLists;
    /** Account-bound DKIM signature collection.
     * -- GETTER --
     * Selects Stalwart JMAP 1.2.1 {@code x:DkimSignature/query} and {@code x:DkimSignature/get}, capability
     * {@code urn:stalwart:jmap}, requiring {@code sysDkimSignatureQuery} and {@code sysDkimSignatureGet} respectively.
     * @return DKIM selectors, algorithm discriminators, rotation stage and event times
     */
    @Getter
    private final DirectoryCollection<DkimSignature> dkimSignatures;

    /**
     * Uses the built-in safe Stalwart JMAP 1.2.1 field projection under {@code urn:stalwart:jmap}.
     * @param client authenticated transport kept open throughout the reads
     * @param session authenticated JMAP Session
     * @param accountId management account advertising the Stalwart capability
     * @throws NullPointerException for a null argument
     * @throws IllegalArgumentException when the selected account or capability is unavailable
     */
    public StalwartDirectory(JmapClient client, JmapSession session, String accountId) {
        this(client, session, accountId, new RegistryProjection(null));
    }

    /**
     * Intersects the 1.2.1 Stalwart JMAP read allowlist with the verified Stalwart HTTP
     * {@code GET /api/schema} document. Recognizes historical {@code x:Domain.isEnabled} and
     * {@code x:EmailAlias.enabled} in schema 0.16.27. Unknown activation fields yield null.
     * @param client authenticated transport kept open throughout the reads
     * @param session authenticated JMAP Session
     * @param accountId management account advertising {@code urn:stalwart:jmap}
     * @param schema digest-verified schema returned by the same server
     * @throws NullPointerException for a null argument
     * @throws IllegalArgumentException for missing registry definitions or an unavailable account or capability
     * @see <a href="https://github.com/stalwartlabs/stalwart/blob/v0.16.27/resources/schema/schema.json.gz">Stalwart 0.16.27 schema</a>
     */
    public StalwartDirectory(JmapClient client, JmapSession session, String accountId, StalwartSchema schema) {
        this(client, session, accountId, new RegistryProjection(Objects.requireNonNull(schema).json()));
    }

    /**
     * Creates account-bound directory readers with schema-qualified projections.
     * @param client JMAP transport for the selected session
     * @param session discovered endpoints, accounts and capabilities
     * @param accountId session-local identifier of the selected account
     * @param fields schema-qualified field selector
     */
    StalwartDirectory(JmapClient client, JmapSession session, String accountId, RegistryProjection fields) {
        String domainFlag = fields.activation("x:Domain", "isEnabled");
        String aliasFlag = fields.activation("x:EmailAlias", "enabled");
        String cap = StalwartAccessDecision.CAPABILITY;
        zones = new DirectoryCollection<>(new JmapReader(client, session, accountId, cap, "x:Domain"),
                fields.properties("x:Domain", "id", "name", "dnsZoneFile"), DirectoryFields::zone);
        domains = new DirectoryCollection<>(new JmapReader(client, session, accountId, cap, "x:Domain"),
                fields.properties("x:Domain", "id", "name", domainFlag, "aliases", "description", "createdAt"),
                row -> DirectoryFields.domain(row, domainFlag));
        accounts = new DirectoryCollection<>(new JmapReader(client, session, accountId, cap, "x:Account"),
                fields.properties("x:Account", "id", "@type", "name", "emailAddress", "domainId", "description",
                        "createdAt", "memberGroupIds", "aliases", "kind", "delegateIds"), row -> DirectoryFields.account(row, aliasFlag));
        mailingLists = new DirectoryCollection<>(new JmapReader(client, session, accountId, cap, "x:MailingList"),
                fields.properties("x:MailingList", "id", "name", "emailAddress", "domainId", "description",
                        "recipients", "aliases"), row -> DirectoryFields.list(row, aliasFlag));
        dkimSignatures = new DirectoryCollection<>(new JmapReader(client, session, accountId, cap, "x:DkimSignature"),
                fields.properties("x:DkimSignature", "id", "@type", "domainId", "selector", "stage", "createdAt",
                        "nextTransitionAt"), DirectoryFields::dkim);
    }

    /**
     * Gets the generated DNS publication proposal for one Stalwart 1.2.1 domain using
     * {@code x:Domain/get} with {@code urn:stalwart:jmap} and {@code sysDomainGet}.
     * Normal directory enumeration does not request the generated zone.
     * @param id selected domain registry ID
     * @return cancellable projected read with object, missing IDs and method status
     * @throws NullPointerException if the ID is null
     * @throws IllegalArgumentException for an invalid Session limit
     * @see DomainZone
     */
    public DirectoryRead<DomainZone> domainZone(String id) {
        return zones.get(java.util.List.of(id));
    }
}
