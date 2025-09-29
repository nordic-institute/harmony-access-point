package eu.domibus.core.earchive;

import com.google.common.primitives.Longs;
import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.earchive.*;
import eu.domibus.api.model.MSHRole;
import eu.domibus.api.model.UserMessageLog;
import eu.domibus.api.model.UserMessageLogDto;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.util.TsidUtil;
import eu.domibus.common.JPAConstants;
import eu.domibus.common.MessageDaoTestUtil;
import eu.domibus.core.message.retention.UserMessageDeletionService;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.apache.commons.lang3.time.DateUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.*;
import java.util.stream.Collectors;

import static eu.domibus.core.earchive.EArchivingDefaultService.CONTINUOUS_ID;
import static eu.domibus.core.earchive.EArchivingDefaultService.SANITY_ID;
import static org.junit.jupiter.api.Assertions.*;

/**
 * @author François Gautier
 * @since 5.0
 */
public class EArchivingDefaultServiceIT extends AbstractTomcatTestIT {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(EArchivingDefaultServiceIT.class);
    @Autowired
    EArchivingDefaultService eArchivingService;

    @Autowired
    EArchiveBatchStartDao eArchiveBatchStartDao;

    @Autowired
    EArchiveBatchDao eArchiveBatchDao;

    @Autowired
    EArchiveBatchUserMessageDao eArchiveBatchUserMessageDao;

    @Autowired
    EArchiveBatchUtil eArchiveBatchUtil;

    @Autowired
    MessageDaoTestUtil messageDaoTestUtil;

    @Autowired
    UserMessageDeletionService deletionService;

    @PersistenceContext(unitName = JPAConstants.PERSISTENCE_UNIT_NAME)
    protected EntityManager em;

    @Autowired
    TsidUtil tsidUtil;

    @Autowired
    protected DomibusPropertyProvider domibusPropertyProvider;

    EArchiveBatchEntity batch1;
    EArchiveBatchEntity batch2;
    UserMessageLog uml1;
    UserMessageLog uml2;
    UserMessageLog uml3;
    UserMessageLog uml4;
    UserMessageLog uml5;
    UserMessageLog uml6;
    UserMessageLog uml7_not_archived;
    UserMessageLog uml8_not_archived;

    @BeforeEach
    public void setUp() throws Exception {
        assertEquals(0L, ((long) getContinuousStartDate().getLastPkUserMessage()));
        assertEquals(0L, ((long) getSanitizerStartDate().getLastPkUserMessage()));
        // prepare
        Date currentDate = Calendar.getInstance().getTime();
        uml1 = messageDaoTestUtil.createUserMessageAndUserMessageLog("EArchivingDefaultServiceIT-" + UUID.randomUUID(), currentDate);
        uml2 = messageDaoTestUtil.createUserMessageAndUserMessageLog("EArchivingDefaultServiceIT-" + UUID.randomUUID(), currentDate);
        uml3 = messageDaoTestUtil.createUserMessageAndUserMessageLog("EArchivingDefaultServiceIT-" + UUID.randomUUID(), currentDate);
        uml4 = messageDaoTestUtil.createUserMessageAndUserMessageLog("EArchivingDefaultServiceIT-" + UUID.randomUUID(), currentDate);
        uml5 = messageDaoTestUtil.createUserMessageAndUserMessageLog("EArchivingDefaultServiceIT-" + UUID.randomUUID(), currentDate);
        uml6 = messageDaoTestUtil.createUserMessageAndUserMessageLog("EArchivingDefaultServiceIT-" + UUID.randomUUID(), currentDate);
        uml7_not_archived = messageDaoTestUtil.createUserMessageAndUserMessageLog("EArchivingDefaultServiceIT-" + UUID.randomUUID(), currentDate);
        uml8_not_archived = messageDaoTestUtil.createUserMessageAndUserMessageLog("EArchivingDefaultServiceIT-" + UUID.randomUUID(), currentDate);

        batch1 = EArchiveTestUtils.createEArchiveBatchEntity(
                "EArchivingDefaultServiceIT-" + UUID.randomUUID(),
                EArchiveRequestType.CONTINUOUS,
                EArchiveBatchStatus.EXPORTED,
                DateUtils.addDays(currentDate, -30),
                uml1.getEntityId(),
                uml3.getEntityId(),
                3,
                "/tmp/batch");
        eArchiveBatchDao.create(batch1);
        eArchiveBatchUserMessageDao.create(batch1, Arrays.asList(
                new EArchiveBatchUserMessage(uml1.getEntityId(), uml1.getUserMessage().getMessageId()),
                new EArchiveBatchUserMessage(uml2.getEntityId(), uml2.getUserMessage().getMessageId()),
                new EArchiveBatchUserMessage(uml3.getEntityId(), uml3.getUserMessage().getMessageId())));

        batch2 = EArchiveTestUtils.createEArchiveBatchEntity(
                "EArchivingDefaultServiceIT-" + UUID.randomUUID(),
                EArchiveRequestType.CONTINUOUS,
                EArchiveBatchStatus.FAILED,
                DateUtils.addDays(currentDate, -5),
                2110100000000011L,
                2110100000000020L,
                2,
                "/tmp/batch");
        eArchiveBatchDao.create(batch2);

        eArchiveBatchUserMessageDao.create(this.batch2, Arrays.asList(
                new EArchiveBatchUserMessage(uml4.getEntityId(), uml4.getUserMessage().getMessageId()),
                new EArchiveBatchUserMessage(uml5.getEntityId(), uml5.getUserMessage().getMessageId())
        ));
    }

