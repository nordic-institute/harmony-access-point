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
import eu.domibus.core.message.pull.PullMessageService;
import eu.domibus.core.message.pull.PullReceiptMatcher;
import eu.domibus.core.message.reliability.ReliabilityChecker;
import eu.domibus.core.util.SoapUtil;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.test.common.SoapSampleUtil;
import jakarta.xml.soap.SOAPMessage;
import org.apache.cxf.message.ExchangeImpl;
import org.apache.cxf.phase.PhaseInterceptorChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

import static java.util.UUID.randomUUID;
import static org.junit.jupiter.api.Assertions.assertEquals;

@ExtendWith(MockitoExtension.class)
public class PullRequestReceiverIT extends AbstractTomcatTestIT {
    private final static DomibusLogger LOG = DomibusLoggerFactory.getLogger(UserMessageLogDaoIT.class);
    public static final String PULL_MPC = "http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/pull";

    private static final int MINUTES_IN_A_YEAR = 525600;

    /**
     * Every message this fixture owns is named from here, which is also how its locks are found,
     * so the prefix belongs to this class alone. Other classes build identifiers of their own and
     * a shared prefix would make the count below read theirs as residue of this one.
     */
    private static final String FIXTURE_MESSAGE_PREFIX = "PullRequestReceiverIT-";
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
    protected PullMessageService pullMessageService;

    @Autowired
    protected DateUtil dateUtil;

    @Spy
    private ExchangeImpl exchange;
    private UserMessageLog userMessageLog;
    private long entityId;

    @BeforeEach
    public void setup() throws Exception {
        deleteAllMessages();

        uploadPMode();
        Mockito.when(backendConnectorProvider.getBackendConnector(ArgumentMatchers.anyString())).thenReturn(backendConnectorMock);
        messageOneId = FIXTURE_MESSAGE_PREFIX + randomUUID();

        LOG.putMDC(DomibusLogger.MDC_USER, "test_user");

        // A lock surviving here belongs to a case that ran before this one, and it would be served
        // to whichever case pulls next in place of its own message. The teardown clears them, so
        // this reads zero unless that clearing stopped happening.
        assertEquals(0L, pullLocksOwnedByThisFixture(), "a previous case left its pull lock behind");

        //prepare message to be pulled
        userMessageLog = itTestsService.submitMessage(messageOneId, PULL_MPC, true);
        assertEquals(MessageStatus.READY_TO_PULL, userMessageLog.getMessageStatus());

        // The pull selection takes the lock only while its next attempt lies strictly before the
        // moment the request arrives, and the submit above stamps that moment as now. An engine
        // that rounds a fractional timestamp to the second then stores it after the request that
        // follows milliseconds later, and the message is never served. The premise of every case
        // here is a message already available, so the moment is put in the past explicitly rather
        // than left to which side of half a second the clock happened to land on.
        executeInTransaction(() -> {
            MessagingLock lock = messagingLockDao.getLock(messageOneId);
            lock.setNextAttempt(dateUtil.getDateMinutesAgo(1));
            messagingLockDao.save(lock);
        });

        entityId = userMessageLog.getEntityId();
    }

    @AfterEach
    public void tearDown() {
        // The lock goes first and by identifier, because it outlives the message it names: the
        // message deletion below does not touch it, and a case that failed before consuming it
        // would otherwise leave it for the next one.
        pullMessageService.deletePullMessageLock(messageOneId);
        errorLogService.deleteErrorLogsByMessageIdInError(List.of(entityId));
        itTestsService.deleteAllMessages(messageOneId);
    }

    private long pullLocksOwnedByThisFixture() {
        return em.createQuery("select count(lock) from MessagingLock lock where lock.messageId like :prefix", Long.class)
                .setParameter("prefix", FIXTURE_MESSAGE_PREFIX + "%")
                .getSingleResult();
    }

    @Test
    void receivePullRequest() throws Exception {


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


    }

    @Test
    void receivePullRequest_expired() throws Exception {


        try (MockedStatic<PhaseInterceptorChain> mockedStatic = Mockito.mockStatic(PhaseInterceptorChain.class)) {
            //We mock the PhaseInterceptorChain GetMessage because we are not passing the message into the interceptors
            mockedStatic.when(PhaseInterceptorChain::getCurrentMessage).thenReturn(soapUtil.getSimpleSoapMessage());

            // A year is past every expiry this message can carry, and it keeps the moment inside
            // the range the RECEIVED timestamp holds on the deployed engines, which starts in
            // 1970.
            userMessageLog.setReceived(dateUtil.getDateMinutesAgo(MINUTES_IN_A_YEAR));
            userMessageLogDao.update(userMessageLog);

            itTestsService.receiveMessage("soapEnvelope-PullRequest-defaultTemplate.xml", null, false, null);
            assertEquals(MessageStatus.SEND_FAILURE, userMessageLogDao.findByEntityId(userMessageLog.getEntityId()).getMessageStatus());

            checkSendFailureNotificationProducer("[WAITING_FOR_CALLBACK]:Message expired");

            MessagingLock lock = messagingLockDao.getLock(messageOneId);
            assertEquals(MessageState.DEL, lock.getMessageState());
        }


    }


    @Test
    void receivePullRequest_MessagingLockExpired() throws Exception {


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


    }

    @Test
    void receivePullRequest_PULL_FAILED() throws Exception {
        int sendAttempts = 1000;
        userMessageLog.setSendAttempts(sendAttempts);
        userMessageLogDao.update(userMessageLog);

        try (MockedStatic<PhaseInterceptorChain> mockedStatic = Mockito.mockStatic(PhaseInterceptorChain.class)) {
            //We mock the PhaseInterceptorChain GetMessage because we are not passing the message into the interceptors
            mockedStatic.when(PhaseInterceptorChain::getCurrentMessage).thenReturn(soapUtil.getSimpleSoapMessage(exchange));

            Mockito.lenient().when(exchange.put(MSHDispatcher.MESSAGE_TYPE_OUT, MessageType.USER_MESSAGE)).thenThrow(new IllegalArgumentException("TEST"));

            itTestsService.receiveMessage("soapEnvelope-PullRequest-defaultTemplate.xml", null, false, null);
            assertEquals(MessageStatus.SEND_FAILURE, userMessageLogDao.getMessageStatusById(messageOneId));

            checkSendFailureNotificationProducer("[PULL_REQUEST]: Message has no more attempt, it has been pulled [" + (sendAttempts + 2) + "] times");

            MessagingLock lock = messagingLockDao.getLock(messageOneId);
            assertEquals(MessageState.DEL, lock.getMessageState());
        }
    }

    @Test
    void receivePullRequest_ABORT_ChainCertificateInvalidException() throws Exception {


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


    }

    @Test
    void receivePullRequest_PULL_FAILED_reset() throws Exception {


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


    }

    @Test
    void receivePullRequest_PULL_FAILED_failed() throws Exception {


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


    }

    @Test
    void sendPullRequest() throws Exception {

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


    }

}
