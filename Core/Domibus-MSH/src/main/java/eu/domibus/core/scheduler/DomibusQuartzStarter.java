package eu.domibus.core.scheduler;

import eu.domibus.api.monitoring.domain.QuartzInfo;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.multitenancy.lock.DBClusterSynchronizedRunnable;
import eu.domibus.api.multitenancy.lock.DbClusterSynchronizedRunnableFactory;
import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.scheduler.DomibusQuartzStatusService;
import eu.domibus.api.scheduler.DomibusScheduler;
import eu.domibus.api.scheduler.DomibusSchedulerException;
import eu.domibus.core.plugin.BackendConnectorProvider;
import eu.domibus.ext.domain.CronJobInfoDTO;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.plugin.EnableAware;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.quartz.*;
import org.quartz.impl.matchers.GroupMatcher;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionCallbackWithoutResult;
import org.springframework.transaction.support.TransactionTemplate;

import javax.annotation.PreDestroy;
import java.util.*;
import java.util.function.BiConsumer;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;
import static eu.domibus.core.scheduler.DomainSchedulerFactoryConfiguration.*;

/**
 * Quartz scheduler starter class which:
 * <p>
 * 1. checks existing jobs - if {@code ClassNotFoundException} is thrown - it deletes the job.
 * It could be the case of FS-PLUGIN which leaves metadata in {@code QRTZ_*} tables
 * <p>
 * 2. starts manually the Quartz scheduler
 *
 * @author Catalin Enache, Soumya Chandran
 * @version 1.0
 * @see org.springframework.scheduling.quartz.SchedulerFactoryBean
 * @since 3.3.2
 */
@Service
public class DomibusQuartzStarter implements DomibusScheduler {

    /**
     * logger
     */
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(DomibusQuartzStarter.class);

    private static final String SCHEDULER_SYNC_LOCK_KEY = "scheduler-synchronization.lock";

    @Autowired
    protected DomibusSchedulerFactory domibusSchedulerFactory;

    @Autowired
    protected DomainService domainService;

    @Autowired
    protected DomainContextProvider domainContextProvider;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    protected DomibusPropertyProvider domibusPropertyProvider;

    @Autowired
    protected DbClusterSynchronizedRunnableFactory dbClusterSynchronizedRunnableFactory;

    @Autowired
    BackendConnectorProvider backendConnectorProvider;

    @Autowired
    DomibusQuartzStatusService domibusQuartzStatusService;


    protected Map<Domain, Scheduler> schedulers = new HashMap<>();

    protected List<Scheduler> generalSchedulers = new ArrayList<>();

    protected List<DomibusDomainQuartzJob> jobsToDelete = new ArrayList<>();

    protected List<DomibusDomainQuartzJob> jobsToPause = new ArrayList<>();

    @Override
    public void initialize() {
        LOG.info("Initializing Quartz jobs");

        boolean useLock = domibusPropertyProvider.getBooleanProperty(DOMIBUS_DEPLOYMENT_CLUSTERED)
                && BooleanUtils.isTrue(domibusPropertyProvider.getBooleanProperty(DOMIBUS_SCHEDULER_BOOTSTRAP_SYNCHRONIZED));
        if (useLock) {
            LOG.info("Initializing Quartz jobs with lock");

            DBClusterSynchronizedRunnable dbClusterSynchronizedRunnable = dbClusterSynchronizedRunnableFactory.synchronizedRunnable(this::initQuartzSchedulers, SCHEDULER_SYNC_LOCK_KEY);
            dbClusterSynchronizedRunnable.run();

            if (schedulers.isEmpty()) {
                throw new DomibusSchedulerException("Could not initialize the Quartz Scheduler in a timely manner");
            }
            LOG.info("Finished initializing Quartz jobs with lock");
        } else {
            initQuartzSchedulers();
        }

        LOG.info("Finished initializing Quartz jobs");
    }

