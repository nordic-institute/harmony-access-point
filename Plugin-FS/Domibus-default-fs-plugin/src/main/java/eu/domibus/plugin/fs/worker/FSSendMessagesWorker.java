package eu.domibus.plugin.fs.worker;

import eu.domibus.ext.domain.DomainDTO;
import eu.domibus.ext.quartz.DomibusQuartzJobExtBean;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.quartz.DisallowConcurrentExecution;
import org.quartz.JobExecutionContext;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Quartz based worker responsible for the periodical execution of the FSSendMessagesService.
 *
 * @author FERNANDES Henrique, GONCALVES Bruno
 */
@DisallowConcurrentExecution // Only one FSPurgeSentWorker runs at any time on the same node
public class FSSendMessagesWorker extends DomibusQuartzJobExtBean {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(FSSendMessagesWorker.class);

    @Autowired
    protected FSSendMessagesService sendMessagesService;

    @Override // TODO IB Use also isSchedulerRunning
    protected void executeJob(JobExecutionContext context, DomainDTO domain) {

        sendMessagesService.sendMessages();

        // TODO IB remove this
        long counter = 0;
        while (counter < 10) {
            if (!DomibusQuartzJobExtBean.isSchedulerRunning(context)) {
                LOG.info("Quartz scheduler no longer running for job [{}]:[{}]", context.getJobDetail().getKey().getName(), context.getJobDetail().getKey().getGroup());
                break;
            }

            LOG.warn("Simulate very long FSSendMessagesWorker. [{}]", counter);
            try {
                // sleep 30 seconds
                Thread.sleep(30 * 1000);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                LOG.warn("FSSendMessagesWorker interrupted; exiting loop");
                break;
            }
            counter++;
        }
    }
}
