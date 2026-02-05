package eu.domibus.core.property.encryption;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.property.encryption.PasswordEncryptionContext;
import eu.domibus.api.property.encryption.PasswordEncryptionResult;
import eu.domibus.api.property.encryption.PasswordEncryptionSecret;
import eu.domibus.api.util.EncryptionUtil;
import eu.domibus.configuration.spi.DomibusConfigurationManagerSpi;
import eu.domibus.configuration.spi.DomibusResource;
import eu.domibus.core.configuration.DomibusConfigurationManagerSpiProvider;
import eu.domibus.core.property.DomibusRawPropertyProvider;
import eu.domibus.core.spring.DomibusResourceUtil;
import eu.domibus.core.util.DomibusEncryptionException;
import eu.domibus.core.util.backup.BackupService;
import mockit.*;
import mockit.integration.junit5.JMockitExtension;
import org.apache.commons.codec.binary.Base64;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.ObjectProvider;

import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

/**
 * @author Cosmin Baciu
 * @since 4.1.1
 */
@SuppressWarnings({"ResultOfMethodCallIgnored", "DataFlowIssue", "unused"})
@ExtendWith(JMockitExtension.class)
public class PasswordEncryptionServiceImplTest {

    @Injectable
    protected DomainService domainService;

    @Injectable
    protected DomibusPropertyProvider domibusPropertyProvider;

    @Injectable
    protected PasswordEncryptionDao passwordEncryptionDao;

    @Injectable
    protected EncryptionUtil encryptionUtil;

    @Injectable
    protected BackupService backupService;

    @Injectable
    protected ObjectProvider<DomibusPropertyEncryptionNotifier> domibusPropertyEncryptionListenerDelegate;

    @Injectable
    protected ObjectProvider<PasswordEncryptionContextFactory> passwordEncryptionContextFactory;

    @Injectable
    PasswordDecryptionHelper passwordDecryptionHelper;

    @Injectable
    DomainContextProvider domainContextProvider;

    @Injectable
    DomibusRawPropertyProvider domibusRawPropertyProvider;

    @Tested
    PasswordEncryptionServiceImpl passwordEncryptionService;

    @Injectable
    DomibusPropertyEncryptionNotifier domibusPropertyEncryptionListenerDelegateObject;

    @Injectable
    PasswordEncryptionContextFactory passwordEncryptionContextFactoryObject;

    @Test
    @Disabled
    public void encryptPasswordsNonMultitenancy(@Injectable PasswordEncryptionContext passwordEncryptionContext) {
        new Expectations(passwordEncryptionService) {{
            passwordEncryptionContextFactory.getObject();
            result = passwordEncryptionContextFactoryObject;

            passwordEncryptionContextFactoryObject.getPasswordEncryptionContext(null);
            result = passwordEncryptionContext;

            domibusPropertyProvider.isMultiTenantAware();
            result = false;

            passwordEncryptionService.encryptPasswords(passwordEncryptionContext);
        }};

        passwordEncryptionService.encryptPasswords();

        new FullVerifications() {{
            domainContextProvider.clearCurrentDomain();

            domibusPropertyEncryptionListenerDelegate.getObject().signalEncryptPasswords();
            times = 1;
        }};
    }

    @Test
    @Disabled
    public void encryptPasswordsMultitenancy(@Injectable Domain domain1,
                                             @Injectable Domain domain2,
                                             @Injectable PasswordEncryptionContext passwordEncryptionContext) {
        List<Domain> domains = new ArrayList<>();
        domains.add(domain1);
        domains.add(domain2);

        new Expectations(passwordEncryptionService) {{
            domibusPropertyProvider.isMultiTenantAware();
            result = true;

            domainService.getDomains();
            result = domains;

            passwordEncryptionContextFactory.getObject();
            result = passwordEncryptionContextFactoryObject;

            passwordEncryptionContextFactoryObject.getPasswordEncryptionContext((Domain) any);
            result = passwordEncryptionContext;

            passwordEncryptionService.encryptPasswords(passwordEncryptionContext);
            times = 3;
        }};

        passwordEncryptionService.encryptPasswords();

        new FullVerifications() {{
            domainService.getDomains();
            times = 1;

            domainContextProvider.clearCurrentDomain();
            times = 3;

            domainContextProvider.setCurrentDomain(domain1);
            times = 1;

            domainContextProvider.setCurrentDomain(domain2);
            times = 1;

            domibusPropertyEncryptionListenerDelegate.getObject().signalEncryptPasswords();
            times = 1;
        }};
    }