    // TODO IB update this doc. inheritdoc
    /**
     * Reinitializes all Quartz schedulers. If any job is currently executing,
     * the shutdown phase will wait for it to complete because we invoke
     * Scheduler#shutdown(true) under the hood (see shutdownQuartzSchedulers()).
     * After all schedulers are shut down, fresh scheduler instances are initialized again.
     */
    @Override
    public void reinitializeQuartzSchedulers() {

        QuartzInfo quartzInfo = getQuartzInfo();
        // TODO IB 1 this should be in DomibusQuartzStatusService
        // TODO IB 1 what should we do when QuartzInfo is in ERROR?
        boolean anyRunningJobs = quartzInfo.getQuartzSchedulerDetails() != null &&
                quartzInfo.getQuartzSchedulerDetails().stream()
                        .filter(Objects::nonNull)
                        .map(eu.domibus.api.monitoring.domain.QuartzSchedulerDetails::getQuartzTriggerDetails)
                        .filter(Objects::nonNull)
                        .anyMatch(list -> !list.isEmpty());
        if (anyRunningJobs) {
            throw new IllegalStateException("Please wait until all jobs are stopped before shutting down the scheduler.");
        }

        LOG.info("Reinitializing Quartz: shutting down existing schedulers, then initializing again");
        shutdownQuartzSchedulers();
        initialize();
        LOG.info("Reinitializing Quartz: completed");
    }

    @Override // TODO IB 1 rename
    public void reinitializeQuartzSchedulers(Domain domain) {
        if (domain == null) {
            LOG.warn("Cannot reinitialize Quartz for null domain");
            return;
        }
        Scheduler scheduler = schedulers.get(domain);
        if (scheduler == null) {
            LOG.warn("No Quartz scheduler found for domain [{}]", domain);
            return;
        }
        QuartzInfo quartzInfo = getQuartzInfo(domain);
        // TODO IB 1 this should be in DomibusQuartzStatusService
        // TODO IB 1 what should we do when QuartzInfo is in ERROR?
        boolean anyRunningJobs = quartzInfo.getQuartzSchedulerDetails() != null &&
                quartzInfo.getQuartzSchedulerDetails().stream()
                        .filter(Objects::nonNull)
                        .map(eu.domibus.api.monitoring.domain.QuartzSchedulerDetails::getQuartzTriggerDetails)
                        .filter(Objects::nonNull)
                        .anyMatch(list -> !list.isEmpty());
        if (anyRunningJobs) {
            throw new IllegalStateException("Please wait until all jobs are stopped before shutting down the scheduler for domain: " + domain.getCode());
        }

        LOG.info("Reinitializing Quartz for domain [{}]", domain);
        // remove/shutdown existing scheduler for the domain
        removeScheduler(domain);
        // initialize only this domain
        initQuartzSchedulers(Collections.singletonList(domain));
        LOG.info("Reinitializing Quartz for domain [{}]: completed", domain);
    }

    @Override
    public void onDomainAdded(final Domain domain) {
        initQuartzSchedulers(Collections.singletonList(domain));
    }

    @Override
    public void onDomainRemoved(Domain domain) {
        removeScheduler(domain);
    }

    @Override
    public void stopQuartzSchedulers() {
        LOG.debug("Stopping Quartz Schedulers");

        final List<Scheduler> allSchedulers = new ArrayList<>();
        allSchedulers.addAll(generalSchedulers);
        allSchedulers.addAll(schedulers.values());

        if (allSchedulers.isEmpty()) {
            LOG.debug("No Quartz schedulers to stop");
            return;
        }

        for (Scheduler scheduler : allSchedulers) {
            try {
                LOG.info("Putting scheduler [{}] in standby to allow running jobs to finish", scheduler);
                scheduler.standby();
            } catch (SchedulerException e) {
                // TODO IB maybe throw an exception here?
                LOG.error("Could not put scheduler [{}] in standby.", scheduler, e);
            }
        }
    }

