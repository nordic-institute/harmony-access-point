package eu.domibus.core.ebms3.sender;

import eu.domibus.api.message.attempt.MessageAttempt;
import eu.domibus.api.model.Messaging;
import eu.domibus.api.model.ProcessingType;
import eu.domibus.api.model.UserMessage;
import eu.domibus.api.model.MSHRole;
import eu.domibus.common.model.configuration.LegConfiguration;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.ebms3.sender.retry.UpdateRetryLoggingService;
import eu.domibus.core.message.MessageExchangeConfiguration;
import eu.domibus.core.message.UserMessageDao;
import eu.domibus.core.pmode.provider.PModeProvider;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import mockit.*;
import mockit.integration.junit5.JMockitExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * @author idragusa
 * @since 4.2.2
 */
@SuppressWarnings("ResultOfMethodCallIgnored")
@ExtendWith(JMockitExtension.class)
public class MessageSenderErrorHandlerTest {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(MessageSenderErrorHandlerTest.class);

    public static final String MESSAGE_ID = "MESSAGE_ID";

    @Tested
    private MessageSenderErrorHandler messageSenderErrorHandler;

    @Injectable
    private UserMessageDao userMessageDao;

    @Injectable
    private PModeProvider pModeProvider;

    @Injectable
    private UpdateRetryLoggingService updateRetryLoggingService;

    @Mocked
    LegConfiguration legConfiguration;

    @Mocked
    UserMessage userMessage;

    @Mocked
    MessageExchangeConfiguration messageExchangeConfiguration;

    @Test
    public void verifyHandler() throws EbMS3Exception {

        new Expectations(messageSenderErrorHandler) {{
            userMessageDao.findByMessageId(anyString, MSHRole.SENDING);
            result = userMessage;

            pModeProvider.findUserMessageExchangeContext((UserMessage)any, MSHRole.SENDING, ProcessingType.PUSH);
            result = messageExchangeConfiguration;

            messageExchangeConfiguration.getLeg();
            result = "legName";

            pModeProvider.getLegConfigurationByName(messageExchangeConfiguration.getLeg());
            result = legConfiguration;

            updateRetryLoggingService.updatePushedMessageRetryLogging(userMessage, legConfiguration, (MessageAttempt) any, null);
        }};

        messageSenderErrorHandler.handleError(new RuntimeException("Unexpected exception occured"));

        new FullVerifications() {
        };
    }
}
