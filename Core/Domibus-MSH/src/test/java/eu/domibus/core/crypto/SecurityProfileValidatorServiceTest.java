package eu.domibus.core.crypto;

import eu.domibus.api.pki.MultiDomainCryptoService;
import eu.domibus.api.pki.SecurityProfileService;
import eu.domibus.api.pmode.ValidationIssue;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.security.CertificatePurpose;
import eu.domibus.api.security.SecurityProfile;
import eu.domibus.core.pmode.provider.PModeProvider;
import eu.domibus.test.common.PKIUtil;
import mockit.Injectable;
import mockit.Tested;
import mockit.integration.junit5.JMockitExtension;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigInteger;
import java.security.*;
import java.security.cert.CertificateEncodingException;
import java.security.cert.X509Certificate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SecurityProfileValidatorServiceTest {

    @InjectMocks
    SecurityProfileValidatorService securityProfileValidatorService;

    @Mock
    protected DomibusPropertyProvider domibusPropertyProvider;
    @Mock
    protected SecurityProfileService securityProfileService;

    protected SecurityProfileHelper securityProfileHelper =
            spy(new SecurityProfileHelper(null, null, null, null));

    protected X509Certificate certificate;
    protected SecurityProfile securityProfile;

    PKIUtil pkiUtil;
    private String alias;

    @BeforeEach
    void setUp() {
        alias = "alias";

        pkiUtil = new PKIUtil();
        securityProfile = new SecurityProfile("code", "name", 3);
        Security.addProvider(new org.bouncycastle.jce.provider.BouncyCastleProvider());
    }

    @Test
    void validateCertificateType_DECRYPT() throws CertificateEncodingException, SignatureException, NoSuchAlgorithmException, NoSuchProviderException, InvalidKeyException {

        X509Certificate certificate1 = pkiUtil.createCertificate(BigInteger.ONE, null);

        doReturn(Boolean.FALSE).when(securityProfileHelper).areSecurityProfilesDisabled();
        when(securityProfileService.extractCertificatePurpose(alias)).thenReturn(CertificatePurpose.DECRYPT);
        when(domibusPropertyProvider.getProperty("domibus.security.profile.code.key.private.decrypt.type")).thenReturn("XDH,1.3.101.112,1.3.101.110");

        List<ValidationIssue> validationIssues = securityProfileValidatorService.validateCertificateType(
                alias,
                certificate1,
                securityProfile,
                StoreType.KEYSTORE);

        assertEquals("Invalid [DECRYPT] certificate type in [KEYSTORE] with alias: [alias] used in security profile: [SecurityProfile[profileCode=code,profileName=name,order=3]]. Property name: [domibus.security.profile.code.key.private.decrypt.type], Algorithms allowed: [[XDH, 1.3.101.112, 1.3.101.110]]",
                validationIssues.getFirst().getMessage());
    }

    @Test
    void validateCertificateType_SIGN() throws CertificateEncodingException, SignatureException, NoSuchAlgorithmException, NoSuchProviderException, InvalidKeyException {

        X509Certificate certificate1 = pkiUtil.createCertificate(BigInteger.ONE, null);

        doReturn(Boolean.FALSE).when(securityProfileHelper).areSecurityProfilesDisabled();
        when(securityProfileService.extractCertificatePurpose(alias)).thenReturn(CertificatePurpose.SIGN);
        when(domibusPropertyProvider.getProperty("domibus.security.profile.code.key.private.sign.type")).thenReturn("XDH,1.3.101.112,1.3.101.110");

        List<ValidationIssue> validationIssues = securityProfileValidatorService.validateCertificateType(
                alias,
                certificate1,
                securityProfile,
                StoreType.KEYSTORE);

        assertEquals("Invalid [SIGN] certificate type in [KEYSTORE] with alias: [alias] used in security profile: [SecurityProfile[profileCode=code,profileName=name,order=3]]. Property name: [null], Algorithms allowed: [[XDH, 1.3.101.112, 1.3.101.110]]",
                validationIssues.getFirst().getMessage());
    }
}