    @Override // TODO IB 1 rename
    public void stopQuartzSchedulers(Domain domain) {
        // TODO IB test in multi-tenant
        if (domain == null) {
            LOG.warn("Cannot stop Quartz for null domain");
            return;
        }
        Scheduler scheduler = schedulers.get(domain);
        if (scheduler == null) {
            LOG.warn("No Quartz scheduler found for domain [{}]", domain);
            return;
        }
        try {
            LOG.info("Putting scheduler [{}] for domain [{}] in standby to allow running jobs to finish", scheduler, domain);
            scheduler.standby();
        } catch (SchedulerException e) {
            // TODO IB 1 throw exception here
            LOG.error("Could not put scheduler [{}] in standby for domain [{}].", scheduler, domain, e);
        }
    }

    @PreDestroy
    public void shutdownQuartzSchedulers() {
        LOG.debug("Shutting down Quartz Schedulers");

        // General Schedulers
        for (Scheduler scheduler : generalSchedulers) {
            LOG.info("Shutting down Quartz Scheduler for general -> scheduler [{}] (interrupt any running jobs)", scheduler);
            try {
                scheduler.shutdown(true);
            } catch (SchedulerException e) {
                LOG.error("Error while shutting down Quartz Scheduler for general schema", e);
            }
        }

        // Domain Schedulers
        for (Map.Entry<Domain, Scheduler> domainSchedulerEntry : schedulers.entrySet()) {
            final Domain domain = domainSchedulerEntry.getKey();
            final Scheduler scheduler = domainSchedulerEntry.getValue();
            LOG.info("Shutting down Quartz Scheduler for domain [{}] -> scheduler [{}] (interrupt any running jobs)", domain, scheduler);
            try {
                scheduler.shutdown(true);
            } catch (SchedulerException e) {
                LOG.error("Error while shutting down Quartz Scheduler for domain [{}]", domain, e);
            }
        }

        schedulers.clear();
        generalSchedulers.clear();
    }

    /**
     * entry point method
     *
     * @param domain the domain
     * @throws SchedulerException Quartz scheduler exception
     */
    public void checkJobsAndStartScheduler(Domain domain) throws SchedulerException {
        domainContextProvider.setCurrentDomain(domain);

        LOG.debug("Starting quartz scheduler for domain [{}]", domain);
        Scheduler scheduler = domibusSchedulerFactory.createScheduler(domain);

        //check Quartz scheduler jobs first
        checkSchedulerJobs(scheduler);

        scheduler.start();
        schedulers.put(domain, scheduler);

        pauseJobsForDisabledPlugins(domain);

        pauseJobsForCurrentDomain();

        domainContextProvider.clearCurrentDomain();

        LOG.info("Quartz scheduler started for domain [{}]", domain);
    }

    /**
     * {@inheritDoc}
     */
    public QuartzInfo getQuartzInfo() {
       return domibusQuartzStatusService.getQuartzInfo(schedulers, generalSchedulers);
    }

