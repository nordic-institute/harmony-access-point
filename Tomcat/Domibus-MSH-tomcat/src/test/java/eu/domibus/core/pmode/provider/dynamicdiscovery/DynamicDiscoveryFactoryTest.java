package eu.domibus.core.pmode.provider.dynamicdiscovery;

import eu.europa.ec.dynamicdiscovery.model.SMPEndpoint;
import eu.europa.ec.dynamicdiscovery.model.SMPTransportProfile;
import eu.europa.ec.dynamicdiscovery.model.identifiers.SMPProcessIdentifier;

import java.security.cert.X509Certificate;
import java.util.HashMap;
import java.util.Map;

public class DynamicDiscoveryFactoryTest {

    public static SMPEndpoint buildEndpointWithMultipleCertificates(
            SMPProcessIdentifier processIdentifier,
            String transportProfile,
            String url,
            Map<String, X509Certificate> certificates) {
        return new SMPEndpoint.Builder()
                .addProcessIdentifier(processIdentifier)
                .transportProfile(new SMPTransportProfile(transportProfile))
                .address(url)
                .addCertificates(certificates)
                .build();
    }

    public static SMPEndpoint buildEndpoint(
            SMPProcessIdentifier processIdentifier,
            String transportProfile,
            String url,
            X509Certificate certificate) {
        Map<String, X509Certificate> certificates = new HashMap<>();
        if(certificate != null) {
            certificates.put(SMPEndpoint.DEFAULT_CERTIFICATE, certificate);
        }
        return buildEndpointWithMultipleCertificates(processIdentifier, transportProfile, url, certificates);
    }

    public static String getAccessPointUrl(String partyName) {
        return "http://localhost:9090/" + partyName + "/msh";
    }
}
