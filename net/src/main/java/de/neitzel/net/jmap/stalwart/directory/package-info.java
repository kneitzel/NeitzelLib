/**
 * Read projections of the Stalwart 1.2.1 directory registry, requiring account
 * capability {@code urn:stalwart:jmap}. Each top-level object supports its own
 * {@code query} and {@code get} methods and corresponding effective permissions.
 * The optional {@code x:Domain.dnsZoneFile} projection returns the generated public zone proposal.
 * An {@code x:EmailAlias} belongs to an account or mailing list. Domain name
 * aliases are a set of DNS names. See the
 * <a href="https://github.com/stalwartlabs/stalwart/blob/v1.2.1/resources/schema/schema.json.gz">Stalwart 1.2.1 schema</a>.
 */
package de.neitzel.net.jmap.stalwart.directory;
