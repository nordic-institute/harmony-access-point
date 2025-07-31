package eu.domibus.core.pmode.provider.dynamicdiscovery;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.security.AuthenticationException;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.exception.ConfigurationException;
import eu.domibus.test.common.PKIUtil;
import eu.europa.ec.dynamicdiscovery.exception.TechnicalException;
import eu.europa.ec.dynamicdiscovery.model.SMPEndpoint;
import eu.europa.ec.dynamicdiscovery.model.identifiers.SMPProcessIdentifier;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.time.DateUtils;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

import java.math.BigInteger;
import java.security.cert.X509Certificate;
import java.util.Calendar;

import static eu.domibus.core.crypto.MultiDomainCryptoServiceImpl.DOMIBUS_KEYSTORE_NAME;
import static eu.domibus.core.crypto.MultiDomainCryptoServiceImpl.DOMIBUS_TRUSTSTORE_NAME;

/**
 * @author François Gautier
 * @version 5.1
 * @since 27-12-22
 */
public class DynamicDiscoveryServiceOASISIT extends AbstractTomcatTestIT {

    private static SMPEndpoint endpoint;
    private static SMPEndpoint expired_endpoint;
    private static SMPEndpoint emptyCertificate_endpoint;



    @Configuration
    static class ContextConfiguration {
        @Primary
        @Bean
        public DynamicDiscoveryServiceOASIS dynamicDiscoveryServiceOASIS() {
            return new DynamicDiscoveryServiceOASIS() {

                @Override
                protected SMPEndpoint discoverEndpoint(String dynamicDiscoveryIdentifierValue, String dynamicDiscoveryIdentifierType, String documentId, String processId, String processIdScheme) throws TechnicalException {
                    if (StringUtils.contains(dynamicDiscoveryIdentifierValue, "expired")) {
                        return expired_endpoint;
                    }
                    if (StringUtils.contains(dynamicDiscoveryIdentifierValue, "empty_cert")) {
                        return emptyCertificate_endpoint;
                    }
                    return endpoint;
                }
            };
        }
    }

    @Autowired
    private DynamicDiscoveryServiceOASIS dynamicDiscoveryServiceOASIS;

    @BeforeAll
    public static void beforeClass() {
        PKIUtil pkiUtil = new PKIUtil();
        final X509Certificate expiredCertificate = pkiUtil.createCertificateWithSubject(BigInteger.valueOf(300L), "CN=" + "party2" + ",OU=Domibus,O=eDelivery,C=EU", DateUtils.addDays(Calendar.getInstance().getTime(), -30), DateUtils.addDays(Calendar.getInstance().getTime(), -20));

        expired_endpoint = DynamicDiscoveryFactoryTest.buildEndpoint(
                new SMPProcessIdentifier("urn:epsosPatientService::List", "ehealth-procid-qns"),
                "bdxr-transport-ebms3-as4-v1p0",
                "http://localhost",
                expiredCertificate);

        emptyCertificate_endpoint = DynamicDiscoveryFactoryTest.buildEndpoint(
                new SMPProcessIdentifier("urn:epsosPatientService::List", "ehealth-procid-qns"),
                "bdxr-transport-ebms3-as4-v1p0",
                "http://localhost",
                null);
    }

    @BeforeEach
    public void setUp() throws Exception {
        uploadPMode(SERVICE_PORT);
        createStore(DOMIBUS_TRUSTSTORE_NAME, "keystores/gateway_truststore.jks");
        createStore(DOMIBUS_KEYSTORE_NAME, "keystores/gateway_keystore.jks");
    }

    @Test
    public void lookupInformation_expired() {
        Assertions.assertThrows(AuthenticationException.class, () -> {
            dynamicDiscoveryServiceOASIS.lookupInformation("domain",
                    "participantId_expired",
                    "participantIdScheme",
                    "scheme::value",
                    "urn:epsosPatientService::List",
                    "ehealth-procid-qns");
        });
    }

    @Test
    public void lookupInformation_emptyCert() {
        Assertions.assertThrows(ConfigurationException.class, () -> {
            dynamicDiscoveryServiceOASIS.lookupInformation("domain",
                    "participantId_empty_cert",
                    "participantIdScheme",
                    "scheme::value",
                    "urn:epsosPatientService::List",
                    "ehealth-procid-qns");
        });
    }
}
