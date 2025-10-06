package eu.domibus.message.pull;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.model.MessageState;
import eu.domibus.api.model.MessageStatus;
import eu.domibus.api.model.MessageType;
import eu.domibus.api.model.UserMessageLog;
import eu.domibus.api.security.ChainCertificateInvalidException;
import eu.domibus.api.util.DateUtil;
import eu.domibus.common.dao.UserMessageLogDaoIT;
import eu.domibus.common.model.configuration.Reliability;
import eu.domibus.core.ebms3.sender.ResponseResult;
import eu.domibus.core.ebms3.sender.client.MSHDispatcher;
import eu.domibus.core.message.UserMessageLogDao;
import eu.domibus.core.message.pull.MessagingLock;
import eu.domibus.core.message.pull.MessagingLockDao;
import eu.domibus.core.message.pull.PullReceiptMatcher;
import eu.domibus.core.message.reliability.ReliabilityChecker;
import eu.domibus.core.util.SoapUtil;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.test.common.SoapSampleUtil;
import jakarta.xml.soap.SOAPMessage;
import org.apache.cxf.message.ExchangeImpl;
import org.apache.cxf.phase.PhaseInterceptorChain;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.annotation.Autowired;

import static java.util.UUID.randomUUID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@ExtendWith(MockitoExtension.class)
public class PullRequestReceiverIT extends AbstractTomcatTestIT {
    private final static DomibusLogger LOG = DomibusLoggerFactory.getLogger(UserMessageLogDaoIT.class);
    public static final String PULL_MPC = "http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/pull";
    private String messageOneId;

    @Autowired
    protected UserMessageLogDao userMessageLogDao;

    @Autowired
    protected SoapUtil soapUtil;

    @Autowired
    protected SoapSampleUtil soapSampleUtil;

    @Autowired
    protected ReliabilityChecker reliabilityChecker;

    @Autowired
    protected MessagingLockDao messagingLockDao;

    @Autowired
    protected DateUtil dateUtil;

    @Spy
    private ExchangeImpl exchange;

    @BeforeEach
    public void setup() throws Exception {
        deleteAllMessages();

        uploadPMode();
        Mockito.when(backendConnectorProvider.getBackendConnector(ArgumentMatchers.anyString())).thenReturn(backendConnectorMock);
        messageOneId = "msg1-" + randomUUID();

        LOG.putMDC(DomibusLogger.MDC_USER, "test_user");
    }

    @Test
    void receivePullRequest() throws Exception {
        //prepare message to be pulled
        UserMessageLog userMessageLog = itTestsService.submitMessage(messageOneId, PULL_MPC, true);
        assertEquals(MessageStatus.READY_TO_PULL, userMessageLog.getMessageStatus());

        try (MockedStatic<PhaseInterceptorChain> mockedStatic = Mockito.mockStatic(PhaseInterceptorChain.class)) {
            //We mock the PhaseInterceptorChain GetMessage because we are not passing the message into the interceptors
            mockedStatic.when(PhaseInterceptorChain::getCurrentMessage).thenReturn(soapUtil.getSimpleSoapMessage());

            itTestsService.receiveMessage("soapEnvelope-PullRequest-defaultTemplate.xml", null, false, null);
            assertEquals(MessageStatus.WAITING_FOR_RECEIPT, userMessageLogDao.findByEntityId(userMessageLog.getEntityId()).getMessageStatus());

            Mockito.when(reliabilityChecker.check(Mockito.any(SOAPMessage.class), Mockito.any(SOAPMessage.class), Mockito.any(ResponseResult.class), Mockito.any(Reliability.class), Mockito.any(PullReceiptMatcher.class)))
                    .thenReturn(ReliabilityChecker.CheckResult.OK);

            itTestsService.receiveMessage("soapEnvelope-SignalMessage-receipt-pull.xml", messageOneId, false, null);
            assertEquals(MessageStatus.ACKNOWLEDGED, userMessageLogDao.findByEntityId(userMessageLog.getEntityId()).getMessageStatus());
        }

        itTestsService.deleteAllMessages(messageOneId);
    }

