package eu.domibus.ext.rest;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.earchive.*;
import eu.domibus.api.jms.JmsMessage;
import eu.domibus.api.model.UserMessageLog;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.util.TsidUtil;
import eu.domibus.common.MessageDaoTestUtil;
import eu.domibus.core.earchive.EArchiveBatchDao;
import eu.domibus.core.earchive.EArchiveBatchUserMessageDao;
import eu.domibus.core.earchive.EArchiveTestUtils;
import eu.domibus.core.earchive.job.EArchiveBatchDispatcherService;
import eu.domibus.core.earchive.listener.EArchiveListener;
import eu.domibus.core.earchive.storage.EArchiveFileStorageProvider;
import eu.domibus.core.jms.JMSManagerImpl;
import eu.domibus.ext.domain.archive.*;
import eu.domibus.ext.services.DomibusTaskExtExecutor;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.messaging.MessageConstants;
import jakarta.jms.Queue;
import jakarta.persistence.OptimisticLockException;
import org.apache.activemq.command.ActiveMQTextMessage;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.time.DateUtils;
import org.hamcrest.CoreMatchers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.CompletableFuture;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;
import static org.apache.commons.lang3.tuple.Pair.of;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The complete rest endpoint integration tests
 */
public class DomibusEArchiveExtResourceIT extends AbstractTomcatTestIT {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(DomibusEArchiveExtResourceIT.class);

    // The endpoints to test
    public static final String TEST_ENDPOINT_RESOURCE = "/ext/archive";
    public static final String TEST_ENDPOINT_QUEUED = TEST_ENDPOINT_RESOURCE + "/batches/queued";
    public static final String TEST_ENDPOINT_EXPORTED = TEST_ENDPOINT_RESOURCE + "/batches/exported";
    public static final String TEST_ENDPOINT_NOT_ARCHIVED = TEST_ENDPOINT_RESOURCE + "/messages/not-archived";
    public static final String TEST_ENDPOINT_BATCH = TEST_ENDPOINT_RESOURCE + "/batches/{batchId}";

    public static final String TEST_ENDPOINT_BATCH_EXPORT = TEST_ENDPOINT_RESOURCE + "/batches/{batchId}/export";
    public static final String TEST_ENDPOINT_SANITY_DATE = TEST_ENDPOINT_RESOURCE + "/sanity-mechanism/start-date";
    public static final String TEST_ENDPOINT_CONTINUOUS_DATE = TEST_ENDPOINT_RESOURCE + "/continuous-mechanism/start-date";
    public static final String TEST_ENDPOINT_EXPORTED_BATCHID_MESSAGES = TEST_ENDPOINT_EXPORTED + "/{batchId}/messages";
    public static final String TEST_ENDPOINT_BATCH_CLOSE = TEST_ENDPOINT_EXPORTED + "/{batchId}/close";


    private MockMvc mockMvc;

    @Autowired
    private WebApplicationContext webAppContext;

    @Autowired
    EArchiveBatchDao eArchiveBatchDao;

    @Autowired
    EArchiveListener eArchiveListener;

    @Autowired
    EArchiveBatchDispatcherService eArchiveBatchDispatcherService;

    @Autowired
    EArchiveBatchUserMessageDao eArchiveBatchUserMessageDao;

    @Autowired
    DomibusPropertyProvider domibusPropertyProvider;

    @Autowired
    MessageDaoTestUtil messageDaoTestUtil;
    @Autowired
    EArchiveFileStorageProvider eArchiveFileStorageProvider;

    @Autowired
    TsidUtil tsidUtil;
    @Autowired
    DomibusTaskExtExecutor domibusTaskExtExecutor;

