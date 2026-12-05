package eu.domibus.core.property.encryption;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.property.encryption.PasswordEncryptionContext;
import eu.domibus.api.property.encryption.PasswordEncryptionSecret;
import eu.domibus.api.util.EncryptionUtil;
import eu.domibus.configuration.spi.DomibusConfigurationManagerSpi;
import eu.domibus.configuration.spi.DomibusConfigurationManagerSpiException;
import eu.domibus.core.configuration.DomibusConfigurationManagerSpiProvider;
import eu.domibus.core.util.backup.BackupService;
import mockit.*;
import mockit.integration.junit5.JMockitExtension;
import org.apache.commons.codec.binary.Base64;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import java.io.File;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * @author Cosmin Baciu
 * @since 4.1.1
 */
@SuppressWarnings({"ResultOfMethodCallIgnored", "unused"})
@ExtendWith(JMockitExtension.class)
public class PasswordDecryptionServiceImplTest {

    @Injectable
    protected DomainService domainService;

    @Injectable
    protected DomibusConfigurationService domibusConfigurationService;

    @Injectable
    protected DomibusPropertyProvider domibusPropertyProvider;

    @Injectable
    protected PasswordEncryptionDao passwordEncryptionDao;

    @Injectable
    protected EncryptionUtil encryptionUtil;

    @Injectable
    protected BackupService backupService;

    @Injectable
    PasswordDecryptionContextImpl passwordDecryptionContext;

    @Injectable
    DomainContextProvider domainContextProvider;

    @Injectable
    PasswordDecryptionHelper passwordDecryptionHelper;

    @Tested
    PasswordDecryptionServiceImpl passwordDecryptorService;

    @Test
    public void isValueEncryptedWithNonEncryptedValue() {
        Assertions.assertFalse(passwordDecryptorService.isValueEncrypted("nonEncrypted"));
    }

    @Test
    public void isValueEncrypted_blank() {
        assertFalse(passwordDecryptorService.isValueEncrypted(""));
    }

    @Test
    public void decryptProperty(@Injectable File encryptedKeyFile,
                                @Injectable PasswordEncryptionSecret secret,
                                @Injectable SecretKey secretKey,
                                @Injectable GCMParameterSpec secretKeySpec,
                                @Injectable DomibusConfigurationManagerSpi domibusConfigurationManagerSpi,
                                @Injectable Domain domain) {
        String propertyName = "myProperty";
        String encryptedFormatValue = PasswordEncryptionServiceImpl.ENC_START + "myValue" + PasswordEncryptionServiceImpl.ENC_END;

        new Expectations(passwordDecryptorService) {{
            new MockUp<DomibusConfigurationManagerSpiProvider>() {
                @Mock
                public DomibusConfigurationManagerSpi getConfigurationProvider() {
                    return domibusConfigurationManagerSpi;
                }
            };

            passwordDecryptionContext.getEncryptedKeyLocation(domain);
            result = "encryptedKeyFile";

            domibusConfigurationManagerSpi.exists("encryptedKeyFile");
            result = true;

            passwordDecryptorService.decryptProperty("encryptedKeyFile", propertyName, encryptedFormatValue);
        }};

        passwordDecryptorService.decryptProperty(domain, propertyName, encryptedFormatValue);

        new FullVerifications() {{
            passwordDecryptorService.decryptProperty("encryptedKeyFile", propertyName, encryptedFormatValue);
            times = 1;
        }};
    }