    @Test
    public void isValueEncryptedWithNonEncryptedValue() {
        Assertions.assertFalse(passwordEncryptionService.isValueEncrypted("nonEncrypted"));
    }

    @Test
    public void isValueEncrypted_blank() {
        assertFalse(passwordEncryptionService.isValueEncrypted(""));
    }

    @Test
    public void encryptPasswordsIfConfigured(@Injectable PasswordEncryptionContext passwordEncryptionContext,
                                             @Injectable PasswordEncryptionSecret secret,
                                             @Injectable byte[] secretKeyValue,
                                             @Injectable byte[] initVectorValue,
                                             @Injectable SecretKey secretKey,
                                             @Injectable DomibusConfigurationManagerSpi domibusConfigurationManagerSpi,
                                             @Injectable GCMParameterSpec secretKeySpec) {
        String propertyName1 = "property1";

        String propertyName2 = "property2";

        List<String> propertiesToEncrypt = new ArrayList<>();
        propertiesToEncrypt.add(propertyName1);
        propertiesToEncrypt.add(propertyName2);

        new Expectations(passwordEncryptionService) {{
            new MockUp<DomibusConfigurationManagerSpiProvider>() {
                @Mock
                public DomibusConfigurationManagerSpi getConfigurationProvider() {
                    return domibusConfigurationManagerSpi;
                }
            };
            passwordEncryptionContext.isPasswordEncryptionActive();
            result = true;

            passwordEncryptionContext.getPropertiesToEncrypt();
            result = propertiesToEncrypt;

            passwordEncryptionContext.getEncryptedKeyLocation();
            result = "encryptedKeyFile";

            domibusConfigurationManagerSpi.exists("encryptedKeyFile");
            result = true;

            passwordEncryptionDao.getSecret("encryptedKeyFile");
            result = secret;

            secret.getSecretKey();
            result = secretKeyValue;

            encryptionUtil.getSecretKey(secret.getSecretKey());
            result = secretKey;

            secret.getInitVector();
            result = initVectorValue;

            encryptionUtil.getSecretKeySpec(secret.getInitVector());
            result = secretKeySpec;

            passwordEncryptionService.encryptProperties(passwordEncryptionContext, propertiesToEncrypt, secretKey, secretKeySpec);
            result = new ArrayList<>();

            passwordEncryptionService.replacePropertiesInFile(passwordEncryptionContext, withAny(List.of()));

        }};

        passwordEncryptionService.encryptPasswords(passwordEncryptionContext);

        new FullVerifications() {
        };
    }

    @Test
    public void encryptPasswordsIfConfigured_encryptedFileDoesntExists(@Injectable PasswordEncryptionContext passwordEncryptionContext,
                                                                       @Injectable PasswordEncryptionSecret secret,
                                                                       @Injectable byte[] secretKeyValue,
                                                                       @Injectable byte[] initVectorValue,
                                                                       @Injectable SecretKey secretKey,
                                                                       @Injectable DomibusConfigurationManagerSpi domibusConfigurationManagerSpi,
                                                                       @Injectable GCMParameterSpec secretKeySpec) {
        String propertyName1 = "property1";

        String propertyName2 = "property2";

        List<String> propertiesToEncrypt = new ArrayList<>();
        propertiesToEncrypt.add(propertyName1);
        propertiesToEncrypt.add(propertyName2);

        new Expectations(passwordEncryptionService) {{
            new MockUp<DomibusConfigurationManagerSpiProvider>() {
                @Mock
                public DomibusConfigurationManagerSpi getConfigurationProvider() {
                    return domibusConfigurationManagerSpi;
                }
            };
            passwordEncryptionContext.isPasswordEncryptionActive();
            result = true;

            passwordEncryptionContext.getPropertiesToEncrypt();
            result = propertiesToEncrypt;

            passwordEncryptionContext.getEncryptedKeyLocation();
            result = "encryptedKeyFile";

            domibusConfigurationManagerSpi.exists("encryptedKeyFile");
            result = false;

            passwordEncryptionDao.createSecret("encryptedKeyFile");
            result = secret;

            secret.getSecretKey();
            result = secretKeyValue;

            encryptionUtil.getSecretKey(secret.getSecretKey());
            result = secretKey;

            secret.getInitVector();
            result = initVectorValue;

            encryptionUtil.getSecretKeySpec(secret.getInitVector());
            result = secretKeySpec;

            passwordEncryptionService.encryptProperties(passwordEncryptionContext, propertiesToEncrypt, secretKey, secretKeySpec);
            result = new ArrayList<>();

            passwordEncryptionService.replacePropertiesInFile(passwordEncryptionContext, withAny(List.of()));

        }};

        passwordEncryptionService.encryptPasswords(passwordEncryptionContext);

        new FullVerifications() {
        };
    }

