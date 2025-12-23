package eu.domibus.core.message.resend;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.usermessage.UserMessageRestoreService;
import eu.domibus.core.message.UserMessageRestoreDao;
import eu.domibus.core.scheduler.DomibusQuartzJobBean;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.collections4.CollectionUtils;
import org.quartz.DisallowConcurrentExecution;
import org.quartz.JobExecutionContext;
import org.quartz.JobExecutionException;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

/**
 * Job used to restore all failed messages
 * @author Soumya Chandran
 * @since 5.1
 */
@DisallowConcurrentExecution
public class MessageResendJob extends DomibusQuartzJobBean {

    private final static DomibusLogger LOG = DomibusLoggerFactory.getLogger(MessageResendJob.class);

    @Autowired
    private UserMessageRestoreService restoreService;

    @Autowired
    private UserMessageRestoreDao userMessageRestoreDao;

    @Override // TODO IB is this really called?
    protected void executeJob(JobExecutionContext context, Domain domain) throws JobExecutionException {
        LOG.debug("Executing job to resend messages in failed status..");
        List<Long> entityIds = userMessageRestoreDao.getMessagesToRestore();
        if (CollectionUtils.isEmpty(entityIds)) {
            LOG.trace("No failed messages to restore");
            return;
        }

        LOG.info("Found [{}] failed messages to restore", entityIds.size());
        int failedCount = 0;
        int restoredCount = 0;
        for (Long entityId : entityIds) {
            if (!isSchedulerRunning(context)) {
                LOG.info("Find and restore failed messages needs to stop now.");
                break;
            }
            try {
                boolean restored = restoreService.restoreAndDeleteFromMessagesToSend(entityId);
                if (restored) {
                    restoredCount++;
                }
            } catch (Exception e) {
                LOG.error("Failed to restore message [{}]", entityId, e);
                failedCount++;
            }
        }
        LOG.info("Restoring process of failed messages completed. [{}]/[{}] messages were restored. [{}]/[{}] messages failed to be restored",
                restoredCount, entityIds.size(), failedCount, entityIds.size());
    }
}
