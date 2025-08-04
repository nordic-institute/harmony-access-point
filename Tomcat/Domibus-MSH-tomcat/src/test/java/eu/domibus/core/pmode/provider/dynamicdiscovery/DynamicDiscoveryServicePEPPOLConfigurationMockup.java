package eu.domibus.core.pmode.provider.dynamicdiscovery;

import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.core.certificate.CertificateTestUtils;
import eu.domibus.test.common.PKIUtil;
import eu.europa.ec.dynamicdiscovery.exception.TechnicalException;
import eu.europa.ec.dynamicdiscovery.model.SMPEndpoint;
import eu.europa.ec.dynamicdiscovery.model.SMPServiceMetadata;
import eu.europa.ec.dynamicdiscovery.model.identifiers.SMPProcessIdentifier;
import org.apache.commons.lang3.time.DateUtils;
import org.junit.jupiter.api.Assertions;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

import java.math.BigInteger;
import java.security.cert.X509Certificate;
import java.util.Calendar;
import java.util.HashMap;
import java.util.Map;

/**
 * @author Cosmin Baciu
 * @since 5.1.1
 */
@Configuration
public class DynamicDiscoveryServicePEPPOLConfigurationMockup {

    public static final Domain DOMAIN = new Domain("default", "default");

    public static final String FINAL_RECIPIENT1 = "0208:1111";
    public static final String FINAL_RECIPIENT2 = "0208:2222";
    public static final String FINAL_RECIPIENT3 = "0208:3333";
    public static final String FINAL_RECIPIENT4 = "0208:4444";
    public static final String FINAL_RECIPIENT5 = "0208:5555";

    public static final String FINAL_RECIPIENT10 = "0208:1010";
    public static final String FINAL_RECIPIENT20 = "0208:2000";
    public static final String FINAL_RECIPIENT_MULTIPLE_THREADS_FORMAT = "9925:%s";

    public static final String PARTY_NAME1 = "party1";
    public static final Long PARTY_NAME1_CERTIFICATE_SERIAL_NUMBER = 100L;
    public static final Long PARTY_NAME20_SIGNATURE_CERTIFICATE_SERIAL_NUMBER = 200000L;
    public static final Long PARTY_NAME20_ENCRYPTION_CERTIFICATE_SERIAL_NUMBER = 300000L;
    public static final String PARTY_NAME_MULTIPLE_THREADS_CERTIFICATE_SERIAL_NUMBER_FORMAT = "1000%s";
    public static final String PARTY_NAME2 = "party2";
    public static final String PARTY_NAME3 = "party3";

    public static final String PARTY_NAME4 = "party4";

    public static final String PARTY_NAME5 = "partyConfiguredInPmode";
    public static final String PARTY_NAME6 = "domibus-dyn-disc-party";
    public static final String PARTY_NAME7 = "domibus-dyn-disc-party-with-party-name-not-matching-certificate-cn";

    public static final String PARTY_NAME_20 = "party20";

    public static final String PARTY_NAME_MULTIPLE_THREADS_FORMAT = "threadParty%s";
    public static final Long PARTY_NAME2_CERTIFICATE_SERIAL_NUMBER = 200L;
    public static final String TRANSPORT_PROFILE = "peppol-transport-as4-v2_0";
    public static final String BDXR_TRANSPORT_PROFILE_AS4_20 = "bdxr-transport-ebms3-as4-v2p0";
    public static final SMPProcessIdentifier PROCESS_IDENTIFIER = new SMPProcessIdentifier("bdx:noprocess", "tc1");
    private static final String SIGNATURE_TYPE_CODE = "http://www.w3.org/2002/03/xkms#Signature";
    private static final String ENCRYPTION_TYPE_CODE = "http://www.w3.org/2002/03/xkms#Encryption";

    public static Map<String, FinalRecipientConfiguration> participantConfigurations = new HashMap<>();

