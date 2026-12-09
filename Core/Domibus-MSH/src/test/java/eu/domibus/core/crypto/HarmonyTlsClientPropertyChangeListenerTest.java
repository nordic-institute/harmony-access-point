package eu.domibus.core.crypto;

import eu.domibus.api.crypto.TLSGenericCertificateManager;
import eu.domibus.api.crypto.TLSMshCertificateManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_LOCATION;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_TYPE;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_KEYSTORE_LOCATION;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_PRIVATE_ALIAS;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_PRIVATE_PASSWORD;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class HarmonyTlsClientPropertyChangeListenerTest {

    @Mock
    TLSMshCertificateManager tlsMshCertificateManager;

    @Mock
    TLSGenericCertificateManager tlsGenericCertificateManager;

    @InjectMocks
    HarmonyTlsClientPropertyChangeListener listener;

    @Test
    void theFiveClientPropertiesAreHandledAndAPropertyAnotherListenerCoversIsNot() {
        assertTrue(listener.handlesProperty(DOMIBUS_SECURITY_TLS_PRIVATE_PASSWORD));
        assertTrue(listener.handlesProperty(DOMIBUS_SECURITY_TLS_PRIVATE_ALIAS));
        assertTrue(listener.handlesProperty(DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_LOCATION));
        assertTrue(listener.handlesProperty(DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_PASSWORD));
        assertTrue(listener.handlesProperty(DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_TYPE.toUpperCase()));
        assertFalse(listener.handlesProperty(DOMIBUS_SECURITY_TLS_KEYSTORE_LOCATION));
    }

    @Test
    void aChangeOfTheMshClientsKeyResetsTheMshCacheAndNotTheGenericOne() {
        listener.propertyValueChanged("default", DOMIBUS_SECURITY_TLS_PRIVATE_ALIAS, "node");

        verify(tlsMshCertificateManager).resetTLSTruststore();
        verifyNoInteractions(tlsGenericCertificateManager);
    }

    @Test
    void aChangeOfTheGenericTruststoreResetsTheGenericCacheAndNotTheMshOne() {
        listener.propertyValueChanged("default", DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_LOCATION, "/data/external.p12");

        verify(tlsGenericCertificateManager).resetTLSTruststore();
        verifyNoInteractions(tlsMshCertificateManager);
    }
}
