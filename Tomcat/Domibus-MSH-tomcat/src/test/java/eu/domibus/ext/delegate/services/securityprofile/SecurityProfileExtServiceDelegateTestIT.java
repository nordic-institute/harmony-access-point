package eu.domibus.ext.delegate.services.securityprofile;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.ext.domain.SecurityProfileConfigurationDTO;
import eu.domibus.ext.services.SecurityProfileExtService;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 *
 * @author Cosmin Baciu
 * @since 5.2
 */
public class SecurityProfileExtServiceDelegateTestIT extends AbstractTomcatTestIT {

    @Autowired
    SecurityProfileExtService securityProfileExtService;

    @Test
    public void getSecurityProfileConfiguration() {
        final SecurityProfileConfigurationDTO rsa = securityProfileExtService.getSecurityProfileConfiguration("rsa");
        Assertions.assertEquals("blue_gw", rsa.getSignaturePrivateKeyAlias());
        Assertions.assertEquals("blue_gw", rsa.getEncryptionPrivateKeyAlias());
        Assertions.assertEquals("rsa", rsa.getSecurityProfile().getCode());
        Assertions.assertEquals("IssuerSerial", rsa.getSignatureOutKeyIdentifier());
        Assertions.assertEquals("{}cid:Attachments;{Element}{http://www.w3.org/2003/05/soap-envelope}Body;{Element}{http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/}Messaging;", rsa.getSignatureOutSignedParts());
        Assertions.assertEquals("{}cid:Attachments;{Content}{http://www.w3.org/2003/05/soap-envelope}Body;", rsa.getEncryptionOutEncryptionParts());
        Assertions.assertTrue(rsa.isEncryptionEnabled());
        Assertions.assertTrue(rsa.isSignatureEnabled());
    }
}
