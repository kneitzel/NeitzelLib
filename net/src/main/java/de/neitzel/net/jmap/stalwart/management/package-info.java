/**
 * Stalwart JMAP management views and schema-qualified registry writes for {@code urn:stalwart:jmap}.
 * The projected fields, writable properties and effective permissions follow the
 * <a href="https://github.com/stalwartlabs/stalwart/tree/v1.2.1/resources/schema">Stalwart 1.2.1 registry</a>.
 * Standard JMAP Core supplies the query, get and set envelopes. {@link de.neitzel.net.jmap.stalwart.management.RegistryWriter} reports object-level outcomes. Each operation retains its own
 * status so denial of an optional source does not invalidate successful sibling reads.
 */
package de.neitzel.net.jmap.stalwart.management;