    EArchiveBatchEntity batch1;
    EArchiveBatchEntity batch2;
    EArchiveBatchEntity batch3;
    EArchiveBatchEntity batch4;
    UserMessageLog uml1;
    UserMessageLog uml2;
    UserMessageLog uml3;
    UserMessageLog uml4;
    UserMessageLog uml5;
    UserMessageLog uml6;
    UserMessageLog uml7NotArchived;
    UserMessageLog uml8NotArchived;
    UserMessageLog uml9;
    private Object savedJmsManager;
    private CompletableFuture<Void> jmsThread;

    @BeforeEach
    void setUp() throws IOException {
        mockMvc = MockMvcBuilders.webAppContextSetup(webAppContext)
                .build();
        // Do not use @Transactional on Class because it adds "false" transactions also to services.
        // Note here you can not use @Transactional annotation with the following code force commit on data preparation level!!
        // Every batch date below derives from this moment, and the two cases that assert the
        // rendered enqueuedTimestamp build their expectation from the fixture object rather than
        // from a re-read. The moment therefore has to survive a round trip unchanged, and the
        // engines Harmony deploys on hold the column to the second, so the fraction goes
        // here and not into an expectation that would have to know about it.
        Date currentDate = Date.from(Instant.now().truncatedTo(ChronoUnit.SECONDS));

        uml1 = messageDaoTestUtil.createUserMessageAndUserMessageLog("DomibusEArchiveExtResourceIT-" + UUID.randomUUID(), currentDate);
        uml2 = messageDaoTestUtil.createUserMessageAndUserMessageLog("DomibusEArchiveExtResourceIT-" + UUID.randomUUID(), currentDate);
        uml3 = messageDaoTestUtil.createUserMessageAndUserMessageLog("DomibusEArchiveExtResourceIT-" + UUID.randomUUID(), currentDate);
        uml4 = messageDaoTestUtil.createUserMessageAndUserMessageLog("DomibusEArchiveExtResourceIT-" + UUID.randomUUID(), currentDate);
        uml5 = messageDaoTestUtil.createUserMessageAndUserMessageLog("DomibusEArchiveExtResourceIT-" + UUID.randomUUID(), currentDate);
        uml6 = messageDaoTestUtil.createUserMessageAndUserMessageLog("DomibusEArchiveExtResourceIT-" + UUID.randomUUID(), currentDate);
        uml7NotArchived = messageDaoTestUtil.createUserMessageAndUserMessageLog("DomibusEArchiveExtResourceIT-" + UUID.randomUUID(), currentDate);
        uml8NotArchived = messageDaoTestUtil.createUserMessageAndUserMessageLog("DomibusEArchiveExtResourceIT-" + UUID.randomUUID(), currentDate);
        uml9 = messageDaoTestUtil.createUserMessageAndUserMessageLog("DomibusEArchiveExtResourceIT-" + UUID.randomUUID(), currentDate);

        batch1 = itTestsService.createEarchiveBatch(EArchiveTestUtils.createEArchiveBatchEntity(
                "DomibusEArchiveExtResourceIT_" + UUID.randomUUID(),
                EArchiveRequestType.CONTINUOUS,
                EArchiveBatchStatus.QUEUED,
                DateUtils.addDays(currentDate, -30),
                uml1.getEntityId(),
                uml3.getEntityId(),
                1,
                "/tmp/batch"));

        batch4 = itTestsService.createEarchiveBatch(EArchiveTestUtils.createEArchiveBatchEntity(
                "DomibusEArchiveExtResourceIT_" + UUID.randomUUID(),
                EArchiveRequestType.CONTINUOUS,
                EArchiveBatchStatus.FAILED,
                DateUtils.addDays(currentDate, -30),
                uml9.getEntityId(),
                uml9.getEntityId(),
                1,
                "/tmp/batch"));
        eArchiveBatchUserMessageDao.create(batch1, Arrays.asList(
                new EArchiveBatchUserMessage(uml1.getEntityId(), uml1.getUserMessage().getMessageId()),
                new EArchiveBatchUserMessage(uml2.getEntityId(), uml2.getUserMessage().getMessageId()),
                new EArchiveBatchUserMessage(uml3.getEntityId(), uml3.getUserMessage().getMessageId())));
        eArchiveBatchUserMessageDao.create(batch4, List.of(
                new EArchiveBatchUserMessage(uml9.getEntityId(), uml9.getUserMessage().getMessageId())));

        batch2 = itTestsService.createEarchiveBatch(EArchiveTestUtils.createEArchiveBatchEntity(
                "DomibusEArchiveExtResourceIT_" + UUID.randomUUID(),
                EArchiveRequestType.CONTINUOUS,
                EArchiveBatchStatus.FAILED,
                DateUtils.addDays(currentDate, -5),
                tsidUtil.zonedTimeDateToTsid(LocalDateTime.of(2021, 10, 10, 0, 0, 11).atZone(ZoneOffset.UTC)),
                tsidUtil.zonedTimeDateToTsid(LocalDateTime.of(2021, 10, 10, 0, 0, 20).atZone(ZoneOffset.UTC)),
                1,
                "/tmp/batch"));

        eArchiveBatchUserMessageDao.create(batch2, Arrays.asList(
                new EArchiveBatchUserMessage(uml4.getEntityId(), uml4.getUserMessage().getMessageId()),
                new EArchiveBatchUserMessage(uml5.getEntityId(), uml5.getUserMessage().getMessageId())
        ));
        batch3 = itTestsService.createEarchiveBatch(EArchiveTestUtils.createEArchiveBatchEntity(
                "DomibusEArchiveExtResourceIT_" + UUID.randomUUID(),
                EArchiveRequestType.MANUAL,
                EArchiveBatchStatus.EXPORTED,
                DateUtils.addDays(currentDate, 0),
                tsidUtil.zonedTimeDateToTsid(LocalDateTime.of(2021, 10, 10, 0, 0, 21).atZone(ZoneOffset.UTC)),
                tsidUtil.zonedTimeDateToTsid(LocalDateTime.of(2021, 10, 11, 0, 0, 1).atZone(ZoneOffset.UTC)),
                1,
                "/tmp/batch")); // is copy from 2
        eArchiveBatchUserMessageDao.create(batch3, Collections.singletonList(new EArchiveBatchUserMessage(uml6.getEntityId(), uml6.getUserMessage().getMessageId())));

        //we save the JMS manager to restore it later
        savedJmsManager = ReflectionTestUtils.getField(eArchiveBatchDispatcherService, "jmsManager");
        ReflectionTestUtils.setField(eArchiveBatchDispatcherService, "jmsManager", new JMSManagerImpl() {

            @Override
            public void sendMessageToQueue(JmsMessage message, Queue destination) {
                jmsThread = CompletableFuture.runAsync(() -> {
                    try {
                        Thread.sleep(1000);
                        LOG.info("Jms override [{}] [{}]", message, destination);
                        sendMessage(message.getType(), message.getStringProperty(MessageConstants.DOMAIN), message.getStringProperty(MessageConstants.BATCH_ENTITY_ID), message.getStringProperty(MessageConstants.BATCH_ID));
                        LOG.putMDC(DomibusLogger.MDC_DOMAIN, "default");
                    } catch (InterruptedException e) {
                        throw new RuntimeException(e);
                    }
                });
            }
        });

        File temp = Files.createTempDirectory(Paths.get("target"), "tmpDirPrefix").toFile();
        domibusPropertyProvider.setProperty(domainContextProvider.getCurrentDomain(), DOMIBUS_EARCHIVE_STORAGE_LOCATION, temp.getAbsolutePath());
        domibusPropertyProvider.setProperty(DomainService.DEFAULT_DOMAIN, DOMIBUS_EARCHIVE_ACTIVE, "true");
        domibusPropertyProvider.setProperty(DOMIBUS_EARCHIVE_ACTIVE, "true");
        domibusPropertyProvider.setProperty(DOMIBUS_EARCHIVE_RETENTION_DELETE_DB, "false");

        eArchiveFileStorageProvider.initialize();

        Mockito.when(backendConnectorProvider.getBackendConnector(ArgumentMatchers.anyString()))
                .thenReturn(backendConnectorMock);
    }