    @AfterEach
    public void tearDown() {
        messageDaoTestUtil.deleteMessages(Longs.asList(uml1.getEntityId(),
                uml2.getEntityId(),
                uml3.getEntityId(),
                uml4.getEntityId(),
                uml5.getEntityId(),
                uml6.getEntityId(),
                uml7_not_archived.getEntityId(),
                uml8_not_archived.getEntityId()));
        eArchiveBatchDao.deleteAll(Arrays.asList(batch1, batch2));


        executeInTransaction(() -> {
            EArchiveBatchStart continuousStartDate = getContinuousStartDate();
            continuousStartDate.setLastPkUserMessage(0L);
            EArchiveBatchStart sanitizerStartDate = getSanitizerStartDate();
            sanitizerStartDate.setLastPkUserMessage(0L);
            eArchiveBatchStartDao.merge(continuousStartDate);
            eArchiveBatchStartDao.merge(sanitizerStartDate);
        });


    }

    private EArchiveBatchStart getSanitizerStartDate() {
        return eArchiveBatchStartDao.read(SANITY_ID);
    }

    private EArchiveBatchStart getContinuousStartDate() {
        return eArchiveBatchStartDao.read(CONTINUOUS_ID);
    }

    @Test
    public void updateStartDateContinuousArchive() {

        Long startMessageDate = 21102610L;
        eArchivingService.updateStartDateContinuousArchive(startMessageDate);

        executeInTransaction(() -> {
            assertEquals(eArchiveBatchUtil.dateToPKUserMessageId(startMessageDate),
                    eArchiveBatchStartDao.findByReference(CONTINUOUS_ID).getLastPkUserMessage());

        });
    }

    @Test
    public void getStartDateContinuousArchive() {
        Long startDateContinuousArchive = eArchivingService.getStartDateContinuousArchive();

        //2020-01-01T00:00:00.000Z
        assertEquals(20010100L, startDateContinuousArchive.longValue());
    }

    @Test
    public void updateStartDateSanityArchive() {
        Long startMessageDate = 10071000L;
        eArchivingService.updateStartDateSanityArchive(startMessageDate);
        executeInTransaction(() -> {
            assertEquals(eArchiveBatchUtil.dateToPKUserMessageId(startMessageDate),
                    eArchiveBatchStartDao.findByReference(SANITY_ID).getLastPkUserMessage());
        });
    }

    @Test
    public void getStartDateSanityArchive() {
        Long startDateSanityArchive = eArchivingService.getStartDateSanityArchive();

        //2020-01-01T00:00:00.000Z
        assertEquals(20010100L, startDateSanityArchive.longValue());
    }

    @Test
    public void getBatchCount() {
        Long batchRequestsCount = eArchivingService.getBatchRequestListCount(new EArchiveBatchFilter());
        assertEquals(2, batchRequestsCount.longValue());
    }

    @Test
    public void getBatchListDefaultFilter() {
        EArchiveBatchFilter filter = new EArchiveBatchFilter();
        List<EArchiveBatchRequestDTO> batchRequestsCount = eArchivingService.getBatchRequestList(filter);
        for (EArchiveBatchRequestDTO eArchiveBatchRequestDTO : batchRequestsCount) {
            LOG.info("getBatchListDefaultFilter [{}]", eArchiveBatchRequestDTO.toString());
        }
        assertEquals(2, batchRequestsCount.size());
        // descending order
        // the batch 1 is last in list
        assertEquals(batch1.getBatchId(), batchRequestsCount.get(batchRequestsCount.size() - 1).getBatchId());
        assertEquals(uml1.getEntityId(), batchRequestsCount.get(batchRequestsCount.size() - 1).getMessageStartId().longValue());
        assertEquals(uml3.getEntityId(), batchRequestsCount.get(batchRequestsCount.size() - 1).getMessageEndId().longValue());
    }

