package eu.domibus.core.ebms3.receiver.handler;

import eu.domibus.api.model.*;
import eu.domibus.common.ErrorCode;
import eu.domibus.common.model.configuration.LegConfiguration;
import eu.domibus.common.model.configuration.Reliability;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.ebms3.EbMS3ExceptionBuilder;
import eu.domibus.core.ebms3.mapper.Ebms3Converter;
import eu.domibus.core.ebms3.sender.EbMS3MessageBuilder;
import eu.domibus.core.ebms3.sender.ResponseHandler;
import eu.domibus.core.ebms3.sender.ResponseResult;
import eu.domibus.core.message.MessageExchangeConfiguration;
import eu.domibus.core.message.PartInfoDao;
import eu.domibus.core.message.UserMessageDao;
import eu.domibus.core.message.UserMessageLogDao;
import eu.domibus.core.message.reliability.ReliabilityChecker;
import eu.domibus.core.message.reliability.ReliabilityService;
import eu.domibus.core.pmode.provider.PModeProvider;
import mockit.Expectations;
import mockit.FullVerifications;
import mockit.Injectable;
import mockit.Tested;
import mockit.integration.junit5.JMockitExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import javax.xml.soap.SOAPMessage;

/**
 * @author François Gautier
 * @since 4.2
 */
@SuppressWarnings({"ResultOfMethodCallIgnored", "TestMethodWithIncorrectSignature"})
@ExtendWith(JMockitExtension.class)
public class IncomingUserMessageReceiptHandlerTest {

    @Tested
    IncomingUserMessageReceiptHandler incomingUserMessageReceiptHandler;

    @Injectable
    ReliabilityService reliabilityService;
    @Injectable
    ReliabilityChecker reliabilityChecker;
    @Injectable
    UserMessageLogDao userMessageLogDao;
    @Injectable
    EbMS3MessageBuilder messageBuilder;
    @Injectable
    ResponseHandler responseHandler;
    @Injectable
    PModeProvider pModeProvider;
    @Injectable
    UserMessageDao userMessageDao;
    @Injectable
    Ebms3Converter ebms3Converter;
    @Injectable
    PartInfoDao partInfoDao;

    @Test
    public void testHandleUserMessageReceipt_HappyFlow(@Injectable final SOAPMessage request,
                                                       @Injectable final SignalMessage signalMessage,
                                                       @Injectable final UserMessage userMessage,
                                                       @Injectable final SOAPMessage soapMessage,
                                                       @Injectable final Reliability reliability,
                                                       @Injectable ResponseResult responseResult) throws EbMS3Exception {
        final String messageId = "12345";
        final UserMessageLog userMessageLog = new UserMessageLog();
        MessageStatusEntity messageStatusEntity = new MessageStatusEntity();
        messageStatusEntity.setMessageStatus(MessageStatus.WAITING_FOR_RECEIPT);
        userMessageLog.setMessageStatus(messageStatusEntity);
        userMessageLog.setUserMessage(userMessage);
        userMessageLog.setProcessingType(ProcessingType.PUSH);
        userMessageLog.setEntityId(12345L);
        final LegConfiguration legConfiguration = new LegConfiguration();
        legConfiguration.setName("leg");
        final MessageExchangeConfiguration messageConfiguration = new MessageExchangeConfiguration("OAE", "blue_gw", "red_gw", "service", "action", "leg");
        new Expectations(incomingUserMessageReceiptHandler) {{
            signalMessage.getRefToMessageId();
            result = messageId;

            userMessageLogDao.findByMessageId(messageId, MSHRole.SENDING);
            result = userMessageLog;

            userMessageDao.findByEntityId(userMessageLog.getEntityId());
            result = userMessage;

            pModeProvider.findUserMessageExchangeContext(userMessage, MSHRole.SENDING, ProcessingType.PUSH);
            result = messageConfiguration;

            pModeProvider.getLegConfigurationByName("leg");
            result = legConfiguration;

            responseHandler.verifyResponse(request, messageId);
            result = responseResult;

            incomingUserMessageReceiptHandler.getSourceMessageReliability();
            result = reliability;

            incomingUserMessageReceiptHandler.getSoapMessage(legConfiguration, userMessage);
            result = soapMessage;

            reliabilityChecker.check(soapMessage, request, responseResult, reliability);
            result = ReliabilityChecker.CheckResult.OK;

            reliabilityService.handleReliability(userMessage, userMessageLog, ReliabilityChecker.CheckResult.OK, null, request, responseResult, legConfiguration, null);

            userMessage.isTestMessage();
            result = false;

            userMessage.getPartyInfo();
            result = new PartyInfo();
        }};

        incomingUserMessageReceiptHandler.handleUserMessageReceipt(request, signalMessage);

        new FullVerifications() {};

    }

    @Test
    public void testHandleUserMessageReceipt_Exception(@Injectable final SOAPMessage request,
                                                       @Injectable final SignalMessage signalMessage,
                                                       @Injectable final UserMessage userMessage,
                                                       @Injectable final SOAPMessage soapMessage,
                                                       @Injectable final Reliability reliability,
                                                       @Injectable ResponseResult responseResult) throws EbMS3Exception {
        final String messageId = "12345";
        final UserMessageLog userMessageLog = new UserMessageLog();
        MessageStatusEntity messageStatusEntity = new MessageStatusEntity();
        messageStatusEntity.setMessageStatus(MessageStatus.WAITING_FOR_RECEIPT);
        userMessageLog.setMessageStatus(messageStatusEntity);
        userMessageLog.setUserMessage(userMessage);
        userMessageLog.setProcessingType(ProcessingType.PUSH);
        userMessageLog.setEntityId(12345L);
        final LegConfiguration legConfiguration = new LegConfiguration();
        legConfiguration.setName("leg");
        final MessageExchangeConfiguration messageConfiguration = new MessageExchangeConfiguration("OAE", "blue_gw", "red_gw", "service", "action", "leg");
        new Expectations(incomingUserMessageReceiptHandler) {{
            signalMessage.getRefToMessageId();
            result = messageId;

            userMessageLogDao.findByMessageId(messageId, MSHRole.SENDING);
            result = userMessageLog;

            userMessageDao.findByEntityId(userMessageLog.getEntityId());
            result = userMessage;

            pModeProvider.findUserMessageExchangeContext(userMessage, MSHRole.SENDING, ProcessingType.PUSH);
            result = messageConfiguration;

            pModeProvider.getLegConfigurationByName(anyString);
            result = legConfiguration;

            responseHandler.verifyResponse(request, messageId);
            result = EbMS3ExceptionBuilder
                    .getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0001)
                    .refToMessageId(messageId)
                    .build();

            reliabilityChecker.handleEbms3Exception((EbMS3Exception) any, userMessage);

            incomingUserMessageReceiptHandler.getSoapMessage(legConfiguration, userMessage);
            result = soapMessage;

            reliabilityService.handleReliability(userMessage, userMessageLog, ReliabilityChecker.CheckResult.ABORT, null, request, null, legConfiguration, null);
        }};

        incomingUserMessageReceiptHandler.handleUserMessageReceipt(request, signalMessage);

        new FullVerifications() {};

    }
}
