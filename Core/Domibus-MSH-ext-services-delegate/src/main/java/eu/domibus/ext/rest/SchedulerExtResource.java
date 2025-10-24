package eu.domibus.ext.rest;

import eu.domibus.api.monitoring.domain.QuartzInfo;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.scheduler.DomibusScheduler;
import eu.domibus.ext.domain.ErrorDTO;
import eu.domibus.ext.exceptions.DomibusServiceExtException;
import eu.domibus.ext.exceptions.SchedulerExtException;
import eu.domibus.ext.rest.error.ExtExceptionHelper;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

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
    private final ExtExceptionHelper extExceptionHelper;

    public SchedulerExtResource(DomibusScheduler domibusScheduler, DomainContextProvider domainContextProvider, ExtExceptionHelper extExceptionHelper) {
        this.domibusScheduler = domibusScheduler;
        this.domainContextProvider = domainContextProvider;
        this.extExceptionHelper = extExceptionHelper;
    }

    // TODO IB 2 test with ROLE_AP_ADMIN
    @PreAuthorize("hasAnyRole('ROLE_ADMIN','ROLE_AP_ADMIN')")
    @Operation(summary = "Stop Quartz scheduler for a domain", description = "Stops the Quartz scheduler (standby) for the current domain on this node.",
            security = @SecurityRequirement(name = "DomibusBasicAuth"))
    @ApiResponse(responseCode = "403", description = "Admin role needed")
    @PostMapping(path = "/stop")
    public ResponseEntity<String> stopQuartzScheduler() {
        LOG.info("Stop Quartz scheduler for current domain");
        Domain domain = domainContextProvider.getCurrentDomain();
        try {
            domibusScheduler.stopQuartzScheduler(domain);
            return ResponseEntity.ok("Quartz scheduler stopped for domain: " + domain.getName() + ". " +
                    "Use /ext/scheduler/status to check the quartz jobs status before calling /ext/scheduler/reinitialize.");
        } catch (Exception ex) {
            throw new SchedulerExtException(ex);
        }
    }

    @PreAuthorize("hasAnyRole('ROLE_ADMIN','ROLE_AP_ADMIN')")
    @Operation(summary = "Reinitialize Quartz scheduler for a domain", description = "Shuts down the Quartz scheduler for the current domain and initializes it again on this node.",
            security = @SecurityRequirement(name = "DomibusBasicAuth"))
    @ApiResponse(responseCode = "403", description = "Admin role needed")
    @PostMapping(path = "/reinitialize")
    public ResponseEntity<String> reinitializeQuartzScheduler() {
        LOG.info("Reinitializing Quartz scheduler for current domain");
        Domain domain = domainContextProvider.getCurrentDomain();
        try {
            domibusScheduler.reinitializeQuartzScheduler(domain);
            return ResponseEntity.ok("Quartz scheduler reinitialized for domain: " + domain.getName());
        } catch (Exception ex) {
            throw new SchedulerExtException(ex);
        }
    }

    @PreAuthorize("hasAnyRole('ROLE_ADMIN','ROLE_AP_ADMIN')")
    @Operation(summary = "Get Quartz scheduler status for a domain", description = "Returns the Quartz scheduler status and trigger details for the current domain on this node.",
            security = @SecurityRequirement(name = "DomibusBasicAuth"))
    @ApiResponse(responseCode = "403", description = "Admin role needed")
    @GetMapping(path = "/status")
    public ResponseEntity<?> getQuartzSchedulerStatus() {
        LOG.info("Getting Quartz scheduler status for current domain");
        Domain domain = domainContextProvider.getCurrentDomain();
        try {
            QuartzInfo quartzInfo = domibusScheduler.getQuartzInfo(domain);
            return ResponseEntity.ok(quartzInfo);
        } catch (Exception ex) {
            throw new SchedulerExtException(ex);
        }
    }

    @ExceptionHandler(DomibusServiceExtException.class)
    public ResponseEntity<ErrorDTO> handleUserMessageExtException(DomibusServiceExtException e) {
        LOG.error(e.getMessage(), e);
        return extExceptionHelper.handleExtException(e);
    }

    // TODO IB implement stop / reinit / status for general as Ionut Perpe said
    // TODO IB 2 try to use a AP_ADMIN user and see it's domain
}
