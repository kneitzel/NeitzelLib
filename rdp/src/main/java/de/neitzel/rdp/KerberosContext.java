package de.neitzel.rdp;

import java.util.ArrayList;
import java.util.Map;
import java.util.OptionalLong;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletionException;

import javax.security.auth.Subject;
import javax.security.auth.callback.NameCallback;
import javax.security.auth.callback.PasswordCallback;
import javax.security.auth.callback.UnsupportedCallbackException;
import javax.security.auth.login.AppConfigurationEntry;
import javax.security.auth.login.Configuration;
import javax.security.auth.login.LoginContext;
import javax.security.auth.login.LoginException;

import org.ietf.jgss.GSSContext;
import org.ietf.jgss.GSSException;
import org.ietf.jgss.GSSManager;
import org.ietf.jgss.GSSName;
import org.ietf.jgss.MessageProp;
import org.ietf.jgss.Oid;

/** Owns a JAAS login and the JDK's SPNEGO initiator context for one TLS peer. */
final class KerberosContext implements CredSsp.Mechanism, AutoCloseable {

    /** Temporary login supplying the TGT for service-ticket acquisition. */
    private final LoginContext login;

    /** The negotiated initiator context and its per-message sequence state. */
    private final GSSContext context;

    /**
     * Takes ownership of a login and context.
     * @param login successful Kerberos login
     * @param context SPNEGO initiator context
     */
    private KerberosContext(LoginContext login, GSSContext context) {
        this.login = login;
        this.context = context;
    }

    /**
     * Acquires a fresh Kerberos login using the supplied password.
     * Use a Kerberos principal as the user, or the default Kerberos realm for an unqualified user.
     * @param options Windows account and service host
     * @param password transient password supplied after endpoint verification
     * @return mechanism with an owned login and context
     * @throws RdpFailure if the Kerberos login fails
     * @throws GSSException if the JDK cannot create the initiator
     */
    static KerberosContext login(RdpOptions options, char[] password) throws RdpFailure, GSSException {
        var callbacks = new ArrayList<PasswordCallback>();
        LoginContext login;
        try {
            login = new LoginContext("RdpClient", null, prompts -> {
                for (var prompt : prompts) {
                    switch (prompt) {
                        case NameCallback name -> name.setName(options.user());
                        case PasswordCallback secret -> {
                            callbacks.add(secret);
                            secret.setPassword(password);
                        }
                        default -> throw new UnsupportedCallbackException(prompt);
                    }
                }
            }, new Configuration() {
                /** {@inheritDoc} */
                @Override
                public AppConfigurationEntry[] getAppConfigurationEntry(String name) {
                    return new AppConfigurationEntry[] {
                        new AppConfigurationEntry("com.sun.security.auth.module.Krb5LoginModule",
                                AppConfigurationEntry.LoginModuleControlFlag.REQUIRED,
                                Map.of("isInitiator", "true", "useTicketCache", "false",
                                       "useKeyTab", "false", "principal", options.user()))
                    };
                }
            });
            login.login();
        } catch (LoginException failure) {
            throw new RdpFailure(RdpEvent.Reason.AUTHENTICATION, OptionalLong.empty(), failure);
        } finally {
            callbacks.forEach(PasswordCallback::clearPassword);
        }
        try {
            GSSContext context = under(login.getSubject(), () -> {
                GSSManager manager = GSSManager.getInstance();
                GSSName service = manager.createName("TERMSRV@" + options.host(), GSSName.NT_HOSTBASED_SERVICE);
                return manager.createContext(service, new Oid("1.3.6.1.5.5.2"), null, GSSContext.DEFAULT_LIFETIME);
            });
            var kerberos = new KerberosContext(login, context);
            try {
                context.requestMutualAuth(true);
                context.requestInteg(true);
                context.requestConf(true);
                return kerberos;
            } catch (GSSException | RuntimeException error) {
                try {
                    context.dispose();
                } catch (GSSException disposal) {
                    error.addSuppressed(disposal);
                }
                throw error;
            }
        } catch (GSSException | RuntimeException failure) {
            try {
                login.logout();
            } catch (LoginException logout) {
                failure.addSuppressed(logout);
            }
            throw failure;
        }
    }

    /** {@inheritDoc} */
    @Override
    public byte[] step(byte[] input) throws GSSException {
        return under(login.getSubject(), () -> context.initSecContext(input, 0, input.length));
    }

    /** {@inheritDoc} */
    @Override
    public boolean established() {
        return context.isEstablished();
    }

    /** {@inheritDoc} */
    @Override
    public byte[] wrap(byte[] plaintext) throws GSSException {
        if (!context.getIntegState() || !context.getConfState()) {
            throw new GSSException(GSSException.UNAVAILABLE);
        }
        var properties = new MessageProp(0, true);
        byte[] token = context.wrap(plaintext, 0, plaintext.length, properties);
        if (!properties.getPrivacy()) {
            throw new GSSException(GSSException.UNAVAILABLE);
        }
        return token;
    }

    /** {@inheritDoc} */
    @Override
    public byte[] unwrap(byte[] token) throws GSSException {
        var properties = new MessageProp(0, true);
        byte[] plaintext = context.unwrap(token, 0, token.length, properties);
        if (!properties.getPrivacy() || properties.isDuplicateToken() || properties.isOldToken()
                || properties.isUnseqToken() || properties.isGapToken()) {
            throw new GSSException(GSSException.DEFECTIVE_TOKEN);
        }
        return plaintext;
    }

    /**
     * Releases both the security context and the temporary subject credentials.
     * @throws RdpFailure if cleanup fails
     */
    @Override
    public void close() throws RdpFailure {
        try {
            try {
                context.dispose();
            } finally {
                login.logout();
            }
        } catch (GSSException | LoginException failure) {
            throw new RdpFailure(RdpEvent.Reason.LOCAL_FAILURE, OptionalLong.empty(), failure);
        }
    }

    /**
     * Runs JGSS with the temporary login as its credential source.
     * @param subject account credentials
     * @param operation JGSS operation
     * @param <T> return type of the operation
     * @return JGSS result
     * @throws GSSException if JGSS rejects the operation
     */
    private static <T> T under(Subject subject, Callable<T> operation) throws GSSException {
        try {
            return Subject.callAs(subject, operation);
        } catch (CompletionException failure) {
            if (failure.getCause() instanceof GSSException gss) {
                throw gss;
            }
            throw failure;
        }
    }
}
