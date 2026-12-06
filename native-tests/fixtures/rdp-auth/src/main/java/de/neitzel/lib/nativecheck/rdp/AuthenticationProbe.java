package de.neitzel.lib.nativecheck.rdp;

import de.neitzel.rdp.RdpClient;
import de.neitzel.rdp.RdpEvent;
import de.neitzel.rdp.RdpOptions;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.OptionalLong;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static de.neitzel.rdp.RdpEvent.Reason;
import static de.neitzel.rdp.RdpEvent.Stage;

/** Observes the public RDP session through trust, authentication and transport release. */
public final class AuthenticationProbe {
    /** Fingerprint of the loopback-only certificate in the RDP test resources. */
    private static final String LEAF =
            "DD:F4:F0:31:4A:55:05:C3:17:5D:77:70:88:4F:46:26:B0:FD:F3:EE:69:C7:1D:BD:02:F8:00:04:40:D8:2D:26";

    /** Prevents construction of the standalone probe. */
    private AuthenticationProbe() {
    }

    /**
     * Runs exactly one session with isolated JSSE and optional JAAS configuration.
     * @param args fixture case and OS-selected TCP port
     * @throws Exception if a listener event or its expected peer outcome is missing
     */
    public static void main(String[] args) throws Exception {
        String scenario = args[0];
        boolean kerberos = scenario.startsWith("kerberos");
        boolean approved = scenario.equals("fingerprint");
        boolean wrongName = scenario.equals("wrong-name");
        boolean rejectsTls = wrongName || scenario.equals("untrusted");
        String user = kerberos ? "fixture@NATIVE.TEST" : "User";
        String password = kerberos && scenario.equals("kerberos-bad-password") ? "wrong-fixture-value" : "Password";
        char[] borrowed = password.toCharArray();
        var requested = new AtomicInteger();
        var approvals = new AtomicInteger();
        var options = new RdpOptions(wrongName ? "wrong.native.test" : "localhost", Integer.parseInt(args[1]),
                "Domain", user, () -> {
                    requested.incrementAndGet();
                    return borrowed;
                }, RdpOptions.Layout.US, 640, 480, Duration.ofSeconds(15), kerberos
                        ? RdpOptions.Authentication.KERBEROS : RdpOptions.Authentication.NTLM_V2)
                .viaAddress(scenario.equals("ntlm-hybrid") ? "localhost" : "127.0.0.1");
        if (approved) {
            options = options.withCertificateApproval((fingerprint, trusted, subject) -> {
                require(LEAF.equals(fingerprint) && !trusted && subject.equals("CN=localhost"),
                        "Unexpected leaf certificate or default trust");
                approvals.incrementAndGet();
                return true;
            });
        }

        var events = new LinkedBlockingQueue<RdpEvent>();
        var stages = new LinkedHashSet<Stage>();
        var observed = new ArrayList<RdpEvent>();
        try (var session = RdpClient.connect(options, events::add)) {
            while (true) {
                RdpEvent event = events.poll(20, TimeUnit.SECONDS);
                require(event != null, "Missing terminal event after " + stages);
                observed.add(event);
                if (event instanceof RdpEvent.Progress progress) {
                    require(stages.add(progress.stage()), "Repeated progress " + progress.stage());
                }
                if (event instanceof RdpEvent.Ended ended) {
                    checkOutcome(scenario, ended, rejectsTls, stages);
                    break;
                }
            }
        }
        require(events.poll(50, TimeUnit.MILLISECONDS) == null, "Repeated terminal event");
        require(stages.contains(Stage.CONNECTING) && stages.contains(Stage.NEGOTIATING_SECURITY),
                "Missing public connection milestones " + observed);
        boolean reachedPassword = !rejectsTls;
        require(requested.get() == (reachedPassword ? 1 : 0), "Unexpected password acquisition");
        require(!reachedPassword || Arrays.equals(borrowed, new char[borrowed.length]),
                "Password source was not cleared after authentication");
        require(approvals.get() == (approved ? 1 : 0), "Unexpected fingerprint approval");
        System.out.println("PASS " + scenario + " " + stages + " " + observed.getLast());
    }

    /**
     * Verifies the phase, reported failure or completed authentication and peer status.
     * @param scenario fixture case selected by the driver
     * @param ended final session event
     * @param rejectsTls whether the certificate must be rejected before credentials
     * @param stages ordered real progress events
     */
    private static void checkOutcome(String scenario, RdpEvent.Ended ended, boolean rejectsTls,
                                     LinkedHashSet<Stage> stages) {
        if (rejectsTls) {
            require(ended.reason() == Reason.CERTIFICATE && ended.stage() == Stage.TLS
                    && !stages.contains(Stage.AUTHENTICATING), "Unexpected TLS rejection " + ended);
            return;
        }
        require(stages.contains(Stage.AUTHENTICATING), "Missing authentication progress");
        if (scenario.equals("ntlm-denied")) {
            require(ended.reason() == Reason.AUTHORIZATION && ended.stage() == Stage.AUTHENTICATING
                    && ended.serverCode().equals(OptionalLong.of(5)), "Unexpected peer authorization " + ended);
        } else if (scenario.equals("kerberos-bad-password")) {
            require(ended.reason() == Reason.AUTHENTICATION && ended.stage() == Stage.AUTHENTICATING
                    && !stages.contains(Stage.AUTHENTICATED), "Unexpected JAAS outcome " + ended);
        } else {
            // The test peer closes after reading the first MCS byte.
            require(stages.contains(Stage.AUTHENTICATED) && ended.stage() == Stage.AUTHENTICATED
                    && ended.reason() == Reason.TRANSPORT, "Unexpected post-authentication outcome " + ended);
        }
    }

    /**
     * Fails the package probe without relying on JVM assertion flags.
     * @param condition expected contract result
     * @param diagnostic explanation of a failed expectation
     */
    private static void require(boolean condition, String diagnostic) {
        if (!condition) {
            throw new AssertionError(diagnostic);
        }
    }
}
