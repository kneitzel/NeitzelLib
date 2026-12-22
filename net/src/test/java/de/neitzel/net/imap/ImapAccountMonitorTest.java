package de.neitzel.net.imap;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import javax.mail.Flags;
import javax.mail.Folder;
import javax.mail.Message;
import javax.mail.MessagingException;
import javax.mail.Session;
import javax.mail.Store;
import javax.mail.internet.MimeMessage;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Checks the monitor through a JavaMail store double. */
final class ImapAccountMonitorTest {

    /** Creates the test suite. */
    ImapAccountMonitorTest() {
    }

    /**
     * Delivers each unread message once and stops observing removed folders and listeners.
     *
     * @throws MessagingException if a fixture is invalid
     */
    @Tag("NETWORK-06")
    @Test
    void observesUnreadMailAndReleasesResources() throws MessagingException {
        var session = mock(Session.class);
        var store = mock(Store.class);
        var inbox = mock(Folder.class);
        var replacement = mock(Folder.class);
        var archive = mock(Folder.class);
        var invalid = mock(Folder.class);
        when(session.getStore("imaps")).thenReturn(store);
        when(store.getFolder("INBOX")).thenReturn(inbox, replacement);
        when(store.getFolder("Archive")).thenReturn(archive);
        when(store.getFolder("Invalid")).thenReturn(invalid);
        var failure = new MessagingException("folder rejected");
        doThrow(failure).when(invalid).open(Folder.READ_WRITE);

        var messages = Session.getInstance(new Properties());
        var unread = new MimeMessage(messages);
        var deleted = new MimeMessage(messages);
        deleted.setFlag(Flags.Flag.DELETED, true);
        when(inbox.getMessages()).thenReturn(new Message[] {unread, deleted});
        when(archive.getMessages()).thenThrow(new MessagingException("temporarily unavailable"));
        var monitor = new ImapAccountMonitor(new ImapAccount(), session);
        var seen = new ArrayList<Message>();
        ImapListener listener = event -> seen.add(event.getMessage());
        try {
            monitor.addFolder("INBOX");
            monitor.addFolder("INBOX");
            doThrow(failure).when(replacement).open(Folder.READ_WRITE);
            monitor.addFolder("INBOX");
            verify(store).getFolder("INBOX");
            verifyNoInteractions(replacement);
            monitor.addFolder("Archive");
            assertSame(failure, assertThrows(MessagingException.class, () -> monitor.addFolder("Invalid")));
            monitor.addImapListener(listener);
            monitor.check();
            monitor.check();
            assertEquals(List.of(unread), seen);
            assertTrue(unread.isSet(Flags.Flag.SEEN));
            assertFalse(deleted.isSet(Flags.Flag.SEEN));
            monitor.removeImapListener(listener);
            unread.setFlag(Flags.Flag.SEEN, false);
            monitor.check();
            assertEquals(List.of(unread), seen);
            monitor.addImapListener(listener);
            monitor.removeFolder("INBOX");
            unread.setFlag(Flags.Flag.SEEN, false);
            monitor.check();
            assertEquals(List.of(unread), seen);
            assertFalse(unread.isSet(Flags.Flag.SEEN));
        } finally {
            monitor.close();
        }
        verify(inbox).close(false);
        verify(archive).close(false);
        verify(store).close();
    }
}