    @Bean
    public Domain myDomain() {
        return DOMAIN;
    }

    @Primary
    @Bean
    public DynamicDiscoveryServicePEPPOL dynamicDiscoveryServicePEPPOL() {
        PKIUtil pkiUtil = new PKIUtil();
        //we create the certificate for party 1 and party 2 Access Points
        final X509Certificate party1Certificate = pkiUtil.createCertificateWithSubject(BigInteger.valueOf(PARTY_NAME1_CERTIFICATE_SERIAL_NUMBER), "CN=" + PARTY_NAME1 + ",OU=Domibus,O=eDelivery,C=EU");
        final X509Certificate party2Certificate = pkiUtil.createCertificateWithSubject(BigInteger.valueOf(PARTY_NAME2_CERTIFICATE_SERIAL_NUMBER), "CN=" + PARTY_NAME2 + ",OU=Domibus,O=eDelivery,C=EU");
        final X509Certificate expiredCertificate = pkiUtil.createCertificateWithSubject(BigInteger.valueOf(300L), "CN=" + PARTY_NAME3 + ",OU=Domibus,O=eDelivery,C=EU", DateUtils.addDays(Calendar.getInstance().getTime(), -30), DateUtils.addDays(Calendar.getInstance().getTime(), -20));
        final X509Certificate party4Certificate = pkiUtil.createCertificateWithSubject(BigInteger.valueOf(PARTY_NAME2_CERTIFICATE_SERIAL_NUMBER), "CN=" + PARTY_NAME4 + ",OU=Domibus,O=eDelivery,C=EU");
        final X509Certificate party6Certificate = pkiUtil.createCertificateWithSubject(BigInteger.valueOf(600L), "CN=" + PARTY_NAME6 + ",OU=Domibus,O=eDelivery,C=EU");
        final X509Certificate party7Certificate = pkiUtil.createCertificateWithSubject(BigInteger.valueOf(600L), "CN=domibus-dyn-disc-party-with-different-cn,OU=Domibus,O=eDelivery,C=EU");

        final X509Certificate blueGw = CertificateTestUtils.loadCertificateFromJKSFile(DynamicDiscoveryServiceTestIT.KEYSTORES_GATEWAY_TRUSTSTORE_DYN_DISC_JKS, "blue_gw", DynamicDiscoveryServiceTestIT.KEYSTORES_GATEWAY_TRUSTSTORE_DYN_DISC_JKS_PASSWORD);
        addParticipantConfiguration(FINAL_RECIPIENT10, "blue_gw", TRANSPORT_PROFILE, PROCESS_IDENTIFIER, blueGw);

        //final recipient 1 and 2 are configured on party1 Access Point
        addParticipantConfiguration(FINAL_RECIPIENT1, PARTY_NAME1, TRANSPORT_PROFILE, PROCESS_IDENTIFIER, party1Certificate);
        addParticipantConfiguration(FINAL_RECIPIENT2, PARTY_NAME1, TRANSPORT_PROFILE, PROCESS_IDENTIFIER, party1Certificate);

        //final recipient 3 is configured on party2 Access Point
        addParticipantConfiguration(FINAL_RECIPIENT3, PARTY_NAME2, TRANSPORT_PROFILE, PROCESS_IDENTIFIER, party2Certificate);

        //final recipient 4 is configured on party3 Access Point; certificate is expired
        addParticipantConfiguration(FINAL_RECIPIENT4, PARTY_NAME3, TRANSPORT_PROFILE, PROCESS_IDENTIFIER, expiredCertificate);

        //final recipient 5 is configured on party4 Access Point
        addParticipantConfiguration(FINAL_RECIPIENT5, PARTY_NAME4, TRANSPORT_PROFILE, PROCESS_IDENTIFIER, party4Certificate);

        //PARTY_NAME6 is configured on party6 Access Point
        //we add the configuration with PARTY_NAME6 identifier instead of final recipient because the dynamic discovery identifier is based on the party name
        addParticipantConfiguration(PARTY_NAME6, PARTY_NAME6, TRANSPORT_PROFILE, PROCESS_IDENTIFIER, party6Certificate);
        addParticipantConfiguration(PARTY_NAME7, PARTY_NAME7, TRANSPORT_PROFILE, PROCESS_IDENTIFIER, party7Certificate);//PARTY_NAME6 with a certificate with a different CN than the party name

        Map<String, X509Certificate> finalRecipient20Certificates = new HashMap<>();
        final X509Certificate part20SignatureCertificate = pkiUtil.createCertificateWithSubject(BigInteger.valueOf(PARTY_NAME20_SIGNATURE_CERTIFICATE_SERIAL_NUMBER), "CN=" + PARTY_NAME_20 + ",OU=Domibus,O=eDelivery,C=EU");
        final X509Certificate part20EncryptionCertificate = pkiUtil.createCertificateWithSubject(BigInteger.valueOf(PARTY_NAME20_ENCRYPTION_CERTIFICATE_SERIAL_NUMBER), "CN=" + PARTY_NAME_20 + ",OU=Domibus,O=eDelivery,C=EU");
        finalRecipient20Certificates.put(SIGNATURE_TYPE_CODE, part20SignatureCertificate);
        finalRecipient20Certificates.put(ENCRYPTION_TYPE_CODE, part20EncryptionCertificate);
        addParticipantConfiguration(FINAL_RECIPIENT20, PARTY_NAME_20, BDXR_TRANSPORT_PROFILE_AS4_20, PROCESS_IDENTIFIER, finalRecipient20Certificates);

        return new DynamicDiscoveryServicePEPPOL() {

            @Override
            protected SMPEndpoint discoverEndpoint(String dynamicDiscoveryIdentifierValue, String dynamicDiscoveryIdentifierType, String documentId, String processId, String processIdScheme) {
                final FinalRecipientConfiguration configuration = participantConfigurations.get(dynamicDiscoveryIdentifierValue);
                if (configuration == null) {
                    throw new DomibusCoreException(DomibusCoreErrorCode.DOM_001, "Could not find the configuration for dynamic discovery identifier [" + dynamicDiscoveryIdentifierValue + "]");
                }
                return configuration.getEndpoint();
            }
        };
    }

