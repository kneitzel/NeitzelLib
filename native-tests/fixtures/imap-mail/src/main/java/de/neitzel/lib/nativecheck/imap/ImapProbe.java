package de.neitzel.lib.nativecheck.imap;

import de.neitzel.net.imap.ImapAccount;
import de.neitzel.net.imap.ImapAccountMonitor;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.security.cert.CertPathBuilderException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import javax.mail.Folder;
import javax.mail.Message;
import javax.mail.MessagingException;
import javax.mail.Session;
import javax.mail.internet.MimeMessage;
import javax.mail.internet.MimeMultipart;
import javax.net.ssl.SSLHandshakeException;

/** Tests one certificate policy and mail session in a fresh process. */
public final class ImapProbe {
    /** Prevents construction of the probe entry point. */
    private ImapProbe() {}

    /**
     * Runs the positive IMAPS session or checks that a connection rejects the server certificate.
     *
     * @param args test action, loopback IMAPS port and isolated truststore path
     * @throws IOException if a message or the delivery signal cannot be read
     * @throws MessagingException if JavaMail cannot read the message or connect to the server
     * @throws InterruptedException if waiting for the delivered message is interrupted
     */
    public static void main(String[] args) throws IOException, MessagingException, InterruptedException {
        System.setProperty("javax.net.ssl.trustStore", args[2]);
        System.setProperty("javax.net.ssl.trustStoreType", "PKCS12");
        System.setProperty("javax.net.ssl.trustStorePassword", "fixture-store");
        System.setProperty("mail.imaps.port", args[1]);
        System.setProperty("mail.imaps.ssl.checkserveridentity", "true");
        System.setProperty("mail.imaps.connectiontimeout", "5000");
        System.setProperty("mail.imaps.timeout", "5000");
        System.setProperty("mail.imaps.writetimeout", "5000");
        System.setProperty("mail.debug", "true");
        System.setProperty("mail.debug.auth", "false");
        System.setProperty("javax.activation.debug", "true");
        System.setProperty("user.home", Path.of("").toAbsolutePath().toString());

        var account = new ImapAccount();
        account.setServer("localhost");
        account.setProtocol("imaps");
        account.setUser("reader");
        account.setPassword("fixture-password");
        switch (args[0]) {
            case "reject" -> rejectCertificate(account);
            case "read" -> receiveMessage(account);
            default -> throw new IllegalArgumentException("Unknown test action: " + args[0]);
        }
    }

