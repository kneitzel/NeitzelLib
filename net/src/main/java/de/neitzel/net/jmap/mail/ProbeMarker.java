package de.neitzel.net.jmap.mail;

import java.util.UUID;

/**
 * Locally generated Message-ID and lookup subject for a synthetic message sent by either
 * SMTP or Standard JMAP Mail (RFC 5322 §3.6.4, RFC 8621 §4.1.3). Only a locally generated
 * marker can authorize a recipient lookup through the typed probe API.
 */
public final class ProbeMarker {
    private final String identifier;

    private ProbeMarker(){identifier=UUID.randomUUID().toString().replace("-", "")+"@jmap-probe.invalid";}

    /**
     * Creates a fresh synthetic delivery correlation for one send attempt.
     * @return unique marker shared by the sending and verifying transports
     */
    public static ProbeMarker create(){return new ProbeMarker();}

    /**
     * Reads the exact generated wire Email.messageId element (RFC 8621 §4.1.3).
     * @return RFC 5322 Message-ID without enclosing angle brackets
     */
    public String messageId(){return identifier;}

    /**
     * Returns the subject used only to narrow the Standard JMAP Email/query candidates.
     * @return generated subject suitable for the SMTP Subject header or wire Email.subject
     */
    public String subject(){return ProbeEmail.subjectFor(identifier);}
}
