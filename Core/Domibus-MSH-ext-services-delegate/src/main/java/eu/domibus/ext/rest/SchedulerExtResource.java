package eu.domibus.ext.rest;

import eu.domibus.api.monitoring.domain.QuartzInfo;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.scheduler.DomibusScheduler;
import eu.domibus.api.scheduler.DomibusSchedulerException;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 *
 * Provides dedicated endpoints to stop and reinitialize Quartz schedulers for the current domain on this node,
 * which can be used to recover from blocked/error states without restarting Domibus.
 *
 * @author Breaz Ionut
 * @since 5.2
 */
@RestController
@RequestMapping(value = "/ext/scheduler")
@Tag(name = "scheduler", description = "Domibus scheduler service API")
public class SchedulerExtResource {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(SchedulerExtResource.class);

    private final DomibusScheduler domibusScheduler;
    private final DomainContextProvider domainContextProvider;

    public SchedulerExtResource(DomibusScheduler domibusScheduler, DomainContextProvider domainContextProvider) {
        this.domibusScheduler = domibusScheduler;
        this.domainContextProvider = domainContextProvider;
    }

    // TODO IB test with ROLE_AP_ADMIN
    @PreAuthorize("hasAnyRole('ROLE_ADMIN','ROLE_AP_ADMIN')")
    @Operation(summary = "Stop Quartz scheduler for a domain", description = "Stops the Quartz scheduler (standby) for the current domain on this node.",
            security = @SecurityRequirement(name = "DomibusBasicAuth"))
    @ApiResponse(responseCode = "403", description = "Admin role needed")
    @ApiResponse(responseCode = "400", description = "Invalid or missing domain name")
    @PostMapping(path = "/stop")
    public ResponseEntity<String> stopQuartzScheduler() {
        LOG.info("Stop Quartz scheduler for current domain");
        Domain domain = domainContextProvider.getCurrentDomain();
        try {
            domibusScheduler.stopQuartzScheduler(domain);
            return ResponseEntity.ok("Quartz scheduler stopped for domain: " + domain.getName() + ". " +
                    "Use /ext/scheduler/status to check the quartz jobs status before calling /ext/scheduler/reinitialize.");
        } catch (DomibusSchedulerException ex) {
            LOG.error("Cannot stop Quartz scheduler for domain [{}]: {}", domain.getName(), ex.getMessage());
            return ResponseEntity.badRequest().body(ex.getMessage());
        }
    }

    @PreAuthorize("hasAnyRole('ROLE_ADMIN','ROLE_AP_ADMIN')")
    @Operation(summary = "Reinitialize Quartz scheduler for a domain", description = "Shuts down the Quartz scheduler for the current domain and initializes it again on this node.",
            security = @SecurityRequirement(name = "DomibusBasicAuth"))
    @ApiResponse(responseCode = "403", description = "Admin role needed")
    @ApiResponse(responseCode = "400", description = "Invalid domain or scheduler busy") // TODO IB
    @PostMapping(path = "/reinitialize")
    public ResponseEntity<String> reinitializeQuartzScheduler() {
        LOG.info("Reinitializing Quartz scheduler for current domain");
        Domain domain = domainContextProvider.getCurrentDomain();
        try {
            domibusScheduler.reinitializeQuartzScheduler(domain);
            return ResponseEntity.ok("Quartz scheduler reinitialized for domain: " + domain.getName());
        } catch (IllegalStateException ex) {
            LOG.error("Cannot reinitialize Quartz scheduler for domain [{}]: {}", domain.getName(), ex.getMessage());
            return ResponseEntity.badRequest().body(ex.getMessage());
        }
    }

    @PreAuthorize("hasAnyRole('ROLE_ADMIN','ROLE_AP_ADMIN')")
    @Operation(summary = "Get Quartz scheduler status for a domain", description = "Returns the Quartz scheduler status and trigger details for the current domain on this node.",
            security = @SecurityRequirement(name = "DomibusBasicAuth"))
    @ApiResponse(responseCode = "403", description = "Admin role needed")
    @ApiResponse(responseCode = "400", description = "Invalid or missing domain name") // TODO IB
    @GetMapping(path = "/status")
    public ResponseEntity<?> getQuartzSchedulerStatus() {
        LOG.info("Getting Quartz scheduler status for current domain");
        Domain domain = domainContextProvider.getCurrentDomain();
        try {
            QuartzInfo quartzInfo = domibusScheduler.getQuartzInfo(domain);
            return ResponseEntity.ok(quartzInfo);
        } catch (DomibusSchedulerException ex) {
            LOG.error("Cannot get Quartz status for for domain [{}]: {}", domain.getName(), ex.getMessage());
            return ResponseEntity.badRequest().body(ex.getMessage());
        }
    }

    // TODO IB 1 implement stop / reinit / status for general as Ionut Perpe said
    // TODO IB 1 try to use a AP_ADMIN user and see it's domain
}
