/**
 * Standard JMAP client and Session resource according to
 * <a href="https://www.rfc-editor.org/rfc/rfc8620.html">RFC 8620</a>.
 * The baseline capability is {@code urn:ietf:params:jmap:core}. Endpoint templates,
 * account IDs, capability parameters and state tokens come from the authenticated
 * Session. The client does not depend on a vendor, edition or administration role.
 * Transport settings and Java exceptions are local Java abstractions.
 */
package de.neitzel.net.jmap;