    @Test
    public void encryptPasswordsIfConfigured_propertiesToEncrypt(
            @Injectable PasswordEncryptionContext passwordEncryptionContext) {


        new Expectations(passwordEncryptionService) {{
            passwordEncryptionContext.isPasswordEncryptionActive();
            result = true;

            passwordEncryptionContext.getPropertiesToEncrypt();
            result = new ArrayList<>();
        }};

        passwordEncryptionService.encryptPasswords(passwordEncryptionContext);

        new FullVerifications() {
        };
    }

    @Test
    public void encryptPasswordsIfConfigured_isNotPasswordEncryptionActive(
            @Injectable PasswordEncryptionContext passwordEncryptionContext) {


        new Expectations(passwordEncryptionService) {{
            passwordEncryptionContext.isPasswordEncryptionActive();
            result = false;
        }};

        passwordEncryptionService.encryptPasswords(passwordEncryptionContext);

        new FullVerifications() {
        };
    }

    @Test
    public void encryptProperties(@Injectable PasswordEncryptionContext passwordEncryptionContext,
                                  @Injectable SecretKey secretKey,
                                  @Injectable GCMParameterSpec secretKeySpec,
                                  @Injectable PasswordEncryptionResult passwordEncryptionResult1,
                                  @Injectable PasswordEncryptionResult passwordEncryptionResult2) {
        String propertyName1 = "property1";
        String propertyName2 = "property2";

        List<String> propertiesToEncrypt = new ArrayList<>();
        propertiesToEncrypt.add(propertyName1);
        propertiesToEncrypt.add(propertyName2);

        new Expectations(passwordEncryptionService) {{
            passwordEncryptionService.encryptProperty(passwordEncryptionContext, secretKey, secretKeySpec, propertyName1);
            result = passwordEncryptionResult1;

            passwordEncryptionService.encryptProperty(passwordEncryptionContext, secretKey, secretKeySpec, propertyName2);
            result = passwordEncryptionResult2;

            passwordEncryptionResult1.getFormattedBase64EncryptedValue();
            result = "passwordEncryptionResult1";

            passwordEncryptionResult2.getFormattedBase64EncryptedValue();
            result = "passwordEncryptionResult2";
        }};

        final List<PasswordEncryptionResult> passwordEncryptionResults = passwordEncryptionService.encryptProperties(passwordEncryptionContext, propertiesToEncrypt, secretKey, secretKeySpec);
        assertEquals(2, passwordEncryptionResults.size());

        new FullVerifications() {
        };
    }

    @Test
    public void encryptProperty(@Injectable PasswordEncryptionContext passwordEncryptionContext,
                                @Injectable File encryptedKeyFile,
                                @Injectable PasswordEncryptionSecret secret,
                                @Injectable SecretKey secretKey,
                                @Injectable GCMParameterSpec secretKeySpec,
                                @Mocked Base64 base64) {
        String propertyName = "myProperty";
        String propertyValue = "myValue";
        byte[] encryptedValue = new byte[2];
        String base64EncryptedValue = "myBase64Value";

        new Expectations() {{
            passwordEncryptionContext.getProperty(propertyName);
            result = propertyValue;

            passwordDecryptionHelper.isValueEncrypted(propertyValue);
            result = false;

            encryptionUtil.encrypt((byte[]) any, secretKey, secretKeySpec);
            result = encryptedValue;

            Base64.encodeBase64String(encryptedValue);
            result = base64EncryptedValue;
        }};

        final PasswordEncryptionResult passwordEncryptionResult = passwordEncryptionService.encryptProperty(passwordEncryptionContext, secretKey, secretKeySpec, propertyName);
        assertEquals(propertyName, passwordEncryptionResult.getPropertyName());
        assertEquals(propertyValue, passwordEncryptionResult.getPropertyValue());
        assertEquals("ENC(myBase64Value)", passwordEncryptionResult.getFormattedBase64EncryptedValue());

        new FullVerifications() {
        };
    }

    @Test
    public void formatEncryptedValue() {
        final String myValue = passwordEncryptionService.formatEncryptedValue("myValue");
        assertEquals("ENC(myValue)", myValue);
    }