    @Test
    public void decryptProperty1(@Injectable PasswordEncryptionContext passwordEncryptionContext,
                                 @Injectable File encryptedKeyFile,
                                 @Injectable PasswordEncryptionSecret secret,
                                 @Injectable SecretKey secretKey,
                                 @Injectable GCMParameterSpec secretKeySpec,
                                 @Mocked Base64 base64) {
        String propertyName = "myProperty";
        String encryptedFormatValue = PasswordEncryptionServiceImpl.ENC_START + "myValue" + PasswordEncryptionServiceImpl.ENC_END;
        byte[] encryptedValue = new byte[2];

        new Expectations(passwordDecryptorService) {{
            passwordDecryptorService.isValueEncrypted(encryptedFormatValue);
            result = true;

            passwordEncryptionDao.getSecret("encryptedKeyFile");
            result = secret;

            secret.getSecretKey();
            result = "".getBytes();

            secret.getInitVector();
            result = "".getBytes();

            encryptedKeyFile.toString();
            result = "some_path";

            encryptionUtil.getSecretKey((byte[]) any);
            result = secretKey;

            encryptionUtil.getSecretKeySpec((byte[]) any);
            result = secretKeySpec;

            passwordDecryptorService.extractValueFromEncryptedFormat(encryptedFormatValue);
            result = "base64Value";

            Base64.decodeBase64("base64Value");
            result = encryptedValue;

            encryptionUtil.decrypt(encryptedValue, secretKey, secretKeySpec);
            result = "result";
        }};

        String actual = passwordDecryptorService.decryptProperty("encryptedKeyFile", propertyName, encryptedFormatValue);

        assertEquals("result", actual);

        new FullVerifications() {{
            encryptedKeyFile.toString(); times = 1;
        }};
    }

    @Test
    public void decryptProperty_notEncrypted(@Injectable PasswordEncryptionContext passwordEncryptionContext,
                                             @Injectable File encryptedKeyFile,
                                             @Injectable PasswordEncryptionSecret secret,
                                             @Injectable SecretKey secretKey,
                                             @Injectable GCMParameterSpec secretKeySpec) {
        String propertyName = "myProperty";
        String encryptedFormatValue = PasswordEncryptionServiceImpl.ENC_START + "myValue" + PasswordEncryptionServiceImpl.ENC_END;

        new Expectations(passwordDecryptorService) {{
            passwordDecryptorService.isValueEncrypted(encryptedFormatValue);
            result = false;
        }};

        String actual = passwordDecryptorService.decryptProperty("encryptedKeyFile", propertyName, encryptedFormatValue);

        assertEquals(encryptedFormatValue, actual);

        new FullVerifications() {
        };
    }

    @Test
    public void extractValueFromEncryptedFormat() {
        final String myValue = passwordDecryptorService.extractValueFromEncryptedFormat("ENC(myValue)");
        assertEquals("myValue", myValue);
    }

    /** An undetermined existence is reported as such, never as a missing key. */
    @Test
    public void decryptProperty_existenceCouldNotBeDetermined(@Injectable DomibusConfigurationManagerSpi domibusConfigurationManagerSpi,
                                                              @Injectable Domain domain) {
        DomibusConfigurationManagerSpiException uncertainty = new DomibusConfigurationManagerSpiException(
                "Could not tell whether there is anything at [encryptedKeyFile]");
        // the provider is installed outside the expectations block on purpose: an anonymous class
        // nested inside one captures the block's variables through it, which fails at link time
        new MockUp<DomibusConfigurationManagerSpiProvider>() {
            @Mock
            public DomibusConfigurationManagerSpi getConfigurationProvider() {
                return domibusConfigurationManagerSpi;
            }
        };
        new Expectations() {{
            passwordDecryptionContext.getEncryptedKeyLocation(domain);
            result = "encryptedKeyFile";

            domibusConfigurationManagerSpi.exists("encryptedKeyFile");
            result = uncertainty;
        }};

        String encryptedFormatValue = PasswordEncryptionServiceImpl.ENC_START + "myValue" + PasswordEncryptionServiceImpl.ENC_END;
        assertSame(uncertainty, Assertions.assertThrows(DomibusConfigurationManagerSpiException.class,
                () -> passwordDecryptorService.decryptProperty(domain, "myProperty", encryptedFormatValue)));

        new FullVerifications() {
        };
    }

}
