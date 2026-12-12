package de.neitzel.fx.example.rdp;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Objects;

import com.jcraft.jsch.JSch;
import com.jcraft.jsch.JSchException;
import com.jcraft.jsch.Session;

/**
 * Owns one authenticated SSH connection and its local RDP forward.
 * @param session authenticated SSH session that owns the forward
 * @param localPort allocated loopback port accepting forwarded connections
 */
record SshForward(Session session, int localPort) implements AutoCloseable {
    /** Maximum time for SSH connection and authentication. */
    private static final int CONNECT_TIMEOUT_MILLIS = 15_000;

    /**
     * Opens a key-authenticated SSH connection and lets the OS allocate a loopback port.
     * @param settings SSH endpoint, trusted keys and forwarding destination
     * @param remotePort RDP port as seen by the SSH server
     * @param passphrase transient UTF-8 bytes consumed and cleared by this method
     * @return the tunnel owned by the connection worker
     * @throws IOException if the known-hosts file cannot be read
     * @throws JSchException if key loading, authentication or forwarding fails
     */
    static SshForward open(Settings settings, int remotePort, byte[] passphrase) throws IOException, JSchException {
        var client = new JSch();
        Session session = null;
        try {
            try (var knownHosts = Files.newInputStream(settings.knownHosts())) {
                client.setKnownHosts(knownHosts);
            }
            client.addIdentity(settings.privateKey().toString(), passphrase.length == 0 ? null : passphrase);
            session = client.getSession(settings.user(), settings.host(), settings.port());
            session.setConfig("StrictHostKeyChecking", "yes");
            session.setConfig("PreferredAuthentications", "publickey");
            session.setServerAliveInterval(CONNECT_TIMEOUT_MILLIS);
            session.setServerAliveCountMax(2);
            session.setDaemonThread(true);
            session.connect(CONNECT_TIMEOUT_MILLIS);
            int port = session.setPortForwardingL("127.0.0.1", 0, settings.destination(), remotePort);
            var forward = new SshForward(session, port);
            session = null;
            return forward;
        } finally {
            Arrays.fill(passphrase, (byte) 0);
            if (session != null) {
                session.disconnect();
            }
            client.getIdentityRepository().removeAll();
        }
    }

    /** Disconnects the SSH session, closing the local listener and its channels. */
    @Override
    public void close() {
        session.disconnect();
    }

    /**
     * Describes the SSH host, authentication files, and remote forwarding destination.
     * @param host SSH host name
     * @param port SSH TCP port
     * @param user SSH account name
     * @param privateKey local private key file
     * @param knownHosts OpenSSH-format trust file
     * @param destination RDP target host as seen by the SSH server
     */
    record Settings(String host, int port, String user, Path privateKey, Path knownHosts, String destination) {
        /** Checks the required forwarding and authentication settings.
         * @param host SSH host name
         * @param port SSH TCP port
         * @param user SSH account name
         * @param privateKey local private key file
         * @param knownHosts OpenSSH-format trust file
         * @param destination RDP target host as seen by the SSH server
         */
        Settings {
            if (host.isBlank() || user.isBlank() || destination.isBlank() || port < 1 || port > 65535) {
                throw new IllegalArgumentException("Enter the SSH host, port, user and RDP destination.");
            }
            Objects.requireNonNull(privateKey);
            Objects.requireNonNull(knownHosts);
        }
    }
}