    @Test
    public void extractValueFromEncryptedFormat() {
        final String myValue = passwordEncryptionService.extractValueFromEncryptedFormat("ENC(myValue)");
        assertEquals("myValue", myValue);
    }

    @Test
    public void replacePropertiesInFile(@Injectable PasswordEncryptionContext passwordEncryptionContext,
                                        @Injectable PasswordEncryptionResult passwordEncryptionResult,
                                        @Injectable DomibusResource domibusResource,
                                        @Injectable DomibusConfigurationManagerSpi domibusConfigurationManagerSpi,
                                        @Injectable File configurationFileBackup) {
        List<PasswordEncryptionResult> encryptedProperties = new ArrayList<>();
        encryptedProperties.add(passwordEncryptionResult);

        final String configurationFileLocation = "mylocation";

        new Expectations(passwordEncryptionService) {{

            new MockUp<DomibusConfigurationManagerSpiProvider>() {
                @Mock
                public DomibusConfigurationManagerSpi getConfigurationProvider() {
                    return domibusConfigurationManagerSpi;
                }
            };
            passwordEncryptionContext.getConfigurationLocation();
            result = configurationFileLocation;

            domibusConfigurationManagerSpi.getResource(configurationFileLocation, configurationFileLocation);
            result = domibusResource;

            passwordEncryptionService.getReplacedLines(encryptedProperties, (DomibusResource) any);
            result = new ArrayList<>();

            passwordEncryptionService.arePropertiesNewlyEncrypted(configurationFileLocation, withAny(List.of()));
            result = true;
        }};

        passwordEncryptionService.replacePropertiesInFile(passwordEncryptionContext, encryptedProperties);

        new Verifications() {{
            backupService.backupFile(configurationFileLocation);
        }};
    }

    @Test
    public void replacePropertiesInFile_IOException(
            @Injectable PasswordEncryptionContext passwordEncryptionContext,
            @Injectable PasswordEncryptionResult passwordEncryptionResult,
            @Injectable DomibusResource domibusResource,
            @Injectable File configurationFileBackup,
            @Injectable DomibusConfigurationManagerSpi domibusConfigurationManagerSpi) {
        List<PasswordEncryptionResult> encryptedProperties = new ArrayList<>();
        encryptedProperties.add(passwordEncryptionResult);

        new Expectations(passwordEncryptionService) {{
            new MockUp<DomibusConfigurationManagerSpiProvider>() {
                @Mock
                public DomibusConfigurationManagerSpi getConfigurationProvider() {
                    return domibusConfigurationManagerSpi;
                }
            };
            passwordEncryptionContext.getConfigurationLocation();
            result = "configurationFile";

            domibusConfigurationManagerSpi.getResource("configurationFile", "configurationFile");
            result = domibusResource;

            domibusResource.getLocation();
            result = "domibusResource.getLocation()";

            passwordEncryptionService.getReplacedLines(encryptedProperties, domibusResource);
            result = new ArrayList<>();

            passwordEncryptionService.arePropertiesNewlyEncrypted("configurationFile", withAny(List.of()));
            result = true;

            backupService.backupFile("configurationFile");
            result = new IOException("TEST");
        }};

        assertThrows(DomibusEncryptionException.class, () -> passwordEncryptionService.replacePropertiesInFile(passwordEncryptionContext, encryptedProperties));

        new FullVerifications() {
        };
    }

    @Test
    public void replacePropertiesInFile_NoPropertiesEncrypted(
            @Injectable PasswordEncryptionContext passwordEncryptionContext,
            @Injectable PasswordEncryptionResult passwordEncryptionResult,
            @Injectable DomibusResource domibusResource,
            @Injectable File configurationFileBackup,
            @Injectable DomibusConfigurationManagerSpi domibusConfigurationManagerSpi) {
        List<PasswordEncryptionResult> encryptedProperties = new ArrayList<>();
        encryptedProperties.add(passwordEncryptionResult);

        new Expectations(passwordEncryptionService) {{
            new MockUp<DomibusConfigurationManagerSpiProvider>() {
                @Mock
                public DomibusConfigurationManagerSpi getConfigurationProvider() {
                    return domibusConfigurationManagerSpi;
                }
            };
            passwordEncryptionContext.getConfigurationLocation();
            result = "configurationFile";

            domibusConfigurationManagerSpi.getResource("configurationFile", "configurationFile");
            result = domibusResource;

            domibusResource.getLocation();
            result = "domibusResource.getLocation()";

            passwordEncryptionService.getReplacedLines(encryptedProperties, domibusResource);
            result = new ArrayList<>();

            passwordEncryptionService.arePropertiesNewlyEncrypted("configurationFile", withAny(List.of()));
            result = false;
        }};

        passwordEncryptionService.replacePropertiesInFile(passwordEncryptionContext, encryptedProperties);

        new FullVerifications() {
        };
    }

