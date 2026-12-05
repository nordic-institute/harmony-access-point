package eu.domibus.ext.rest;

import eu.domibus.ext.domain.ErrorDTO;
import eu.domibus.ext.domain.SecurityProfileConfigurationDTO;
import eu.domibus.ext.exceptions.SecurityProfileExtException;
import eu.domibus.ext.rest.error.ExtExceptionHelper;
import eu.domibus.ext.rest.validator.ValidString;
import eu.domibus.ext.services.SecurityProfileExtService;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

/**
 * Rest resource for managing the security profiles
 *
 * @author Cosmin Baciu
 * @since 5.2
 */
@Validated
@RestController
@RequestMapping(value = "/ext/security-profiles")
@Tag(name = "security-profiles", description = "Domibus Security Profile service")
@PreAuthorize("hasAnyRole('ROLE_ADMIN','ROLE_AP_ADMIN')")
public class SecurityProfileExtResource {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(SecurityProfileExtResource.class);

    @Autowired
    private SecurityProfileExtService securityProfileExtService;

    @Autowired
    private ExtExceptionHelper extExceptionHelper;

    @ExceptionHandler(SecurityProfileExtException.class)
    protected ResponseEntity<ErrorDTO> handleSecurityProfileExtServiceException(SecurityProfileExtException e) {
        return extExceptionHelper.handleExtException(e);
    }

    @Operation(summary = "Get the security profile configuration",
            description = "Get the security profile configuration based on the security profile code",
            security = @SecurityRequirement(name = "DomibusBasicAuth"))

    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation", content = @Content(schema = @Schema(implementation = SecurityProfileConfigurationDTO.class))),
            @ApiResponse(responseCode = "403", description = "Admin role needed")
    })
    @GetMapping(path = "/{securityProfileCode}")
    public ResponseEntity<SecurityProfileConfigurationDTO> getSecurityProfileConfiguration(@ValidString @PathVariable(name = "securityProfileCode") String securityProfileCode) {
        LOG.info("Getting security profile configuration for security profile code [{}]", securityProfileCode);
        final SecurityProfileConfigurationDTO securityProfileConfiguration = securityProfileExtService.getSecurityProfileConfiguration(securityProfileCode);
        if(securityProfileConfiguration == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(securityProfileConfiguration);
    }

}
