package de.neitzel.net.imap;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Properties;
import javax.mail.MessagingException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

/** Checks protocol selection and session isolation through the public constructor. */
@Isolated
final class ImapSessionTest {

    /**
     * Connects two independent accounts with a fresh session and a snapshot of the JVM mail settings.
     *
     * @throws MessagingException if JavaMail cannot connect through the fixture
     */
    @Test
    void createsIndependentImapsSessions() throws MessagingException {
        var original = System.getProperties();
        var configured = (Properties) original.clone();
        configured.setProperty("mail.imaps.class", FixtureMailStore.class.getName());
        configured.setProperty("mail.imaps.port", "1234");
        configured.setProperty("mail.store.protocol", "unrelated");
        System.setProperties(configured);
        var expectedSystem = (Properties) configured.clone();
        try {
            var first = new ImapAccountMonitor(account("one", null));
            try {
                first.session.getProperties().setProperty("mail.imaps.port", "4321");
                var second = new ImapAccountMonitor(account("two", "ImApS"));
                try {
                    assertNotSame(first.session, second.session);
                    assertNotSame(first.session.getProperties(), second.session.getProperties());
                    assertInstanceOf(FixtureMailStore.class, first.store);
                    assertInstanceOf(FixtureMailStore.class, second.store);
                    assertEquals("imaps", first.store.getURLName().getProtocol());
                    assertEquals("imaps", second.store.getURLName().getProtocol());
                    assertEquals("one", first.store.getURLName().getHost());
                    assertEquals("two", second.store.getURLName().getHost());
                    assertEquals("imaps", first.session.getProperty("mail.store.protocol"));
                    assertEquals("imaps", second.session.getProperty("mail.store.protocol"));
                    assertEquals("4321", first.session.getProperty("mail.imaps.port"));
                    assertEquals("1234", second.session.getProperty("mail.imaps.port"));
                    assertEquals(expectedSystem, System.getProperties());
                } finally {
                    second.close();
                }
            } finally {
                first.close();
            }
        } finally {
            System.setProperties(original);
        }
    }

    /**
     * Allows a blank protocol and rejects other protocol names before any connection attempt.
     *
     * @throws MessagingException if the accepted account cannot use the fixture
     */
    @Test
    void defaultsBlankAndRejectsOtherProtocolsBeforeConnecting() throws MessagingException {
        var original = System.getProperties();
        var configured = (Properties) original.clone();
        configured.setProperty("mail.imaps.class", FixtureMailStore.class.getName());
        System.setProperties(configured);
        try {
            var monitor = new ImapAccountMonitor(account("blank", "  "));
            try {
                assertInstanceOf(FixtureMailStore.class, monitor.store);
                assertEquals("imaps", monitor.store.getURLName().getProtocol());
                int connections = FixtureMailStore.CONNECTIONS.get();
                assertThrows(IllegalArgumentException.class, () -> new ImapAccountMonitor(account("bad", "imap")));
                assertThrows(IllegalArgumentException.class, () -> new ImapAccountMonitor(account("bad", "smtp")));
                assertEquals(connections, FixtureMailStore.CONNECTIONS.get());
            } finally {
                monitor.close();
            }
        } finally {
            System.setProperties(original);
        }
    }

    /**
     * Builds a mail account for the local provider fixture.
     *
     * @param host name distinguishing the fixture accounts
     * @param protocol configured protocol selection
     * @return account for the public constructor
     */
    private static ImapAccount account(String host, String protocol) {
        var account = new ImapAccount();
        account.setServer(host);
        account.setUser("test");
        account.setPassword("fixture");
        account.setProtocol(protocol);
        return account;
    }
}
