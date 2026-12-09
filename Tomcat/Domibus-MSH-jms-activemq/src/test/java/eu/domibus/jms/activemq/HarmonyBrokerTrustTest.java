package eu.domibus.jms.activemq;

import org.junit.jupiter.api.Test;

import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.util.Base64;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HarmonyBrokerTrustTest {
    @Test
    void platformWithAFileHoldsThePlatformAnchorsAndTheFile() throws Exception {
        Path ca = Path.of(getClass().getResource("broker-ca-one.pem").toURI());
        Set<String> file = new HashSet<>();
        try (var input = Files.newInputStream(ca)) {
            for (Certificate certificate : CertificateFactory.getInstance("X.509").generateCertificates(input)) {
                file.add(Base64.getEncoder().encodeToString(certificate.getEncoded()));
            }
        }
        Set<String> before = platformAnchors();
        Set<String> expected = new HashSet<>(before);
        expected.addAll(file);
        assertEquals(expected, anchors(HarmonyBrokerTrust.platformWith(ca.toString()).managers()));
        assertEquals(file, anchors(HarmonyBrokerTrust.ofFile(ca.toString()).managers()));
        assertEquals(before, platformAnchors());
    }

    private static Set<String> platformAnchors() throws Exception {
        TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        factory.init((KeyStore) null);
        return anchors(factory.getTrustManagers());
    }

    private static Set<String> anchors(TrustManager[] managers) throws Exception {
        Set<String> result = new HashSet<>();
        for (TrustManager manager : managers) {
            if (manager instanceof X509TrustManager trust) {
                for (Certificate certificate : trust.getAcceptedIssuers()) {
                    result.add(Base64.getEncoder().encodeToString(certificate.getEncoded()));
                }
            }
        }
        return result;
    }
}