    public static void addParticipantConfiguration(String finalRecipient,
                                                   String partyName,
                                                   String transportProfile,
                                                   SMPProcessIdentifier processIdentifier,
                                                   X509Certificate certificate) {
        final String accessPointUrl = DynamicDiscoveryFactoryTest.getAccessPointUrl(partyName);
        SMPEndpoint serviceEndpoint = DynamicDiscoveryFactoryTest.buildEndpoint(
                processIdentifier,
                transportProfile,
                accessPointUrl,
                certificate);
        FinalRecipientConfiguration configuration = new FinalRecipientConfiguration(certificate, serviceEndpoint, partyName);
        participantConfigurations.put(finalRecipient, configuration);
    }

    public static void addParticipantConfiguration(String finalRecipient,
                                                   String partyName,
                                                   String transportProfile,
                                                   SMPProcessIdentifier processIdentifier,
                                                   Map<String, X509Certificate> certificates) {
        final String accessPointUrl = DynamicDiscoveryFactoryTest.getAccessPointUrl(partyName);
        SMPEndpoint smpEndpoint = DynamicDiscoveryFactoryTest.buildEndpointWithMultipleCertificates(processIdentifier, transportProfile, accessPointUrl, certificates);
        X509Certificate signatureCertificate = certificates.get(SIGNATURE_TYPE_CODE);
        Assertions.assertNotNull(signatureCertificate);
        FinalRecipientConfiguration configuration = new FinalRecipientConfiguration(signatureCertificate, smpEndpoint, partyName);
        participantConfigurations.put(finalRecipient, configuration);
    }
}
