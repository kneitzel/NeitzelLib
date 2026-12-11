package de.neitzel.fx.example.rdp;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;

import com.jcraft.jsch.JSchException;

import de.neitzel.fx.rdp.RdpDesktopView;
import de.neitzel.rdp.RdpClient;
import de.neitzel.rdp.RdpEvent;
import de.neitzel.rdp.RdpOptions;
import de.neitzel.rdp.RdpSession;
import de.neitzel.rdp.h264.JcodecAvc420;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.stage.FileChooser;
import javafx.stage.Modality;
import javafx.stage.Stage;

/** Standalone desktop example using the Java RDP session and reusable FX view. */
public final class RdpExample extends Application {
    /** Remote certificate and service name. */
    private final TextField host = new TextField();
    /** Network address reached directly or from the optional SSH server. */
    private final TextField address = new TextField();
    /** TCP port at the supplied address. */
    private final TextField port = new TextField("3389");
    /** Windows domain or host holding the local account. */
    private final TextField domain = new TextField();
    /** Windows user identity. */
    private final TextField user = new TextField();
    /** Password entry cleared as soon as the worker can acquire it. */
    private final PasswordField password = new PasswordField();
    /** Client keyboard selection. */
    private final ComboBox<RdpOptions.Layout> layout = new ComboBox<>();
    /** Explicit Windows authentication mechanism. */
    private final ComboBox<RdpOptions.Authentication> authentication = new ComboBox<>();
    /** Rendering profile requested for this connection. */
    private final ComboBox<Display> graphics = new ComboBox<>();
    /** Enables the optional SSH jump host. */
    private final CheckBox useSsh = new CheckBox("Connect through SSH");
    /** SSH server name. */
    private final TextField sshHost = new TextField();
    /** SSH server port. */
    private final TextField sshPort = new TextField("22");
    /** SSH account, independent of the Windows account. */
    private final TextField sshUser = new TextField();
    /** Private key stored on the local workstation. */
    private final TextField sshKey = new TextField();
    /** Optional private-key passphrase. */
    private final PasswordField sshPassphrase = new PasswordField();
    /** OpenSSH trust file used to verify the jump host. */
    private final TextField knownHosts = new TextField("~/.ssh/known_hosts");
    /** Starts a new connection. */
    private final Button connect = new Button("Connect");
    /** Cancels or disconnects the current attempt. */
    private final Button disconnect = new Button("Cancel");
    /** Current phase or sanitized error. */
    private final Label status = new Label("Enter the Windows connection details.");
    /** Reusable remote desktop. */
    private final RdpDesktopView desktop = new RdpDesktopView();
    /** Persisted approvals shared by attempts in this application. */
    private final CertificatePins pins;
    /** Opens the session selected by the connection form. */
    private final SessionStarter sessions;
    /** Connection attempt currently owned by the FX thread. */
    private Attempt attempt;

    /** Creates the standalone example and its connection form. */
    public RdpExample() {
        this(new CertificatePins(Preferences.userNodeForPackage(RdpExample.class).node("certificate-pins")),
                RdpExample::connectSession);
    }

    /**
     * Configures the connection form with its certificate and session boundaries.
     * @param pins source of saved certificate approvals
     * @param sessions factory for the selected RDP session
     */
    RdpExample(CertificatePins pins, SessionStarter sessions) {
        this.pins = pins;
        this.sessions = sessions;
    }

