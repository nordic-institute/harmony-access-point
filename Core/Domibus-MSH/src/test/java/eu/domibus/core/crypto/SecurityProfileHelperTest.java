package eu.domibus.core.crypto;

import eu.domibus.api.security.SecurityProfileConfiguration;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class SecurityProfileHelperTest {

    @InjectMocks
    SecurityProfileHelper securityProfileHelper;

    @Test
    void returnsTrue_whenEncryptionPartsContainsSoap12BodyQName() {
        boolean enabled = securityProfileHelper.isSoapBodyEncryptionEnabled("x;y;{http://www.w3.org/2003/05/soap-envelope}Body;z");

        Assertions.assertTrue(enabled);
    }

    @Test
    void returnsFalse_whenEncryptionPartsDoesNotContainSoap12BodyQName() {
        boolean enabled = securityProfileHelper.isSoapBodyEncryptionEnabled("x;y;{urn:other}Body;{http://www.w3.org/2003/05/soap-envelope}Header");

        assertFalse(enabled);
    }

    @Test
    void returnsFalse_whenEncryptionPartsIsNull() {
        boolean enabled = securityProfileHelper.isSoapBodyEncryptionEnabled(null);

        assertFalse(enabled);
    }
}