    @Test
    public void replaceLine() {
        String line = "myProperty=myValue";
        String encryptedValue = "myEncryptedValue";

        List<PasswordEncryptionResult> encryptedProperties = new ArrayList<>();
        PasswordEncryptionResult passwordEncryptionResult = getPasswordEncryptionResult(encryptedValue, "myProperty", "myValue");
        encryptedProperties.add(passwordEncryptionResult);

        final String replacedLine = passwordEncryptionService.replaceLine(encryptedProperties, line);
        assertEquals("myProperty=ENC(myEncryptedValue)", replacedLine);
    }

    private PasswordEncryptionResult getPasswordEncryptionResult(String encryptedValue, String property, String value) {
        PasswordEncryptionResult passwordEncryptionResult = new PasswordEncryptionResult();
        passwordEncryptionResult.setPropertyName(property);
        passwordEncryptionResult.setPropertyValue(value);
        passwordEncryptionResult.setFormattedBase64EncryptedValue("ENC(" + encryptedValue + ")");
        return passwordEncryptionResult;
    }

    @Test
    public void replaceLine_noEqual() {
        String line = "myProperty";

        List<PasswordEncryptionResult> encryptedProperties = new ArrayList<>();

        final String replacedLine = passwordEncryptionService.replaceLine(encryptedProperties, line);
        assertEquals("myProperty", replacedLine);
    }

    @Test
    public void replaceLine_noKey() {
        String line = "=value";

        List<PasswordEncryptionResult> encryptedProperties = new ArrayList<>();

        final String replacedLine = passwordEncryptionService.replaceLine(encryptedProperties, line);
        assertEquals(line, replacedLine);
    }

    @Test
    public void replaceLine_empty() {
        String line = "myProperty=";

        List<PasswordEncryptionResult> encryptedProperties = new ArrayList<>();

        final String replacedLine = passwordEncryptionService.replaceLine(encryptedProperties, line);
        assertEquals("myProperty=", replacedLine);
    }

    @Test
    public void replaceLineWithPropertyNameContainingPropertyValue() {
        String line = "domibus.mail.smtp.password=password";
        String encryptedValue = "myEncryptedValue";

        List<PasswordEncryptionResult> encryptedProperties = new ArrayList<>();
        PasswordEncryptionResult passwordEncryptionResult = getPasswordEncryptionResult(encryptedValue, "domibus.mail.smtp.password", "password");
        encryptedProperties.add(passwordEncryptionResult);

        final String replacedLine = passwordEncryptionService.replaceLine(encryptedProperties, line);
        assertEquals("domibus.mail.smtp.password=ENC(myEncryptedValue)", replacedLine);
    }

    @Test
    public void replaceLineWithPropertyNameContainingNoPropertyValue() {
        String line = "domibus.mail.smtp.password=password";

        List<PasswordEncryptionResult> encryptedProperties = new ArrayList<>();

        final String replacedLine = passwordEncryptionService.replaceLine(encryptedProperties, line);
        assertEquals("domibus.mail.smtp.password=password", replacedLine);
    }

    @Test
    public void replaceLineWithPropertyNameContainingPropertyValueWithEquals() {
        String line = "domibus.mail.smtp.password=password=1";
        String encryptedValue = "myEncryptedValue";

        List<PasswordEncryptionResult> encryptedProperties = new ArrayList<>();
        PasswordEncryptionResult passwordEncryptionResult = getPasswordEncryptionResult(encryptedValue, "domibus.mail.smtp.password", "password");
        encryptedProperties.add(passwordEncryptionResult);

        final String replacedLine = passwordEncryptionService.replaceLine(encryptedProperties, line);
        assertEquals("domibus.mail.smtp.password=ENC(myEncryptedValue)", replacedLine);
    }

    @Test
    public void arePropertiesMatching() {
        String propertyName = "myProperty";
        PasswordEncryptionResult passwordEncryptionResult = new PasswordEncryptionResult();
        passwordEncryptionResult.setPropertyName("myProperty");

        assertTrue(passwordEncryptionService.arePropertiesMatching(propertyName, passwordEncryptionResult));
    }

