package eu.domibus.ext.quartz;

import eu.domibus.ext.domain.DomainDTO;
import eu.domibus.ext.services.DomainContextExtService;
import eu.domibus.ext.services.DomainExtService;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.quartz.JobExecutionContext;
import org.quartz.JobExecutionException;
import org.quartz.SchedulerException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.quartz.QuartzJobBean;

/**
 * @author Cosmin Baciu
 * @since 4.0
 */ // TODO IB test in all implementations
public abstract class DomibusQuartzJobExtBean extends QuartzJobBean {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(DomibusQuartzJobExtBean.class);

    @Autowired
    protected DomainExtService domainExtService;

    @Autowired
    protected DomainContextExtService domainContextExtService;

    @Override
    protected void executeInternal(JobExecutionContext context) throws JobExecutionException {
        try {
            LOG.clearCustomKeys();
            final DomainDTO currentDomain = getDomain(context);
            domainContextExtService.setCurrentDomain(currentDomain);
            LOG.debug("Start executing job [{}]:[{}]", context.getJobDetail().getKey().getName(), context.getJobDetail().getJobClass());
            executeJob(context, currentDomain);
        } catch (Exception e) {
            LOG.error("Error exception while executing job [{}]:[{}]", context.getJobDetail().getKey().getName(), context.getJobDetail().getJobClass(), e);
            throw new JobExecutionException(e);
        } finally {
            LOG.debug("Done executing job [{}]:[{}]", context.getJobDetail().getKey().getName(), context.getJobDetail().getJobClass());
            domainContextExtService.clearCurrentDomain();
            LOG.clearCustomKeys();
        }
    }

    protected DomainDTO getDomain(JobExecutionContext context) throws JobExecutionException {
        try {
            final String schedulerName = context.getScheduler().getSchedulerName();
            return domainExtService.getDomainForScheduler(schedulerName);
        } catch (SchedulerException e) {
            throw new JobExecutionException("Could not get Quartz Scheduler", e);
        }
    }

    protected abstract void executeJob(final JobExecutionContext context, final DomainDTO domain) throws JobExecutionException;

    public boolean isSchedulerRunning(final JobExecutionContext context) {
        try {
            final boolean shutdown = context.getScheduler().isShutdown();
            final boolean standby = context.getScheduler().isInStandbyMode();
            final boolean started = context.getScheduler().isStarted();
            if (shutdown || standby || !started) {
                LOG.info("Quartz scheduler no longer running (shutdown=[{}], standby=[{}], started=[{}]) for job [{}]:[{}]",
                        shutdown, standby, started,
                        context.getJobDetail().getKey().getName(),
                        context.getJobDetail().getJobClass());
                return false;
            }
            return true;
        } catch (SchedulerException e) {
            LOG.error("Could not determine scheduler status.", e);
            return false;
        }
    }
}
