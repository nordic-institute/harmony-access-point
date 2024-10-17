package eu.domibus.core.payload.persistence;

import eu.domibus.api.model.PartInfo;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.payload.encryption.PayloadEncryptionService;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.common.model.configuration.LegConfiguration;
import mockit.Expectations;
import mockit.Injectable;
import mockit.Tested;
import mockit.integration.junit5.JMockitExtension;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * @author Catalin Enache
 * @since 4.2
 */
@SuppressWarnings("ResultOfMethodCallIgnored")
@ExtendWith(JMockitExtension.class)
class PayloadPersistenceHelperTest {

    @Tested
    PayloadPersistenceHelper payloadPersistenceHelper;

    @Injectable
    protected DomainContextProvider domainContextProvider;

    @Injectable
    protected DomibusConfigurationService domibusConfigurationService;

    @Injectable
    protected PayloadEncryptionService payloadEncryptionService;

    @Test
    void testValidatePayloadSize_PayloadSizeGreater_ExpectedException(
            final @Injectable LegConfiguration legConfiguration,
            final @Injectable PartInfo partInfo) {
        final int partInfoLength = 100000;
        final int payloadProfileMaxSize = 40;
        final String payloadProfileName = "testProfile";
        new Expectations() {{
            legConfiguration.getPayloadProfile().getName();
            result = payloadProfileName;

            legConfiguration.getPayloadProfile().getMaxSize();
            result = payloadProfileMaxSize;

            partInfo.getLength();
            result = partInfoLength;
        }};

        InvalidPayloadSizeException e = assertThrows(InvalidPayloadSizeException.class,
                () -> payloadPersistenceHelper.validatePayloadSize(legConfiguration, partInfoLength));
        Assertions.assertEquals("[DOM_007]:Payload size [" + partInfoLength + " b] is greater than the maximum value defined [" + payloadProfileMaxSize + " kb] for profile [" + payloadProfileName + "]",
                e.getMessage());
    }
}
