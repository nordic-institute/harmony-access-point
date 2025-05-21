package eu.domibus.core.message.retention;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.model.MessageStatus;
import eu.domibus.api.model.UserMessageLog;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.util.DateUtil;
import eu.domibus.core.pmode.ConfigurationDAO;
import eu.domibus.test.ITQuartzService;
import eu.domibus.test.ITTestsService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.Date;
import java.util.List;

public class RetentionWorkerIT extends AbstractTomcatTestIT {

    @Autowired
    private ITQuartzService itQuartzService;

    @Autowired
    private ITTestsService itTestsService;

    @Autowired
    protected List<MessageRetentionService> messageRetentionServices;

    @Autowired
    private ConfigurationDAO configurationDAO;

    @Autowired
    private DateUtil dateUtil;

    @Autowired
    protected DomibusPropertyProvider domibusPropertyProvider;

    private RetentionWorker retentionWorker;

    private UserMessageLog downloadedNow;
    private UserMessageLog downloadedBefore;

    private UserMessageLog receivedNow;
    private UserMessageLog receivedBefore;

    private UserMessageLog sendFailedNow;
    private UserMessageLog sendFailedBefore;

    private UserMessageLog deletedNow;
    private UserMessageLog deletedBefore;

    private UserMessageLog ackNow;
    private UserMessageLog ackBefore;

    @BeforeEach
    void setUp() throws Exception {
        retentionWorker = new RetentionWorker();

        itQuartzService.initDomibusQuartzJobBean(retentionWorker);

        ReflectionTestUtils.setField(retentionWorker, "domibusPropertyProvider", domibusPropertyProvider);
        ReflectionTestUtils.setField(retentionWorker, "messageRetentionServices", messageRetentionServices);
        ReflectionTestUtils.setField(retentionWorker, "configurationDAO", configurationDAO);

        uploadPMode(null, "dataset/pmode/PModeTemplate_retention.xml", null);

        Mockito.when(backendConnectorProvider.getBackendConnector(ArgumentMatchers.anyString())).thenReturn(backendConnectorMock);

        downloadedNow = receiveMessage(MessageStatus.DOWNLOADED, dateUtil.convertFromLocalDateTime(LocalDateTime.now()));
        downloadedBefore = receiveMessage(MessageStatus.DOWNLOADED, dateUtil.convertFromLocalDateTime(LocalDateTime.now().minusMinutes(1500)));

        receivedNow = receiveMessage(MessageStatus.RECEIVED, dateUtil.convertFromLocalDateTime(LocalDateTime.now()));
        receivedBefore = receiveMessage(MessageStatus.RECEIVED, dateUtil.convertFromLocalDateTime(LocalDateTime.now().minusMinutes(1500)));

        sendFailedNow = receiveMessage(MessageStatus.SEND_FAILURE, dateUtil.convertFromLocalDateTime(LocalDateTime.now()));
        sendFailedBefore = receiveMessage(MessageStatus.SEND_FAILURE, dateUtil.convertFromLocalDateTime(LocalDateTime.now().minusMinutes(1500)));

        deletedNow = receiveMessage(MessageStatus.DELETED, dateUtil.convertFromLocalDateTime(LocalDateTime.now()));
        deletedBefore = receiveMessage(MessageStatus.DELETED, dateUtil.convertFromLocalDateTime(LocalDateTime.now().minusMinutes(1000))); // only using the metadataRetentionOffset

        ackNow = receiveMessage(MessageStatus.ACKNOWLEDGED, dateUtil.convertFromLocalDateTime(LocalDateTime.now()));
        ackBefore = receiveMessage(MessageStatus.ACKNOWLEDGED, dateUtil.convertFromLocalDateTime(LocalDateTime.now().minusMinutes(1500)));
    }

    @AfterEach
    void tearDown() {
        itTestsService.deleteAllMessages(
                downloadedNow.getUserMessage().getMessageId(),
                downloadedBefore.getUserMessage().getMessageId(),

                receivedNow.getUserMessage().getMessageId(),
                receivedBefore.getUserMessage().getMessageId(),

                sendFailedNow.getUserMessage().getMessageId(),
                sendFailedBefore.getUserMessage().getMessageId(),

                deletedNow.getUserMessage().getMessageId(),
                deletedBefore.getUserMessage().getMessageId(),

                ackNow.getUserMessage().getMessageId(),
                ackBefore.getUserMessage().getMessageId()
        );
    }

    private UserMessageLog receiveMessage(MessageStatus messageStatus, Date timeT) throws Exception {
        return itTestsService.sendMessageWithStatus(messageStatus, null, timeT);
    }

    @Test
    void retentionJob() {

        retentionWorker.executeJob(null, new Domain("default", "default"));

        Assertions.assertNotNull(userMessageLogDao.findByEntityId(downloadedNow.getEntityId()));
        Assertions.assertNull(userMessageLogDao.findByEntityId(downloadedBefore.getEntityId()));

        Assertions.assertNotNull(userMessageLogDao.findByEntityId(receivedNow.getEntityId()));
        Assertions.assertNull(userMessageLogDao.findByEntityId(receivedBefore.getEntityId()));

        //TODO EDELIVERY-14942 filtering based on modified time: find a way to test this.
//        Assertions.assertNotNull(userMessageLogDao.findByEntityId(sendFailedNow.getEntityId()));
//        Assertions.assertNull(userMessageLogDao.findByEntityId(sendFailedBefore.getEntityId()));

        Assertions.assertNull(userMessageLogDao.findByEntityId(deletedNow.getEntityId()));
        Assertions.assertNull(userMessageLogDao.findByEntityId(deletedBefore.getEntityId()));
    }
}
