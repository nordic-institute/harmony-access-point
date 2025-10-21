package eu.domibus.plugin.ws.backend.reliability.retry;

import eu.domibus.ext.domain.DomainDTO;
import eu.domibus.ext.quartz.DomibusQuartzJobExtBean;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.plugin.ws.backend.WSBackendMessageLogEntity;
import org.quartz.DisallowConcurrentExecution;
import org.quartz.JobExecutionContext;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Quartz based worker responsible for the periodical execution of
 * {@link eu.domibus.plugin.ws.backend.dispatch.WSPluginMessageSender#sendNotification(WSBackendMessageLogEntity)}
 *
 * @author Francois Gautier
 * @since 5.0
 */

@DisallowConcurrentExecution //Only one SenderWorker runs at any time
public class WSPluginBackendSendRetryWorker extends DomibusQuartzJobExtBean {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(WSPluginBackendSendRetryWorker.class);

    @Autowired
    protected WSPluginBackendScheduleRetryService retryService;

    @Override
    protected void executeJob(final JobExecutionContext context, DomainDTO domain) {
        retryService.scheduleWaitingForRetry(() -> DomibusQuartzJobExtBean.isSchedulerRunning(context));

        // TODO IB remove this
        long counter = 0;
        while (counter < 10) {
            if (!DomibusQuartzJobExtBean.isSchedulerRunning(context)) {
                LOG.info("Quartz scheduler no longer running for job [{}]:[{}]", context.getJobDetail().getKey().getName(), context.getJobDetail().getKey().getGroup());
                break;
            }

            LOG.warn("Simulate very long WSPluginBackendSendRetryWorker. [{}]", counter);
            try {
                // sleep 30 seconds
                Thread.sleep(30 * 1000);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                LOG.warn("WSPluginBackendSendRetryWorker interrupted; exiting loop");
                break;
            }
            counter++;
        }
    }
}