    @Test
    void receivePullRequest_expired() throws Exception {
        //prepare message to be pulled
        UserMessageLog userMessageLog = itTestsService.submitMessage(messageOneId, PULL_MPC, true);
        assertEquals(MessageStatus.READY_TO_PULL, userMessageLog.getMessageStatus());

        try (MockedStatic<PhaseInterceptorChain> mockedStatic = Mockito.mockStatic(PhaseInterceptorChain.class)) {
            //We mock the PhaseInterceptorChain GetMessage because we are not passing the message into the interceptors
            mockedStatic.when(PhaseInterceptorChain::getCurrentMessage).thenReturn(soapUtil.getSimpleSoapMessage());

            userMessageLog.setReceived(dateUtil.getDateMinutesAgo(99999999));
            userMessageLogDao.update(userMessageLog);

            itTestsService.receiveMessage("soapEnvelope-PullRequest-defaultTemplate.xml", null, false, null);
            assertEquals(MessageStatus.SEND_FAILURE, userMessageLogDao.findByEntityId(userMessageLog.getEntityId()).getMessageStatus());

            checkSendFailureNotificationProducer("[WAITING_FOR_CALLBACK]:Message expired]");

            MessagingLock lock = messagingLockDao.getLock(messageOneId);
            assertEquals(MessageState.DEL, lock.getMessageState());
        }

        itTestsService.deleteAllMessages(messageOneId);
    }


    @Test
    void receivePullRequest_MessagingLockExpired() throws Exception {
        //prepare message to be pulled
        UserMessageLog userMessageLog = itTestsService.submitMessage(messageOneId, PULL_MPC, true);
        assertEquals(MessageStatus.READY_TO_PULL, userMessageLog.getMessageStatus());

        int sendAttempts = 99;
        executeInTransaction(() -> {
            MessagingLock lock = messagingLockDao.getLock(messageOneId);
            lock.setSendAttempts(sendAttempts);
            messagingLockDao.save(lock);
        });

        try (MockedStatic<PhaseInterceptorChain> mockedStatic = Mockito.mockStatic(PhaseInterceptorChain.class)) {
            //We mock the PhaseInterceptorChain GetMessage because we are not passing the message into the interceptors
            mockedStatic.when(PhaseInterceptorChain::getCurrentMessage).thenReturn(soapUtil.getSimpleSoapMessage());

            itTestsService.receiveMessage("soapEnvelope-PullRequest-defaultTemplate.xml", null, false, null);
            assertEquals(MessageStatus.SEND_FAILURE, userMessageLogDao.findByEntityId(userMessageLog.getEntityId()).getMessageStatus());

            checkSendFailureNotificationProducer("Message expired on pull request for initiator [domibus-red] and mpc [http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/pull]. Reason: [Maximum number of attempts to send the message has been reached:[" + sendAttempts + "]]");
        }

        itTestsService.deleteAllMessages(messageOneId);
    }

    @Test
    @Disabled("EDELIVERY-15672")
    void receivePullRequest_PULL_FAILED() {
        //prepare message to be pulled
        UserMessageLog userMessageLog = itTestsService.submitMessage(messageOneId, PULL_MPC, true);
        assertEquals(MessageStatus.READY_TO_PULL, userMessageLog.getMessageStatus());


        userMessageLog.setSendAttempts(1000);
        userMessageLogDao.update(userMessageLog);

        try (MockedStatic<PhaseInterceptorChain> mockedStatic = Mockito.mockStatic(PhaseInterceptorChain.class)) {
            //We mock the PhaseInterceptorChain GetMessage because we are not passing the message into the interceptors
            mockedStatic.when(PhaseInterceptorChain::getCurrentMessage).thenReturn(soapUtil.getSimpleSoapMessage(exchange));

            Mockito.lenient().when(exchange.put(MSHDispatcher.MESSAGE_TYPE_OUT, MessageType.USER_MESSAGE)).thenThrow(new IllegalArgumentException("TEST"));

            assertThrows(IllegalArgumentException.class, () -> itTestsService.receiveMessage("soapEnvelope-PullRequest-defaultTemplate.xml", null, false, null));
            assertEquals(MessageStatus.SEND_FAILURE, userMessageLogDao.getMessageStatusById(messageOneId));

            checkSendFailureNotificationProducer("[PULL_REQUEST]:Message aborted by reliability check. Increased send attempts to [1]");

            MessagingLock lock = messagingLockDao.getLock(messageOneId);
            assertEquals(MessageState.DEL, lock.getMessageState());
        }

        itTestsService.deleteAllMessages(messageOneId);
    }

