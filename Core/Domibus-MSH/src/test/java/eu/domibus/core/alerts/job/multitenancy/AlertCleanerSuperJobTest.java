package eu.domibus.core.alerts.job.multitenancy;

import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.scheduler.DomibusQuartzStatusService;
import eu.domibus.api.util.DatabaseUtil;
import eu.domibus.core.alerts.service.AlertService;
import eu.domibus.core.alerts.service.EventService;
import mockit.Injectable;
import mockit.Tested;
import mockit.Verifications;
import mockit.integration.junit5.JMockitExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.quartz.JobExecutionContext;

/**
 * @author Soumya Chandran
 * @since 4.2
 */
@ExtendWith(JMockitExtension.class)
public class AlertCleanerSuperJobTest {
    @Tested
    AlertCleanerSuperJob alertCleanerSuperJob;

    @Injectable
    private AlertService alertService;

    @Injectable
    private EventService eventService;

    @Injectable
    private DomainService domainService;

    @Injectable
    private DatabaseUtil databaseUtil;

    @Injectable
    private DomainContextProvider domainContextProvider;

    @Injectable
    private DomibusQuartzStatusService domibusQuartzStatusService;

    @Test
    public void executeJob(@Injectable JobExecutionContext context) {

        alertCleanerSuperJob.executeJob(context);

        new Verifications() {{
            alertService.cleanAlerts();
            eventService.cleanEvents();
        }};
    }
}