    /** {@inheritDoc} */
    @Override
    public void start(Stage stage) {
        layout.getItems().setAll(RdpOptions.Layout.values());
        layout.setValue(RdpOptions.Layout.US);
        authentication.getItems().setAll(RdpOptions.Authentication.values());
        authentication.setValue(RdpOptions.Authentication.NTLM_V2);
        graphics.getItems().setAll(Display.values());
        graphics.setValue(Display.CLASSIC);
        host.setPromptText("Required for Kerberos");
        address.setPromptText("Defaults to Windows name");
        address.setId("rdp-address");
        port.setId("rdp-port");
        user.setId("rdp-user");
        password.setId("rdp-password");
        status.setId("rdp-status");
        domain.setPromptText("Domain or Windows computer name");
        disconnect.setDisable(true);
        var form = new GridPane(8, 8);
        form.setPadding(new Insets(10));
        form.addRow(0, new Label("Windows name"), host, new Label("Connection address"), address,
                new Label("TCP port"), port);
        form.addRow(1, new Label("Domain"), domain, new Label("User"), user, new Label("Layout"), layout);
        form.addRow(2, new Label("Password"), password, new HBox(8, connect, disconnect), new Label("Display"),
                graphics);
        form.addRow(3, new Label("Authentication"), authentication, useSsh);
        form.add(sshForm(stage), 0, 4, 6, 1);
        form.add(status, 0, 5, 6, 1);
        connect.setOnAction(event -> open());
        disconnect.setOnAction(event -> finish("Disconnected."));
        password.setOnAction(event -> open());
        stage.setTitle("NeitzelLib RDP");
        stage.setScene(new Scene(new BorderPane(desktop, form, null, null, null), 1050, 760));
        stage.show();
    }

    /**
     * Builds the optional private-key forwarding fields.
     * @param owner stage that owns the key chooser
     * @return SSH form that participates in layout only when enabled
     */
    private GridPane sshForm(Stage owner) {
        var fields = new GridPane(8, 8);
        var browse = new Button("Browse…");
        browse.setOnAction(event -> {
            var chooser = new FileChooser();
            chooser.setTitle("Select SSH private key");
            var selected = chooser.showOpenDialog(owner);
            if (selected != null) {
                sshKey.setText(selected.getAbsolutePath());
            }
        });
        sshPassphrase.setPromptText("Optional");
        fields.addRow(0, new Label("SSH host"), sshHost, new Label("SSH port"), sshPort,
                new Label("SSH user"), sshUser);
        fields.addRow(1, new Label("Private key"), new HBox(6, sshKey, browse),
                new Label("Key passphrase"), sshPassphrase);
        fields.addRow(2, new Label("Known hosts"), knownHosts);
        fields.visibleProperty().bind(useSsh.selectedProperty());
        fields.managedProperty().bind(fields.visibleProperty());
        return fields;
    }

    /** Starts a connection using validated form values. */
    private void open() {
        if (attempt != null) {
            return;
        }
        try {
            if (password.getText().isEmpty()) {
                status.setText("Enter the Windows account password.");
                return;
            }
            var current = new Attempt();
            String name = host.getText().strip();
            String destination = address.getText().isBlank() ? name : address.getText().strip();
            int tcpPort = Integer.parseInt(port.getText().strip());
            var ssh = useSsh.isSelected() ? sshSettings(destination) : null;
            String endpoint = destination + ":" + tcpPort
                    + (ssh == null ? "" : " via SSH " + ssh.user() + "@" + ssh.host() + ":" + ssh.port());
            String pinKey = pinKey(name, destination, tcpPort, ssh);
            var options = new RdpOptions(name, tcpPort,
                    domain.getText().strip(), user.getText().strip(), current::takePassword,
                    layout.getValue(), 1280, 720, Duration.ofMinutes(2), authentication.getValue(),
                    0, destination, (fingerprint, trustedByJvm, subject) ->
                            approveCertificate(current, pinKey, endpoint, fingerprint, trustedByJvm, subject));
            var display = graphics.getValue();
            current.password.set(password.getText().toCharArray());
            password.clear();
            attempt = current;
            connect.setDisable(true);
            disconnect.setText("Cancel");
            disconnect.setDisable(false);
            if (ssh == null) {
                startRdp(current, options, display);
            } else {
                var passphrase = sshPassphrase.getText().getBytes(StandardCharsets.UTF_8);
                sshPassphrase.clear();
                status.setText("Connecting to the SSH server…");
                current.forwarding = Thread.ofVirtual().name("neitzel-rdp-ssh")
                        .start(() -> forward(current, ssh, passphrase, options, display));
            }
        } catch (IllegalArgumentException issue) {
            finish(issue instanceof NumberFormatException ? "Enter valid TCP ports." : issue.getMessage());
        }
    }

