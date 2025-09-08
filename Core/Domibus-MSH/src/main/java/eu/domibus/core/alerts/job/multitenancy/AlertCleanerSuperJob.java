package eu.domibus.core.alerts.job.multitenancy;

import eu.domibus.core.alerts.service.AlertService;
import eu.domibus.core.alerts.service.EventService;
import eu.domibus.core.scheduler.GeneralQuartzJobBean;
import org.quartz.DisallowConcurrentExecution;
import org.quartz.JobExecutionContext;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * @author Thomas Dussart
 * @since 4.0.1
 */
@DisallowConcurrentExecution
public class AlertCleanerSuperJob extends GeneralQuartzJobBean {

    @Autowired
    private AlertService alertService;
    @Autowired
    private EventService eventService;

    @Override
    protected void executeJob(JobExecutionContext context) {
        alertService.cleanAlerts();
        eventService.cleanEvents();
    }
}
