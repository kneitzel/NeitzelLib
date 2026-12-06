import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.ServerSetup;
import java.io.IOException;

/** Hosts only a loopback IMAPS mailbox for the separate consumer process. */
public final class LocalMailServer {
    /** Prevents construction of the server entry point. */
    private LocalMailServer() {}

    /**
     * Starts the mailbox on an OS-selected port and keeps it alive until standard input closes.
     *
     * @param args unused command-line arguments
     * @throws IOException if the control stream fails
     */
    public static void main(String[] args) throws IOException {
        var setup = new ServerSetup(0, "127.0.0.1", ServerSetup.PROTOCOL_IMAPS);
        var mail = new GreenMail(setup);
        mail.start();
        try {
            mail.setUser("reader@example.test", "reader", "fixture-password");
            System.out.println("IMAPS_PORT=" + mail.getImaps().getPort());
            System.in.read();
        } finally {
            mail.stop();
        }
    }
}