    /**
     * Reads SSH routing and authentication settings on the JavaFX thread.
     * @param destination RDP address relative to the SSH server
     * @return settings copied from the form
     */
    private SshForward.Settings sshSettings(String destination) {
        if (sshKey.getText().isBlank() || knownHosts.getText().isBlank()) {
            throw new IllegalArgumentException("Select an SSH private key and known-hosts file.");
        }
        return new SshForward.Settings(sshHost.getText().strip(), Integer.parseInt(sshPort.getText().strip()),
                sshUser.getText().strip(), path(sshKey.getText()), path(knownHosts.getText()),
                destination);
    }

    /**
     * Identifies a direct, externally forwarded or app-managed SSH connection.
     * @param name expected Windows name
     * @param address network destination as entered in the form
     * @param port TCP port as entered in the form
     * @param ssh jump host settings, or null for a direct connection
     * @return preference key independent of transient tunnel ports and credentials
     */
    private static String pinKey(String name, String address, int port, SshForward.Settings ssh) {
        String identity = name.toLowerCase(Locale.ROOT);
        String destination = address.toLowerCase(Locale.ROOT);
        String portText = Integer.toString(port);
        return ssh == null ? CertificatePins.key("tcp", identity, destination, portText)
                : CertificatePins.key("ssh", identity, destination, portText, ssh.host().toLowerCase(Locale.ROOT),
                        Integer.toString(ssh.port()), ssh.user());
    }