    /**
     * Requires certificate path validation to fail during the public monitor constructor.
     *
     * @param account account on the loopback server
     * @throws MessagingException if the connection fails for a different reason
     */
    private static void rejectCertificate(ImapAccount account) throws MessagingException {
        ImapAccountMonitor monitor;
        try {
            monitor = new ImapAccountMonitor(account);
        } catch (MessagingException failure) {
            for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
                if (cause instanceof SSLHandshakeException handshake) {
                    for (Throwable reason = handshake.getCause(); reason != null; reason = reason.getCause()) {
                        if (reason instanceof CertPathBuilderException) {
                            System.out.println("CERTIFICATE_REJECTED");
                            return;
                        }
                    }
                }
            }
            throw failure;
        }
        monitor.close();
        throw new IllegalStateException("The untrusted certificate was accepted");
    }

    /**
     * Opens the empty inbox, observes one externally appended message and closes the monitor.
     *
     * @param account account on the loopback server
     * @throws IOException if a message or the delivery signal cannot be read
     * @throws MessagingException if the monitor cannot connect or a message cannot be read
     * @throws InterruptedException if waiting for the delivered message is interrupted
     */
    private static void receiveMessage(ImapAccount account)
            throws IOException, MessagingException, InterruptedException {
        var monitor = new ObservedMonitor(account);
        Folder inbox;
        try {
            monitor.checkProvider();
            var messages = new ArrayList<Message>();
            monitor.addImapListener(event -> messages.add(event.getMessage()));
            monitor.addFolder("INBOX");
            inbox = monitor.inbox();
            monitor.check();
            require(messages.isEmpty(), "Inbox was not initially empty");
            System.out.println("INBOX_READY");
            require(System.in.read() == '\n', "No delivery signal from fixture");
            long deadline = System.nanoTime() + Duration.ofSeconds(6).toNanos();
            while (messages.isEmpty() && System.nanoTime() < deadline) {
                monitor.check();
                if (messages.isEmpty()) Thread.sleep(100);
            }
            require(messages.size() == 1, "Expected exactly one new message event");
            checkMime(messages.getFirst(), monitor.mailSession());
            monitor.check();
            require(messages.size() == 1, "A seen message was emitted again");
        } finally {
            monitor.close();
        }
        require(!inbox.isOpen() && !monitor.connected(), "Monitor left the folder or store open");
        System.out.println("IMAPS_CLOSED");
    }

    /**
     * Reads the delivered IMAP message and reparses its wire representation with Activation.
     *
     * @param message unread message delivered through the monitor
     * @param session JavaMail session opened by the monitor
     * @throws IOException if the message or a MIME part cannot be read
     * @throws MessagingException if JavaMail cannot read the message
     */
    private static void checkMime(Message message, Session session) throws IOException, MessagingException {
        require("Native IMAPS message".equals(message.getSubject()), "Unexpected message subject");
        checkParts(message.getContent());
        var wireMessage = new ByteArrayOutputStream();
        message.writeTo(wireMessage);
        var mime = new MimeMessage(session, new ByteArrayInputStream(wireMessage.toByteArray()));
        require("Native IMAPS message".equals(mime.getSubject()), "Unexpected reparsed subject");
        checkParts(mime.getContent());
        System.out.println("MIME_VERIFIED");
    }

    /**
     * Verifies the two parts produced by JavaMail and Activation.
     *
     * @param content MIME multipart returned by the mail provider
     * @throws IOException if a MIME part cannot be read
     * @throws MessagingException if JavaMail cannot read the parts
     */
    private static void checkParts(Object content) throws IOException, MessagingException {
        if (!(content instanceof MimeMultipart parts) || parts.getCount() != 2) {
            throw new IllegalStateException("Activation did not produce the two-part MIME content");
        }
        var text = parts.getBodyPart(0);
        require(text.isMimeType("text/plain") && "Grüße aus dem IMAPS-Postfach".equals(text.getContent().toString().strip()),
                "Unexpected decoded text part");
        var attachment = parts.getBodyPart(1);
        require("receipt.bin".equals(attachment.getFileName()) && attachment.isMimeType("application/octet-stream"),
                "Unexpected attachment");
        try (var input = attachment.getInputStream()) {
            require("00ff0d0a6e6174697665".equals(HexFormat.of().formatHex(input.readAllBytes())),
                    "Unexpected attachment bytes");
        }
    }

    /**
     * Fails the process if an observed contract is violated.
     *
     * @param condition expected condition
     * @param message diagnostic if the condition fails
     */
    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }

    /** Observes the protected connection state without replacing monitor logic. */
    private static final class ObservedMonitor extends ImapAccountMonitor {
        /**
         * Opens the consumer's session through the production constructor.
         *
         * @param account account on the loopback server
         * @throws MessagingException if the production monitor cannot connect
         */
        private ObservedMonitor(ImapAccount account) throws MessagingException {
            super(account);
        }

        /**
         * Verifies the configured provider and the store it instantiated.
         *
         * @throws MessagingException if the provider cannot be resolved
         */
        private void checkProvider() throws MessagingException {
            String name = session.getProvider("imaps").getClassName();
            session.getProviders();
            require("com.sun.mail.imap.IMAPSSLStore".equals(name) && name.equals(store.getClass().getName()),
                    "Unexpected IMAPS provider: " + name);
            System.out.println("IMAPS_PROVIDER=" + name);
        }

        /**
         * Retrieves the inbox from the monitor's tracked folders.
         *
         * @return the opened inbox
         */
        private Folder inbox() {
            return folders.get("INBOX");
        }

        /**
         * Provides the JavaMail session for parsing the retrieved bytes.
         *
         * @return the JavaMail session opened by the monitor
         */
        private Session mailSession() {
            return session;
        }

        /**
         * Observes the store state after the monitor closes.
         *
         * @return whether the store is still connected
         */
        private boolean connected() {
            return store.isConnected();
        }
    }
}
