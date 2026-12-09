package eu.domibus.api.property;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DomibusPropertyMetadataTest {

    @Test
    void readOnlyGlobalPropertyWithEncryptedAndModuleSetsBothFlags() {
        // the variant used to mark the broker passwords (read-only, structural secret) under a module
        DomibusPropertyMetadata metadata = DomibusPropertyMetadata.getReadOnlyGlobalProperty(
                "activeMQ.password", DomibusPropertyMetadata.Type.PASSWORD, true, "MSH");

        assertEquals("activeMQ.password", metadata.getName());
        assertEquals(DomibusPropertyMetadata.Type.PASSWORD.name(), metadata.getType());
        assertEquals("MSH", metadata.getModule());
        assertEquals(DomibusPropertyMetadata.Usage.GLOBAL.getValue(), metadata.getUsage());
        assertFalse(metadata.isWritable());
        assertTrue(metadata.isEncrypted());
    }

    @Test
    void loggableValueMasksPasswordTypedProperties() {
        DomibusPropertyMetadata metadata = DomibusPropertyMetadata.getGlobalProperty(
                "domibus.mail.smtp.password", DomibusPropertyMetadata.Type.PASSWORD, false);

        assertEquals("******", metadata.getLoggableValue("cleartext-secret"));
    }

    @Test
    void loggableValueMasksEncryptedAtRestProperties() {
        DomibusPropertyMetadata metadata = DomibusPropertyMetadata.getGlobalProperty(
                "some.encrypted.token", DomibusPropertyMetadata.Type.STRING, true);

        assertEquals("******", metadata.getLoggableValue("cleartext-secret"));
    }

    @Test
    void loggableValueReturnsPlainPropertyValuesVerbatim() {
        DomibusPropertyMetadata metadata = DomibusPropertyMetadata.getGlobalProperty(
                "domibus.ui.title.name", DomibusPropertyMetadata.Type.STRING, false);

        assertEquals("a plain value", metadata.getLoggableValue("a plain value"));
    }

    @Test
    void loggableValueToleratesOnTheFlyMetadataWithFreeFormType() {
        DomibusPropertyMetadata metadata = new DomibusPropertyMetadata();
        metadata.setType("unknown ad-hoc type");

        assertEquals("a plain value", metadata.getLoggableValue("a plain value"));
    }
}
