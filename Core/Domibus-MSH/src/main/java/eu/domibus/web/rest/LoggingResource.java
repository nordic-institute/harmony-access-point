package eu.domibus.web.rest;

import eu.domibus.core.converter.DomibusCoreMapper;
import eu.domibus.core.logging.LoggingEntry;
import eu.domibus.core.logging.LoggingException;
import eu.domibus.core.logging.LoggingService;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.web.rest.error.ErrorHandlerService;
import eu.domibus.web.rest.ro.ErrorRO;
import eu.domibus.web.rest.ro.LoggingFilterRequestRO;
import eu.domibus.web.rest.ro.LoggingLevelRO;
import eu.domibus.web.rest.ro.LoggingLevelResultRO;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import jakarta.validation.Valid;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;

import static org.springframework.util.CollectionUtils.contains;

/**
 * REST resource for setting or retrieving logging levels at runtime
 *
 * @author Catalin Enache
 * since 4.1
 */
@RestController
@RequestMapping(value = "/rest/internal/admin/logging")
@Validated
public class LoggingResource {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(LoggingResource.class);

    private final DomibusCoreMapper coreMapper;

    private LoggingService loggingService;

    protected final ErrorHandlerService errorHandlerService;

    public LoggingResource(DomibusCoreMapper coreMapper,
                           LoggingService loggingService,
                           ErrorHandlerService errorHandlerService) {
        this.coreMapper = coreMapper;
        this.loggingService = loggingService;
        this.errorHandlerService = errorHandlerService;
    }

    @ExceptionHandler({LoggingException.class})
    public ResponseEntity<ErrorRO> handleLoggingException(LoggingException ex) {
        LOG.error(ex.getMessage(), ex);
        return errorHandlerService.createResponse(ex, HttpStatus.BAD_REQUEST);
    }

    /**
     * It will change the logging level for given name and sets to level desired
     *
     * @param request it contains logger name and level
     * @return response of the operation
     */
    @PostMapping(value = "/loglevel")
    @PreAuthorize("@authUtils.isAPAdmin()")
    public ResponseEntity<String> setLogLevel(@RequestBody @Valid LoggingLevelRO request) {
        final String name = request.getName();
        final String level = request.getLevel();

        if (!loggingService.exists(name)) {
            LOG.error("[{}] is not a known logger", name);
            return ResponseEntity.badRequest().body("[" + request.getName() + "] is not a known logger ");
        }
        if (!contains(Arrays.stream(LoggingLevelResultRO.levels).iterator(), request.getLevel())) {
            LOG.error("Could not set log level [{}]", request.getLevel());
            return ResponseEntity.badRequest().body("Could not set log level [" + request.getLevel() + "]");
        }
        //set log level on current server
        loggingService.setLoggingLevel(name, level);

        //signals to other servers in a cluster environment
        loggingService.signalSetLoggingLevel(name, level);

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .body("Success while setting log level " + level + " for " + name);

    }

    @GetMapping(value = "/loglevel")
    @PreAuthorize("@authUtils.isAPAdmin()")
    public ResponseEntity<LoggingLevelResultRO> getLogLevel(@Valid LoggingFilterRequestRO request) {
        final LoggingLevelResultRO resultRO = new LoggingLevelResultRO();
        List<LoggingEntry> loggingLevel = loggingService.getLoggingLevel(request.getLoggerName(), request.isShowClasses());
        List<LoggingLevelRO> loggingEntries = coreMapper.loggingEntryListToLoggingLevelROList(loggingLevel);

        int count = loggingEntries.size();
        int fromIndex = request.getPageSize() * request.getPage();
        int toIndex = fromIndex + request.getPageSize();
        if (toIndex > count) {
            toIndex = count;
        }
        resultRO.setCount(count);
        resultRO.setLoggingEntries(new ArrayList<>(loggingEntries.subList(fromIndex, toIndex)));

        //add the filter
        HashMap<String, Object> filter = new HashMap<>();
        filter.put("loggerName", request.getLoggerName());
        filter.put("showClasses", request.isShowClasses());
        resultRO.setFilter(filter);

        resultRO.setPage(request.getPage());
        resultRO.setPageSize(request.getPageSize());

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .body(resultRO);

    }

    /**
     * Reset the logging configuration to default
     *
     * @return string for success or error
     */
    @PostMapping(value = "/reset")
    @PreAuthorize("@authUtils.isAPAdmin()")
    public ResponseEntity<String> resetLogging() {

        //reset log level on current server
        loggingService.resetLogging();

        // signals to other servers in a cluster environment
        loggingService.signalResetLogging();

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .body("Logging configuration was successfully reset.");
    }

    protected void setLoggingService(LoggingService loggingService) {
        this.loggingService = loggingService;
    }

}
