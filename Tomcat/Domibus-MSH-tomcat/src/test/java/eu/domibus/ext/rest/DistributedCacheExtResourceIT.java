package eu.domibus.ext.rest;

import com.fasterxml.jackson.core.type.TypeReference;
import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.ext.domain.CacheEntryDTO;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The complete rest endpoint integration tests
 */
@Disabled //TODO: will be fixed by EDELIVERY-13057
@Transactional
@TestPropertySource(properties = {"domibus.deployment.clustered=true"})
public class DistributedCacheExtResourceIT extends AbstractTomcatTestIT {

    private final static DomibusLogger LOG = DomibusLoggerFactory.getLogger(DistributedCacheExtResourceIT.class);

    // The endpoints to test
    public static final String TEST_ENDPOINT_RESOURCE = "/ext/distributed-cache";
    public static final String TEST_ENDPOINT_CACHES = TEST_ENDPOINT_RESOURCE + "/caches";
    public static final String TEST_ENDPOINT_NAMES = TEST_ENDPOINT_CACHES + "/names";
    public static final String TEST_ENDPOINT_ENTRIES = TEST_ENDPOINT_RESOURCE + "/caches/{cacheName}";
    public static final String TEST_ENDPOINT_ENTRIES_EVICT = TEST_ENDPOINT_ENTRIES + "/{entryKey}";
    public static final String DOMIBUS_PROPERTY_METADATA = "domibusPropertyMetadata";
    public static final String DOMIBUS_DEPLOYMENT_CLUSTERED = "domibus.deployment.clustered";
    private MockMvc mockMvc;

    @Autowired
    private WebApplicationContext webAppContext;

    @BeforeEach
    public void setUp() throws Exception {
        mockMvc = MockMvcBuilders.webAppContextSetup(webAppContext)
                .build();

        createCacheWithName(DOMIBUS_PROPERTY_METADATA);
    }

    @Disabled
    @Test
    public void testGetCachesName() throws Exception {
        // when
        MvcResult result = mockMvc.perform(get(TEST_ENDPOINT_NAMES)
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .with(csrf()))
                .andExpect(status().is2xxSuccessful())
                .andReturn();
        // then
        String content = result.getResponse().getContentAsString();
        List<String> cachesName = objectMapper.readValue(content, new TypeReference<List<String>>() {
        });

        assertEquals(2, cachesName.size());
    }

    @Test
    public void testGetEntries() throws Exception {
        createCacheWithName(DOMIBUS_PROPERTY_METADATA);

        // when
        MvcResult result = mockMvc.perform(get(TEST_ENDPOINT_ENTRIES, DOMIBUS_PROPERTY_METADATA)
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .with(csrf()))
                .andExpect(status().is2xxSuccessful())
                .andReturn();
        // then
        String content = result.getResponse().getContentAsString();
        List<CacheEntryDTO> entries = objectMapper.readValue(content, new TypeReference<List<CacheEntryDTO>>() {});

        assertNotNull(entries);
    }

    @Test
    public void createCache() throws Exception {
        createCacheWithName("newCache");
    }

    private void createCacheWithName(String cacheName) throws Exception {
        DistributedCacheCreateRequestDto distributedCacheCreateRequestDto = new DistributedCacheCreateRequestDto();
        distributedCacheCreateRequestDto.setCacheName(cacheName);
        distributedCacheCreateRequestDto.setCacheSize(1);
        distributedCacheCreateRequestDto.setTimeToLiveSeconds(1);
        distributedCacheCreateRequestDto.setMaxIdleSeconds(1);
        distributedCacheCreateRequestDto.setNearCacheSize(1);
        distributedCacheCreateRequestDto.setNearCacheTimeToLiveSeconds(1);
        distributedCacheCreateRequestDto.setNearCacheMaxIdleSeconds(1);

        // when
        mockMvc.perform(post(TEST_ENDPOINT_CACHES)
                        .content(asJsonString(distributedCacheCreateRequestDto))
                        .contentType(MediaType.APPLICATION_JSON)
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .with(csrf()))
                .andExpect(status().is2xxSuccessful())
                .andReturn();
    }

    @Test
    public void testEvictEntry() throws Exception {
        createCacheWithName(DOMIBUS_PROPERTY_METADATA);

        // when
        mockMvc.perform(delete(TEST_ENDPOINT_ENTRIES_EVICT, DOMIBUS_PROPERTY_METADATA, DOMIBUS_DEPLOYMENT_CLUSTERED)
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .with(csrf()))
                .andExpect(status().is2xxSuccessful())
                .andReturn();
    }

    @Test
    public void testEvictEntry_error_cacheNotFound() throws Exception {
        // when
        mockMvc.perform(delete(TEST_ENDPOINT_ENTRIES_EVICT, "cacheNotFound", DOMIBUS_DEPLOYMENT_CLUSTERED)
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .with(csrf()))
                .andExpect(status().is4xxClientError())
                .andReturn();
    }

    @Test
    public void testEvictEntry_error_entryNotFound() throws Exception {
        createCacheWithName(DOMIBUS_PROPERTY_METADATA);

        // when
        mockMvc.perform(delete(TEST_ENDPOINT_ENTRIES_EVICT, DOMIBUS_PROPERTY_METADATA, "entryNotFound")
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .with(csrf()))
                .andExpect(status().is2xxSuccessful())
                .andReturn();
    }

    @Test
    public void addEntry() throws Exception {
        CacheEntryDTO cacheEntryDTO = new CacheEntryDTO();
        cacheEntryDTO.setKey("newKey");
        cacheEntryDTO.setValue("newValue");
        // when
        mockMvc.perform(post(TEST_ENDPOINT_ENTRIES, DOMIBUS_PROPERTY_METADATA)
                        .content(asJsonString(cacheEntryDTO))
                        .contentType(MediaType.APPLICATION_JSON)
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .with(csrf()))
                .andExpect(status().is2xxSuccessful())
                .andReturn();
    }

    @Test
    public void testDeleteDistributedCacheEntry() throws Exception {
        createCacheWithName(DOMIBUS_PROPERTY_METADATA);
        // when
        mockMvc.perform(delete(TEST_ENDPOINT_ENTRIES_EVICT, DOMIBUS_PROPERTY_METADATA, "newKey")
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .with(csrf()))
                .andExpect(status().is2xxSuccessful())
                .andReturn();
    }

    @Test
    public void testGetDistributedCacheEntry() throws Exception {
        createCacheWithName(DOMIBUS_PROPERTY_METADATA);
        // when
        mockMvc.perform(get(TEST_ENDPOINT_ENTRIES_EVICT, DOMIBUS_PROPERTY_METADATA, "default:domibus.attachment.storage.location")
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .with(csrf()))
                .andExpect(status().is2xxSuccessful())
                .andReturn();
    }
}
