package de.neitzel.net.imap;

import java.util.concurrent.atomic.AtomicInteger;
import javax.mail.Folder;
import javax.mail.Session;
import javax.mail.Store;
import javax.mail.URLName;

/** JavaMail provider used to observe the public monitor constructor without a socket. */
public final class FixtureMailStore extends Store {

    /** Number of connection attempts made through the fixture. */
    static final AtomicInteger CONNECTIONS = new AtomicInteger();

    /**
     * Creates a store for the session and URL supplied by JavaMail.
     *
     * @param session mail session selecting this provider
     * @param url protocol and destination supplied by JavaMail
     */
    public FixtureMailStore(Session session, URLName url) {
        super(session, url);
    }

    /** {@inheritDoc} */
    @Override
    protected boolean protocolConnect(String host, int port, String user, String password) {
        CONNECTIONS.incrementAndGet();
        return true;
    }

    /** {@inheritDoc} */
    @Override
    public Folder getDefaultFolder() {
        throw new UnsupportedOperationException("The session fixture has no folders");
    }

    /** {@inheritDoc} */
    @Override
    public Folder getFolder(String name) {
        throw new UnsupportedOperationException("The session fixture has no folders");
    }

    /** {@inheritDoc} */
    @Override
    public Folder getFolder(URLName url) {
        throw new UnsupportedOperationException("The session fixture has no folders");
    }
}
