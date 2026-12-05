package eu.domibus.core.property;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.multitenancy.DomibusTaskExecutor;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.property.HarmonyPropertyLockedException;
import eu.domibus.core.ebms3.sender.retry.SmartRetryService;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;

import java.util.Collections;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class DomibusPropertyValidatorServiceTest {

    @InjectMocks
    DomibusPropertyValidatorService domibusPropertyValidatorService;

    @Mock
    DomibusPropertyProvider domibusPropertyProvider;

    @Mock
    DomainService domainService;

    @Mock
    DomibusTaskExecutor domibusTaskExecutor;

    @Mock
    GlobalPropertyMetadataManager globalPropertyMetadataManager;

    @Mock
    SmartRetryService smartRetryService;

    /**
     * The boot-time forced correction (payload deletion on send success is disabled while the
     * archive is active) writes around what the operator configured. When the property is governed
     * by an environment feed, the write funnel refuses with the typed lock exception: the
     * validation states the consequence (sent payloads missing from the archive) and the boot
     * continues, because an operator misconfiguration must not stop message flow.
     */
    @Test
    public void enforceValidation_environmentLockedForcedCorrection_bootContinues() {
        when(domibusPropertyProvider.isMultiTenantAware()).thenReturn(false);
        when(domibusPropertyProvider.getBooleanProperty(DOMIBUS_EARCHIVE_ACTIVE)).thenReturn(true);
        when(domibusPropertyProvider.getBooleanProperty(DOMIBUS_SEND_MESSAGE_SUCCESS_DELETE_PAYLOAD)).thenReturn(true);
        doThrow(new HarmonyPropertyLockedException(DOMIBUS_SEND_MESSAGE_SUCCESS_DELETE_PAYLOAD, "OPERATOR", "HARMONY_PAYLOAD_DELETE",
                HarmonyPropertyLockedException.Reason.DECLARED, null))
                .when(domibusPropertyProvider).setProperty(DOMIBUS_SEND_MESSAGE_SUCCESS_DELETE_PAYLOAD, "false");
        when(smartRetryService.validateSmartRetryProperties()).thenReturn(Collections.emptyList());
        when(domibusPropertyProvider.getProperty(DOMIBUS_PROPERTIES_PASSWORD_POLICY_PATTERN)).thenReturn(".*");
        when(globalPropertyMetadataManager.getAllProperties()).thenReturn(Collections.emptyMap());

        ListAppender<ILoggingEvent> log = new ListAppender<>();
        log.start();
        Logger logger = (Logger) LoggerFactory.getLogger(DomibusPropertyValidatorService.class);
        logger.addAppender(log);
        try {
            Assertions.assertDoesNotThrow(() -> domibusPropertyValidatorService.enforceValidation());
        } finally {
            logger.detachAppender(log);
        }

        // the correction was attempted exactly once, refused, and never retried around the lock
        verify(domibusPropertyProvider, times(1)).setProperty(DOMIBUS_SEND_MESSAGE_SUCCESS_DELETE_PAYLOAD, "false");
        // a warning, not an error: the boot continues and the consequence is stated in operator terms
        ILoggingEvent refusal = log.list.stream()
                .filter(event -> event.getFormattedMessage().startsWith("Cannot force-disable ["))
                .findFirst().orElseThrow();
        Assertions.assertEquals(Level.WARN, refusal.getLevel());
        Assertions.assertEquals("Cannot force-disable [" + DOMIBUS_SEND_MESSAGE_SUCCESS_DELETE_PAYLOAD + "]: the property is"
                + " managed by the deployment environment (variable [HARMONY_PAYLOAD_DELETE]). Payload deletion on send"
                + " success stays active beside the archive: successfully sent payloads are deleted before archiving and"
                + " will be missing from the archive until the variable is set to false or removed. Startup continues.",
                refusal.getFormattedMessage());
    }
}
