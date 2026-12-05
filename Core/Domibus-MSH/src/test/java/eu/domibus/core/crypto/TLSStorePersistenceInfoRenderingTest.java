package eu.domibus.core.crypto;

import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.pki.KeystorePersistenceInfo;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.core.certificate.CertificateHelper;
import eu.domibus.core.certificate.HarmonyTlsResourceAuthority;
import eu.domibus.core.property.DomibusRawPropertyProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_KEYSTORE_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_PRIVATE_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_TRUSTSTORE_PASSWORD;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class TLSStorePersistenceInfoRenderingTest {

    private static final String CONNECTOR_KEYSTORE = "/security/tls-keystore.p12";

    private static final String CONNECTOR_TRUSTSTORE = "/security/tls-truststore.p12";

    @Mock
    DomibusPropertyProvider domibusPropertyProvider;

    @Mock
    DomibusRawPropertyProvider domibusRawPropertyProvider;

    @Mock
    DomainContextProvider domainContextProvider;

    @Mock
    CertificateHelper certificateHelper;

    @Mock
    HarmonyTlsResourceAuthority harmonyTlsResourceAuthority;

    private TLSMshKeyStorePersistenceInfoImpl keystoreInfo() {
        return new TLSMshKeyStorePersistenceInfoImpl(domibusPropertyProvider, domibusRawPropertyProvider,
                domainContextProvider, harmonyTlsResourceAuthority);
    }

    private TLSMshTrustStorePersistenceInfoImpl truststoreInfo() {
        return new TLSMshTrustStorePersistenceInfoImpl(domibusPropertyProvider, domibusRawPropertyProvider,
                domainContextProvider, certificateHelper, harmonyTlsResourceAuthority);
    }

    @Test
    public void passwordPresenceDistinguishesAbsenceFromWhitespace() {
        assertEquals("no password", KeystorePersistenceInfo.passwordPresence(null));
        assertEquals("no password", KeystorePersistenceInfo.passwordPresence(""));
        assertEquals("password set", KeystorePersistenceInfo.passwordPresence("   "));
    }

    @Test
    public void theKeyStoreInfoNeverRendersItsPassword() {
        lenient().when(domibusPropertyProvider.getProperty(any(), anyString())).thenReturn(CONNECTOR_KEYSTORE);
        lenient().when(domibusRawPropertyProvider.getRawPropertyValue(any(), anyString()))
                .thenReturn("tls-keystore-password");

        String rendered = keystoreInfo().toString();

        assertFalse(rendered.contains("tls-keystore-password"));
        assertTrue(rendered.endsWith("password set"));
    }

    @Test
    public void theTrustStoreInfoNeverRendersItsPassword() {
        lenient().when(domibusPropertyProvider.getProperty(any(), anyString())).thenReturn(CONNECTOR_TRUSTSTORE);
        lenient().when(domibusRawPropertyProvider.getRawPropertyValue(any(), anyString()))
                .thenReturn("tls-truststore-password");

        String rendered = truststoreInfo().toString();

        assertFalse(rendered.contains("tls-truststore-password"));
        assertTrue(rendered.endsWith("password set"));
    }

    @Test
    public void theKeyStoreInfoOnTheConnectorKeystoreIsServedThePlatformsCredentials() {
        when(domibusPropertyProvider.getProperty(any(), anyString())).thenReturn(CONNECTOR_KEYSTORE);
        when(harmonyTlsResourceAuthority.storeCredentialAt(CONNECTOR_KEYSTORE)).thenReturn(Optional.of("platform-credential"));
        when(harmonyTlsResourceAuthority.keyCredentialAt(CONNECTOR_KEYSTORE)).thenReturn(Optional.of("platform-key-credential"));

        assertEquals("platform-credential", keystoreInfo().getPassword());
        assertEquals("platform-key-credential", keystoreInfo().getKeyEntryPassword());
        verifyNoInteractions(domibusRawPropertyProvider);
    }

    @Test
    public void theKeyStoreInfoOnItsOwnStoreReadsItsOwnProperties() {
        when(domibusPropertyProvider.getProperty(any(), anyString())).thenReturn("/data/own-keystore.p12");
        when(harmonyTlsResourceAuthority.storeCredentialAt("/data/own-keystore.p12")).thenReturn(Optional.empty());
        when(harmonyTlsResourceAuthority.keyCredentialAt("/data/own-keystore.p12")).thenReturn(Optional.empty());
        when(domibusRawPropertyProvider.getRawPropertyValue(any(), eq(DOMIBUS_SECURITY_TLS_KEYSTORE_PASSWORD)))
                .thenReturn("own-store-password");
        when(domibusRawPropertyProvider.getRawPropertyValue(any(), eq(DOMIBUS_SECURITY_TLS_PRIVATE_PASSWORD)))
                .thenReturn("own-key-password");

        assertEquals("own-store-password", keystoreInfo().getPassword());
        assertEquals("own-key-password", keystoreInfo().getKeyEntryPassword());
    }

    @Test
    public void theTrustStoreInfoOnTheConnectorTruststoreIsServedThePlatformsCredential() {
        when(domibusPropertyProvider.getProperty(any(), anyString())).thenReturn(CONNECTOR_TRUSTSTORE);
        when(harmonyTlsResourceAuthority.storeCredentialAt(CONNECTOR_TRUSTSTORE)).thenReturn(Optional.of("platform-credential"));

        assertEquals("platform-credential", truststoreInfo().getPassword());
        verifyNoInteractions(domibusRawPropertyProvider);
    }

    @Test
    public void theTrustStoreInfoOnItsOwnStoreReadsItsOwnProperty() {
        when(domibusPropertyProvider.getProperty(any(), anyString())).thenReturn("/data/own-truststore.p12");
        when(harmonyTlsResourceAuthority.storeCredentialAt("/data/own-truststore.p12")).thenReturn(Optional.empty());
        when(domibusRawPropertyProvider.getRawPropertyValue(any(), eq(DOMIBUS_SECURITY_TLS_TRUSTSTORE_PASSWORD)))
                .thenReturn("own-truststore-password");

        assertEquals("own-truststore-password", truststoreInfo().getPassword());
    }
}
