package eu.domibus.ext.rest;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.jms.JmsMessage;
import eu.domibus.api.model.MSHRole;
import eu.domibus.api.model.MessageStatus;
import eu.domibus.api.model.ProcessingType;
import eu.domibus.api.model.UserMessageLog;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.common.MessageDaoTestUtil;
import eu.domibus.core.jms.JMSManagerImpl;
import eu.domibus.core.message.UserMessageLogDao;
import eu.domibus.core.message.dictionary.MshRoleDao;
import eu.domibus.ext.domain.FailedMessagesCriteriaRO;
import eu.domibus.ext.domain.RestoreFailedMessagesCriteriaRO;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.messaging.XmlProcessingException;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.time.DateUtils;
import org.hamcrest.CoreMatchers;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import jakarta.jms.Queue;
import java.io.IOException;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_PULL_MPC_INITIATOR_SEPARATOR;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_RESEND_BUTTON_ENABLED_DELAY_MINUTES;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * The complete rest endpoint integration tests
 */
@Transactional
public class MessageMonitoringExtResourceIT extends AbstractTomcatTestIT {

    private final static DomibusLogger LOG = DomibusLoggerFactory.getLogger(MessageMonitoringExtResourceIT.class);

    // The endpoints to test
    public static final String TEST_ENDPOINT_RESOURCE = "/ext/monitoring/messages";
    public static final String TEST_ENDPOINT_DELETE = TEST_ENDPOINT_RESOURCE + "/delete";
    public static final String TEST_ENDPOINT_DELETE_ID = TEST_ENDPOINT_RESOURCE + "/delete/{messageId}";
    public static final String TEST_ENDPOINT_FINAL_STATUS_DELETE = TEST_ENDPOINT_RESOURCE + "/finalstatus/delete";
    public static final String TEST_ENDPOINT_FINAL_STATUS_DELETE_ID = TEST_ENDPOINT_RESOURCE + "/finalstatus/delete/{messageId}";

    public static final String TEST_ENDPOINT_FAILED = TEST_ENDPOINT_RESOURCE + "/failed";
    public static final String TEST_ENDPOINT_FAILED_DELETE = TEST_ENDPOINT_FAILED + "/{messageId}";
    public static final String TEST_ENDPOINT_FAILED_ELAPSED = TEST_ENDPOINT_FAILED + "/{messageId}/elapsedtime";
    public static final String TEST_ENDPOINT_ENQUEUED_RESEND = TEST_ENDPOINT_RESOURCE + "/enqueued/{messageId}/send";
    public static final String TEST_ENDPOINT_WFR_RESEND = TEST_ENDPOINT_RESOURCE + "/waiting/{messageId}/send";
    public static final String TEST_ENDPOINT_RESEND_INTERVAL = TEST_ENDPOINT_RESOURCE + "/failed/restore";
    public static final String TEST_ENDPOINT_FAILED_RESEND = TEST_ENDPOINT_RESOURCE + "/failed/{messageId}/restore";
    public static final String TEST_ENDPOINT_ATTEMPTS = TEST_ENDPOINT_RESOURCE + "/{messageId}/attempts";


    private MockMvc mockMvc;

    @Autowired
    private WebApplicationContext webAppContext;

    @Autowired
    MessageDaoTestUtil messageDaoTestUtil;

    @Autowired
    protected DomibusPropertyProvider domibusPropertyProvider;

    @Autowired
    protected UserMessageLogDao userMessageLogDao;

    @Autowired
    MshRoleDao mshRoleDao;

    UserMessageLog uml1_failed;
    UserMessageLog uml2_enqueued;
    UserMessageLog uml3_failed;
    UserMessageLog uml4_received;
    UserMessageLog uml5_waiting_for_retry;
    UserMessageLog uml6_pull_failed;
    UserMessageLog uml7_deleted;

