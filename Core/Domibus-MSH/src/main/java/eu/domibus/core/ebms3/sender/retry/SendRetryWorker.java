package eu.domibus.core.ebms3.sender.retry;


import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.security.AuthUtils;
import eu.domibus.core.ebms3.sender.MessageSenderService;
import eu.domibus.core.pmode.ConfigurationDAO;
import eu.domibus.core.scheduler.DomibusQuartzJobBean;
import eu.domibus.ext.quartz.DomibusQuartzJobExtBean;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.quartz.DisallowConcurrentExecution;
import org.quartz.JobExecutionContext;
import org.quartz.JobExecutionException;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

/**
 * Quartz based worker responsible for the periodical execution of {@link MessageSenderService#sendUserMessage(String, int)}
 *
 * @author Christian Koch, Stefan Mueller
 * @since 3.0
 */

@DisallowConcurrentExecution //Only one SenderWorker runs at any time
public class SendRetryWorker extends DomibusQuartzJobBean {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(SendRetryWorker.class);

    @Autowired
    protected RetryService retryService;

    @Autowired
    protected AuthUtils authUtils;

    @Autowired
    private ConfigurationDAO configurationDAO;

    @Override
    protected void executeJob(final JobExecutionContext context, final Domain domain) throws JobExecutionException {
        if (!configurationDAO.configurationExists()) {
            LOG.debug("Missing pMode configuration.");
            return;
        }

        try {
            final List<Long> messagesNotAlreadyQueued = retryService.getMessagesNotAlreadyScheduled();
            final int count = messagesNotAlreadyQueued.size();
//            if (count == 0) {
//                LOG.debug("No messages to retry found.");
//                return;
//            }

            LOG.info("Found [{}] messages to retry", count);

            int enqueuedCount = 0;
            for (final Long messageEntityId : messagesNotAlreadyQueued) {
                if (!isSchedulerRunning(context)) {
                    LOG.info("Quartz scheduler no longer running for job [{}]:[{}]", context.getJobDetail().getKey().getName(), context.getJobDetail().getKey().getGroup());
                    break;
                }

                boolean messageEnqueued = retryService.enqueueMessage(messageEntityId);
                if (messageEnqueued) {
                    enqueuedCount++;
                }
            }

            LOG.info("[{}]/[{}] messages to retry were enqueued", enqueuedCount, count);

//            long counter = 0;
//            while(true) {
//                if (!isSchedulerRunning(context)) {
//                    LOG.info("Quartz scheduler no longer running for job [{}]:[{}]", context.getJobDetail().getKey().getName(), context.getJobDetail().getKey().getGroup());
//                    break;
//                }
//                LOG.warn("Simulate very long SendRetryWorker. [{}]", counter);
//                // sleep 30 seconds
//                Thread.sleep(30*1000);
//                counter++;
//            }

        } catch (Exception e) {
            LOG.error("Error while enqueueing messages.", e);
        }
    }

    @Override
    public void setQuartzJobSecurityContext() {
        authUtils.setAuthenticationToSecurityContext("retry_user", "retry_password");
    }

}