    @Test
    void receivePullRequest_ABORT_ChainCertificateInvalidException() throws Exception {
        //prepare message to be pulled
        UserMessageLog userMessageLog = itTestsService.submitMessage(messageOneId, PULL_MPC, true);
        assertEquals(MessageStatus.READY_TO_PULL, userMessageLog.getMessageStatus());

        try (MockedStatic<PhaseInterceptorChain> mockedStatic = Mockito.mockStatic(PhaseInterceptorChain.class)) {
            //We mock the PhaseInterceptorChain GetMessage because we are not passing the message into the interceptors
            mockedStatic.when(PhaseInterceptorChain::getCurrentMessage).thenReturn(soapUtil.getSimpleSoapMessage(exchange));

            Mockito.lenient().when(exchange.put(MSHDispatcher.MESSAGE_TYPE_OUT, MessageType.USER_MESSAGE)).thenThrow(new ChainCertificateInvalidException(DomibusCoreErrorCode.DOM_001, "TEST"));

            itTestsService.receiveMessage("soapEnvelope-PullRequest-defaultTemplate.xml", null, false, null);
            assertEquals(MessageStatus.SEND_FAILURE, userMessageLogDao.findByEntityId(userMessageLog.getEntityId()).getMessageStatus());

            checkSendFailureNotificationProducer("[PULL_REQUEST]:Message aborted by reliability check. Increased send attempts to [1]");

            MessagingLock lock = messagingLockDao.getLock(messageOneId);
            assertEquals(MessageState.DEL, lock.getMessageState());
        }

        itTestsService.deleteAllMessages(messageOneId);
    }

    @Test
    void receivePullRequest_PULL_FAILED_reset() throws Exception {
        //prepare message to be pulled
        UserMessageLog userMessageLog = itTestsService.submitMessage(messageOneId, PULL_MPC, true);
        assertEquals(MessageStatus.READY_TO_PULL, userMessageLog.getMessageStatus());

        try (MockedStatic<PhaseInterceptorChain> mockedStatic = Mockito.mockStatic(PhaseInterceptorChain.class)) {
            //We mock the PhaseInterceptorChain GetMessage because we are not passing the message into the interceptors
            mockedStatic.when(PhaseInterceptorChain::getCurrentMessage).thenReturn(soapUtil.getSimpleSoapMessage());

            itTestsService.receiveMessage("soapEnvelope-PullRequest-defaultTemplate.xml", null, false, null);
            assertEquals(MessageStatus.WAITING_FOR_RECEIPT, userMessageLogDao.findByEntityId(userMessageLog.getEntityId()).getMessageStatus());

            Mockito.when(reliabilityChecker.check(Mockito.any(SOAPMessage.class), Mockito.any(SOAPMessage.class), Mockito.any(ResponseResult.class), Mockito.any(Reliability.class), Mockito.any(PullReceiptMatcher.class)))
                    .thenReturn(ReliabilityChecker.CheckResult.PULL_FAILED);

            itTestsService.receiveMessage("soapEnvelope-SignalMessage-receipt-pull.xml", messageOneId, false, null);
            assertEquals(MessageStatus.READY_TO_PULL, userMessageLogDao.findByEntityId(userMessageLog.getEntityId()).getMessageStatus());
        }

        itTestsService.deleteAllMessages(messageOneId);
    }