    @BeforeEach
    public void setUp() throws XmlProcessingException, IOException {
        mockMvc = MockMvcBuilders.webAppContextSetup(webAppContext)
                .build();
        // Do not use @Transactional on Class because it adds "false" transactions also to services.
        // Note here you can not use @Transactional annotation with the following code force commit on data preparation level!!
        Date currentDate = Calendar.getInstance().getTime();

        uml1_failed = messageDaoTestUtil.createUserMessageAndUserMessageLog(UUID.randomUUID().toString(), currentDate, MSHRole.SENDING, MessageStatus.SEND_FAILURE, true, MessageDaoTestUtil.DEFAULT_MPC, null);
        uml2_enqueued = messageDaoTestUtil.createUserMessageAndUserMessageLog(UUID.randomUUID().toString(), Date.from(ZonedDateTime.now(ZoneOffset.UTC).minusDays(1).toInstant()), MSHRole.SENDING, MessageStatus.SEND_ENQUEUED, true, MessageDaoTestUtil.DEFAULT_MPC, null);
        uml3_failed = messageDaoTestUtil.createUserMessageAndUserMessageLog(UUID.randomUUID().toString(), currentDate, MSHRole.SENDING, MessageStatus.SEND_FAILURE, true, MessageDaoTestUtil.DEFAULT_MPC, null);
        uml4_received = messageDaoTestUtil.createUserMessageAndUserMessageLog(UUID.randomUUID().toString(), currentDate, MSHRole.RECEIVING, MessageStatus.RECEIVED, true, MessageDaoTestUtil.DEFAULT_MPC, null);
        uml5_waiting_for_retry = messageDaoTestUtil.createUserMessageAndUserMessageLog(UUID.randomUUID().toString(), currentDate, MSHRole.SENDING, MessageStatus.WAITING_FOR_RETRY, true, MessageDaoTestUtil.DEFAULT_MPC, null);
        uml6_pull_failed = messageDaoTestUtil.createUserMessageAndUserMessageLog(UUID.randomUUID().toString(), Calendar.getInstance().getTime(), MSHRole.SENDING, MessageStatus.SEND_FAILURE, true, MessageDaoTestUtil.PULL_MPC + "/#/PARTYID", null);
        uml6_pull_failed.setProcessingType(ProcessingType.PULL);
        userMessageLogDao.update(uml6_pull_failed);
        uml7_deleted = messageDaoTestUtil.createUserMessageAndUserMessageLog(UUID.randomUUID().toString(), Date.from(ZonedDateTime.now(ZoneOffset.UTC).minusDays(1).toInstant()), MSHRole.SENDING, MessageStatus.DELETED, true, MessageDaoTestUtil.DEFAULT_MPC, null);

        uploadPMode(SERVICE_PORT);
    }

