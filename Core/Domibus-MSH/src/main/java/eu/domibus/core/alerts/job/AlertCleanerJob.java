package eu.domibus.core.alerts.job;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.core.alerts.service.AlertService;
import eu.domibus.core.alerts.service.EventService;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.core.scheduler.DomibusQuartzJobBean;
import org.quartz.DisallowConcurrentExecution;
import org.quartz.JobExecutionContext;
import org.slf4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * @author Thomas Dussart
 * @since 4.0
 */
@DisallowConcurrentExecution
public class AlertCleanerJob extends DomibusQuartzJobBean {

    private final static Logger LOG = DomibusLoggerFactory.getLogger(AlertCleanerJob.class);

    @Autowired
    private AlertService alertService;
    @Autowired
    private EventService eventService;

    @Override
    protected void executeJob(JobExecutionContext context, Domain domain) {
        // Does not use a loop. No shouldStop needed
        alertService.cleanAlerts();
        eventService.cleanEvents();
    }
}
