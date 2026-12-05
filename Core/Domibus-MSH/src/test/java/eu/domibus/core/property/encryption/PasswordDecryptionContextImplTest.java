package eu.domibus.core.property.encryption;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.core.property.PropertyRetrieveManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_PASSWORD_ENCRYPTION_KEY_LOCATION;
import static eu.domibus.api.property.encryption.PasswordEncryptionContextAbstract.ENCRYPTED_KEY;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PasswordDecryptionContextImplTest {

    private static final Domain RED = new Domain("red", "Red");

    @Mock
    PropertyRetrieveManager propertyRetrieveManager;

    @InjectMocks
    PasswordDecryptionContextImpl passwordDecryptionContext;

    @Test
    void aNoDomainReadResolvesTheBareGlobalNameAndNeverTheAmbientDomain() {
        when(propertyRetrieveManager.getGlobalOrDomainPropertyFromEnvironment(DOMIBUS_PASSWORD_ENCRYPTION_KEY_LOCATION, null))
                .thenReturn("/opt/harmony/security");

        assertEquals("/opt/harmony/security/" + ENCRYPTED_KEY,
                passwordDecryptionContext.getEncryptedKeyLocation(null));

        // the ambient-resolving overload would bring the caller's domain into the deployment scope,
        // so it is never called
        verify(propertyRetrieveManager, never()).getInternalProperty(anyString());
    }

    @Test
    void anExplicitDomainKeepsResolvingUnderThatDomain() {
        when(propertyRetrieveManager.getInternalProperty(RED, DOMIBUS_PASSWORD_ENCRYPTION_KEY_LOCATION))
                .thenReturn("/opt/harmony/red");

        assertEquals("/opt/harmony/red/" + ENCRYPTED_KEY,
                passwordDecryptionContext.getEncryptedKeyLocation(RED));
    }
}