    /**
     * {@inheritDoc}
     */ // TODO IB 1 add override on all
    public QuartzInfo getQuartzInfo(Domain domain) {
        Scheduler scheduler = domain != null ? schedulers.get(domain) : generalSchedulers.get(0);
        // TODO IB 1 what if scheduler is null?
        return domibusQuartzStatusService.getQuartzInfo(scheduler, domain);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(noRollbackFor = DomibusSchedulerException.class)
    public void rescheduleJob(Domain domain, String jobNameToReschedule, String newCronExpression) throws DomibusSchedulerException {
        try {
            LOG.debug("Rescheduling job [{}] with cron expression: [{}]", jobNameToReschedule, newCronExpression);
            Scheduler scheduler = domain != null ? schedulers.get(domain) : generalSchedulers.get(0);
            JobKey jobKey = findJob(scheduler, jobNameToReschedule);
            rescheduleJob(scheduler, jobKey, newCronExpression);
        } catch (SchedulerException ex) {
            LOG.error("Error rescheduling job [{}]", jobNameToReschedule, ex);
            throw new DomibusSchedulerException(ex);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(noRollbackFor = DomibusSchedulerException.class)
    public void pauseJob(Domain domain, String jobNameToPause) throws DomibusSchedulerException {
        pauseJobs(domain, jobNameToPause);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(noRollbackFor = DomibusSchedulerException.class)
    public void resumeJob(Domain domain, String jobNameToResume) throws DomibusSchedulerException {
        resumeJobs(domain, jobNameToResume);
    }

    @Override
    @Transactional(noRollbackFor = DomibusSchedulerException.class)
    public void pauseJobs(Domain domain, String... jobNamesToPause) throws DomibusSchedulerException {
        LOG.debug("Pause cron jobs [{}]!", Arrays.asList(jobNamesToPause));
        Scheduler scheduler = domain != null ? schedulers.get(domain) : generalSchedulers.get(0);

        for (String jobNameToPause : jobNamesToPause) {
            LOG.debug("Pause cron job [{}]!", jobNameToPause);
            try {
                JobKey jobKey = findJob(scheduler, jobNameToPause);
                if (jobKey == null) {
                    LOG.warn("Can not pause the job [{}] because it does not exist!", jobNameToPause);
                    continue;
                }
                scheduler.pauseJob(jobKey);
            } catch (SchedulerException ex) {
                LOG.error("Error pausing the job [{}]", jobNameToPause, ex);
                throw new DomibusSchedulerException(ex);
            }
        }
    }

    @Override
    @Transactional(noRollbackFor = DomibusSchedulerException.class)
    public void resumeJobs(Domain domain, String... jobNamesToResume) throws DomibusSchedulerException {
        LOG.debug("Resume cron jobs [{}]!", Arrays.asList(jobNamesToResume));
        Scheduler scheduler = domain != null ? schedulers.get(domain) : generalSchedulers.get(0);
        for (String jobNameToResume : jobNamesToResume) {
            try {
                LOG.debug("Resume cron job [{}]!", jobNameToResume);

                JobKey jobKey = findJob(scheduler, jobNameToResume);
                if (jobKey == null) {
                    LOG.warn("Can not resume the job [{}] because it does not exist!", jobNameToResume);
                    continue;
                }
                scheduler.resumeJob(jobKey);
            } catch (SchedulerException ex) {
                LOG.error("Error resuming the job [{}]", jobNameToResume, ex);
                throw new DomibusSchedulerException(ex);
            }
        }
    }

    @Override
    public void markJobForDeletionByDomain(Domain domain, String jobNameToDelete) {
        jobsToDelete.add(new DomibusDomainQuartzJob(domain, jobNameToDelete));
    }

    @Override
    public void markJobForPausingByDomain(Domain domain, String jobName) {
        jobsToPause.add(new DomibusDomainQuartzJob(domain, jobName));
    }

    @Override
    public void triggerMessageResendJob() throws SchedulerException {
        Domain domain = domainContextProvider.getCurrentDomainSafely();
        Scheduler scheduler = domain != null ? schedulers.get(domain) : generalSchedulers.get(0);
        JobKey jobKey = findJob(scheduler, MESSAGE_RESEND_JOB);

        LOG.debug("Triggering the job with jobKey [{}] ..", jobKey);
        scheduler.triggerJob(jobKey);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(noRollbackFor = DomibusSchedulerException.class)
    public void rescheduleJob(Domain domain, String jobNameToReschedule, Integer newRepeatInterval) throws DomibusSchedulerException {
        if (newRepeatInterval <= 0) {
            LOG.warn("Invalid repeat interval: [{}] for job [{}]", newRepeatInterval, jobNameToReschedule);
            throw new DomibusSchedulerException("Invalid repeat interval: " + newRepeatInterval);
        }
        try {
            LOG.debug("Rescheduling job [{}] with repeat interval: [{}]", jobNameToReschedule, newRepeatInterval);
            Scheduler scheduler = domain != null ? schedulers.get(domain) : generalSchedulers.get(0);
            JobKey jobKey = findJob(scheduler, jobNameToReschedule);
            rescheduleJob(scheduler, jobKey, newRepeatInterval);
        } catch (SchedulerException ex) {
            LOG.error("Error rescheduling job [{}] ", jobNameToReschedule, ex);
            throw new DomibusSchedulerException(ex);
        }
    }

    protected void deleteJobByDomain(Domain domain, String jobNameToDelete) throws DomibusSchedulerException {
        try {
            String domainCode = domain != null ? domain.getCode() : null;
            LOG.debug("Deleting job with jobKey=[{}] for domain=[{}]", jobNameToDelete, domainCode);
            Scheduler scheduler = domain != null ? schedulers.get(domain) : generalSchedulers.get(0);
            if (scheduler != null) {
                JobKey jobKey = findJob(scheduler, jobNameToDelete);
                if (jobKey != null) {
                    deleteSchedulerJob(scheduler, jobKey, null);
                }

            }
        } catch (SchedulerException ex) {
            LOG.error("Error deleting job [{}] ", jobNameToDelete, ex);
            throw new DomibusSchedulerException(ex);
        }
    }

    protected void initQuartzSchedulers() {
        // General Schedulers
        try {
            startsSchedulers(GROUP_GENERAL);
        } catch (SchedulerException e) {
            LOG.error("Could not initialize the Quartz Scheduler for general schema", e);
        }

        // Domain Schedulers
        final List<Domain> domains = domainService.getDomains();
        initQuartzSchedulers(domains);
    }

    private void initQuartzSchedulers(List<Domain> domains) {
        LOG.info("Initializing Quartz jobs for domains");

        for (Domain domain : domains) {
            try {
                checkJobsAndStartScheduler(domain);
            } catch (SchedulerException e) {
                LOG.error("Could not initialize the Quartz Scheduler for domain [{}]", domain, e);
            }
        }

        removeMarkedForDeletionJobs();

        LOG.info("Finished initializing Quartz jobs for domains");
    }

    private void pauseJobsForDisabledPlugins(Domain domain) {
        List<EnableAware> plugins = backendConnectorProvider.getEnableAwares();
        plugins.forEach(plugin -> {
            boolean enabled = plugin.isEnabled(domain.getCode());
            if (!enabled) {
                LOG.info("Plugin [{}] is disabled so his cron jobs will be paused.", plugin.getName());
                List<CronJobInfoDTO> jobsInfo = plugin.getJobsInfo();
                jobsInfo.forEach(jobInfo -> markJobForPausingByDomain(domain, jobInfo.getName()));
            }
        });
    }

    private void removeScheduler(Domain domain) {
        if (!schedulers.containsKey(domain)) {
            LOG.info("Quartz Scheduler for domain [{}] not found; exiting.", domain);
            return;
        }

        Scheduler scheduler = schedulers.get(domain);
        try {
            doForAllSchedulerJobs(scheduler, (schedulerParam, jobkeyParam) -> deleteSchedulerJob(schedulerParam, jobkeyParam, null));
            scheduler.shutdown(true);
        } catch (SchedulerException e) {
            LOG.error("Error while shutting down Quartz Scheduler for domain [{}]", domain, e);
        }
        schedulers.remove(domain);
    }

    protected void removeMarkedForDeletionJobs() {
        jobsToDelete.forEach(domibusDomainQuartzJob -> deleteJobByDomain(domibusDomainQuartzJob.getDomain(), domibusDomainQuartzJob.getQuartzJob()));
    }

    protected void pauseJobsForCurrentDomain() throws DomibusSchedulerException {

        Domain domain = domainContextProvider.getCurrentDomainSafely();

        if (!domibusPropertyProvider.getBooleanProperty(DomibusPropertyMetadataManagerSPI.DOMIBUS_EARCHIVE_ACTIVE)) {
            pauseJobs(domain, EARCHIVE_CONTINUOUS_JOB, EARCHIVE_SANITIZER_JOB, EARCHIVE_CLEANUP_JOB);
        }

        String[] jobNamesToPause = jobsToPause.stream()
                .filter(job -> (domain == null && job.getDomain() == null) || (domain != null && domain.equals(job.getDomain())))
                .map(job -> job.getQuartzJob()).toArray(String[]::new);
        pauseJobs(domain, jobNamesToPause);
    }

    /**
     * Starts scheduler with trigger group equals to {@code triggerGroup}, only if in multi tenant scenario
     *
     * @throws SchedulerException Quartz scheduler exception
     */
    private void startsSchedulers(String triggerGroup) throws SchedulerException {
        if (!domibusPropertyProvider.isMultiTenantAware()) {
            LOG.trace("No general quartz scheduler in single-tenancy");
            return;
        }
        LOG.info("Initializing Quartz jobs for general schema");

        Scheduler generalScheduler = domibusSchedulerFactory.createScheduler(null);

        //check Quartz scheduler jobs first
        checkSchedulerJobsByTriggerGroup(generalScheduler, triggerGroup);

        generalScheduler.start();
        generalSchedulers.add(generalScheduler);
        LOG.info("Finished initializing Quartz jobs for general schema");
    }

    /**
     * Checks for all the jobs related with trigger group {@code triggerGroup}
     *
     * @param scheduler    Scheduler
     * @param triggerGroup Trigger Group name
     * @throws SchedulerException Quartz scheduler exception
     */
    protected void checkSchedulerJobsByTriggerGroup(Scheduler scheduler, String triggerGroup) throws SchedulerException {
        LOG.info("Start checking Quartz jobs with trigger group [{}]...", triggerGroup);

        for (TriggerKey triggerKey : scheduler.getTriggerKeys(GroupMatcher.triggerGroupEquals(triggerGroup))) {
            Trigger trigger = scheduler.getTrigger(triggerKey);
            JobKey jobKey = trigger.getJobKey();

            checkSchedulerJob(scheduler, jobKey);
        }
    }

    /**
     * goes through scheduler jobs and check for {@code ClassNotFoundException}
     *
     * @param scheduler the scheduler
     * @throws SchedulerException Quartz scheduler exception
     */
    protected void checkSchedulerJobs(Scheduler scheduler) throws SchedulerException {
        LOG.info("Start checking Quartz jobs for scheduler [{}]", scheduler.getSchedulerName());

        for (String groupName : scheduler.getJobGroupNames()) {
            //go through jobs to see which one throws ClassNotFoundException
            for (JobKey jobKey : scheduler.getJobKeys(GroupMatcher.jobGroupEquals(groupName))) {
                checkSchedulerJob(scheduler, jobKey);
            }
        }
    }

    /**
     * check scheduler job, and removes it if it throws ClassNotFoundException
     *
     * @param scheduler the scheduler
     * @param jobKey    the job key
     */
    protected void checkSchedulerJob(Scheduler scheduler, JobKey jobKey) {
        LOG.info("Found Quartz job: {} from group: {}", jobKey.getName(), jobKey.getGroup());

        try {
            scheduler.getJobDetail(jobKey).getJobClass().getName();
        } catch (SchedulerException se) {
            LOG.debug("Could not get the job with key [{}]", jobKey, se);
            if (ExceptionUtils.getRootCause(se) instanceof ClassNotFoundException) {
                deleteSchedulerJob(scheduler, jobKey, se);
            }
        }
    }

    /**
     * remove scheduler job
     *
     * @param scheduler the scheduler
     * @param jobKey    the job key to remove
     * @param se        the exception that triggered the job deletion
     */
    protected void deleteSchedulerJob(Scheduler scheduler, JobKey jobKey, SchedulerException se) {
        LOG.info("Deleting job with key [{}]", jobKey.getName());
        // the job deletion needs to happen inside a transaction,
        // ensuring that, when the scheduler is started immediately afterwards, the deletion is already committed
        new TransactionTemplate(transactionManager).execute(new TransactionCallbackWithoutResult() {
            protected void doInTransactionWithoutResult(TransactionStatus status) {
                try {
                    scheduler.deleteJob(jobKey);
                    if (se != null) {
                        LOG.info("DELETED Quartz job: {} of scheduler {} from group: {} cause: {}", jobKey.getName(), scheduler.getSchedulerName(), jobKey.getGroup(), se.getMessage());
                    } else {
                        LOG.info("DELETED Quartz job: {} of scheduler {} from group: {}", jobKey.getName(), scheduler.getSchedulerName(), jobKey.getGroup());
                    }
                } catch (Exception e) {
                    LOG.error("Error while deleting Quartz job: {}", jobKey.getName(), e);
                }
            }
        });
    }

    public JobKey findJob(Scheduler scheduler, String jobNameToFind) throws SchedulerException {
        for (String groupName : scheduler.getJobGroupNames()) {
            for (JobKey jobKey : scheduler.getJobKeys(GroupMatcher.jobGroupEquals(groupName))) {
                final String jobName = jobKey.getName();
                final String jobGroup = jobKey.getGroup();
                if (StringUtils.equalsIgnoreCase(jobName, jobNameToFind)) {
                    LOG.debug("Job [{}] found in group [{}]", jobName, jobGroup);
                    return jobKey;
                }
            }
        }
        LOG.debug("Job [{}] not found in [{}] scheduler", jobNameToFind, scheduler.getSchedulerName());
        return null;
    }

    protected void rescheduleJob(Scheduler scheduler, JobKey jobKey, String cronExpression) throws SchedulerException {
        Trigger oldTrigger = getTrigger(scheduler, jobKey);
        String triggerName = oldTrigger == null ? null : oldTrigger.getKey().getName();
        Trigger newTrigger = initCronTrigger(scheduler.getJobDetail(jobKey), triggerName, cronExpression);
        rescheduleTrigger(scheduler, oldTrigger, newTrigger);
    }

    protected void rescheduleJob(Scheduler scheduler, JobKey jobKey, Integer repeatInterval) throws SchedulerException {
        Trigger oldTrigger = getTrigger(scheduler, jobKey);
        String triggerName = oldTrigger == null ? null : oldTrigger.getKey().getName();
        Trigger newTrigger = initSimpleTrigger(scheduler.getJobDetail(jobKey), triggerName, repeatInterval);
        rescheduleTrigger(scheduler, oldTrigger, newTrigger);
    }

    private Trigger getTrigger(Scheduler scheduler, JobKey jobKey) throws SchedulerException {
        return scheduler.getTriggersOfJob(jobKey).stream().findFirst().orElse(null);
    }

    private void rescheduleTrigger(Scheduler scheduler, Trigger oldTrigger, Trigger newTrigger) throws SchedulerException {
        if (oldTrigger == null) {
            scheduler.scheduleJob(newTrigger);
        } else {
            scheduler.rescheduleJob(oldTrigger.getKey(), newTrigger);
        }
    }

    /**
     * Initialize a new cron trigger for a given job detail
     */
    private CronTrigger initCronTrigger(JobDetail jobDetail, String triggerName, String cronExpression) {
        triggerName = triggerName == null ? jobDetail.getKey().getName() + "CronTrigger" : triggerName;
        return TriggerBuilder.newTrigger()
                .withIdentity(triggerName)
                .forJob(jobDetail)
                .usingJobData(jobDetail.getJobDataMap())
                .withSchedule(CronScheduleBuilder.cronSchedule(cronExpression))
                .build();
    }

    /**
     * Initialize a new simple trigger for a given job detail
     */
    private SimpleTrigger initSimpleTrigger(JobDetail jobDetail, String triggerName, Integer repeatInterval) {
        triggerName = triggerName == null ? jobDetail.getKey().getName() + "SimpleTrigger" : triggerName;
        return TriggerBuilder.newTrigger()
                .withIdentity(triggerName)
                .forJob(jobDetail)
                .usingJobData(jobDetail.getJobDataMap())
                .withSchedule(SimpleScheduleBuilder.simpleSchedule().withIntervalInMilliseconds(repeatInterval).repeatForever())
                .build();
    }

    private void doForAllSchedulerJobs(Scheduler scheduler, BiConsumer<Scheduler, JobKey> action) throws SchedulerException {
        for (String groupName : scheduler.getJobGroupNames()) {
            for (JobKey jobKey : scheduler.getJobKeys(GroupMatcher.jobGroupEquals(groupName))) {
                try {
                    action.accept(scheduler, jobKey);
                } catch (Exception ex) {
                    LOG.info("Error while calling [{}] action on scheduler [{}]", action, scheduler.getSchedulerName());
                }
            }
        }
    }

}
