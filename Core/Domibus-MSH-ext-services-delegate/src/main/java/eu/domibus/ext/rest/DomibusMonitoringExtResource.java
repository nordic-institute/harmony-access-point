package eu.domibus.ext.rest;

import eu.domibus.ext.domain.ErrorDTO;
import eu.domibus.ext.domain.monitoring.MonitoringInfoDTO;
import eu.domibus.ext.exceptions.DomibusMonitoringExtException;
import eu.domibus.ext.rest.error.ExtExceptionHelper;
import eu.domibus.ext.services.DomibusMonitoringExtService;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Monitoring Domibus.
 * Checking status of DB, JMS Broker and Quartz Triggers)
 *
 * @author Soumya Chandran
 * @since 4.2
 */
@RestController
@RequestMapping(value = "/ext/monitoring/application")
@Tag(name = "status", description = "Domibus monitoring service API")
public class DomibusMonitoringExtResource {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(DomibusMonitoringExtResource.class);

    private final DomibusMonitoringExtService domibusMonitoringExtService;

    private final ExtExceptionHelper extExceptionHelper;

    public DomibusMonitoringExtResource(DomibusMonitoringExtService domibusMonitoringExtService, ExtExceptionHelper extExceptionHelper) {
        this.domibusMonitoringExtService = domibusMonitoringExtService;
        this.extExceptionHelper = extExceptionHelper;
    }


    @ExceptionHandler(DomibusMonitoringExtException.class)
    public ResponseEntity<ErrorDTO> handleDomibusMonitoringExtException(DomibusMonitoringExtException e) {
        return extExceptionHelper.handleExtException(e);
    }

    /**
     * Get Monitoring Details by checking the DB, JMS Broker and Quartz based on the filters
     *
     * @param filters The filters for which monitoring status are retrieved
     * @return MonitoringInfoDTO with the status of monitoring services specific to the filter
     */
    @PreAuthorize("hasAnyRole('ROLE_ADMIN','ROLE_AP_ADMIN')")
    @Operation(summary = "Check Domibus is Alive ", description = "Shows the accessibility and status of Domibus Database, JMS broker and Quartz",
            security = @SecurityRequirement(name ="DomibusBasicAuth"))
    @GetMapping(path = "status")
    public MonitoringInfoDTO getMonitoringDetails(@RequestParam(value = "filter", defaultValue = "all") List<String> filters) {
        LOG.debug("Getting Domibus status for the filters [{}]", filters);
        try {
            return domibusMonitoringExtService.getMonitoringDetails(filters);
        } catch (DomibusMonitoringExtException e) {
            // Will be handled by the @ExceptionHandler
            throw e;
        } catch (RuntimeException e) {
            // Wrap any unexpected runtime exceptions so they are handled consistently by the @ExceptionHandler
            throw new DomibusMonitoringExtException(e);
        }
    }
}




