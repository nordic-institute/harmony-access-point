package eu.domibus.web.rest;

import eu.domibus.api.cache.CacheEntryValueSanitizer;
import eu.domibus.api.cache.DomibusLocalCacheService;
import eu.domibus.ext.domain.CacheEntryDTO;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * @author G. Maier
 * @since 5.2
 */

@RestController
@RequestMapping(value = "/rest/internal/admin/caches")
@PreAuthorize("@authUtils.isAPAdmin()")
@Validated
public class CacheResource {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(CacheResource.class);

    private final DomibusLocalCacheService cacheService;

    private final CacheEntryValueSanitizer cacheEntryValueSanitizer;


    public CacheResource(DomibusLocalCacheService cacheService, CacheEntryValueSanitizer cacheEntryValueSanitizer) {
        this.cacheService = cacheService;
        this.cacheEntryValueSanitizer = cacheEntryValueSanitizer;
    }

    @Operation(summary = "Get all cache names",
            description = "Get all cache names",
            security = @SecurityRequirement(name = "DomibusBasicAuth"))

    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation", content = @Content),
            @ApiResponse(responseCode = "403", description = "Admin role needed")
    })
    @GetMapping(path = "/caches/names")
    public List<String> getCacheNames() {
        LOG.info("Getting all cache names");
        return cacheService.getCacheNames();
    }

    @Operation(summary = "Delete an entry from the cache",
            description = "Delete an entry from the cache",
            security = @SecurityRequirement(name = "DomibusBasicAuth"))

    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation", content = @Content),
            @ApiResponse(responseCode = "403", description = "Admin role needed")
    })
    @DeleteMapping(path = "/caches/{cacheName}/{entryKey}")
    public void deleteCacheEntry(@PathVariable(name = "cacheName") String cacheName,
                                 @PathVariable(name = "entryKey") String entryKey) {
        LOG.info("Deleting entry key [{}] from cache [{}]", entryKey, cacheName);
        cacheService.evictEntryFromCache(cacheName, entryKey);
    }

    @Operation(summary = "Get all entries from a cache",
            description = "Get all entries from a cache",
            security = @SecurityRequirement(name = "DomibusBasicAuth"))

    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation", content = @Content),
            @ApiResponse(responseCode = "403", description = "Admin role needed")
    })
    @GetMapping(path = "/caches/{cacheName}")
    public List<CacheEntryDTO> getCacheEntries(@PathVariable(name = "cacheName") String cacheName) {
        LOG.info("Getting all entries from cache [{}]", cacheName);
        Map<String, Object> cacheEntries = cacheService.getEntriesFromCache(cacheName);
        if (cacheEntries == null) {
            return Collections.emptyList();
        }
        return cacheEntries.entrySet().stream()
                .map(o ->
                        {
                            final Object sanitizedValue = cacheEntryValueSanitizer.sanitizeValue(o.getKey(), o.getValue());
                            String value = sanitizedValue != null ? String.valueOf(sanitizedValue) : null;
                            return new CacheEntryDTO(o.getKey(), value);
                        }
                )
                .collect(Collectors.toList());
    }

    @Operation(summary = "Evict all entries for a cache",
            description = "Clear all entries for cache",
            security = @SecurityRequirement(name = "DomibusBasicAuth"))
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation", content = @Content),
            @ApiResponse(responseCode = "403", description = "Admin role needed")
    })
    @DeleteMapping(path = "/{cacheName}")
    public void evictEntriesForCache(@PathVariable(name = "cacheName") String cacheName) {
        LOG.info("API call to clear all entries for cache [{}]", cacheName);
        cacheService.clearCache(cacheName);
    }

    @Operation(summary = "Evict all Caches",
            description = "Clear all caches from the cacheManager (Admin rights needed)",
            security = @SecurityRequirement(name = "DomibusBasicAuth"))
    @ApiResponse(responseCode = "403", description = "Admin role needed")
    @DeleteMapping
    public void evictCaches() {
        LOG.info("API call to Clear all caches..");
        cacheService.clearAllCaches(true);
    }

    @Operation(summary = "Evict Second Level Caches",
            description = "[ADMIN] Clear second level caches including query caches (Admin rights needed)",
            security = @SecurityRequirement(name = "DomibusBasicAuth"))
    @ApiResponse(responseCode = "403", description = "Admin role needed")
    @DeleteMapping(path = "/2LCache")
    public void evictTechnicalCaches() {
        LOG.info("API call to Clear Second Level Caches and Query Caches..");
        cacheService.clear2LCCaches(true);
    }
}
