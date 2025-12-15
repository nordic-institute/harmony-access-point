package eu.domibus.core.pmode.provider.dynamicdiscovery;

import eu.europa.ec.dynamicdiscovery.model.SMPEndpoint;
import eu.europa.ec.dynamicdiscovery.model.SMPServiceMetadata;
import eu.europa.ec.dynamicdiscovery.model.SMPTransportProfile;
import eu.europa.ec.dynamicdiscovery.model.identifiers.SMPParticipantIdentifier;
import eu.europa.ec.dynamicdiscovery.model.identifiers.SMPProcessIdentifier;

import java.security.cert.X509Certificate;

public class DynamicDiscoveryFactoryTest {

    public static SMPEndpoint buildEndpoint(
            SMPProcessIdentifier processIdentifier,
            String transportProfile,
            String url,
            X509Certificate certificate) {

        return new SMPEndpoint.Builder()
                .addProcessIdentifier(processIdentifier)
                .address(url)
                .transportProfile(new SMPTransportProfile(transportProfile))
                .addCertificate(SMPEndpoint.DEFAULT_CERTIFICATE, certificate)
                .build();
    }

    public static String getAccessPointUrl(String partyName) {
        return "http://localhost:9090/" + partyName + "/msh";
    }
}