    @AfterEach
    void tearDown() {
        domainContextProvider.setCurrentDomain("default");
        ReflectionTestUtils.setField(eArchiveBatchDispatcherService, "jmsManager", savedJmsManager);
        itTestsService.deleteAllMessages(uml1.getUserMessage().getMessageId(),
                uml2.getUserMessage().getMessageId(),
                uml3.getUserMessage().getMessageId(),
                uml4.getUserMessage().getMessageId(),
                uml5.getUserMessage().getMessageId(),
                uml6.getUserMessage().getMessageId(),
                uml7NotArchived.getUserMessage().getMessageId(),
                uml8NotArchived.getUserMessage().getMessageId(),
                uml9.getUserMessage().getMessageId());
        eArchiveBatchDao.deleteAll(Arrays.asList(batch1, batch2, batch3));
        try {
            eArchiveBatchDao.delete(batch4);
        } catch (OptimisticLockException e) {
            // in case already deleted.
        }
    }

    private void sendMessage(String messageType, String domain, String messageEntityId, String messageId) {
        eArchiveListener.onMessage(getActiveMQTextMessage(messageType, domain, messageEntityId, messageId));
    }

    public ActiveMQTextMessage getActiveMQTextMessage(String type, String domain, String batchEntityId, String batchId) {
        return itTestsService.getActiveMQTextMessage(type,
                of(MessageConstants.DOMAIN, domain),
                of(MessageConstants.BATCH_ID, batchId),
                of(MessageConstants.BATCH_ENTITY_ID, batchEntityId)
        );
    }

