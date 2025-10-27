package eu.domibus.plugin.ws.backend.reliability.retry;

import eu.domibus.ext.services.DomainContextExtService;
import eu.domibus.ext.services.DomainExtService;
import eu.domibus.plugin.ws.backend.WSBackendMessageLogEntity;
import eu.domibus.plugin.ws.backend.dispatch.WSPluginMessageSender;
import mockit.*;
import mockit.integration.junit5.JMockitExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.quartz.JobExecutionContext;

import java.util.function.BooleanSupplier;

/**
 * @author François Gautier
 * @since 5.0
 */
@ExtendWith(JMockitExtension.class)
public class WSPluginBackendSendRetryWorkerTest {

    @Injectable
    protected WSPluginBackendScheduleRetryService retryService;

    @Injectable
    protected WSPluginMessageSender wsPluginMessageSender;

    @Injectable
    protected DomainExtService domainExtService;

    @Injectable
    protected DomainContextExtService domainContextExtService;

    @Tested
    protected WSPluginBackendSendRetryWorker retryWorker;

    @Test
    public void executeJob(@Injectable JobExecutionContext context) {

        retryWorker.executeJob(context, null);

        new Verifications() {{
            retryWorker.isSchedulerRunning(context);
            times = 1;

            retryService.scheduleWaitingForRetry((BooleanSupplier) any);
            times = 1;
        }};
    }
}
