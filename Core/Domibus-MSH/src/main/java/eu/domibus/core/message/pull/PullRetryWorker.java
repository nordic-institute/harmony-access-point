package eu.domibus.core.message.pull;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.security.AuthUtils;
import eu.domibus.core.ebms3.sender.retry.RetryService;
import eu.domibus.core.scheduler.DomibusQuartzJobBean;
import eu.domibus.logging.DomibusLoggerFactory;
import org.quartz.DisallowConcurrentExecution;
import org.quartz.JobExecutionContext;
import org.quartz.JobExecutionException;
import org.slf4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * @author Thomas Dussart
 * @since 4.0
 */
@DisallowConcurrentExecution //Only one PullRetryWorker runs at any time
public class PullRetryWorker extends DomibusQuartzJobBean {

    private static final Logger LOG = DomibusLoggerFactory.getLogger(PullRetryWorker.class);

    @Autowired
    protected RetryService retryService;

    @Autowired
    protected AuthUtils authUtils;

    @Override
    protected void executeJob(JobExecutionContext context, Domain domain) throws JobExecutionException {
        try {
            retryService.bulkExpirePullMessages(() -> !isSchedulerRunning(context));
        } catch (Exception e) {
            LOG.error("Error while bulk expiring pull messages.", e);
        }

        try {
            retryService.resetWaitingForReceiptPullMessages(() -> !isSchedulerRunning(context));
        } catch (Exception e) {
            LOG.error("Error while resetting waiting for receipt.", e);
        }

        try {
            retryService.bulkDeletePullMessages(() -> !isSchedulerRunning(context));
        } catch (Exception e) {
            LOG.error("Error while bulk deleting messages.", e);
        }
    }

    @Override
    public void setQuartzJobSecurityContext() {
        authUtils.setAuthenticationToSecurityContext("retry_user", "retry_password");
    }
}
