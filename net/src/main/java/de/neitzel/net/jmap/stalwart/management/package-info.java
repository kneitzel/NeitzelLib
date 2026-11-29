/**
 * Read-only Stalwart JMAP management views for {@code urn:stalwart:jmap}.
 * The projected fields and read permissions follow the
 * <a href="https://github.com/stalwartlabs/stalwart/tree/v1.2.1/resources/schema">Stalwart 1.2.1 registry</a>.
 * Standard JMAP Core supplies the query and get envelopes. Each operation retains its own
 * status so denial of an optional source does not invalidate successful sibling reads.
 */
package de.neitzel.net.jmap.stalwart.management;
