package eu.domibus.core.certificate;

import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.core.property.DomibusRawPropertyProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_PASSWORD;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class TLSGenericTrustStorePersistenceInfoImplTest {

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

    private TLSGenericTrustStorePersistenceInfoImpl info() {
        return new TLSGenericTrustStorePersistenceInfoImpl(domibusPropertyProvider,
                domibusRawPropertyProvider, domainContextProvider, certificateHelper, harmonyTlsResourceAuthority);
    }

    @Test
    public void theInfoNeverRendersItsPassword() {
        lenient().when(domibusPropertyProvider.getProperty(anyString())).thenReturn(CONNECTOR_TRUSTSTORE);
        lenient().when(domibusRawPropertyProvider.getRawPropertyValue(anyString()))
                .thenReturn("external-truststore-password");

        String rendered = info().toString();

        assertFalse(rendered.contains("external-truststore-password"));
        assertTrue(rendered.endsWith("password set"));
    }

    @Test
    public void theInfoOnTheConnectorTruststoreIsServedThePlatformsCredential() {
        when(domibusPropertyProvider.getProperty(anyString())).thenReturn(CONNECTOR_TRUSTSTORE);
        when(harmonyTlsResourceAuthority.storeCredentialAt(CONNECTOR_TRUSTSTORE)).thenReturn(Optional.of("platform-credential"));

        assertEquals("platform-credential", info().getPassword());
        verifyNoInteractions(domibusRawPropertyProvider);
    }

    @Test
    public void theInfoOnItsOwnStoreReadsItsOwnProperty() {
        when(domibusPropertyProvider.getProperty(anyString())).thenReturn("/data/external-truststore.p12");
        when(harmonyTlsResourceAuthority.storeCredentialAt("/data/external-truststore.p12")).thenReturn(Optional.empty());
        when(domibusRawPropertyProvider.getRawPropertyValue(DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_PASSWORD))
                .thenReturn("own-truststore-password");

        assertEquals("own-truststore-password", info().getPassword());
    }
}
