package eu.domibus.jms.activemq;

import javax.net.ssl.SSLHandshakeException;
import java.security.cert.CertificateException;

public final class PlatformTrustHarness {
    public static void main(String[] args) {
        try {
            String ca = args.length == 3 ? args[2] : null;
            new HarmonyBrokerManagementTls(new PlatformTrustProperties(args[0], args[1], ca)).initialise();
            try (LoopbackTlsServer server = new LoopbackTlsServer(args[0], args[1])) {
                System.out.println("verdict=accepted peer=" + server.peer());
            }
        } catch (Exception failure) {
            if (failure instanceof SSLHandshakeException && certificateFailure(failure)) {
                System.out.println("verdict=trust-rejected");
            } else {
                System.out.println("verdict=other " + failure.getClass().getName() + ": " + failure.getMessage());
                System.exit(1);
            }
        }
    }

    private static boolean certificateFailure(Throwable failure) {
        for (Throwable cause = failure.getCause(); cause != null; cause = cause.getCause()) {
            if (cause instanceof CertificateException) {
                return true;
            }
        }
        return false;
    }
}