    @Test
    public void arePropertiesNewlyEncrypted_NoChange(@Injectable DomibusConfigurationManagerSpi domibusConfigurationManagerSpi,
                                                     @Injectable DomibusResource domibusResource,
                                                     @Mocked DomibusResourceUtil domibusResourceUtil) {
        final List<String> replacedLines = Arrays.asList("#-----------------",
                "#domibus.deployment.clustered=false",
                "blue_gw.domibus.security.key.private.alias=blue_gw",
                "blue_gw.domibus.security.key.private.password=ENC(kI7r/YjnSp309xHU6OEzVMYQflPyQ5M=)");
        new Expectations() {{
            new MockUp<DomibusConfigurationManagerSpiProvider>() {
                @Mock
                public DomibusConfigurationManagerSpi getConfigurationProvider() {
                    return domibusConfigurationManagerSpi;
                }
            };

            domibusConfigurationManagerSpi.getResource("configurationFile", "configurationFile");
            result = domibusResource;

            domibusResourceUtil.getAsLines(domibusResource);
            result = replacedLines;
        }};

        assertFalse(passwordEncryptionService.arePropertiesNewlyEncrypted("configurationFile", replacedLines), "No lines replaced, expect false.");
    }

    @Test
    public void arePropertiesNewlyEncrypted_LinesChanged(@Injectable DomibusConfigurationManagerSpi domibusConfigurationManagerSpi,
                                                         @Injectable DomibusResource domibusResource,
                                                         @Mocked DomibusResourceUtil domibusResourceUtil) {
        final List<String> originalLines = Arrays.asList("#-----------------",
                "#domibus.deployment.clustered=false",
                "blue_gw.domibus.security.key.private.alias=blue_gw",
                "blue_gw.domibus.security.key.private.password=test123");
        final List<String> replacedLines = Arrays.asList("#-----------------",
                "#domibus.deployment.clustered=false",
                "blue_gw.domibus.security.key.private.alias=blue_gw",
                "blue_gw.domibus.security.key.private.password=ENC(kI7r/YjnSp309xHU6OEzVMYQflPyQ5M=)");

        new Expectations() {{
            new MockUp<DomibusConfigurationManagerSpiProvider>() {
                @Mock
                public DomibusConfigurationManagerSpi getConfigurationProvider() {
                    return domibusConfigurationManagerSpi;
                }
            };

            domibusConfigurationManagerSpi.getResource("configurationFile", "configurationFile");
            result = domibusResource;

            domibusResourceUtil.getAsLines(domibusResource);
            result = originalLines;
        }};

        assertTrue(passwordEncryptionService.arePropertiesNewlyEncrypted("configurationFile", replacedLines), "Lines changed, expect true.");
    }

    @Test
    public void arePropertiesNewlyEncrypted_ConfigFileCannotBeRead(@Injectable DomibusConfigurationManagerSpi domibusConfigurationManagerSpi) {
        final List<String> replacedLines = Arrays.asList("#-----------------",
                "#domibus.deployment.clustered=false",
                "blue_gw.domibus.security.key.private.alias=blue_gw",
                "blue_gw.domibus.security.key.private.password=ENC(kI7r/YjnSp309xHU6OEzVMYQflPyQ5M=)");

        new Expectations() {{
            new MockUp<DomibusConfigurationManagerSpiProvider>() {
                @Mock
                public DomibusConfigurationManagerSpi getConfigurationProvider() {
                    return domibusConfigurationManagerSpi;
                }
            };

            domibusConfigurationManagerSpi.getResource("configurationFile", "configurationFile");
            result = new IOException("TEST");
        }};
        File configurationFile = new File("./src/test/resources/config/fileDoesNotExist.properties");
        DomibusEncryptionException e = assertThrows(DomibusEncryptionException.class, () -> passwordEncryptionService.arePropertiesNewlyEncrypted("configurationFile", replacedLines));
        assertTrue(e.getMessage().contains("Could not read configuration file"), "Expect DomibusEncryptionException due to file not present.");
    }

