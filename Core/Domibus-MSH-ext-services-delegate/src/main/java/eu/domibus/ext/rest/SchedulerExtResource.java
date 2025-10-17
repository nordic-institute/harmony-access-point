package eu.domibus.ext.rest;

import eu.domibus.api.scheduler.DomibusScheduler;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 *
 * Provides a dedicated endpoint to reinitialize all Quartz schedulers, which can
 * be used to recover from blocked/error states without restarting the node.
 *
 /**
 * @author Breaz Ionut
 * @since 5.2
 */
// TODO IB is this restarting the scheduler for all managed servers?
@RestController
@RequestMapping(value = "/ext/scheduler")
@Tag(name = "scheduler", description = "Domibus scheduler service API")
public class SchedulerExtResource {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(SchedulerExtResource.class);

    private final DomibusScheduler domibusScheduler;

    public SchedulerExtResource(DomibusScheduler domibusScheduler) {
        this.domibusScheduler = domibusScheduler;
    }

    /**
     * Reinitialize Quartz schedulers (shutdown and start again).
     * Intended to recover from blocked/error states without restarting the node.
     */
    @PreAuthorize("hasAnyRole('ROLE_ADMIN')")
    @Operation(summary = "Reinitialize Quartz schedulers", description = "Shuts down existing Quartz schedulers and initializes them again",
            security = @SecurityRequirement(name = "DomibusBasicAuth"))
    @ApiResponse(responseCode = "403", description = "Admin role needed")
    @PostMapping(path = "reinitialize")
    public ResponseEntity<String> reinitializeQuartzSchedulers() {
        LOG.info("External request received on SchedulerExtResource: reinitializing Quartz schedulers");
        domibusScheduler.reinitializeQuartzSchedulers();
        return ResponseEntity.ok("Quartz schedulers reinitialized");
    }
}