    @Test
    public void getBatchListFilterDates() {
        Date currentDate = Calendar.getInstance().getTime();
        EArchiveBatchFilter filter = new EArchiveBatchFilter(null, DateUtils.addDays(currentDate, -40), DateUtils.addDays(currentDate, -20), null, null);
        List<EArchiveBatchRequestDTO> batchRequestsCount = eArchivingService.getBatchRequestList(filter);
        // second batch2 with only one message
        assertEquals(1, batchRequestsCount.size());
    }

    @Test
    public void getBatchListFilterStatus() {
        EArchiveBatchFilter filter = new EArchiveBatchFilter(Collections.singletonList(EArchiveRequestType.CONTINUOUS), null, null, null, null);
        List<EArchiveBatchRequestDTO> batchRequestsCount = eArchivingService.getBatchRequestList(filter);
        // second batch2 with only one message
        assertEquals(2, batchRequestsCount.size());
        assertEquals(batchRequestsCount.get(0).getMessageEndId(), batchRequestsCount.get(0).getMessageEndId());
    }

    @Test
    public void getBatchUserMessageListExported() {
        // given
        String batchId = batch1.getBatchId();
        // when
        Long messageCount = eArchivingService.getExportedBatchUserMessageListCount(batchId);
        List<String> messageList = eArchivingService.getExportedBatchUserMessageList(batchId, null, null);
        // then
        assertNotNull(messageCount);
        assertEquals(3, messageList.size());
        assertEquals(messageCount.intValue(), messageList.size());
    }


    @Test
    public void getBatchUserMessageListFailed() {
        // given - batch2 has status failed
        String batchId = batch2.getBatchId();
        // when
        Long messageCount = eArchivingService.getExportedBatchUserMessageListCount(batchId);
        List<String> messageList = eArchivingService.getExportedBatchUserMessageList(batchId, null, null);
        // then - no messages are exported!
        assertNotNull(messageCount);
        assertEquals(0, messageList.size());
        assertEquals(messageCount.intValue(), messageList.size());

    }

    @Test
    public void getNotArchivedMessages() {
        Date currentDate = Calendar.getInstance().getTime();
        Long startDate = tsidUtil.zonedTimeDateToMaxTsid(ZonedDateTime.ofInstant(DateUtils.addDays(currentDate, -30).toInstant(), ZoneOffset.UTC));
        Long endDate = tsidUtil.zonedTimeDateToMaxTsid(ZonedDateTime.ofInstant(DateUtils.addDays(currentDate, 1).toInstant(), ZoneOffset.UTC));

        List<String> messages = eArchivingService.getNotArchivedMessages(startDate,
                endDate, null, null);

        // According to the discussion service must return all messages which does not have set archive date!
        int expectedCount = 8;
        assertTrue(expectedCount <= messages.size()); // the db may contain messages from other non-transactional tests
        assertTrue(messages.contains(uml1.getUserMessage().getMessageId()));
        assertTrue(messages.contains(uml8_not_archived.getUserMessage().getMessageId()));
    }

    @Test
    public void getNotArchivedMessagesCount() {
        Date currentDate = Calendar.getInstance().getTime();
        Long startDate = tsidUtil.zonedTimeDateToMaxTsid(ZonedDateTime.ofInstant(DateUtils.addDays(currentDate, -30).toInstant(), ZoneOffset.UTC));
        Long endDate = tsidUtil.zonedTimeDateToMaxTsid(ZonedDateTime.ofInstant(DateUtils.addDays(currentDate, 1).toInstant(), ZoneOffset.UTC));

        Long count = eArchivingService.getNotArchivedMessagesCount(startDate,
                endDate);

        // According to the discussion service must return all messages which does not have set archive date!
        int expectedCount = 8;
        assertTrue(expectedCount <= count); // the db may contain messages from other non-transactional tests
    }

    @Test
    public void getNotArchivedMessages_noStartnoEnd() {
        List<String> messages = eArchivingService.getNotArchivedMessages(null,
                null, null, null);

        // According to the discussion service must return all messages which does not have set archive date!
        int expectedCount = 8;
        assertTrue(expectedCount <= messages.size()); // the db may contain messages from other non-transactional tests
        assertTrue(messages.contains(uml1.getUserMessage().getMessageId()));
        assertTrue(messages.contains(uml8_not_archived.getUserMessage().getMessageId()));
    }

