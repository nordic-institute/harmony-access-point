package eu.domibus.ext.rest;

import eu.domibus.ext.domain.CacheEntryDTO;
import eu.domibus.ext.domain.ErrorDTO;
import eu.domibus.ext.exceptions.CacheExtServiceException;
import eu.domibus.ext.rest.error.ExtExceptionHelper;
import eu.domibus.ext.rest.validator.ValidString;
import eu.domibus.ext.services.CacheExtService;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.apache.commons.collections4.MapUtils;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * External API for clearing caches
 *
 * @author Soumya Chandran
 * @since 5.0
 */
@RestController
@RequestMapping(value = "/ext/local-caches")
@Tag(name = "cache", description = "Domibus Cache management services API")
@PreAuthorize("@authUtils.isAPAdmin()")
public class CacheExtResource {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(CacheExtResource.class);

    private final CacheExtService cacheExtService;

    private final ExtExceptionHelper extExceptionHelper;

    public CacheExtResource(CacheExtService cacheExtService, ExtExceptionHelper extExceptionHelper) {
        this.cacheExtService = cacheExtService;
        this.extExceptionHelper = extExceptionHelper;
    }

    @ExceptionHandler(CacheExtServiceException.class)
    protected ResponseEntity<ErrorDTO> handleCacheExtServiceException(CacheExtServiceException e) {
        return extExceptionHelper.handleExtException(e);
    }

    @Operation(summary = "Evict all Caches",
            description = "Clear all caches from the cacheManager",
            security = @SecurityRequirement(name = "DomibusBasicAuth"))
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation", content = @Content),
            @ApiResponse(responseCode = "403", description = "Admin role needed")
    })
    @DeleteMapping
    public void evictCaches() {
        LOG.info("External API call to Clear all caches..");
        cacheExtService.evictCaches();
    }

    @Operation(summary = "Evict all entries for a caches",
            description = "Clear all caches from the cacheManager",
            security = @SecurityRequirement(name = "DomibusBasicAuth"))
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation", content = @Content),
            @ApiResponse(responseCode = "403", description = "Admin role needed")
    })
    @DeleteMapping(path = "/{cacheName}")
    public void evictEntriesForCache(@ValidString @PathVariable(name = "cacheName") String cacheName) {
        LOG.info("External API call to clear all entries for cache [{}]", cacheName);
        cacheExtService.evictCache(cacheName);
    }

    @Operation(summary = "Evict Second Level Caches",
            description = "Clear second level caches including query caches",
            security = @SecurityRequirement(name = "DomibusBasicAuth"))
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation", content = @Content),
            @ApiResponse(responseCode = "403", description = "Admin role needed")
    })
    @DeleteMapping(path = "/2LCaches")
    public void evictTechnicalCaches() {
        LOG.info("External API call to Clear Second Level Caches and Query Caches..");
        cacheExtService.evict2LCaches();
    }

    @Operation(summary = "Get all cache names",
            description = "Get all cache names",
            security = @SecurityRequirement(name = "DomibusBasicAuth"))
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation", content = @Content(schema = @Schema(implementation = List.class))),
            @ApiResponse(responseCode = "403", description = "Admin role needed")
    })
    @GetMapping(path = "/names")
    public List<String> getCacheNames() {
        LOG.info("Getting all cache names");
        return cacheExtService.getCacheNames();
    }

    @Operation(summary = "Get an entry from the cache",
            description = "Get an entry from the cache",
            security = @SecurityRequirement(name = "DomibusBasicAuth"))
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation", content = @Content(schema = @Schema(implementation = Object.class))),
            @ApiResponse(responseCode = "403", description = "Admin role needed")
    })
    @GetMapping(path = "/{cacheName}/{entryKey}")
    public Object getCacheEntry(@ValidString @PathVariable(name = "cacheName") String cacheName,
                                @ValidString @PathVariable(name = "entryKey") String entryKey) {
        LOG.info("Getting entry key [{}] from cache [{}]", entryKey, cacheName);
        return cacheExtService.getEntryFromCache(cacheName, entryKey);
    }

    @Operation(summary = "Add an entry in the cache",
            description = "Add an entry in the cache",
            security = @SecurityRequirement(name = "DomibusBasicAuth"))
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation", content = @Content),
            @ApiResponse(responseCode = "403", description = "Admin role needed")
    })
    @PostMapping(path = "/{cacheName}")
    public void addCacheEntry(@ValidString @PathVariable(name = "cacheName") String cacheName,
                              @RequestBody CacheEntryDTO cacheEntry) {
        LOG.info("Creating entry in cache [{}]: [{}]", cacheName, cacheEntry);
        cacheExtService.addEntryInCache(cacheName, cacheEntry.getKey(), cacheEntry.getValue());
    }

    @Operation(summary = "Delete an entry from the cache",
            description = "Delete an entry from the cache",
            security = @SecurityRequirement(name = "DomibusBasicAuth"))

    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation", content = @Content),
            @ApiResponse(responseCode = "403", description = "Admin role needed")
    })
    @DeleteMapping(path = "/{cacheName}/{entryKey}")
    public void deleteCacheEntry(@ValidString @PathVariable(name = "cacheName") String cacheName,
                                 @ValidString @PathVariable(name = "entryKey") String entryKey) {
        LOG.info("Deleting entry key [{}] from cache [{}]", entryKey, cacheName);
        cacheExtService.evict(cacheName, entryKey);
    }

    @Operation(summary = "Get all entries from a cache",
            description = "Get all entries from a cache",
            security = @SecurityRequirement(name = "DomibusBasicAuth"))
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation", content = @Content(schema = @Schema(implementation = CacheEntryDTO.class))),
            @ApiResponse(responseCode = "403", description = "Admin role needed")
    })
    @GetMapping(path = "/caches/{cacheName}")
    public List<CacheEntryDTO> getCacheEntries( @ValidString @PathVariable(name = "cacheName") String cacheName) {
        LOG.info("Getting all entries from cache [{}]", cacheName);
        final Map<String, Object> entriesFromCache = cacheExtService.getEntriesFromCache(cacheName);
        if (MapUtils.isEmpty(entriesFromCache)) {
            return new ArrayList<>();
        }
        List<CacheEntryDTO> result = new ArrayList<>();
        entriesFromCache.entrySet().stream().forEach(entry -> result.add(new CacheEntryDTO(entry.getKey(), entry.getValue() != null ? entry.getValue().toString() : null)));
        return result;
    }
}