    @Test
    public void arePropertiesNewlyEncrypted_ReplacedLinesEmpty(@Injectable DomibusConfigurationManagerSpi domibusConfigurationManagerSpi,
                                                               @Injectable DomibusResource domibusResource,
                                                               @Mocked DomibusResourceUtil domibusResourceUtil) {
        final List<String> originalLines = Arrays.asList("#-----------------",
                "#domibus.deployment.clustered=false",
                "blue_gw.domibus.security.key.private.alias=blue_gw",
                "blue_gw.domibus.security.key.private.password=test123");
        final List<String> replacedLines = new ArrayList<>();

        new Expectations() {{
            new MockUp<DomibusConfigurationManagerSpiProvider>() {
                @Mock
                public DomibusConfigurationManagerSpi getConfigurationProvider() {
                    return domibusConfigurationManagerSpi;
                }
            };

            domibusConfigurationManagerSpi.getResource("configurationFile", "configurationFile");
            result = domibusResource;

            domibusResourceUtil.getAsLines(domibusResource);
            result = originalLines;
        }};
        assertFalse(passwordEncryptionService.arePropertiesNewlyEncrypted("configurationFile", replacedLines), "Replaced lines empty, expect to consider as no change = false");
    }

    @Test
    public void encryptProperty_ok(@Injectable PasswordEncryptionSecret passwordEncryptionSecret,
                                   @Injectable SecretKey secretKey,
                                   @Injectable GCMParameterSpec secretKeySpec,
                                   @Injectable PasswordEncryptionContext passwordEncryptionContext,
                                   @Injectable DomibusConfigurationManagerSpi domibusConfigurationManagerSpi) {
        PasswordEncryptionResult expected = new PasswordEncryptionResult();
        Domain domain = DomainService.DEFAULT_DOMAIN;
        byte[] secret = "secret".getBytes();
        byte[] vector = "vector".getBytes();
        String propertyName = "propertyName";
        String propertyValue = "propertyValue";
        new Expectations(passwordEncryptionService) {{
            new MockUp<DomibusConfigurationManagerSpiProvider>() {
                @Mock
                public DomibusConfigurationManagerSpi getConfigurationProvider() {
                    return domibusConfigurationManagerSpi;
                }
            };
            passwordEncryptionContextFactory.getObject();
            result = passwordEncryptionContextFactoryObject;

            passwordEncryptionContextFactoryObject.getPasswordEncryptionContext(domain);
            result = passwordEncryptionContext;

            passwordEncryptionContext.isPasswordEncryptionActive();
            times = 1;
            result = true;

            passwordEncryptionContext.getEncryptedKeyLocation();
            result = "encryptedKeyFile";

            domibusConfigurationManagerSpi.exists("encryptedKeyFile");
            result = true;

            passwordEncryptionDao.getSecret("encryptedKeyFile");
            result = passwordEncryptionSecret;
            times = 1;

            passwordEncryptionSecret.getSecretKey();
            result = secret;

            passwordEncryptionSecret.getInitVector();
            result = vector;

            encryptionUtil.getSecretKey(secret);
            result = secretKey;
            times = 1;

            encryptionUtil.getSecretKeySpec(vector);
            result = secretKeySpec;
            times = 1;

            passwordEncryptionService.encryptProperty(secretKey, secretKeySpec, propertyName, propertyValue);
            times = 1;
            result = expected;
        }};

        PasswordEncryptionResult actual = passwordEncryptionService.encryptProperty(domain, propertyName, propertyValue);

        assertEquals(expected, actual);

        new FullVerifications() {
        };
    }

    @Test
    public void encryptProperty_noKeyFile(@Injectable PasswordEncryptionContext passwordEncryptionContext,
                                          @Injectable File encryptedKeyFile,
                                          @Injectable DomibusConfigurationManagerSpi domibusConfigurationManagerSpi) {
        Domain domain = DomainService.DEFAULT_DOMAIN;
        new Expectations(passwordEncryptionService) {{
            new MockUp<DomibusConfigurationManagerSpiProvider>() {
                @Mock
                public DomibusConfigurationManagerSpi getConfigurationProvider() {
                    return domibusConfigurationManagerSpi;
                }
            };
            passwordEncryptionContextFactory.getObject();
            result = passwordEncryptionContextFactoryObject;

            passwordEncryptionContextFactoryObject.getPasswordEncryptionContext(domain);
            result = passwordEncryptionContext;

            passwordEncryptionContext.isPasswordEncryptionActive();
            times = 1;
            result = true;

            passwordEncryptionContext.getEncryptedKeyLocation();
            result = "encryptedKeyFile";

            domibusConfigurationManagerSpi.exists("encryptedKeyFile");
            result = false;
        }};

        assertThrows(DomibusEncryptionException.class, () -> passwordEncryptionService.encryptProperty(domain, "", ""));

        new FullVerifications() {
        };
    }

