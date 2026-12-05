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
import eu.domibus.configuration.spi.DomibusConfigurationManagerSpiException;
import eu.domibus.core.configuration.DomibusConfigurationManagerSpiProvider;
import eu.domibus.core.property.DomibusRawPropertyProvider;
import eu.domibus.core.util.DomibusEncryptionException;
import mockit.*;
import mockit.integration.junit5.JMockitExtension;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.ObjectProvider;

import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import java.io.File;
import java.util.ArrayList;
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
    protected ObjectProvider<DomibusPropertyEncryptionNotifier> domibusPropertyEncryptionListenerDelegate;

    @Injectable
    protected ObjectProvider<PasswordEncryptionContextFactory> passwordEncryptionContextFactory;

    @Injectable
    PasswordDecryptionHelper passwordDecryptionHelper;

    @Injectable
    DomainContextProvider domainContextProvider;

    @Injectable
    DomibusRawPropertyProvider domibusRawPropertyProvider;

    @Injectable
    HarmonyEncryptionKeyFile harmonyEncryptionKeyFile;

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
    public void encryptPasswordsIfConfigured_provisionsTheKeyThroughItsCustodyHome(
            @Injectable PasswordEncryptionContext passwordEncryptionContext) {
        List<String> propertiesToEncrypt = new ArrayList<>();
        propertiesToEncrypt.add("property1");

        new Expectations() {{
            passwordEncryptionContext.isPasswordEncryptionActive();
            result = true;

            passwordEncryptionContext.getPropertiesToEncrypt();
            result = propertiesToEncrypt;

            passwordEncryptionContext.getEncryptedKeyLocation();
            result = "encryptedKeyFile";
        }};

        passwordEncryptionService.encryptPasswords(passwordEncryptionContext);

        // the custody home decides between proceed, refuse and create (HarmonyEncryptionKeyFileTest
        // pins the arms). The configured passwords are never written back to any file.
        new FullVerifications() {{
            harmonyEncryptionKeyFile.provision("encryptedKeyFile");
            times = 1;
        }};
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

    /** An undetermined existence is reported as such, never as a missing key. */
    @Test
    public void encryptProperty_existenceCouldNotBeDetermined(@Injectable PasswordEncryptionContext passwordEncryptionContext,
                                                              @Injectable DomibusConfigurationManagerSpi domibusConfigurationManagerSpi) {
        Domain domain = DomainService.DEFAULT_DOMAIN;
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
            result = uncertainty;
        }};

        assertSame(uncertainty, assertThrows(DomibusConfigurationManagerSpiException.class,
                () -> passwordEncryptionService.encryptProperty(domain, "", "")));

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
    public void encryptForConfigStore_encryptsWithoutConsultingTheActiveFlag(@Injectable PasswordEncryptionSecret passwordEncryptionSecret,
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

            // the activation flag governs the legacy file-encryption path only. The config store
            // always encrypts, so it is never consulted here.
            passwordEncryptionContext.isPasswordEncryptionActive();
            times = 0;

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

        PasswordEncryptionResult actual = passwordEncryptionService.encryptForConfigStore(domain, propertyName, propertyValue);

        assertEquals(expected, actual);

        new FullVerifications() {
        };
    }

    @Test
    public void encryptForConfigStore_noKeyFile(@Injectable PasswordEncryptionContext passwordEncryptionContext,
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

            passwordEncryptionContext.getEncryptedKeyLocation();
            result = "encryptedKeyFile";

            domibusConfigurationManagerSpi.exists("encryptedKeyFile");
            result = false;
        }};

        assertThrows(DomibusEncryptionException.class, () -> passwordEncryptionService.encryptForConfigStore(domain, "", ""));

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
    public void getPropertiesToEncrypt(@Mocked Function<String, String> getPropertyFn) {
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
