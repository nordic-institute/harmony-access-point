package eu.domibus.core.encryption;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.payload.encryption.PayloadEncryptionService;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.property.encryption.PasswordEncryptionService;
import eu.domibus.core.property.encryption.HarmonyEncryptionKeyException;
import mockit.Expectations;
import mockit.Injectable;
import mockit.Tested;
import mockit.Verifications;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_PASSWORD_ENCRYPTION_ACTIVE;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * @author Cosmin Baciu
 * @since 4.1.3
 */
class EncryptionServiceImplTest {

    @Injectable
    protected PayloadEncryptionService payloadEncryptionService;

    @Injectable
    protected PasswordEncryptionService passwordEncryptionService;

    @Injectable
    protected DomibusConfigurationService domibusConfigurationService;

    @Injectable
    protected DomibusPropertyProvider domibusPropertyProvider;

    @Injectable
    protected DomainContextProvider domainContextProvider;

    @Injectable
    protected DomainService domainService;

    @Tested
    EncryptionServiceImpl encryptionService;

    @Test
    void isAnyEncryptionActiveWithGeneralEncryptionActive() {
        new Expectations() {{
            domibusPropertyProvider.getBooleanProperty(DOMIBUS_PASSWORD_ENCRYPTION_ACTIVE);
            result = true;
        }};

        assertTrue(encryptionService.isAnyEncryptionActive());
    }

    @Test
    void isAnyEncryptionActiveWithOneDomainActive() {
        List<Domain> domains = new ArrayList<>();
        Domain domain = new Domain();
        domains.add(domain);

        new Expectations() {{
            domibusPropertyProvider.getBooleanProperty(DOMIBUS_PASSWORD_ENCRYPTION_ACTIVE);
            result = false;

            domainService.getDomains();
            result = domains;

            domibusPropertyProvider.getBooleanProperty(domain, DOMIBUS_PASSWORD_ENCRYPTION_ACTIVE);
            result = true;
        }};

        assertTrue(encryptionService.isAnyEncryptionActive());
    }

    @Test
    void handleEncryption() {
        new Expectations(encryptionService) {{
            encryptionService.isAnyEncryptionActive();
            result = true;
            encryptionService.doHandleEncryption();
        }};

        encryptionService.initEncryption();

        new Verifications() {{
            encryptionService.doHandleEncryption();
            times = 1;
        }};
    }

    @Test
    void handleEncryption_not() {
        new Expectations(encryptionService) {{
            encryptionService.isAnyEncryptionActive();
            result = false;
        }};

        encryptionService.initEncryption();

        new Verifications() {{
            encryptionService.doHandleEncryption();
            times = 0;
        }};
    }

    /**
     * The password step has two outcomes and only one of them may be warned away. A node that could
     * not settle or read its property-encryption key must stop, and every other failure keeps the
     * warning policy it always had.
     * <p>
     * The custody failure arrives wrapped on purpose: the guard walks the cause chain, so a control
     * that threw the marker at the top would pass without exercising that walk.
     * <p>
     * Nothing stubs the tested object here. The subject is the real {@code initEncryption} reaching
     * the real {@code doHandleEncryption}, driven only through its collaborators, because the
     * responsibility under verification is exactly the one a partial mock would replace.
     */
    @Test
    void wrappedCustodyFailureEscapes_whileAForeignFailureKeepsTheWarningPolicy() {
        HarmonyEncryptionKeyException custodyFailure =
                new HarmonyEncryptionKeyException("The property-encryption key could not be read");
        Exception wrappingCustodyFailure =
                new IllegalStateException("Could not encrypt the configured passwords", custodyFailure);
        Exception foreignFailure = new IllegalStateException("A failure unrelated to key custody");

        new Expectations() {{
            domibusPropertyProvider.getBooleanProperty(DOMIBUS_PASSWORD_ENCRYPTION_ACTIVE);
            result = true;

            passwordEncryptionService.encryptPasswords();
            result = wrappingCustodyFailure;
            result = foreignFailure;
        }};

        HarmonyEncryptionKeyException escaped =
                assertThrows(HarmonyEncryptionKeyException.class, () -> encryptionService.initEncryption());

        // the chain arrives whole: the marker is still reachable underneath what carried it
        assertSame(wrappingCustodyFailure, escaped.getCause());
        assertSame(custodyFailure, escaped.getCause().getCause());
        assertTrue(HarmonyEncryptionKeyException.isPresentIn(escaped));

        assertDoesNotThrow(() -> encryptionService.initEncryption());

        // both passes reached the password step, so the real doHandleEncryption ran in each
        new Verifications() {{
            passwordEncryptionService.encryptPasswords();
            times = 2;
        }};
    }

}
