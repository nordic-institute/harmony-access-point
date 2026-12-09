package eu.domibus.core.property;

import eu.domibus.api.property.DomibusPropertyMetadata;
import mockit.Injectable;
import mockit.Tested;
import mockit.integration.junit5.JMockitExtension;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.context.ApplicationContext;

import java.util.Map;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_EXTENSION_IAM_PKCS11_CONFIGURATION_FILE;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_EXTENSION_IAM_PKCS11_ENABLED;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_EXTENSION_IAM_PKCS11_KEYSTORE_INIT_STRING;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_EXTENSION_IAM_PKCS11_KEYSTORE_TYPE;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_EXTENSION_IAM_PKCS11_PROVIDER_NAME;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_MAIL_SMTP_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_PROXY_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_KEYSTORE_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_KEY_PRIVATE_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_KEYSTORE_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_PRIVATE_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_TRUSTSTORE_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_UI_TITLE_NAME;

@ExtendWith(JMockitExtension.class)
public class CorePropertyMetadataManagerImplTest {

    @Tested
    CorePropertyMetadataManagerImpl corePropertyMetadataManager;

    @Injectable
    ApplicationContext applicationContext;

    @Test
    public void getKnownProperties_nonExisting() {
        Map<String, DomibusPropertyMetadata> props = corePropertyMetadataManager.getKnownProperties();
        DomibusPropertyMetadata actual = props.get("non_existing");

        Assertions.assertEquals(null, actual);
    }

    @Test
    public void getKnownProperties() {
        Map<String, DomibusPropertyMetadata> props = corePropertyMetadataManager.getKnownProperties();
        DomibusPropertyMetadata actual = props.get(DOMIBUS_UI_TITLE_NAME);

        Assertions.assertEquals(DOMIBUS_UI_TITLE_NAME, actual.getName());
        Assertions.assertEquals(actual.getUsage(), DomibusPropertyMetadata.Usage.DOMAIN.getValue());
        Assertions.assertTrue(actual.isWithFallback());
    }

    @Test
    public void hasKnownProperty_nonExisting() {
        boolean actual = corePropertyMetadataManager.hasKnownProperty("non_existing");

        Assertions.assertEquals(false, actual);
    }

    @Test
    public void hasKnownProperty() {
        boolean actual = corePropertyMetadataManager.hasKnownProperty(DOMIBUS_UI_TITLE_NAME);

        Assertions.assertTrue(actual);
    }

    @Test
    public void getKnownProperties_getGlobalProperty() {
        Map<String, DomibusPropertyMetadata> props = corePropertyMetadataManager.getKnownProperties();
        DomibusPropertyMetadata actual = props.get(DOMIBUS_PROXY_PASSWORD);

        Assertions.assertEquals(DOMIBUS_PROXY_PASSWORD, actual.getName());
        Assertions.assertEquals("PASSWORD", actual.getType());
        Assertions.assertTrue(actual.isEncrypted());
    }

    @Test
    public void mailSmtpPasswordIsEncrypted() {
        DomibusPropertyMetadata actual = corePropertyMetadataManager.getKnownProperties().get(DOMIBUS_MAIL_SMTP_PASSWORD);

        Assertions.assertEquals("PASSWORD", actual.getType());
        // the encrypted flag is what masks the value in every display and encrypts the store row
        Assertions.assertTrue(actual.isEncrypted());
    }

    @Test
    public void pkcs11IamRegistrationsAreReadOnly() {
        Map<String, DomibusPropertyMetadata> props = corePropertyMetadataManager.getKnownProperties();
        // these values are consumed once before the Spring context exists, so a runtime write
        // could never take effect and the registrations must stay read-only
        for (String name : new String[]{
                DOMIBUS_EXTENSION_IAM_PKCS11_ENABLED,
                DOMIBUS_EXTENSION_IAM_PKCS11_CONFIGURATION_FILE,
                DOMIBUS_EXTENSION_IAM_PKCS11_KEYSTORE_INIT_STRING,
                DOMIBUS_EXTENSION_IAM_PKCS11_PROVIDER_NAME,
                DOMIBUS_EXTENSION_IAM_PKCS11_KEYSTORE_TYPE}) {
            Assertions.assertFalse(props.get(name).isWritable(), name + " must be read-only");
        }
    }

    @Test
    public void storePasswordRegistrationsKeepUpstreamsWritableMetadata() {
        Map<String, DomibusPropertyMetadata> props = corePropertyMetadataManager.getKnownProperties();
        // the metadata says what upstream's does: the native setters and the store uploads write
        // these, and the console's own admission refuses the generic edit of the four store
        // passwords under custody. False metadata here would make upstream's write validator
        // refuse the native setters too
        for (String name : new String[]{
                DOMIBUS_SECURITY_KEY_PRIVATE_PASSWORD,
                DOMIBUS_SECURITY_KEYSTORE_PASSWORD,
                DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD,
                DOMIBUS_SECURITY_TLS_KEYSTORE_PASSWORD,
                DOMIBUS_SECURITY_TLS_PRIVATE_PASSWORD,
                DOMIBUS_SECURITY_TLS_TRUSTSTORE_PASSWORD,
                DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_PASSWORD}) {
            DomibusPropertyMetadata metadata = props.get(name);
            Assertions.assertTrue(metadata.isWritable(), name + " keeps upstream's writable metadata");
            Assertions.assertTrue(metadata.isEncrypted(), name + " must stay encrypted");
        }
    }
}