    @Test
    public void encryptProperty_notActive(@Injectable PasswordEncryptionContext passwordEncryptionContext) {
        Domain domain = DomainService.DEFAULT_DOMAIN;
        new Expectations() {{
            passwordEncryptionContextFactory.getObject();
            result = passwordEncryptionContextFactoryObject;

            passwordEncryptionContextFactoryObject.getPasswordEncryptionContext(domain);
            result = passwordEncryptionContext;

            passwordEncryptionContext.isPasswordEncryptionActive();
            times = 1;
            result = false;
        }};

        try {
            passwordEncryptionService.encryptProperty(domain, "", "");
            fail();
        } catch (DomibusEncryptionException e) {
            //ok
        }

        new FullVerifications() {
        };
    }

    @Test
    public void encryptProperty_blankProperty() {
        new Expectations() {{
            passwordDecryptionHelper.isValueEncrypted(anyString);
            result = true;
        }};

        assertNull(passwordEncryptionService.encryptProperty(null, null, "", "ENC(alreadyEncoded)"));
    }

    @Test
    public void arePropertiesNewlyEncrypted_false() {
        assertFalse(passwordEncryptionService.arePropertiesNewlyEncrypted(null, null));
    }

    @Test
    public void getReplacedLines_IOException(@Injectable DomibusResource configurationFile,
                                             @Mocked DomibusResourceUtil domibusResourceUtil,
                                             @Injectable Files files) {
        new Expectations() {{
            domibusResourceUtil.getAsLines(configurationFile);
            result = new IOException("TEST");

        }};
        assertThrows(IOException.class, () -> passwordEncryptionService.getReplacedLines(null, configurationFile));
    }

    @Test
    void getReplacedLines_ok(@Injectable DomibusResource configurationFile, @Mocked DomibusResourceUtil domibusResourceUtil) {
        List<String> lines = Arrays.asList("prop1=value1",
                "prop2=value2");

        List<PasswordEncryptionResult> list = Arrays.asList(getPasswordEncryptionResult("XXX", "prop1", "value1"),
                getPasswordEncryptionResult("YYY", "prop2", "value2"));
        new Expectations() {{
            domibusResourceUtil.getAsLines(configurationFile);
            result = lines;
        }};
        List<String> replacedLines = passwordEncryptionService.getReplacedLines(list, configurationFile);

        assertEquals(2, replacedLines.size());
        assertEquals("prop1=ENC(XXX)", replacedLines.get(0));
        assertEquals("prop2=ENC(YYY)", replacedLines.get(1));
    }

    @Test
    public void getPropertiesToEncrypt(@Mocked Function<String, String> getPropertyFn) {
        String propertyName1 = "property1";
        String value1 = "value1";

        String propertyName2 = "property2";
        String value2 = "value2";

        String encryptedProperties = propertyName1 + "," + propertyName2;

        new Expectations() {{
            getPropertyFn.apply(encryptedProperties);
            result = encryptedProperties;

            getPropertyFn.apply(propertyName1);
            result = value1;

            getPropertyFn.apply(propertyName2);
            result = value2;
        }};

        final List<String> propertiesToEncrypt = passwordEncryptionService.getPropertiesToEncrypt(encryptedProperties, getPropertyFn);
        assertEquals(2, propertiesToEncrypt.size());
        Assertions.assertTrue(propertiesToEncrypt.contains(propertyName1));
        Assertions.assertTrue(propertiesToEncrypt.contains(propertyName2));
    }

    @Test
    public void getPropertiesToEncrypt_withSpaces(@Mocked Function<String, String> getPropertyFn) {
        String propertyName1 = "property1";
        String value1 = "value1";

        String propertyName2 = "property2";
        String value2 = "value2";

        // note the spaces before and after comma
        String encryptedProperties = propertyName1 + " , " + propertyName2;

        new Expectations() {{
            getPropertyFn.apply(encryptedProperties);
            result = encryptedProperties;

            getPropertyFn.apply(propertyName1);
            result = value1;

            getPropertyFn.apply(propertyName2);
            result = value2;
        }};

        final List<String> propertiesToEncrypt = passwordEncryptionService.getPropertiesToEncrypt(encryptedProperties, getPropertyFn);
        assertEquals(2, propertiesToEncrypt.size());
        Assertions.assertTrue(propertiesToEncrypt.contains(propertyName1));
        Assertions.assertTrue(propertiesToEncrypt.contains(propertyName2));
    }
}
