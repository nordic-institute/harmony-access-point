package eu.domibus.core.error;


import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.model.MSHRole;
import eu.domibus.api.model.MSHRoleEntity;
import eu.domibus.api.model.UserMessage;
import eu.domibus.common.ErrorCode;
import eu.domibus.common.ErrorResult;
import eu.domibus.core.message.UserMessageDao;
import eu.domibus.core.message.dictionary.MshRoleDao;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.messaging.MessageNotFoundException;
import eu.domibus.plugin.handler.MessageRetriever;
import org.apache.commons.lang3.time.DateUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * @author Catalin Enache
 * @since 5.0
 */
public class ErrorLogDaoIT extends AbstractTomcatTestIT {

    private final static DomibusLogger LOG = DomibusLoggerFactory.getLogger(ErrorLogDaoIT.class);
    public static final long USER_MESSAGE_ENTITY_ID = 19700101L;

    @Autowired
    private ErrorLogDao errorLogDao;

    @Autowired
    private UserMessageDao userMessageDao;

    @Autowired
    private MshRoleDao mshRoleDao;
    private ArrayList<ErrorLogEntry> logEntries;

    @Autowired
    MessageRetriever messageRetriever;

    @BeforeEach
    public void setUp() {
        errorLogDao.deleteAll(errorLogDao.findAll());

        createErrorLog(MSHRole.SENDING, "messageId_123", ErrorCode.EBMS_0003, "error test 4", new Date());
        createErrorLog(MSHRole.SENDING, null, ErrorCode.EBMS_0001, "error test 1", DateUtils.addDays(new Date(), -1));
        createErrorLog(MSHRole.SENDING, null, ErrorCode.EBMS_0002, "error test 2", DateUtils.addDays(new Date(), -2));
        createErrorLog(MSHRole.SENDING, null, ErrorCode.EBMS_0002, "error test 3", DateUtils.addDays(new Date(), -5));
        createErrorLog(MSHRole.RECEIVING, "messageId_2", ErrorCode.EBMS_0004, "error test filter", new Date());
        errorLogDao.deleteErrorLogsWithoutMessageIdOlderThan(2, 1000);
        logEntries = new ArrayList<>();
        logEntries.add(createErrorLog(MSHRole.SENDING, "messageId_123", ErrorCode.EBMS_0003, "error test 4", new Date()));
        logEntries.add(createErrorLog(MSHRole.SENDING, null, ErrorCode.EBMS_0001, "error test 1", DateUtils.addDays(new Date(), -1)));
        logEntries.add(createErrorLog(MSHRole.SENDING, null, ErrorCode.EBMS_0002, "error test 2", DateUtils.addDays(new Date(), -2)));
        logEntries.add(createErrorLog(MSHRole.SENDING, null, ErrorCode.EBMS_0002, "error test 3", DateUtils.addDays(new Date(), -5)));
        logEntries.add(createErrorLog(MSHRole.RECEIVING, "messageId_2", ErrorCode.EBMS_0004, "error test filter", new Date()));

        LOG.putMDC(DomibusLogger.MDC_USER, "test_user");
    }

    @AfterEach
    void tearDown() {
        errorLogDao.deleteAll(logEntries);
    }

    private ErrorLogEntry createErrorLog(MSHRole mshRole, String messageInErrorId, ErrorCode errorCode, String errorDetail, Date timestamp) {
        UserMessage byEntityId = userMessageDao.findByEntityId(USER_MESSAGE_ENTITY_ID);

        ErrorLogEntry errorLogEntry = new ErrorLogEntry();
        MSHRoleEntity mshRole1 = mshRoleDao.findOrCreate(mshRole);
        errorLogEntry.setMshRole(mshRole1);
        errorLogEntry.setMessageInErrorId(messageInErrorId);
        errorLogEntry.setErrorCode(errorCode.getErrorCodeName());
        errorLogEntry.setErrorDetail(errorDetail);
        errorLogEntry.setTimestamp(timestamp);
        errorLogEntry.setUserMessage(byEntityId);
        errorLogDao.create(errorLogEntry);

        return errorLogEntry;
    }

    @Test
    public void test_deleteErrorLogsWithoutMessageIdOlderThan() {
        int result = errorLogDao.deleteErrorLogsWithoutMessageIdOlderThan(3, 1000);
        Assertions.assertEquals(1, result);
    }

    @Test
    public void test_findPaged() {
        Map<String, Object> filters = new HashMap<>();
        filters.put("mshRole", MSHRole.RECEIVING);

        List<ErrorLogEntry> list = errorLogDao.findPaged(0, 10, "timestamp", false, filters);
        for (ErrorLogEntry errorLogEntry : list) {
            LOG.info(errorLogEntry.toString());
        }
        Assertions.assertEquals(1, list.size());

        long count = errorLogDao.countEntries(filters);
        Assertions.assertEquals(1, count);
    }

    @Test
    public void getErrorsForMessage() throws MessageNotFoundException {
        final List<? extends ErrorResult> errorsForMessage = messageRetriever.getErrorsForMessage(USER_MESSAGE_ENTITY_ID);
        Assertions.assertEquals(5, errorsForMessage.size());
    }

}