    @Test
    public void testExecuteBatchIsArchived() {
        // given
        List<EArchiveBatchUserMessage> messageList = eArchiveBatchUserMessageDao.getBatchMessageList(batch1.getEntityId(), null, null);
        assertEquals(3, messageList.size());
        for (EArchiveBatchUserMessage eArchiveBatchUserMessage : messageList) {
            assertNull(userMessageLogDao.findByMessageId(eArchiveBatchUserMessage.getMessageId()).getArchived());
        }
        assertNotEquals(EArchiveBatchStatus.ARCHIVED, batch1.getEArchiveBatchStatus());

        // when
        eArchivingService.executeBatchIsArchived(batch1, messageList);

        //then
        EArchiveBatchEntity batchUpdated = eArchiveBatchDao.findEArchiveBatchByBatchId(batch1.getBatchId());
        // messages and
        assertEquals(EArchiveBatchStatus.ARCHIVED, batchUpdated.getEArchiveBatchStatus());

        List<EArchiveBatchUserMessage> messageListFinal = eArchiveBatchUserMessageDao.getBatchMessageList(batch1.getEntityId(), null, null);
        assertEquals(3, messageListFinal.size());
        for (EArchiveBatchUserMessage eArchiveBatchUserMessage : messageListFinal) {
            assertNotNull(userMessageLogDao.findByMessageId(eArchiveBatchUserMessage.getMessageId()).getArchived());
        }
    }

    @Test
    public void testExecuteBatchIsArchivedDelete() {
        // given
        List<EArchiveBatchUserMessage> messageList = eArchiveBatchUserMessageDao.getBatchMessageList(batch1.getEntityId(), null, null);
        assertEquals(3, messageList.size());
        assertNotEquals(EArchiveBatchStatus.ARCHIVED, batch1.getEArchiveBatchStatus());

        // when
        eArchivingService.executeBatchIsArchived(batch1, messageList);

        //then
        EArchiveBatchEntity batchUpdated = eArchiveBatchDao.findEArchiveBatchByBatchId(batch1.getBatchId());
        // messages and
        assertEquals(EArchiveBatchStatus.ARCHIVED, batchUpdated.getEArchiveBatchStatus());

        //delete messages
        List<UserMessageLogDto> entityIds = new ArrayList<>();
        messageList.forEach(ml -> entityIds.add(new UserMessageLogDto(ml.getUserMessageEntityId(), ml.getMessageId(), MSHRole.RECEIVING)));

        deletionService.deleteMessagesWithIDs(entityIds);

    }

    @Test
    public void testSetBatchClientStatusFail() {
        // given
        assertNotEquals(EArchiveBatchStatus.ARCHIVE_FAILED, batch1.getEArchiveBatchStatus());
        String message = UUID.randomUUID().toString();
        // when
        eArchivingService.setBatchClientStatus(batch1.getBatchId(), EArchiveBatchStatus.ARCHIVE_FAILED, message);
        //then
        EArchiveBatchEntity batchUpdated = eArchiveBatchDao.findEArchiveBatchByBatchId(batch1.getBatchId());
        assertEquals(EArchiveBatchStatus.ARCHIVE_FAILED, batchUpdated.getEArchiveBatchStatus());
        assertEquals(message, batchUpdated.getMessage());
    }

    @Test
    public void reexportBatch() {

        // WHEN
        EArchiveBatchRequestDTO result = eArchivingService.reExportBatch(batch1.getBatchId());

        // THEN
        EArchiveBatchEntity persistedResult = eArchiveBatchDao.findEArchiveBatchByBatchId(result.getBatchId());
        Set<String> persistedMessageIds = eArchiveBatchUserMessageDao.getBatchMessageList(persistedResult.getEntityId(), null, null).stream().map(EArchiveBatchUserMessage::getMessageId).collect(Collectors.toSet());

        assertTrue(persistedMessageIds.size() == 3
                        && persistedMessageIds.containsAll(Arrays.asList(uml1.getUserMessage().getMessageId(),
                        uml2.getUserMessage().getMessageId(),
                        uml3.getUserMessage().getMessageId())),
                "The exported batch should contain all of the initial messages");
        assertEquals(EArchiveRequestType.MANUAL.name(), result.getRequestType(), "The exported batch should have its request type set to manual");
        assertEquals(batch1.getBatchId(), persistedResult.getOriginalBatchId(), "The exported batch should have the original ID set to the initial batch ID");


        EArchiveBatchRequestDTO batch = eArchivingService.getBatch(batch1.getBatchId());
        assertEquals(EArchiveBatchStatus.FAILED.name(), batch.getStatus(), "The original batch should have been marked as failed");

        assertEquals(batch.getMessageStartId(), result.getMessageStartId(), "The start IDs should match");
        assertEquals(batch.getMessageEndId(), result.getMessageEndId(), "The end IDs should match");

        eArchiveBatchDao.delete(persistedResult);
    }
}