    @Test
    void receivePullRequest_PULL_FAILED_failed() throws Exception {
        //prepare message to be pulled
        UserMessageLog userMessageLog = itTestsService.submitMessage(messageOneId, PULL_MPC, true);
        assertEquals(MessageStatus.READY_TO_PULL, userMessageLog.getMessageStatus());

        try (MockedStatic<PhaseInterceptorChain> mockedStatic = Mockito.mockStatic(PhaseInterceptorChain.class)) {
            //We mock the PhaseInterceptorChain GetMessage because we are not passing the message into the interceptors
            mockedStatic.when(PhaseInterceptorChain::getCurrentMessage).thenReturn(soapUtil.getSimpleSoapMessage());

            itTestsService.receiveMessage("soapEnvelope-PullRequest-defaultTemplate.xml", null, false, null);
            UserMessageLog byEntityId = userMessageLogDao.findByEntityId(userMessageLog.getEntityId());
            assertEquals(MessageStatus.WAITING_FOR_RECEIPT, byEntityId.getMessageStatus());

            int sendAttempts = 99;
            byEntityId.setSendAttempts(sendAttempts);
            userMessageLogDao.update(byEntityId);

            Mockito.when(reliabilityChecker.check(Mockito.any(SOAPMessage.class), Mockito.any(SOAPMessage.class), Mockito.any(ResponseResult.class), Mockito.any(Reliability.class), Mockito.any(PullReceiptMatcher.class)))
                    .thenReturn(ReliabilityChecker.CheckResult.PULL_FAILED);

            itTestsService.receiveMessage("soapEnvelope-SignalMessage-receipt-pull.xml", messageOneId, false, null);
            assertEquals(MessageStatus.SEND_FAILURE, userMessageLogDao.findByEntityId(userMessageLog.getEntityId()).getMessageStatus());

            checkSendFailureNotificationProducer("[PULL_RECEIPT]: has no more attempt, it has been pulled [" + (sendAttempts + 1) + "] times");
        }

        itTestsService.deleteAllMessages(messageOneId);
    }

    @Test
    void sendPullRequest() throws Exception {
        //prepare the message to be pulled
        UserMessageLog userMessageLog = itTestsService.submitMessage(messageOneId, PULL_MPC, true);
        assertEquals(MessageStatus.READY_TO_PULL, userMessageLog.getMessageStatus());

        try (MockedStatic<PhaseInterceptorChain> mockedStatic = Mockito.mockStatic(PhaseInterceptorChain.class)) {
            //We mock the PhaseInterceptorChain GetMessage because we are not passing the message into the interceptors
            mockedStatic.when(PhaseInterceptorChain::getCurrentMessage).thenReturn(soapUtil.getSimpleSoapMessage());

            itTestsService.receiveMessage("soapEnvelope-PullRequest-defaultTemplate.xml", null, false, null);
            assertEquals(MessageStatus.WAITING_FOR_RECEIPT, userMessageLogDao.findByEntityId(userMessageLog.getEntityId()).getMessageStatus());

            Mockito.when(reliabilityChecker.check(Mockito.any(SOAPMessage.class), Mockito.any(SOAPMessage.class), Mockito.any(ResponseResult.class), Mockito.any(Reliability.class), Mockito.any(PullReceiptMatcher.class)))
                    .thenReturn(ReliabilityChecker.CheckResult.OK);

            itTestsService.receiveMessage("soapEnvelope-SignalMessage-receipt-pull.xml", messageOneId, false, null);
            assertEquals(MessageStatus.ACKNOWLEDGED, userMessageLogDao.findByEntityId(userMessageLog.getEntityId()).getMessageStatus());

        }
        itTestsService.deleteAllMessages(messageOneId);

    }

}