    @Test
    public void getAttempt_notFound() throws Exception {
        // when
        uml1_failed.getUserMessage().setMshRole(mshRoleDao.findOrCreate(MSHRole.SENDING));
        userMessageLogDao.update(uml1_failed);
        MvcResult result = mockMvc.perform(get(TEST_ENDPOINT_ATTEMPTS, uml1_failed.getUserMessage().getMessageId())
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD)))
                .andExpect(status().is2xxSuccessful())
                .andReturn();
        // then
        String content = result.getResponse().getContentAsString();
        List<?> resultList = objectMapper.readValue(content, List.class);
        Assertions.assertEquals(0, resultList.size());
    }

    @Test
    @Disabled
    public void delete_ok() throws Exception {
        FailedMessagesCriteriaRO failedMessagesCriteriaRO = new FailedMessagesCriteriaRO();
        failedMessagesCriteriaRO.setFromDate(getDateFrom(uml1_failed.getEntityId(), getHour(uml1_failed.getEntityId())));
        failedMessagesCriteriaRO.setToDate(getDateFrom(uml1_failed.getEntityId(), getHour(uml1_failed.getEntityId()) + 1));
        // when
        MvcResult result = mockMvc.perform(delete(TEST_ENDPOINT_DELETE)
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .with(csrfCookie())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(asJsonString(failedMessagesCriteriaRO)))
                .andExpect(status().is2xxSuccessful())
                .andReturn();
        // then
        String content = result.getResponse().getContentAsString();
        List<String> resultList = objectMapper.readValue(content, List.class);
        Assertions.assertEquals(3, resultList.size());
        assertThat(resultList, CoreMatchers.hasItems(uml1_failed.getUserMessage().getMessageId()));
    }

    @Test
    public void delete_toDateTooEarly() throws Exception {
        FailedMessagesCriteriaRO failedMessagesCriteriaRO = new FailedMessagesCriteriaRO();
        failedMessagesCriteriaRO.setFromDate(getDateFrom(uml1_failed.getEntityId(), getHour(uml1_failed.getEntityId())));
        failedMessagesCriteriaRO.setToDate("2000-01-01");
        // when
        mockMvc.perform(delete(TEST_ENDPOINT_DELETE)
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .with(csrfCookie())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(asJsonString(failedMessagesCriteriaRO)))
                .andExpect(status().is4xxClientError())
                .andReturn();
    }

    @Test
    public void delete_sameDate() throws Exception {
        FailedMessagesCriteriaRO failedMessagesCriteriaRO = new FailedMessagesCriteriaRO();
        failedMessagesCriteriaRO.setFromDate(getDateFrom(uml1_failed.getEntityId(), getHour(uml1_failed.getEntityId())));
        failedMessagesCriteriaRO.setToDate(getDateFrom(uml1_failed.getEntityId(), getHour(uml1_failed.getEntityId())));
        // when
        mockMvc.perform(delete(TEST_ENDPOINT_DELETE)
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .with(csrfCookie())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(asJsonString(failedMessagesCriteriaRO)))
                .andExpect(status().is4xxClientError())
                .andReturn();

    }

    @Test
    @Disabled
    public void delete_finalStatus_ok() throws Exception {
        FailedMessagesCriteriaRO failedMessagesCriteriaRO = new FailedMessagesCriteriaRO();
        failedMessagesCriteriaRO.setFromDate("2000-01-01");
        failedMessagesCriteriaRO.setToDate("2999-01-01");
        // when
        mockMvc.perform(delete(TEST_ENDPOINT_FINAL_STATUS_DELETE)
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .with(csrfCookie())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(asJsonString(failedMessagesCriteriaRO)))
                .andExpect(status().is2xxSuccessful())
                .andReturn();

        assertEquals(MessageStatus.DELETED, uml4_received.getMessageStatus());
    }

    @Test
    public void delete_finalStatus_id() throws Exception {
        // when
        mockMvc.perform(delete(TEST_ENDPOINT_FINAL_STATUS_DELETE_ID, uml4_received.getUserMessage().getMessageId())
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .with(csrfCookie()))
                .andExpect(status().is2xxSuccessful())
                .andReturn();


        final MessageStatus messageStatus = userMessageLogDao.getMessageStatus(uml4_received.getEntityId());
        assertEquals(MessageStatus.DELETED, messageStatus);
    }

    @Test
    public void failed_id_ok() throws Exception {

        // when
        mockMvc.perform(delete(TEST_ENDPOINT_DELETE_ID, uml1_failed.getUserMessage().getMessageId())
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .with(csrfCookie()))
                .andExpect(status().is2xxSuccessful())
                .andReturn();
        // then
        UserMessageLog byMessageId = userMessageLogDao.findByMessageId(uml1_failed.getUserMessage().getMessageId(),
                uml1_failed.getUserMessage().getMshRole().getRole());
        Assertions.assertNotNull(byMessageId.getDeleted());
    }

    @Test
    public void listFailedMessages_finalRecipient_id_ok() throws Exception {

        // when
        MvcResult result = mockMvc.perform(get(TEST_ENDPOINT_FAILED)
                        .param("finalRecipient", "finalRecipient2")
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD)))
                .andExpect(status().is2xxSuccessful())
                .andReturn();
        // then
        String content = result.getResponse().getContentAsString();
        List<String> resultList = objectMapper.readValue(content, List.class);
        Assertions.assertEquals(3, resultList.size());
        assertThat(resultList, CoreMatchers.hasItems(uml1_failed.getUserMessage().getMessageId()));
    }

    @Test
    public void failedMessage_elapsed_ok() throws Exception {
        // given a failure that already happened. The moment has to be explicit and whole seconds,
        // because the deployed engines hold no fraction and a failure stamped now can be stored
        // after the request that reads it, which leaves the endpoint answering a negative time.
        String messageId = uml1_failed.getUserMessage().getMessageId();
        Date receivedAt = wholeSecondsBeforeNow(120);
        Date failedAt = wholeSecondsBeforeNow(60);
        uml1_failed.setReceived(receivedAt);
        uml1_failed.setFailed(failedAt);
        userMessageLogDao.update(uml1_failed);
        em.flush();
        em.clear();

        UserMessageLog stored = userMessageLogDao.findByMessageId(messageId);
        assertEquals(failedAt, stored.getFailed(), "the database does not hold the prepared failure moment");
        assertTrue(stored.getReceived().compareTo(stored.getFailed()) <= 0, "the message was received after it failed");

        // when
        long beforeRequest = System.currentTimeMillis();
        MvcResult result = mockMvc.perform(get(TEST_ENDPOINT_FAILED_ELAPSED, messageId)
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD)))
                .andExpect(status().is2xxSuccessful())
                .andReturn();
        long afterRequest = System.currentTimeMillis();

        // then the elapsed time is the distance from the stored failure to the moment of the call
        long elapsed = Long.parseLong(result.getResponse().getContentAsString());
        assertTrue(elapsed >= beforeRequest - failedAt.getTime(), "elapsed [" + elapsed + "] is shorter than the request window allows");
        assertTrue(elapsed <= afterRequest - failedAt.getTime(), "elapsed [" + elapsed + "] is longer than the request window allows");
    }

    /** A moment the deployed columns hold exactly, so a read back can be compared to it. */
    private Date wholeSecondsBeforeNow(int seconds) {
        return DateUtils.truncate(DateUtils.addSeconds(new Date(), -seconds), Calendar.SECOND);
    }

    @Test
    public void resend_failed_messages_within_interval_ok() throws Exception {
        uml1_failed.setMshRole(mshRoleDao.findOrCreate(MSHRole.SENDING));
        userMessageLogDao.update(uml1_failed);

        DateTimeFormatter hourFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH'H'");
        String startDate = ZonedDateTime.now(ZoneOffset.UTC).minusHours(2).format(hourFormatter);
        String endDate = ZonedDateTime.now(ZoneOffset.UTC).plusHours(2).format(hourFormatter);

        RestoreFailedMessagesCriteriaRO restoreFailedMessagesCriteriaRO = new RestoreFailedMessagesCriteriaRO();
        restoreFailedMessagesCriteriaRO.setFromDate(startDate);
        restoreFailedMessagesCriteriaRO.setToDate(endDate);

        mockMvc.perform(post(TEST_ENDPOINT_RESEND_INTERVAL)
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .with(csrfCookie())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(asJsonString(restoreFailedMessagesCriteriaRO)))
                .andExpect(status().is2xxSuccessful())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON_VALUE))
                .andExpect(jsonPath("$.message").value("3 messages marked for resent. Please wait before submitting another resend request."))
                .andExpect(jsonPath("$.totalMessagesToResend").value(3))
                .andExpect(jsonPath("$.markedCount").value(3))
                .andExpect(jsonPath("$.failedCount").value(0))
                .andExpect(jsonPath("$.moreThanMax").value(false))
                .andExpect(jsonPath("$.jobTriggered").value(true))
                .andReturn();
    }

    @Test
    public void resend_failed_messages_within_interval_more_filters_ok() throws Exception {
        uml1_failed.setMshRole(mshRoleDao.findOrCreate(MSHRole.SENDING));
        userMessageLogDao.update(uml1_failed);

        DateTimeFormatter hourFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH'H'");
        String startDate = ZonedDateTime.now(ZoneOffset.UTC).minusHours(2).format(hourFormatter);
        String endDate = ZonedDateTime.now(ZoneOffset.UTC).plusHours(2).format(hourFormatter);

        RestoreFailedMessagesCriteriaRO restoreFailedMessagesCriteriaRO = new RestoreFailedMessagesCriteriaRO();
        restoreFailedMessagesCriteriaRO.setFromDate(startDate);
        restoreFailedMessagesCriteriaRO.setToDate(endDate);
        restoreFailedMessagesCriteriaRO.setFromPartyId("domibus-blue");
        restoreFailedMessagesCriteriaRO.setToPartyId("domibus-red");
        restoreFailedMessagesCriteriaRO.setProcessingType("PUSH");

        mockMvc.perform(post(TEST_ENDPOINT_RESEND_INTERVAL)
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .with(csrfCookie())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(asJsonString(restoreFailedMessagesCriteriaRO)))
                .andExpect(status().is2xxSuccessful())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON_VALUE))
                .andExpect(jsonPath("$.message").value("2 messages marked for resent. Please wait before submitting another resend request."))
                .andExpect(jsonPath("$.totalMessagesToResend").value(2))
                .andExpect(jsonPath("$.markedCount").value(2))
                .andExpect(jsonPath("$.failedCount").value(0))
                .andExpect(jsonPath("$.moreThanMax").value(false))
                .andExpect(jsonPath("$.jobTriggered").value(true))
                .andReturn();
    }

    @Test
    public void resend_failed_messages_within_interval_no_messages() throws Exception {
        DateTimeFormatter hourFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH'H'");
        String startDate = ZonedDateTime.now(ZoneOffset.UTC).plusHours(2).format(hourFormatter);
        String endDate = ZonedDateTime.now(ZoneOffset.UTC).plusHours(4).format(hourFormatter);

        RestoreFailedMessagesCriteriaRO restoreFailedMessagesCriteriaRO = new RestoreFailedMessagesCriteriaRO();
        restoreFailedMessagesCriteriaRO.setFromDate(startDate);
        restoreFailedMessagesCriteriaRO.setToDate(endDate);

        mockMvc.perform(post(TEST_ENDPOINT_RESEND_INTERVAL)
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .with(csrfCookie())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(asJsonString(restoreFailedMessagesCriteriaRO)))
                .andExpect(status().is2xxSuccessful())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON_VALUE))
                .andExpect(jsonPath("$.message").value("No failed messages found to resend."))
                .andExpect(jsonPath("$.totalMessagesToResend").value(0))
                .andExpect(jsonPath("$.markedCount").value(0))
                .andExpect(jsonPath("$.failedCount").value(0))
                .andExpect(jsonPath("$.moreThanMax").value(false))
                .andExpect(jsonPath("$.jobTriggered").value(false))
                .andReturn();
    }

    @Test
    public void resend_failed_messages_to_date_too_early() throws Exception {
        RestoreFailedMessagesCriteriaRO restoreFailedMessagesCriteriaRO = new RestoreFailedMessagesCriteriaRO();
        restoreFailedMessagesCriteriaRO.setFromDate("2005-01-01");
        restoreFailedMessagesCriteriaRO.setToDate("2000-01-01");
        // when
        MvcResult result = mockMvc.perform(post(TEST_ENDPOINT_RESEND_INTERVAL)
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .with(csrfCookie())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(asJsonString(restoreFailedMessagesCriteriaRO)))
                .andExpect(status().is4xxClientError())
                .andReturn();

        // then
        String resultString = result.getResponse().getContentAsString();
        assertTrue(resultString.matches(".*'From date' is after 'To date'.*"));
    }

    @Test
    public void enqueued_resend_error() throws Exception {
        assertNull(uml2_enqueued.getNextAttempt());
        Object originalJmsManager = itTestsService.getOriginalJmsManager();
        itTestsService.setJmsManager(new JMSManagerImpl() {
            @Override
            public void sendMessageToQueue(JmsMessage message, Queue destination) {
                LOG.info("Jms override [{}] [{}]", message, destination);

            }
        });

        // when
        MvcResult result = mockMvc.perform(put(TEST_ENDPOINT_ENQUEUED_RESEND, uml2_enqueued.getUserMessage().getMessageId())
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .with(csrfCookie()))
                .andExpect(status().is4xxClientError())
                .andReturn();

        // then
        String resultString = result.getResponse().getContentAsString();
        assertTrue(resultString.matches(".*You have to wait.*minutes before resending the message.*"));

        itTestsService.resetBackJmsManager(originalJmsManager);
    }

    @Test
    public void enqueued_resend_ok() throws Exception {
        assertNull(uml2_enqueued.getNextAttempt());
        Object originalJmsManager = itTestsService.getOriginalJmsManager();
        itTestsService.setJmsManager(new JMSManagerImpl() {
            @Override
            public void sendMessageToQueue(JmsMessage message, Queue destination) {
                LOG.info("Jms override [{}] [{}]", message, destination);

            }
        });

        Date initialScheduled = uml2_enqueued.getScheduled();
        String previousDelayValue = domibusPropertyProvider.getProperty(DOMIBUS_RESEND_BUTTON_ENABLED_DELAY_MINUTES);
        try {
            // Delay is considered from the last modification, which is actually now
            domibusPropertyProvider.setProperty(DOMIBUS_RESEND_BUTTON_ENABLED_DELAY_MINUTES, "0");

            // when
            MvcResult result = mockMvc.perform(put(TEST_ENDPOINT_ENQUEUED_RESEND, uml2_enqueued.getUserMessage().getMessageId())
                            .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                            .with(csrfCookie()))
                    .andExpect(status().is2xxSuccessful())
                    .andReturn();

            // then
            Date scheduled = userMessageLogDao.findByMessageId(uml2_enqueued.getUserMessage().getMessageId()).getScheduled();
            assertNotNull(scheduled);
            assertNotEquals(initialScheduled, scheduled);

            itTestsService.resetBackJmsManager(originalJmsManager);
        } finally {
            domibusPropertyProvider.setProperty(DOMIBUS_RESEND_BUTTON_ENABLED_DELAY_MINUTES, previousDelayValue);
        }
    }

    @Test
    public void waiting_for_retry_resend_ok() throws Exception {
        Object originalJmsManager = itTestsService.getOriginalJmsManager();
        itTestsService.setJmsManager(new JMSManagerImpl() {
            @Override
            public void sendMessageToQueue(JmsMessage message, Queue destination) {
                LOG.info("Jms override [{}] [{}]", message, destination);

            }
        });

        Date initialScheduled = uml5_waiting_for_retry.getScheduled();
        String previousDelayValue = domibusPropertyProvider.getProperty(DOMIBUS_RESEND_BUTTON_ENABLED_DELAY_MINUTES);
        try {
            // Delay is considered from the last modification, which is actually now
            domibusPropertyProvider.setProperty(DOMIBUS_RESEND_BUTTON_ENABLED_DELAY_MINUTES, "0");

            // when
            MvcResult result = mockMvc.perform(put(TEST_ENDPOINT_WFR_RESEND, uml5_waiting_for_retry.getUserMessage().getMessageId())
                            .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                            .with(csrfCookie()))
                    .andExpect(status().is2xxSuccessful())
                    .andReturn();

            // then
            Date scheduled = userMessageLogDao.findByMessageId(uml5_waiting_for_retry.getUserMessage().getMessageId()).getScheduled();
            assertNotNull(scheduled);
            assertNotEquals(initialScheduled, scheduled);

            itTestsService.resetBackJmsManager(originalJmsManager);
        } finally {
            domibusPropertyProvider.setProperty(DOMIBUS_RESEND_BUTTON_ENABLED_DELAY_MINUTES, previousDelayValue);
        }
    }


    @Test
    public void failed_resend_ok() throws Exception {
        assertNull(uml1_failed.getNextAttempt());
        Object originalJmsManager = itTestsService.getOriginalJmsManager();
        itTestsService.setJmsManager(new JMSManagerImpl() {
            @Override
            public void sendMessageToQueue(JmsMessage message, Queue destination) {
                LOG.info("Jms override [{}] [{}]", message, destination);

            }
        });

        Date initialScheduled = uml1_failed.getScheduled();

        // when
        MvcResult result = mockMvc.perform(put(TEST_ENDPOINT_FAILED_RESEND, uml1_failed.getUserMessage().getMessageId())
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .with(csrfCookie()))
                .andExpect(status().is2xxSuccessful())
                .andReturn();

        // then
        Date scheduled = userMessageLogDao.findByMessageId(uml1_failed.getUserMessage().getMessageId()).getScheduled();
        assertNotNull(scheduled);
        assertNotEquals(initialScheduled, scheduled);

        itTestsService.resetBackJmsManager(originalJmsManager);
    }

    @Test
    public void failed_resend_error() throws Exception {
        assertNull(uml2_enqueued.getNextAttempt());
        Object originalJmsManager = itTestsService.getOriginalJmsManager();
        itTestsService.setJmsManager(new JMSManagerImpl() {
            @Override
            public void sendMessageToQueue(JmsMessage message, Queue destination) {
                LOG.info("Jms override [{}] [{}]", message, destination);

            }
        });

        // when
        MvcResult result = mockMvc.perform(put(TEST_ENDPOINT_FAILED_RESEND, uml2_enqueued.getUserMessage().getMessageId())
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .with(csrfCookie()))
                .andExpect(status().is4xxClientError())
                .andReturn();

        // then
        String resultString = result.getResponse().getContentAsString();
        String messageId = uml2_enqueued.getUserMessage().getMessageId();
        assertTrue(resultString.matches(".*Message \\[" + messageId + "\\] status is not \\[" + MessageStatus.SEND_FAILURE + "\\].*"));

        itTestsService.resetBackJmsManager(originalJmsManager);
    }

    @Test
    public void failed_resend_deleted_error() throws Exception {
        Object originalJmsManager = itTestsService.getOriginalJmsManager();
        itTestsService.setJmsManager(new JMSManagerImpl() {
            @Override
            public void sendMessageToQueue(JmsMessage message, Queue destination) {
                LOG.info("Jms override [{}] [{}]", message, destination);

            }
        });

        // when
        MvcResult result = mockMvc.perform(put(TEST_ENDPOINT_FAILED_RESEND, uml7_deleted.getUserMessage().getMessageId())
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .with(csrfCookie()))
                .andExpect(status().is4xxClientError())
                .andReturn();

        // then
        String resultString = result.getResponse().getContentAsString();
        String messageId = uml7_deleted.getUserMessage().getMessageId();
        assertTrue(resultString.matches(".*Message \\[" + messageId + "\\] status is not \\[" + MessageStatus.SEND_FAILURE + "\\].*"));

        itTestsService.resetBackJmsManager(originalJmsManager);
    }

    @Test
    public void failed_resend_not_found() throws Exception {
        Object originalJmsManager = itTestsService.getOriginalJmsManager();
        itTestsService.setJmsManager(new JMSManagerImpl() {
            @Override
            public void sendMessageToQueue(JmsMessage message, Queue destination) {
                LOG.info("Jms override [{}] [{}]", message, destination);

            }
        });
        String messageId = "notFound";

        // when
        MvcResult result = mockMvc.perform(put(TEST_ENDPOINT_FAILED_RESEND, messageId)
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .with(csrfCookie()))
                .andExpect(status().is4xxClientError())
                .andReturn();

        // then
        String resultString = result.getResponse().getContentAsString();
        assertTrue(resultString.matches(".*Message \\[" + messageId + "\\]-\\[SENDING\\] does not exist.*"));

        itTestsService.resetBackJmsManager(originalJmsManager);
    }

    @Test
    public void failed_pull_message_resend_ok() throws Exception {
        Object originalJmsManager = itTestsService.getOriginalJmsManager();
        itTestsService.setJmsManager(new JMSManagerImpl() {
            @Override
            public void sendMessageToQueue(JmsMessage message, Queue destination) {
                LOG.info("Jms override [{}] [{}]", message, destination);

            }
        });
        String prevPullMpcInitiatorSeparator = domibusPropertyProvider.getProperty(DOMIBUS_PULL_MPC_INITIATOR_SEPARATOR);
        try {
            domibusPropertyProvider.setProperty(DOMIBUS_PULL_MPC_INITIATOR_SEPARATOR, "#");
            assertEquals(MessageStatus.SEND_FAILURE, uml6_pull_failed.getMessageStatus());

            // when
            mockMvc.perform(put(TEST_ENDPOINT_FAILED_RESEND, uml6_pull_failed.getUserMessage().getMessageId())
                            .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                            .with(csrfCookie()))
                    .andExpect(status().is2xxSuccessful())
                    .andReturn();

            // then
            MessageStatus newStatus = userMessageLogDao.findByMessageId(uml6_pull_failed.getUserMessage().getMessageId()).getMessageStatus();
            assertEquals(MessageStatus.READY_TO_PULL, newStatus);
        } finally {
            domibusPropertyProvider.setProperty(DOMIBUS_PULL_MPC_INITIATOR_SEPARATOR, prevPullMpcInitiatorSeparator);
            itTestsService.resetBackJmsManager(originalJmsManager);
        }
    }

    @Test
    public void delete_failed_ok() throws Exception {

        // when
        mockMvc.perform(delete(TEST_ENDPOINT_FAILED_DELETE, uml3_failed.getUserMessage().getMessageId())
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .with(csrfCookie()))
                .andExpect(status().is2xxSuccessful())
                .andReturn();
        // then
        assertEquals(MessageStatus.DELETED, userMessageLogDao.findByMessageId(uml3_failed.getUserMessage().getMessageId()).getMessageStatus());
    }

    @Test
    public void listFailedMessages_finalRecipient_id_nok() throws Exception {

        // when
        MvcResult result = mockMvc.perform(get(TEST_ENDPOINT_FAILED)
                        .param("finalRecipient", "finalRecipient3")
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD)))
                .andExpect(status().is2xxSuccessful())
                .andReturn();
        // then
        String content = result.getResponse().getContentAsString();
        List<?> resultList = objectMapper.readValue(content, List.class);
        Assertions.assertEquals(0, resultList.size());
    }

    @Test
    public void listFailedMessages_id_ok() throws Exception {

        // when
        MvcResult result = mockMvc.perform(get(TEST_ENDPOINT_FAILED)
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD)))
                .andExpect(status().is2xxSuccessful())
                .andReturn();
        // then
        String content = result.getResponse().getContentAsString();
        List<String> resultList = objectMapper.readValue(content, List.class);
        Assertions.assertEquals(3, resultList.size());
        assertThat(resultList, CoreMatchers.hasItems(uml1_failed.getUserMessage().getMessageId()));
    }

    @Test
    public void delete_id_notFound() throws Exception {

        // when
        MvcResult result = mockMvc.perform(delete(TEST_ENDPOINT_DELETE_ID, "notFound")
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .with(csrfCookie()))
                .andExpect(status().is4xxClientError())
                .andReturn();
        // then
        String content = result.getResponse().getContentAsString();
        assertTrue(objectMapper.readValue(content, Exception.class).getMessage()
                .contains("[DOM_009]:Message [notFound] does not exist"));
    }

    private String getDateFrom(long entityId, Long hour) {

        String year = "20" + StringUtils.substring(String.valueOf(entityId), 0, 2);
        String month = StringUtils.substring(String.valueOf(entityId), 2, 4);
        String day = StringUtils.substring(String.valueOf(entityId), 4, 6);
        return String.format("%s-%s-%sT%02dH", year, month, day, hour);
    }

    private Long getHour(long entityId) {
        return Long.parseLong(StringUtils.substring(String.valueOf(entityId), 6, 8));
    }
}
