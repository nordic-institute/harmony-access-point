package eu.domibus.core.property;

import eu.domibus.api.property.DomibusPropertyMetadata;
import eu.domibus.api.property.DomibusPropertyMetadata.Type;
import eu.domibus.ext.services.DomibusPropertyManagerExt;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_PROFILE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ExtendWith(MockitoExtension.class)
class HarmonyComposedPasswordMetadataTest {

    /** The four composed profile passwords: no registration of their own, a PASSWORD specialization. */
    private static final List<String> COMPOSED_PROFILE_PASSWORDS = List.of(
            DOMIBUS_SECURITY_PROFILE + ".rsa.key.private.sign.password",
            DOMIBUS_SECURITY_PROFILE + ".rsa.key.private.decrypt.password",
            DOMIBUS_SECURITY_PROFILE + ".ecc.key.private.sign.password",
            DOMIBUS_SECURITY_PROFILE + ".ecc.key.private.decrypt.password");

    @Mock
    DomibusPropertyManagerExt externalManager;

    @Mock
    NestedPropertiesManager nestedPropertiesManager;

    private GlobalPropertyMetadataManagerImpl manager;

    @BeforeEach
    void setUp() {
        manager = new GlobalPropertyMetadataManagerImpl(List.of(new CorePropertyMetadataManagerImpl()),
                List.of(externalManager), nestedPropertiesManager, new DomibusPropertyMetadataMapperImpl());
    }

    /**
     * The native registering path is what decryption and masking read, and it reaches the
     * specialization only through the delegation to the pure derivation: a merge that takes the
     * upstream body of the registering method whole would store the four profile passwords in
     * cleartext and show them unmasked, which the restored upstream test cannot catch because it
     * stubs that method. This case reads through the native path on the real registrations.
     */
    @Test
    void theNativeRegisteringPathKeepsTheComposedProfilePasswordsPasswordAndEncrypted() {
        for (String composedPassword : COMPOSED_PROFILE_PASSWORDS) {
            DomibusPropertyMetadata registered = manager.getPropertyMetadata(composedPassword);

            assertNotNull(registered, composedPassword);
            assertEquals(composedPassword, registered.getName());
            assertEquals(Type.PASSWORD.name(), registered.getType(), composedPassword);
            assertTrue(registered.isEncrypted(), composedPassword);
            assertFalse(registered.isComposable(), composedPassword);
            assertTrue(manager.allPropertyMetadataMap.containsKey(composedPassword), composedPassword);
        }
    }
}
