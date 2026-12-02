package de.neitzel.fx.example.rdp;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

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
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

/** Standalone desktop example using the Java RDP session and reusable FX view. */
public final class RdpExample extends Application {
    /** Remote certificate and service name. */
    private final TextField host = new TextField();
    /** Windows-side port, reached directly or through SSH. */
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
    /** Target address relative to the SSH server. */
    private final TextField forwardHost = new TextField("127.0.0.1");
    /** Starts a new connection. */
    private final Button connect = new Button("Connect");
    /** Cancels or disconnects the current attempt. */
    private final Button disconnect = new Button("Cancel");
    /** Current phase or sanitized error. */
    private final Label status = new Label("Enter the Windows connection details.");
    /** Reusable remote desktop. */
    private final RdpDesktopView desktop = new RdpDesktopView();
    /** Connection attempt currently owned by the FX thread. */
    private Attempt attempt;

    /** Creates the standalone example and its connection form. */
    public RdpExample() {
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
        host.setPromptText("Windows certificate name");
        domain.setPromptText("Domain or Windows computer name");
        disconnect.setDisable(true);
        var form = new GridPane(8, 8);
        form.setPadding(new Insets(10));
        form.addRow(0, new Label("Windows host"), host, new Label("RDP port"), port,
                new Label("Authentication"), authentication);
        form.addRow(1, new Label("Domain"), domain, new Label("User"), user, new Label("Layout"), layout);
        form.addRow(2, new Label("Password"), password, new HBox(8, connect, disconnect), new Label("Display"),
                graphics);
        form.add(useSsh, 0, 3, 6, 1);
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
        fields.addRow(2, new Label("Known hosts"), knownHosts, new Label("RDP target from SSH"), forwardHost);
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
            var options = new RdpOptions(host.getText().strip(), Integer.parseInt(port.getText().strip()),
                    domain.getText().strip(), user.getText().strip(), current::takePassword,
                    layout.getValue(), 1280, 720, Duration.ofSeconds(30), authentication.getValue());
            var ssh = useSsh.isSelected() ? sshSettings() : null;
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

    /** @return SSH settings copied on the JavaFX thread */
    private SshForward.Settings sshSettings() {
        if (sshKey.getText().isBlank() || knownHosts.getText().isBlank()) {
            throw new IllegalArgumentException("Select an SSH private key and known-hosts file.");
        }
        return new SshForward.Settings(sshHost.getText().strip(), Integer.parseInt(sshPort.getText().strip()),
                sshUser.getText().strip(), path(sshKey.getText()), path(knownHosts.getText()),
                forwardHost.getText().strip());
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
            current.session = switch (display) {
                case CLASSIC -> RdpClient.connect(options, attached);
                case GRAPHICS -> RdpClient.connectGraphics(options, attached);
                case AVC420 -> RdpClient.connectAvc420(options, JcodecAvc420::new, attached);
                case AVC444 -> RdpClient.connectAvc444(options, JcodecAvc420::new, attached);
            };
            attached.bind(current.session);
        } catch (RuntimeException failure) {
            finish("Could not start the Windows connection.");
        }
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
            case RdpEvent.Ended ended -> finish(ended.reason().name().replace('_', ' ') + " · " + ended.stage()
                    + (ended.serverCode().isPresent() ? " · 0x" + Long.toHexString(ended.serverCode().getAsLong()) : ""));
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
        /** Password for the protocol worker's single use. */
        private final AtomicReference<char[]> password = new AtomicReference<>();
        /** Releases the tunnel worker when the desktop attempt ends. */
        private final CountDownLatch finished = new CountDownLatch(1);
        /** Tunnel worker owned by the FX thread. */
        private Thread forwarding;
        /** RDP session handle owned by the FX thread. */
        private RdpSession session;

        /** @return the password transferred to the RDP worker */
        char[] takePassword() {
            var secret = password.getAndSet(null);
            if (secret == null) {
                throw new IllegalStateException("Windows authentication was cancelled");
            }
            return secret;
        }

        /** Clears unused credentials, closes RDP and wakes the SSH worker. */
        void close() {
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
    private enum Display {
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

        /** @param label human-readable display choice */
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
