package eu.domibus.ext.rest;

import eu.domibus.api.routing.BackendFilter;
import eu.domibus.api.routing.RoutingCriteria;
import eu.domibus.core.exception.ConfigurationException;
import eu.domibus.core.plugin.BackendConnectorProvider;
import eu.domibus.core.plugin.routing.RoutingService;
import eu.domibus.core.plugin.routing.dao.BackendFilterDao;
import eu.domibus.web.rest.BaseResourceIT;
import eu.domibus.web.rest.MessageFilterResource;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * @author François Gautier
 * @since 5.1
 */
public class MessageFilterResourceIT extends BaseResourceIT {

    public static final String TEST_ENDPOINT_RESOURCE = "/rest/internal/admin/messagefilters";

    @Autowired
    private BackendConnectorProvider backendConnectorProvider;

    @Autowired
    RoutingService routingService;

    @BeforeEach
    public void setUpEnv() {
        this.setUp();
    }

    @Override
    protected void setUp() {
        super.setUp();

        Mockito.when(backendConnectorProvider.getBackendConnector(Mockito.any(String.class)))
                .thenReturn(backendConnectorMock);
    }

    @Test
    public void getMessageFilter() throws Exception {
        mockMvc.perform(get(TEST_ENDPOINT_RESOURCE)
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                )
                .andExpect(status().is2xxSuccessful())
                .andExpect((jsonPath("$.messageFilterEntries", Matchers.hasSize(1))));
    }

    @Test
    public void addAndRemoveMessageFilters() {
        addMessageFilter();

        updateMessageFilter();

        deleteMessageFilter();
    }

    public void addMessageFilter() {
        List<BackendFilter> backendFilters = routingService.getBackendFiltersWithCache();
        assertEquals(1, backendFilters.size());

        BackendFilter backendFilter = new BackendFilter();
        backendFilter.setActive(true);
        backendFilter.setBackendName("backend2");
        backendFilter.setIndex(1);

        backendFilters.add(backendFilter);
        routingService.updateBackendFilters(backendFilters);

        List<BackendFilter> backendFiltersAfterUpdate = routingService.getBackendFiltersWithCache();
        assertEquals(2, backendFiltersAfterUpdate.size());
    }


    public void updateMessageFilter() {
        List<BackendFilter> backendFilters = routingService.getBackendFiltersWithCache();
        assertEquals(2, backendFilters.size());

        BackendFilter backendFilter = backendFilters.get(1);
        RoutingCriteria routingCriteria = new RoutingCriteria();
        routingCriteria.setName("From");
        routingCriteria.setExpression("a:b");
        backendFilter.setRoutingCriterias(List.of(routingCriteria));
        routingService.updateBackendFilters(backendFilters);

        List<BackendFilter> backendFiltersAfterUpdate = routingService.getBackendFiltersWithCache();
        assertEquals(2, backendFiltersAfterUpdate.size());
        assertEquals(1, backendFiltersAfterUpdate.get(1).getRoutingCriterias().size());
    }

    public void deleteMessageFilter() {
        List<BackendFilter> backendFilters = routingService.getBackendFiltersWithCache();
        assertEquals(2, backendFilters.size());

        backendFilters.remove(1);
        routingService.updateBackendFilters(backendFilters);

        List<BackendFilter> backendFiltersAfterDelete = routingService.getBackendFiltersWithCache();
        assertEquals(1, backendFiltersAfterDelete.size());

        try {
            backendFilters.remove(0);
            routingService.updateBackendFilters(backendFilters);
        } catch (ConfigurationException e) {
            assertTrue(e.getMessage().contains("Each installed plugin must have at least one filter and the following do not: backendConnectorMock"));
        }
    }
}
