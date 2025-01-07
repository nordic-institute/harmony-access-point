package eu.domibus.core.crypto;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.security.SecurityProfile;
import eu.domibus.api.security.SecurityProfileMetadata;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

public class SecurityProfileServiceImplTestIT extends AbstractTomcatTestIT {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(SecurityProfileServiceImplTestIT.class);

    @Autowired
    SecurityProfileServiceImpl securityProfileService;

    @Test
    public void getSecurityProfileBasedOnWSSecurityMetadataWithRsa() {
        SecurityProfileMetadata securityProfileMetadata = new SecurityProfileMetadata();
        securityProfileMetadata.setSignatureAlgorithm("http://www.w3.org/2001/04/xmldsig-more#rsa-sha256");
        securityProfileMetadata.setEncryptionKeyTransportAlgorithm("http://www.w3.org/2009/xmlenc11#rsa-oaep");
        securityProfileMetadata.setEncryptionMGFAlgorithm("http://www.w3.org/2009/xmlenc11#mgf1sha256");
        securityProfileMetadata.setEncryptionDigestAlgorithm("http://www.w3.org/2001/04/xmlenc#sha256");
        final SecurityProfile securityProfileBasedOnWSSecurityMetadata = securityProfileService.getSecurityProfileBasedOnWSSecurityMetadata(securityProfileMetadata);
        Assertions.assertEquals("rsa", securityProfileBasedOnWSSecurityMetadata.getCode());
    }

    @Test
    public void getSecurityProfileBasedOnWSSecurityMetadataWithEcdsa() {
        SecurityProfileMetadata securityProfileMetadata = new SecurityProfileMetadata();
        securityProfileMetadata.setSignatureAlgorithm("http://www.w3.org/2001/04/xmldsig-more#ecdsa-sha256");
        securityProfileMetadata.setEncryptionKeyTransportAlgorithm("http://www.w3.org/2009/xmlenc11#rsa-oaep");
        securityProfileMetadata.setEncryptionMGFAlgorithm("http://www.w3.org/2009/xmlenc11#mgf1sha256");
        securityProfileMetadata.setEncryptionDigestAlgorithm("http://www.w3.org/2001/04/xmlenc#sha256");
        final SecurityProfile securityProfileBasedOnWSSecurityMetadata = securityProfileService.getSecurityProfileBasedOnWSSecurityMetadata(securityProfileMetadata);
        Assertions.assertEquals("rsa", securityProfileBasedOnWSSecurityMetadata.getCode());
    }

    @Test
    public void getSecurityProfileBasedOnWSSecurityMetadataWithX25519() {
        SecurityProfileMetadata securityProfileMetadata = new SecurityProfileMetadata();
        securityProfileMetadata.setSignatureAlgorithm("http://www.w3.org/2021/04/xmldsig-more#eddsa-ed25519");
        securityProfileMetadata.setEncryptionKeyAgreementMethod("http://www.w3.org/2021/04/xmldsig-more#x25519");
        securityProfileMetadata.setEncryptionKeyDerivationFunction("http://www.w3.org/2021/04/xmldsig-more#hkdf");
        final SecurityProfile securityProfileBasedOnWSSecurityMetadata = securityProfileService.getSecurityProfileBasedOnWSSecurityMetadata(securityProfileMetadata);
        Assertions.assertEquals("x25519_eddsa", securityProfileBasedOnWSSecurityMetadata.getCode());
    }
}
