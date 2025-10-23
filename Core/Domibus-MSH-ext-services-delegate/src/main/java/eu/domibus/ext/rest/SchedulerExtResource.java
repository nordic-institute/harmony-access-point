package eu.domibus.ext.rest;

import eu.domibus.api.monitoring.domain.QuartzInfo;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.scheduler.DomibusScheduler;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 *
 * Provides dedicated endpoints to stop and reinitialize Quartz schedulers for a specific domain,
 * which can be used to recover from blocked/error states without restarting the node.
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
    private final DomainService domainService;

    public SchedulerExtResource(DomibusScheduler domibusScheduler, DomainService domainService) {
        this.domibusScheduler = domibusScheduler;
        this.domainService = domainService;
    }

    /**
     * Stop Quartz scheduler for a specific domain (put in standby)
     * Intended to recover from blocked/error states without restarting the node.
     */
    // TODO IB is this role ok?
    @PreAuthorize("hasAnyRole('ROLE_ADMIN')")
    @Operation(summary = "Stop Quartz scheduler for a domain", description = "Stops the Quartz scheduler (standby) only for the specified domain on this node.",
            security = @SecurityRequirement(name = "DomibusBasicAuth"))
    @ApiResponse(responseCode = "403", description = "Admin role needed")
    @ApiResponse(responseCode = "400", description = "Invalid or missing domain name")
    @PostMapping(path = "/stop")
    public ResponseEntity<String> stopQuartzScheduler(@Parameter(description = "The domain name", required = true)
                                                       @RequestParam("domainName") String domainName) {
        LOG.info("External request received on SchedulerExtResource: stop Quartz scheduler for domain [{}]", domainName);
        if (StringUtils.isBlank(domainName)) {
            return ResponseEntity.badRequest().body("Parameter 'domainName' is mandatory"); // TODO IB 1 not sure this is visible to the caller
        }
        Domain domain = domainService.getDomain(domainName);
        if (domain == null) {
            return ResponseEntity.badRequest().body("Unknown domain: " + domainName);
        }
        domibusScheduler.stopQuartzScheduler(domain);
        return ResponseEntity.ok("Quartz scheduler stopped for domain: " + domainName + ". " +
                "Use /ext/scheduler/status?domainName=" + domainName + " to check the quartz jobs state.");
    }

    /**
     * Reinitialize Quartz scheduler for a specific domain (shutdown stopped scheduler and initialize again).
     * Intended to recover from blocked/error states without restarting the node.
     */
    @PreAuthorize("hasAnyRole('ROLE_ADMIN')")
    @Operation(summary = "Reinitialize Quartz scheduler for a domain", description = "Shuts down the Quartz scheduler for the specified domain and initializes it again.",
            security = @SecurityRequirement(name = "DomibusBasicAuth"))
    @ApiResponse(responseCode = "403", description = "Admin role needed")
    @ApiResponse(responseCode = "400", description = "Invalid domain or scheduler busy")
    @PostMapping(path = "/reinitialize")
    public ResponseEntity<String> reinitializeQuartzScheduler(@Parameter(description = "The domain name", required = true)
                                                               @RequestParam("domainName") String domainName) {
        LOG.info("External request received on SchedulerExtResource: reinitializing Quartz scheduler for domain [{}]", domainName);
        if (StringUtils.isBlank(domainName)) {
            return ResponseEntity.badRequest().body("Parameter 'domainName' is mandatory");
        }
        Domain domain = domainService.getDomain(domainName);
        if (domain == null) {
            return ResponseEntity.badRequest().body("Unknown domain: " + domainName);
        }
        try {
            domibusScheduler.reinitializeQuartzScheduler(domain);
            return ResponseEntity.ok("Quartz scheduler reinitialized for domain: " + domainName);
        } catch (IllegalStateException ex) {
            LOG.error("Cannot reinitialize Quartz scheduler for domain [{}]: {}", domainName, ex.getMessage());
            return ResponseEntity.badRequest().body(ex.getMessage());
        }
    }

    /**
     * Returns the Quartz scheduler status for a specific domain on this node.
     */
    @PreAuthorize("hasAnyRole('ROLE_ADMIN')")
    @Operation(summary = "Get Quartz scheduler status for a domain", description = "Returns the Quartz scheduler status and trigger details for the specified domain on this node.",
            security = @SecurityRequirement(name = "DomibusBasicAuth"))
    @ApiResponse(responseCode = "403", description = "Admin role needed")
    @ApiResponse(responseCode = "400", description = "Invalid or missing domain name")
    @GetMapping(path = "/status")
    public ResponseEntity<?> getQuartzSchedulerStatus(@Parameter(description = "The domain name", required = true)
                                             @RequestParam("domainName") String domainName) {
        LOG.info("External request received on SchedulerExtResource: get Quartz scheduler status for domain [{}]", domainName);
        if (StringUtils.isBlank(domainName)) {
            return ResponseEntity.badRequest().body("Parameter 'domainName' is mandatory");
        }
        Domain domain = domainService.getDomain(domainName);
        if (domain == null) {
            return ResponseEntity.badRequest().body("Unknown domain: " + domainName);
        }
        try {
            QuartzInfo quartzInfo = domibusScheduler.getQuartzInfo(domain);
            return ResponseEntity.ok(quartzInfo);
        } catch (Exception ex) {
            LOG.error("Cannot get Quartz status for domain [{}]: {}", domainName, ex.getMessage(), ex);
            return ResponseEntity.badRequest().body(ex.getMessage());
        }
    }
}
