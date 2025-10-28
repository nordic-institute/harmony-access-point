package eu.domibus.core.scheduler;

import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.scheduler.DomibusQuartzStatusService;
import eu.domibus.api.util.DatabaseUtil;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.quartz.JobExecutionContext;
import org.quartz.JobExecutionException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.quartz.QuartzJobBean;

/**
 * @author Thomas Dussart
 * @since 4.0.1
 */ // TODO IB implement in all
public abstract class GeneralQuartzJobBean extends QuartzJobBean {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(GeneralQuartzJobBean.class);

    @Autowired
    protected DomainService domainService;

    @Autowired
    protected DomainContextProvider domainContextProvider;

    @Autowired
    protected DatabaseUtil databaseUtil;

    @Autowired
    protected DomibusQuartzStatusService domibusQuartzStatusService;

    @Override
    protected void executeInternal(JobExecutionContext context) throws JobExecutionException {
        try {
            LOG.clearCustomKeys();
            domainContextProvider.clearCurrentDomain();
            LOG.putMDC(DomibusLogger.MDC_USER, databaseUtil.getDatabaseUserName());
            LOG.debug("Start executing job [{}]:[{}]", context.getJobDetail().getKey().getName(), context.getJobDetail().getJobClass());
            executeJob(context);
        } catch (Exception e) {
            LOG.error("Error exception while executing job [{}]:[{}]", context.getJobDetail().getKey().getName(), context.getJobDetail().getJobClass(), e);
            throw new JobExecutionException(e);
        } finally {
            LOG.debug("Done executing job [{}]:[{}]", context.getJobDetail().getKey().getName(), context.getJobDetail().getJobClass());
            domainContextProvider.clearCurrentDomain();
            LOG.clearCustomKeys();
        }
    }

    protected abstract void executeJob(final JobExecutionContext context) throws JobExecutionException;

    protected boolean isSchedulerRunning(final JobExecutionContext context) {
        return domibusQuartzStatusService.isSchedulerRunning(context);
    }
}
