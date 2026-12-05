package eu.domibus.core.crypto;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.pki.SecurityProfileService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.util.DomibusStringUtil;
import org.junit.jupiter.api.Test;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class DomainSecurityProfileProviderTest {
    @Test
    void aSignaturePasswordOfSpacesIsPresent() {
        assertPasswordsOfSpaces(false);
    }

    @Test
    void anEncryptionPasswordOfSpacesIsPresent() {
        assertPasswordsOfSpaces(true);
    }

    private void assertPasswordsOfSpaces(boolean encryption) {
        Domain domain = new Domain("default", "Default");
        var properties = mock(DomibusPropertyProvider.class);
        var helper = mock(SecurityProfileHelper.class);
        when(helper.areSecurityProfilesDisabled(domain)).thenReturn(true);
        when(properties.getBooleanProperty(domain, DOMIBUS_SECURITY_SIGNATURE_ENABLED)).thenReturn(true);
        when(properties.getBooleanProperty(domain, DOMIBUS_SECURITY_ENCRYPTION_ENABLED)).thenReturn(encryption);
        when(properties.getProperty(domain, DOMIBUS_SECURITY_KEY_PRIVATE_ALIAS)).thenReturn("identity");
        when(properties.getProperty(domain, DOMIBUS_SECURITY_KEY_PRIVATE_PASSWORD)).thenReturn("   ");
        var provider = new DomainSecurityProfileProvider(domain, mock(SecurityProfileService.class),
                mock(SecurityProfileValidatorService.class), properties, helper, mock(DomibusStringUtil.class),
                mock(MessageSecurityPartsParser.class));
        provider.init();
        var configuration = provider.getSecurityProfileConfigurations().getFirst();
        assertEquals("   ", configuration.getSignaturePrivateKeyPassword());
        if (encryption) {
            assertEquals("   ", configuration.getEncryptionPrivateKeyPassword());
        }
    }
}