    @Test
    void testGetBatch() throws Exception {
        // when
        MvcResult result = mockMvc.perform(get(TEST_ENDPOINT_BATCH, batch1.getBatchId())
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD)))
                .andExpect(status().is2xxSuccessful())
                .andReturn();
        // then
        String content = result.getResponse().getContentAsString();
        BatchDTO batchDTO = objectMapper.readValue(content, BatchDTO.class);

        assertNotNull(batchDTO);
        Assertions.assertEquals(ExportedBatchStatusType.QUEUED, batchDTO.getStatus());
    }


    @Test
    void testGetBatch_notFound() throws Exception {
        // when
        MvcResult result = mockMvc.perform(get(TEST_ENDPOINT_BATCH, "unknown")
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD)))
                .andExpect(status().is4xxClientError())
                .andReturn();
        // then
        String content = result.getResponse().getContentAsString();
        Assertions.assertTrue(content.contains("{\"message\":\"[DOM_009]:eArchive batch not found batchId: [unknown]"));
    }

    @Test
    void testExport_notFound() throws Exception {

        // when
        MvcResult result = mockMvc.perform(put(TEST_ENDPOINT_BATCH_EXPORT, "unknown")
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .with(csrfCookie())
                        .param("status", "ARCHIVED")
                        .param("message", "close")
                )
                .andExpect(status().is4xxClientError())
                .andReturn();
        // then
        String content = result.getResponse().getContentAsString();
        Assertions.assertTrue(content.contains("{\"message\":\"[DOM_009]:EArchive batch not found batchId: [unknown]"));
    }

    @Test
    void testExport() throws Exception {

        // when
        MvcResult result = mockMvc.perform(put(TEST_ENDPOINT_BATCH_EXPORT, batch1.getBatchId())
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .with(csrfCookie())
                        .param("status", "ARCHIVED")
                        .param("message", "close")
                )
                .andExpect(status().is2xxSuccessful())
                .andReturn();
        // then
        String content = result.getResponse().getContentAsString();
        BatchStatusDTO eArchiveBatchEntity = objectMapper.readValue(content, BatchStatusDTO.class);
        assertEquals(ExportedBatchStatusType.QUEUED, eArchiveBatchEntity.getStatus());
        // Ensure the jms thread is finished before we check the DB
        jmsThread.get();

        assertEquals(EArchiveBatchStatus.FAILED, eArchiveBatchDao.findEArchiveBatchByBatchId(batch1.getBatchId()).getEArchiveBatchStatus());
        assertEquals(EArchiveBatchStatus.EXPORTED, eArchiveBatchDao.findEArchiveBatchByBatchId(eArchiveBatchEntity.getBatchId()).getEArchiveBatchStatus());
    }

    @Test
    void testClose_notFound() throws Exception {

        // when
        MvcResult result = mockMvc.perform(put(TEST_ENDPOINT_BATCH_CLOSE, "unknown")
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .with(csrfCookie())
                        .param("status", "ARCHIVED")
                        .param("message", "close")
                )
                .andExpect(status().is4xxClientError())
                .andReturn();
        // then
        String content = result.getResponse().getContentAsString();
        Assertions.assertTrue(content.contains("{\"message\":\"[DOM_009]:eArchive batch not found batchId: [unknown]"));
    }

    @Test
    void testClose_ARCHIVED() throws Exception {

        // when
        MvcResult result = mockMvc.perform(put(TEST_ENDPOINT_BATCH_CLOSE, batch1.getBatchId())
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .with(csrfCookie())
                        .param("status", "ARCHIVED")
                        .param("message", "close")
                )
                .andExpect(status().is2xxSuccessful())
                .andReturn();
        // then
        String content = result.getResponse().getContentAsString();

        EArchiveBatchRequestDTO batchRequestDTO = objectMapper.readValue(content, EArchiveBatchRequestDTO.class);
        assertThat("The response should contain the batch id", batchRequestDTO.getBatchId(), containsString(batch1.getBatchId()));
        assertThat("The response should contain the status of the batch before deletion, ie. ARCHIVED", batchRequestDTO.getStatus(), containsString("ARCHIVED"));

        // Ensure the jms thread is finished before we check the DB
        jmsThread.get();

        EArchiveBatchEntity eArchiveBatchByBatchId = eArchiveBatchDao.findEArchiveBatchByBatchId(batch1.getBatchId());
        assertNotNull(eArchiveBatchByBatchId.getDateDeleted());
    }

    @Test
    void testClose_ARCHIVED_DELETED() throws Exception {
        domibusPropertyProvider.setProperty(DOMIBUS_EARCHIVE_RETENTION_DELETE_DB, "true");
        // when
        MvcResult result = mockMvc.perform(put(TEST_ENDPOINT_BATCH_CLOSE, batch4.getBatchId())
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .with(csrfCookie())
                        .param("status", "ARCHIVED")
                        .param("message", "close")
                )
                .andExpect(status().is2xxSuccessful())
                .andReturn();
        // then
        String content = result.getResponse().getContentAsString();
        Assertions.assertTrue(StringUtils.contains(content, batch4.getBatchId()) && StringUtils.contains(content, "ARCHIVED"));

        // Ensure the jms thread is finished before we check the DB
        jmsThread.get();

        EArchiveBatchEntity eArchiveBatchByBatchId = eArchiveBatchDao.findEArchiveBatchByBatchId(batch4.getBatchId());

        assertNull(eArchiveBatchByBatchId);

        domibusPropertyProvider.setProperty(DOMIBUS_EARCHIVE_RETENTION_DELETE_DB, "false");
    }

    @Test
    void testGetSanityArchivingStartDate() throws Exception {
        // when
        MvcResult result = mockMvc.perform(get(TEST_ENDPOINT_SANITY_DATE)
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD)))
                .andExpect(status().is2xxSuccessful())
                .andReturn();
        // then
        String content = result.getResponse().getContentAsString();
        assertTrue(20010100L < Long.parseLong(content));
    }

    @Test
    void notArchived() throws Exception {
        // when
        MvcResult result = mockMvc.perform(get(TEST_ENDPOINT_NOT_ARCHIVED)
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD)))
                .andExpect(status().is2xxSuccessful())
                .andReturn();
        // then
        String content = result.getResponse().getContentAsString();
        NotArchivedMessagesResultDTO response = objectMapper.readValue(content, NotArchivedMessagesResultDTO.class);

        for (String message : response.getMessages()) {
            LOG.info("Message not archived: [{}]", message);
        }
        // count only this suite's own seeded messages: the shared context may hold messages other
        // suites created, and their presence is not this endpoint's contract
        long ownMessages = response.getMessages().stream()
                .filter(message -> message.startsWith("DomibusEArchiveExtResourceIT-"))
                .count();
        assertEquals(9L, ownMessages);
    }

    @Test
    void testResetSanityArchivingStartDate() throws Exception {
        // given
        long resultDate = 21101500L;
        // when
        mockMvc.perform(put(TEST_ENDPOINT_SANITY_DATE)
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .with(csrfCookie())
                        .param("messageStartDate", String.valueOf(resultDate))
                )
                .andExpect(status().is2xxSuccessful());

        // then
        MvcResult result = mockMvc.perform(get(TEST_ENDPOINT_SANITY_DATE)
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD)))
                .andExpect(status().is2xxSuccessful())
                .andReturn();
        String content = result.getResponse().getContentAsString();
        assertEquals(resultDate, Long.parseLong(content));
    }

    @Test
    void testGetStartDateContinuousArchive() throws Exception {
        // when
        MvcResult result = mockMvc.perform(get(TEST_ENDPOINT_CONTINUOUS_DATE)
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD)))
                .andExpect(status().is2xxSuccessful())
                .andReturn();
        // then
        String content = result.getResponse().getContentAsString();
        assertTrue(20010100L < Long.parseLong(content));
    }

    @Test
    void testResetStartDateContinuousArchive() throws Exception {
        // given
        long resultDate = 21101500L;
        // when
        mockMvc.perform(put(TEST_ENDPOINT_CONTINUOUS_DATE)
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .with(csrfCookie())
                        .param("messageStartDate", String.valueOf(resultDate))
                )
                .andExpect(status().is2xxSuccessful());

        // then
        MvcResult result = mockMvc.perform(get(TEST_ENDPOINT_CONTINUOUS_DATE)
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD)))
                .andExpect(status().is2xxSuccessful())
                .andReturn();
        String content = result.getResponse().getContentAsString();
        assertEquals(resultDate, Long.parseLong(content));
    }

    @Test
    void testGetQueuedBatchRequestsForNoResults() throws Exception {
        // given
        Integer lastCountRequests = 10;
        // when
        MvcResult result = mockMvc.perform(get(TEST_ENDPOINT_QUEUED)
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .param("lastCountRequests", String.valueOf(lastCountRequests))
                        .param("requestType", "CONTINUOUS")
                )
                .andExpect(status().is2xxSuccessful())
                .andReturn();
        // then
        String content = result.getResponse().getContentAsString();

        QueuedBatchResultDTO response = objectMapper.readValue(content, QueuedBatchResultDTO.class);

        for (BatchDTO batch : response.getBatches()) {
            LOG.info("Batch [{}] has been queued", batch.getBatchId());
        }
        assertTrue(response.getFilter().getRequestTypes().isEmpty());
        assertNotNull(response.getFilter());
        assertNotNull(response.getPagination());
        assertEquals(Integer.valueOf(1), response.getPagination().getTotal());
        assertEquals(lastCountRequests, response.getFilter().getLastCountRequests());
        assertEquals(1, response.getBatches().size());
        BatchDTO responseBatch = response.getBatches().get(0);
        assertEquals(batch1.getBatchId(), responseBatch.getBatchId());
        assertEquals(batch1.getRequestType().name(), responseBatch.getRequestType().name());

        assertThat(content, CoreMatchers.containsString("\"enqueuedTimestamp\":\"" + batch1.getDateRequested().toInstant().atZone(ZoneOffset.UTC).toLocalDateTime()));

    }

    @Test
    void testHistoryOfTheExportedBatches() throws Exception {
        // given
        Long messageStartDate = 211005L;
        Long messageEndDate = 211015L;

        // when
        MvcResult result = mockMvc.perform(get(TEST_ENDPOINT_EXPORTED)
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .param("messageStartDate", String.valueOf(messageStartDate))
                        .param("messageEndDate", String.valueOf(messageEndDate))
                )
                .andExpect(status().is2xxSuccessful())
                .andReturn();
        // then
        String content = result.getResponse().getContentAsString();
        ExportedBatchResultDTO response = objectMapper.readValue(content, ExportedBatchResultDTO.class);
        // test filters
        assertNotNull(response.getFilter());
        assertNotNull(response.getPagination());
        assertEquals(Integer.valueOf(1), response.getPagination().getTotal());
        assertEquals(messageStartDate, response.getFilter().getMessageStartDate());
        assertEquals(messageEndDate, response.getFilter().getMessageEndDate());
        // test results
        assertEquals(1, response.getBatches().size());
        BatchDTO responseBatch = response.getBatches().get(0);
        assertEquals(batch3.getBatchId(), responseBatch.getBatchId());
        assertEquals(21101000L, responseBatch.getMessageStartDate());
        assertEquals(21101100L, responseBatch.getMessageEndDate());
        assertEquals(batch3.getRequestType().name(), responseBatch.getRequestType().name());
        // test date formatting
        LOG.info(content);
        assertThat(content, CoreMatchers.containsString("\"enqueuedTimestamp\":\"" + batch3.getDateRequested().toInstant().atZone(ZoneOffset.UTC).toLocalDateTime()));
    }

    @Test
    void testGetBatchMessageIdsNoResultFound() throws Exception {
        final String batchId = "sdf0";

        mockMvc.perform(MockMvcRequestBuilders.get(TEST_ENDPOINT_EXPORTED_BATCHID_MESSAGES, batchId)
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD)))
                .andExpect(MockMvcResultMatchers.status().isNotFound())
                .andReturn();
    }

    @Test
    void testGetBatchMessageIdsResultFound() throws Exception {

        MvcResult result = mockMvc.perform(get(TEST_ENDPOINT_EXPORTED_BATCHID_MESSAGES, batch3.getBatchId())
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD)))
                .andExpect(status().is2xxSuccessful())
                .andReturn();

        String content = result.getResponse().getContentAsString();
        ExportedBatchMessagesResultDTO response = objectMapper.readValue(content, ExportedBatchMessagesResultDTO.class);

        assertEquals(1L, response.getMessages().size());
    }

    @Test
    void testGetQueuedBatchRequestsForResults() throws Exception {
        // given
        Integer lastCountRequests = 5;

        // when
        MvcResult result = mockMvc.perform(get(TEST_ENDPOINT_QUEUED)
                        .param("lastCountRequests", String.valueOf(lastCountRequests))
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD)))
                .andExpect(status().is2xxSuccessful())
                .andReturn();
        // then
        String content = result.getResponse().getContentAsString();
        QueuedBatchResultDTO response = objectMapper.readValue(content, QueuedBatchResultDTO.class);

        for (BatchDTO batch : response.getBatches()) {
            LOG.info("testGetQueuedBatchRequestsForResults: [{}]", batch.getBatchId());
        }
        assertNotNull(response.getFilter());
        assertNotNull(response.getPagination());
        assertEquals(Integer.valueOf(1), response.getPagination().getTotal());
        assertEquals(1, response.getBatches().size());
        assertEquals(lastCountRequests, response.getFilter().getLastCountRequests());
    }

}

