package eu.domibus.jms.activemq;

import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.util.Arrays;
import java.util.Collection;

/**
 * The messaging connection trusts the operator's file alone. The management channel adds its file to the
 * platform's anchors because its default context also serves other clients whose public
 * trust must survive. Neither channel reads the other channel's file.
 */
record HarmonyBrokerTrust(TrustManager[] managers, String description) {
    static HarmonyBrokerTrust platform() throws GeneralSecurityException {
        TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        // ActiveMQ turns null managers into an empty array, which trusts nothing.
        factory.init((KeyStore) null);
        return new HarmonyBrokerTrust(factory.getTrustManagers(), "the platform's certificate store");
    }

    static HarmonyBrokerTrust ofFile(String path) throws GeneralSecurityException {
        return fromCertificates(path, certificates(path), new Certificate[0], "the ");
    }

    static HarmonyBrokerTrust platformWith(String path) throws GeneralSecurityException {
        Collection<? extends Certificate> certificates = certificates(path);
        X509TrustManager platform = Arrays.stream(platform().managers()).filter(X509TrustManager.class::isInstance)
                .map(X509TrustManager.class::cast).findFirst().orElseThrow();
        return fromCertificates(path, certificates, platform.getAcceptedIssuers(), "the platform's certificate store and the ");
    }

    private static HarmonyBrokerTrust fromCertificates(String path, Collection<? extends Certificate> certificates,
                                                       Certificate[] platformIssuers, String descriptionPrefix)
            throws GeneralSecurityException {
        KeyStore store = KeyStore.getInstance(KeyStore.getDefaultType());
        try {
            store.load(null);
        } catch (IOException e) {
            throw new IllegalArgumentException("Cannot initialise the message broker certificate store: " + e.getMessage(), e);
        }
        int index = 0;
        for (Certificate certificate : platformIssuers) {
            store.setCertificateEntry("platform-" + index++, certificate);
        }
        index = 0;
        for (Certificate certificate : certificates) {
            store.setCertificateEntry("broker-ca-" + index++, certificate);
        }
        TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        factory.init(store);
        return new HarmonyBrokerTrust(factory.getTrustManagers(), descriptionPrefix + certificates.size()
                + (certificates.size() == 1 ? " certificate of " : " certificates of ") + path);
    }

    private static Collection<? extends Certificate> certificates(String path) {
        Collection<? extends Certificate> certificates;
        try (InputStream input = Files.newInputStream(Path.of(path))) {
            certificates = CertificateFactory.getInstance("X.509").generateCertificates(input);
        } catch (CertificateException e) {
            throw new IllegalArgumentException("The message broker CA file '" + path
                    + "' cannot be read as PEM certificates: " + e.getMessage(), e);
        } catch (IOException e) {
            throw new IllegalArgumentException("The message broker CA file '" + path
                    + "' cannot be read: " + e.getMessage(), e);
        }
        if (certificates.isEmpty()) {
            throw new IllegalArgumentException("The message broker CA file '" + path + "' contains no certificate");
        }
        return certificates;
    }
}
