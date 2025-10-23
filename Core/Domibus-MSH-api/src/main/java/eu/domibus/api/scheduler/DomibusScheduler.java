package eu.domibus.api.scheduler;

import eu.domibus.api.monitoring.domain.QuartzInfo;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainsAware;
import org.quartz.SchedulerException;

/**
 * @author Ion Perpegel , soumya chandran
 * @since 4.1.1
 *
 * Interface for access to the reschedule feature of the Quartz scheduler.
 */
public interface DomibusScheduler extends DomainsAware {

    /**
     * Initialize Quartz schedulers for all domains and general context.
     */
    void initialize();

    // TODO IB check this doc
    /**
     * Reinitialize Quartz schedulers: shuts down existing schedulers and starts them again.
     * When shutting down, implementations are expected to use a graceful shutdown (waitForJobsToComplete = true),
     * which means that if a job is already executing, the shutdown will wait for it to finish before stopping the scheduler.
     * Can be used to recover from blocked/error states.
     */
    void reinitializeQuartzSchedulers();

    /**
     * Reinitializes the Quartz scheduler for a specific domain.
     * @param domain the domain whose scheduler should be reinitialized
     */
    void reinitializeQuartzSchedulers(Domain domain);

    /**
     * Reschedules an existing job with a new cron expression
     * @param domain the domain of the job to be rescheduled
     * @param jobNameToReschedule the name of the job to be rescheduled
     * @param newCronExpression the new cron expression
     */
    void rescheduleJob(Domain domain, String jobNameToReschedule, String newCronExpression) throws DomibusSchedulerException;

    /**
     * Reschedules an existing job with a new cron expression
     * @param domain the domain of the job to be rescheduled
     * @param jobNameToReschedule the name of the job to be rescheduled
     * @param newRepeatInterval the new repeat interval
     */
    void rescheduleJob(Domain domain, String jobNameToReschedule, Integer newRepeatInterval) throws DomibusSchedulerException;

    /**
     * If the job exists and it is not already paused, method pauses the job.
     * @param domain the domain of the job to pause
     * @param jobNameToPause the name of the job to pause
     */
    void pauseJob(Domain domain, String jobNameToPause) throws DomibusSchedulerException;

    /**
     * If the job exists and it is not already paused, method pauses the job(s).
     * @param domain the domain of the jobs to pause
     * @param jobNamesToPause array of the names of jobs to pause
     */
    void pauseJobs(Domain domain, String ... jobNamesToPause) throws DomibusSchedulerException;

    /**
     * If the job exists and it is paused, method resumes the job.
     * @param domain the domain of the job to resume
     * @param jobNameToResume the name of the job to resume
     */
    void resumeJob(Domain domain, String jobNameToResume) throws DomibusSchedulerException;

    /**
     * If the job exists and it is paused, method resumes the job(s).
     * @param domain the domain of the jobs to resume
     * @param jobNamesToResume the names of jobs to resume
     */
    void resumeJobs(Domain domain, String ... jobNamesToResume) throws DomibusSchedulerException;


    // TODO IB add documentation
    // TODO IB 1 do I still need the general one?
    void stopQuartzSchedulers();

    /**
     * Puts the Quartz scheduler for a specific domain in standby.
     * @param domain the domain whose scheduler should be stopped (standby)
     */
    void stopQuartzSchedulers(Domain domain);

    /**
     * Get The Quartz Details
     * @return QuartzInfo with all Job Name, Domain Name and trigger State
     */
    QuartzInfo getQuartzInfo() throws Exception;

    /**
     * Get The Quartz Details for a specific domain
     * @return QuartzInfo with all Job Name, Domain Name and trigger State
     */
    QuartzInfo getQuartzInfo(Domain domain) throws Exception;


    /**
     * Deletes job by domain, jobName
     * @param domain
     * @param jobNameToDelete
     */
    void markJobForDeletionByDomain(Domain domain, String jobNameToDelete);

    /**
     * Marks a job to be paused when possible (after the quartz scheduler is started)
     * @param domain the domain of the job to be paused
     * @param jobName the name of the job to be paused
     */
    void markJobForPausingByDomain(Domain domain, String jobName);

    void triggerMessageResendJob() throws SchedulerException;
}
