package de.neitzel.net.jmap.stalwart.directory;

import java.time.Instant;
import java.util.Objects;

/**
 * Stalwart JMAP 1.2.1 {@code x:DkimSignature} under {@code urn:stalwart:jmap}, requiring {@code sysDkimSignatureGet}. Models a signing key projected to public operational metadata.
 * Absent scalar fields remain null. Collection fields are immutable.
 * @param id wire {@code id}, signature object ID
 * @param algorithm wire {@code @type}, algorithm discriminator, including unknown variants
 * @param domain wire {@code domainId}, signing domain reference
 * @param selector wire {@code selector}, DNS selector for this signing key
 * @param stage wire {@code stage}, wire rotation stage such as active or retiring
 * @param createdAt wire {@code createdAt}, creation time
 * @param nextTransitionAt wire {@code nextTransitionAt}, next scheduled stage transition
 * @see <a href="https://github.com/stalwartlabs/stalwart/blob/v1.2.1/resources/schema/schema.json.gz">Stalwart 1.2.1 registry schema</a>
 */
public record DkimSignature(
        String id,
        String algorithm,
        DirectoryReference domain,
        String selector,
        String stage,
        Instant createdAt,
        Instant nextTransitionAt) {
    /**
     * Constructs an immutable read projection of {@code x:DkimSignature}.
     * @param id signature object ID
     * @param algorithm algorithm discriminator, including unknown variants
     * @param domain signing domain reference
     * @param selector DNS selector for this signing key
     * @param stage wire rotation stage such as active or retiring
     * @param createdAt creation time
     * @param nextTransitionAt next scheduled stage transition
     * @throws NullPointerException if an identity, collection, collection key or collection value is null
     */
    public DkimSignature {
        Objects.requireNonNull(id);
    }

    /**
     * Reads wire {@code id} of Stalwart JMAP 1.2.1 {@code x:DkimSignature} under {@code urn:stalwart:jmap}, requiring {@code sysDkimSignatureGet}.
     * @return signature object ID
     */
    public String id() { return id; }

    /**
     * Reads wire {@code @type} of Stalwart JMAP 1.2.1 {@code x:DkimSignature} under {@code urn:stalwart:jmap}, requiring {@code sysDkimSignatureGet}.
     * @return algorithm discriminator, including unknown variants
     */
    public String algorithm() { return algorithm; }

    /**
     * Reads wire {@code domainId} of Stalwart JMAP 1.2.1 {@code x:DkimSignature} under {@code urn:stalwart:jmap}, requiring {@code sysDkimSignatureGet}.
     * @return signing domain reference
     */
    public DirectoryReference domain() { return domain; }

    /**
     * Reads wire {@code selector} of Stalwart JMAP 1.2.1 {@code x:DkimSignature} under {@code urn:stalwart:jmap}, requiring {@code sysDkimSignatureGet}.
     * @return DNS selector for this signing key
     */
    public String selector() { return selector; }

    /**
     * Reads wire {@code stage} of Stalwart JMAP 1.2.1 {@code x:DkimSignature} under {@code urn:stalwart:jmap}, requiring {@code sysDkimSignatureGet}.
     * @return wire rotation stage such as active or retiring
     */
    public String stage() { return stage; }

    /**
     * Reads wire {@code createdAt} of Stalwart JMAP 1.2.1 {@code x:DkimSignature} under {@code urn:stalwart:jmap}, requiring {@code sysDkimSignatureGet}.
     * @return creation time
     */
    public Instant createdAt() { return createdAt; }

    /**
     * Reads wire {@code nextTransitionAt} of Stalwart JMAP 1.2.1 {@code x:DkimSignature} under {@code urn:stalwart:jmap}, requiring {@code sysDkimSignatureGet}.
     * @return next scheduled stage transition
     */
    public Instant nextTransitionAt() { return nextTransitionAt; }

    /**
     * Formats a Java diagnostic using the registry identity.
     * @return type and object identity without directory fields
     */
    @Override
    public String toString() { return "DkimSignature[" + id + "]"; }
}
