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

import java.util.*;

/**
 * @author Catalin Enache
 * @since 5.0
 */
public class ErrorLogDaoIT extends AbstractTomcatTestIT {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(ErrorLogDaoIT.class);
    public static final long USER_MESSAGE_ENTITY_ID = 19700101L;

    @Autowired
    private ErrorLogDao errorLogDao;

    @Autowired
    private UserMessageDao userMessageDao;

    @Autowired
    private MshRoleDao mshRoleDao;
    private List<ErrorLogEntry> logEntries;

    @Autowired
    MessageRetriever messageRetriever;

    @BeforeEach
    void setUp() {
        errorLogDao.deleteErrorLogsWithoutUserMessageOlderThan(2, 1000);
        logEntries = new ArrayList<>();
        logEntries.add(createErrorLog(MSHRole.SENDING, "messageId_123", ErrorCode.EBMS_0003, "new error", new Date()));
        logEntries.add(createErrorLog(MSHRole.SENDING, null, ErrorCode.EBMS_0001, "new error 1", DateUtils.addDays(new Date(), -1)));
        logEntries.add(createErrorLog(MSHRole.SENDING, null, ErrorCode.EBMS_0002, "new error 2", DateUtils.addDays(new Date(), -2)));
        logEntries.add(createErrorLog(MSHRole.SENDING, null, ErrorCode.EBMS_0002, "old error to delete", DateUtils.addDays(new Date(), -5)));
        logEntries.add(createErrorLog(MSHRole.SENDING, "messageId_4", ErrorCode.EBMS_0002, "old error to delete", DateUtils.addDays(new Date(), -5)));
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
    void test_deleteErrorLogsWithoutUserMessageOlderThan() {
        // Verify the entity to be deleted is present in DB
        Map<String, Object> verifyFilters = new HashMap<>();
        verifyFilters.put("errorDetail", "old error to delete");
        List<ErrorLogEntry> beforeDelete = errorLogDao.findPaged(0, 10, "timestamp", false, verifyFilters);
        Assertions.assertEquals(2, beforeDelete.size(), "Expected to find ErrorLogEntry with errorDetail 'old error to delete' before deletion");

        // This is the entity that will be deleted by the method call below
        ErrorLogEntry entryToDelete = logEntries.stream()
                .filter(e -> "old error to delete".equals(e.getErrorDetail()))
                .findFirst()
                .orElse(null);

        int result = errorLogDao.deleteErrorLogsWithoutUserMessageOlderThan(3, 1000);
        Assertions.assertEquals(2, result);

        // Verify the deleted entity no longer exists: search by its unique errorDetail
        List<ErrorLogEntry> afterDelete = errorLogDao.findPaged(0, 10, "timestamp", false, verifyFilters);
        Assertions.assertTrue(afterDelete.isEmpty(), "Expected no ErrorLogEntry with errorDetail 'old error to delete' after deletion");

        //Remove the deleted entity from the list so tearDown() doesn't fail
        if (entryToDelete != null) {
            logEntries.remove(entryToDelete);
        }
    }

    @Test
    void test_findPaged() {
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
    void getErrorsForMessage() throws MessageNotFoundException {
        final List<? extends ErrorResult> errorsForMessage = messageRetriever.getErrorsForMessage(USER_MESSAGE_ENTITY_ID);
        for (ErrorResult errorResult : errorsForMessage) {
            LOG.info(errorResult.toString());
        }
        Assertions.assertEquals(6, errorsForMessage.size());
    }

}
