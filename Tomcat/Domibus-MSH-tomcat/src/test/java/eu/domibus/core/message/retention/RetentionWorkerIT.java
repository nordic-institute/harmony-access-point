package eu.domibus.core.message.retention;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.model.MessageStatus;
import eu.domibus.api.model.UserMessageLog;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.scheduler.DomibusQuartzStatusService;
import eu.domibus.api.util.DateUtil;
import eu.domibus.core.pmode.ConfigurationDAO;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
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

import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Date;
import java.util.List;

import static eu.domibus.api.model.MessageStatus.*;
import static eu.domibus.api.model.MessageStatus.ACKNOWLEDGED;
import static eu.domibus.api.model.MessageStatus.DELETED;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_EARCHIVE_ACTIVE;

public class RetentionWorkerIT extends AbstractTomcatTestIT {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(RetentionWorkerIT.class);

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
        // Mock quartz status service to avoid NPE in isSchedulerRunning during manual invocation
        DomibusQuartzStatusService domibusQuartzStatusService = Mockito.mock(DomibusQuartzStatusService.class);
        Mockito.when(domibusQuartzStatusService.isSchedulerRunning(ArgumentMatchers.any())).thenReturn(true);
        ReflectionTestUtils.setField(retentionWorker, "domibusQuartzStatusService", domibusQuartzStatusService);

        uploadPMode(null, "dataset/pmode/PModeTemplate_retention.xml", null);

        Mockito.when(backendConnectorProvider.getBackendConnector(ArgumentMatchers.anyString())).thenReturn(backendConnectorMock);

        downloadedNow = sendMessage(DOWNLOADED, Date.from(ZonedDateTime.now(ZoneOffset.UTC).toInstant()));
        downloadedBefore = sendMessage(DOWNLOADED, Date.from(ZonedDateTime.now(ZoneOffset.UTC).minusMinutes(1500).toInstant()));

        receivedNow = sendMessage(RECEIVED, Date.from(ZonedDateTime.now(ZoneOffset.UTC).toInstant()));
        receivedBefore = sendMessage(RECEIVED, Date.from(ZonedDateTime.now(ZoneOffset.UTC).minusMinutes(1500).toInstant()));

        sendFailedNow = sendMessage(SEND_FAILURE, Date.from(ZonedDateTime.now(ZoneOffset.UTC).toInstant()));
        sendFailedBefore = sendMessage(SEND_FAILURE, Date.from(ZonedDateTime.now(ZoneOffset.UTC).minusMinutes(1500).toInstant()));

        deletedNow = sendMessage(DELETED, Date.from(ZonedDateTime.now(ZoneOffset.UTC).toInstant()));
        deletedBefore = sendMessage(DELETED, Date.from(ZonedDateTime.now(ZoneOffset.UTC).minusMinutes(1000).toInstant())); // only using the metadataRetentionOffset

        ackNow = sendMessage(ACKNOWLEDGED, Date.from(ZonedDateTime.now(ZoneOffset.UTC).toInstant()));
        ackBefore = sendMessage(ACKNOWLEDGED, Date.from(ZonedDateTime.now(ZoneOffset.UTC).minusMinutes(1500).toInstant()));

        domibusPropertyProvider.setProperty(DomainService.DEFAULT_DOMAIN, DOMIBUS_EARCHIVE_ACTIVE, "false");
        domibusPropertyProvider.setProperty(DOMIBUS_EARCHIVE_ACTIVE, "false");
    }

    @AfterEach
    void tearDown() {
        LOG.info("Delete all messages");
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

    private UserMessageLog sendMessage(MessageStatus messageStatus, Date timeT) throws Exception {
        return itTestsService.sendMessageWithStatus(messageStatus, null, timeT);
    }

    @Test
    void retentionJob() {

        LOG.info("Start retention job");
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
