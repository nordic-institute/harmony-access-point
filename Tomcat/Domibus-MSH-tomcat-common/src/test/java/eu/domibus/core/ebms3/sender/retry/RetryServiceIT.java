package eu.domibus.core.ebms3.sender.retry;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.model.MessageState;
import eu.domibus.api.model.MessageStatus;
import eu.domibus.api.model.UserMessageLog;
import eu.domibus.api.util.DateUtil;
import eu.domibus.common.JPAConstants;
import eu.domibus.common.dao.UserMessageLogDaoIT;
import eu.domibus.core.message.MessageStatusDao;
import eu.domibus.core.message.UserMessageLogDao;
import eu.domibus.core.message.pull.MessagingLock;
import eu.domibus.core.message.pull.MessagingLockDao;
import eu.domibus.core.message.pull.PullMessageService;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_PULL_RECEIPT_TIMEOUT;
import static java.util.UUID.randomUUID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

public class RetryServiceIT extends AbstractTomcatTestIT {

    private final static DomibusLogger LOG = DomibusLoggerFactory.getLogger(UserMessageLogDaoIT.class);

    public static final String PULL_MPC = "http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/pull";

    private String messageOneId;

    @Autowired
    protected RetryService retryService;

    @Autowired
    protected MessagingLockDao messagingLockDao;

    @Autowired
    protected PullMessageService pullMessageService;

    @Autowired
    protected UserMessageLogDao userMessageLogDao;

    @Autowired
    protected DateUtil dateUtil;
    @Autowired
    protected MessageStatusDao messageStatusDao;

    @PersistenceContext(unitName = JPAConstants.PERSISTENCE_UNIT_NAME)
    private EntityManager entityManager;
    private long entityId;
    private UserMessageLog userMessageLog;

    @BeforeEach
    public void setup() throws Exception {
        deleteAllMessages();

        uploadPMode();
        Mockito.when(backendConnectorProvider.getBackendConnector(ArgumentMatchers.anyString())).thenReturn(backendConnectorMock);
        messageOneId = "RetryServiceIT-" + randomUUID();

        LOG.putMDC(DomibusLogger.MDC_USER, "test_user");

        //prepare message to be pulled
        userMessageLog = itTestsService.submitMessage(messageOneId, PULL_MPC, true);
        assertEquals(MessageStatus.READY_TO_PULL, userMessageLog.getMessageStatus());

        entityId = userMessageLog.getEntityId();
    }

    @AfterEach
    public void teardown() {
        // The lock outlives the message it names, since the message deletion below does not touch
        // it, so this fixture clears the one it owns whether or not its case reached the end.
        pullMessageService.deletePullMessageLock(messageOneId);
        errorLogService.deleteErrorLogsByMessageIdInError(List.of(entityId));
        itTestsService.deleteAllMessages(messageOneId);
    }

    @Test
    void bulkExpirePullMessages_staled()  {
        executeInTransaction(() -> {
            MessagingLock lock = messagingLockDao.getLock(messageOneId);
            lock.setStaled(dateUtil.getDateMinutesAgo(9999));
            messagingLockDao.save(lock);
        });

        retryService.bulkExpirePullMessages(() -> false);

        MessagingLock lock = messagingLockDao.getLock(messageOneId);
        assertNull(lock);
        assertEquals(MessageStatus.SEND_FAILURE, userMessageLogDao.getMessageStatusById(messageOneId));
        checkSendFailureNotificationProducer("Message expired before being pulled");
    }

    @Test
    void bulkExpirePullMessages_WaitingForReceipt()  {
        userMessageLog.setMessageStatus(messageStatusDao.findOrCreate(MessageStatus.WAITING_FOR_RECEIPT));

        userMessageLogDao.update(userMessageLog);

        executeInTransaction(() -> {
            MessagingLock lock = messagingLockDao.getLock(messageOneId);
            lock.setStaled(dateUtil.getDateMinutesAgo(9999));
            messagingLockDao.save(lock);
        });

        retryService.bulkExpirePullMessages(() -> false);

        MessagingLock lock = messagingLockDao.getLock(messageOneId);
        assertNull(lock);
        assertEquals(MessageStatus.SEND_FAILURE, userMessageLogDao.getMessageStatusById(messageOneId));
        checkSendFailureNotificationProducer("Receipt is missing");
    }

    @Test
    void resetWaitingForReceiptPullMessages_sendFailed()  {
        Integer saved = domibusPropertyProvider.getIntegerProperty(DOMIBUS_PULL_RECEIPT_TIMEOUT);
        domibusPropertyProvider.setProperty(DOMIBUS_PULL_RECEIPT_TIMEOUT, "1");
        int sendAttempts = 1000;
        executeInTransaction(() -> {
            MessagingLock lock = messagingLockDao.getLock(messageOneId);
            lock.setMessageState(MessageState.WAITING);
            lock.setNextAttempt(dateUtil.getDateMinutesAgo(100));
            lock.setSendAttempts(sendAttempts);
            messagingLockDao.save(lock);
        });

        executeInTransaction(() -> {
            // set modification time without triggering the @PrePersist
            Query query = entityManager.createQuery("update MessagingLock set modificationTime = :modificationTime where messageId = :messageId");
            query.setParameter("messageId", messageOneId);
            query.setParameter("modificationTime", dateUtil.getDateMinutesAgo(100));
            query.executeUpdate();
        });

        retryService.resetWaitingForReceiptPullMessages(() -> false);

        MessagingLock lock = messagingLockDao.getLock(messageOneId);
        assertEquals(MessageState.DEL, lock.getMessageState());

        assertEquals(MessageStatus.SEND_FAILURE, userMessageLogDao.getMessageStatusById(messageOneId));
        checkSendFailureNotificationProducer("[resetWaitingForReceiptPullMessages]: Message has no more attempt or is expired. Send Attempts: ["+sendAttempts+"]; Send Attempts max:");

        domibusPropertyProvider.setProperty(DOMIBUS_PULL_RECEIPT_TIMEOUT, saved+"");
    }

    @Test
    void bulkDeletePullMessages() {
        executeInTransaction(() -> {
            MessagingLock lock = messagingLockDao.getLock(messageOneId);
            lock.setMessageState(MessageState.DEL);
            messagingLockDao.save(lock);
        });

        retryService.bulkDeletePullMessages(() -> false);

        MessagingLock lock = messagingLockDao.getLock(messageOneId);
        assertNull(lock);
    }
}