    /**
     * Resolves the peer's trust on the protocol worker before Windows authentication.
     * @param current connection attempt owning the approval
     * @param key connection-specific preference key
     * @param endpoint display name for the network route
     * @param fingerprint fingerprint from the completed handshake
     * @param trustedByJvm whether the configured name and chain passed verification
     * @param subject subject of the presented certificate
     * @return whether the worker may proceed to CredSSP
     * @throws InterruptedException if the session ends while awaiting approval
     */
    private boolean approveCertificate(Attempt current, String key, String endpoint,
                                       String fingerprint, boolean trustedByJvm, String subject)
            throws InterruptedException {
        try {
            String previous = pins.read(key);
            if (CertificatePins.isTrusted(previous, fingerprint, trustedByJvm)) {
                return true;
            }
            var answer = new CompletableFuture<CertificateDecision>();
            Platform.runLater(() -> showCertificatePrompt(current, endpoint, subject, previous, fingerprint, answer));
            var decision = answer.get();
            if (decision == CertificateDecision.DENY) {
                current.certificateError = "Windows certificate was not approved.";
                return false;
            }
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedException();
            }
            if (decision == CertificateDecision.SAVE) {
                pins.save(key, previous, fingerprint);
            }
            return true;
        } catch (BackingStoreException | SecurityException | ExecutionException failure) {
            current.certificateError = "Could not save Windows certificate approval.";
            return false;
        }
    }

    /**
     * Offers an explicit decision before Windows authentication.
     * @param current connection attempt owning the dialog
     * @param endpoint display name for the network route
     * @param subject subject of the presented certificate
     * @param previous saved fingerprint, or null on first use
     * @param fingerprint fingerprint from the completed handshake
     * @param answer decision awaited by the protocol worker
     */
    private void showCertificatePrompt(Attempt current, String endpoint, String subject, String previous,
                                       String fingerprint, CompletableFuture<CertificateDecision> answer) {
        if (attempt != current) {
            answer.complete(CertificateDecision.DENY);
            return;
        }
        var once = new ButtonType("Trust once", ButtonBar.ButtonData.OTHER);
        var save = new ButtonType("Trust and save", ButtonBar.ButtonData.OTHER);
        var dialog = new Alert(Alert.AlertType.WARNING, "", once, save, ButtonType.CANCEL);
        dialog.initOwner(connect.getScene().getWindow());
        dialog.initModality(Modality.WINDOW_MODAL);
        dialog.setTitle("Verify Windows certificate");
        dialog.setHeaderText(previous == null ? "New Windows certificate" : "Windows certificate changed");
        var fingerprints = new TextArea("Certificate subject: " + subject + "\nConnection: " + endpoint
                + (previous == null ? "" : "\nSaved SHA-256: " + previous)
                + "\nPresented SHA-256: " + fingerprint
                + "\nCompare the fingerprint with the certificate on Windows before trusting it.");
        fingerprints.setEditable(false);
        fingerprints.setWrapText(true);
        fingerprints.setPrefColumnCount(52);
        fingerprints.setPrefRowCount(7);
        dialog.getDialogPane().setContent(fingerprints);
        current.certificateDialog = dialog;
        status.setText("Waiting for Windows certificate approval…");
        dialog.setOnHidden(event -> {
            current.certificateDialog = null;
            var selected = dialog.getResult();
            if (attempt != current || selected == null) {
                answer.complete(CertificateDecision.DENY);
            } else if (selected == once) {
                answer.complete(CertificateDecision.ONCE);
            } else if (selected == save) {
                answer.complete(CertificateDecision.SAVE);
            } else {
                answer.complete(CertificateDecision.DENY);
            }
        });
        dialog.show();
    }

    /** Scope of the user's certificate approval. */
    private enum CertificateDecision {
        /** Ends the attempt before sign-in. */
        DENY,
        /** Authorizes this attempt without changing remembered trust. */
        ONCE,
        /** Saves the fingerprint and authorizes this attempt. */
        SAVE
    }

    /**
     * Accepts an ordinary local path or a path relative to the home directory.
     * @param text path from the form
     * @return local path with the optional home-directory prefix expanded
     */
    private static Path path(String text) {
        String location = text.strip();
        return location.startsWith("~/")
                ? Path.of(System.getProperty("user.home")).resolve(location.substring(2))
                : Path.of(location);
    }

    /**
     * Opens and owns the SSH connection for the entire desktop attempt.
     * @param current attempt requesting the forward
     * @param ssh SSH settings
     * @param passphrase transient key passphrase
     * @param options Windows connection settings
     * @param display requested graphics profile
     */
    private void forward(Attempt current, SshForward.Settings ssh, byte[] passphrase, RdpOptions options,
                         Display display) {
        try (var tunnel = SshForward.open(ssh, options.port(), passphrase)) {
            var forwarded = options.viaLocalPort(tunnel.localPort());
            Platform.runLater(() -> {
                if (attempt == current) {
                    startRdp(current, forwarded, display);
                }
            });
            current.finished.await();
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        } catch (IOException | JSchException | RuntimeException failure) {
            Platform.runLater(() -> {
                if (attempt == current) {
                    finish("SSH connection failed · " + failure.getMessage());
                }
            });
        }
    }

    /**
     * Attaches the RDP session to the view on the FX thread.
     * @param current current connection attempt
     * @param options direct or forwarded Windows endpoint
     * @param display requested graphics profile
     */
    private void startRdp(Attempt current, RdpOptions options, Display display) {
        try {
            status.setText("Connecting to Windows…");
            var attached = desktop.begin(options.layout(), this::report);
            current.session = sessions.connect(options, display, attached);
            attached.bind(current.session);
        } catch (RuntimeException failure) {
            finish("Could not start the Windows connection.");
        }
    }

    /**
     * Opens the client that implements the selected display profile.
     * @param options validated server settings
     * @param display selected graphics profile
     * @param events consumer of session events
     * @return running client session
     */
    private static RdpSession connectSession(RdpOptions options, Display display,
                                             java.util.function.Consumer<RdpEvent> events) {
        return switch (display) {
            case CLASSIC -> RdpClient.connect(options, events);
            case GRAPHICS -> RdpClient.connectGraphics(options, events);
            case AVC420 -> RdpClient.connectAvc420(options, JcodecAvc420::new, events);
            case AVC444 -> RdpClient.connectAvc444(options, JcodecAvc420::new, events);
        };
    }

    /** Starts a session for a validated form submission. */
    @FunctionalInterface
    interface SessionStarter {
        /**
         * Opens the session and connects its event stream.
         * @param options validated server settings
         * @param display selected graphics profile
         * @param events consumer of session events
         * @return running client session
         */
        RdpSession connect(RdpOptions options, Display display, java.util.function.Consumer<RdpEvent> events);
    }

    /**
     * Updates connection feedback on the FX thread.
     * @param event lifecycle event
     */
    private void report(RdpEvent event) {
        switch (event) {
            case RdpEvent.Progress progress -> status.setText(switch (progress.stage()) {
                case CONNECTING -> "Connecting to Windows…";
                case NEGOTIATING_SECURITY -> "Negotiating RDP security…";
                case TLS -> "Checking the Windows certificate…";
                case AUTHENTICATING -> "Signing in…";
                case AUTHENTICATED -> "Credentials accepted. Joining RDP channels…";
                case LICENSING -> "Checking Remote Desktop licensing…";
                case ACTIVATING -> "Activating the desktop…";
                case ACTIVE -> "Connected.";
                case SUSPENDED -> "Waiting for the desktop to reactivate…";
            });
            case RdpEvent.Activated activated -> {
                status.setText("Connected · " + activated.desktop().width() + " × " + activated.desktop().height());
                disconnect.setText("Disconnect");
                desktop.requestFocus();
            }
            case RdpEvent.Ended ended -> finish(ended.reason() == RdpEvent.Reason.CERTIFICATE
                    && attempt != null && attempt.certificateError != null ? attempt.certificateError
                    : ended.reason().name().replace('_', ' ') + " · " + ended.stage()
                            + (ended.serverCode().isPresent() ? " · 0x"
                                    + Long.toHexString(ended.serverCode().getAsLong()) : ""));
            default -> { }
        }
    }

    /**
     * Releases the view, RDP session and SSH connection and updates the form.
     * @param message status presented after the attempt
     */
    private void finish(String message) {
        var current = attempt;
        attempt = null;
        desktop.detach();
        if (current != null) {
            current.close();
        }
        status.setText(message);
        connect.setDisable(false);
        disconnect.setDisable(true);
    }

    /** {@inheritDoc} */
    @Override
    public void stop() {
        finish("Disconnected.");
    }

    /** Owns the live handles and transient Windows credential for one connection. */
    private static final class Attempt {

        /** Starts a connection attempt with no active session or stored password. */
        private Attempt() {
        }

        /** Password for the protocol worker's single use. */
        private final AtomicReference<char[]> password = new AtomicReference<>();
        /** Releases the tunnel worker when the desktop attempt ends. */
        private final CountDownLatch finished = new CountDownLatch(1);
        /** Tunnel worker owned by the FX thread. */
        private Thread forwarding;
        /** RDP session handle owned by the FX thread. */
        private RdpSession session;
        /** Visible certificate prompt owned by the FX thread. */
        private Alert certificateDialog;
        /** Optional message from the protocol worker explaining a declined approval. */
        private volatile String certificateError;

        /**
         * Transfers ownership of the stored password and clears the reference held by this attempt.
         * @throws IllegalStateException if the password has already been taken or cleared
         * @return the password transferred to the RDP worker
         */
        char[] takePassword() {
            var secret = password.getAndSet(null);
            if (secret == null) {
                throw new IllegalStateException("Windows authentication was cancelled");
            }
            return secret;
        }

        /** Clears unused credentials, closes RDP and wakes the SSH worker. */
        void close() {
            if (certificateDialog != null) {
                certificateDialog.hide();
            }
            char[] unused = password.getAndSet(null);
            if (unused != null) {
                Arrays.fill(unused, '\0');
            }
            try {
                if (session != null) {
                    session.close();
                }
            } finally {
                finished.countDown();
                if (forwarding != null) {
                    forwarding.interrupt();
                }
            }
        }
    }

    /** Display choices shown to an operator. */
    enum Display {
        /** Classic bitmap updates. */
        CLASSIC("Classic"),
        /** RDPGFX baseline codecs. */
        GRAPHICS("RDP graphics (non-AVC)"),
        /** RDPGFX with optional AVC420 negotiation. */
        AVC420("RDP graphics (AVC420)"),
        /** RDPGFX with optional AVC444 and AVC444v2 negotiation. */
        AVC444("RDP graphics (AVC444)");

        /** Label shown in the connection form. */
        private final String label;

        /**
         * Associates a connection display mode with its user-facing label.
         * @param label human-readable display choice
         */
        Display(String label) {
            this.label = label;
        }

        /** {@inheritDoc} */
        @Override
        public String toString() {
            return label;
        }
    }
}
