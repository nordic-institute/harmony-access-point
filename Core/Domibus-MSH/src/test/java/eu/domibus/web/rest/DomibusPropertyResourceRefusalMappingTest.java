package eu.domibus.web.rest;

import eu.domibus.api.multitenancy.DomainTaskException;
import eu.domibus.api.property.DomibusPropertyException;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.property.HarmonyPropertyChangeException;
import eu.domibus.api.property.HarmonyPropertyChangeException.Outcome;
import eu.domibus.core.property.DomibusPropertyMetadataMapper;
import eu.domibus.core.property.DomibusPropertyResourceHelper;
import eu.domibus.core.property.GlobalPropertyMetadataManager;
import eu.domibus.core.util.SecurityUtilImpl;
import eu.domibus.web.rest.error.ErrorHandlerService;
import eu.domibus.web.rest.error.GlobalExceptionHandlerAdvice;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.concurrent.ExecutionException;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_EXCEPTIONS_REST_ENABLE;
import static eu.domibus.web.rest.error.ErrorMessages.DEFAULT_MESSAGE_FOR_GENERIC_ERRORS;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DomibusPropertyResourceRefusalMappingTest {

    private static final String PLUGIN_ENABLED = "wsplugin.domain.enabled";

    private static final String PLUGIN_FAILURE =
            "Cannot disable the plugin [backendWSPlugin] on domain [default] because there won't remain any enabled plugins.";

    private final DomibusPropertyResourceHelper domibusPropertyResourceHelper = mock(DomibusPropertyResourceHelper.class);

    private final DomibusPropertyProvider domibusPropertyProvider = mock(DomibusPropertyProvider.class);

    private final MockMvc mockMvc = mockMvc();

    @Test
    void aRejectedChangeAnswersBadRequestWithItsOutcome() throws Exception {
        whenRestErrorDetailsAre(true);
        doThrow(rejectedChange()).when(domibusPropertyResourceHelper).setPropertyValue(PLUGIN_ENABLED, true, "false");

        setProperty("true")
                .andExpect(status().isBadRequest())
                .andExpect(header().string(HttpHeaders.CONNECTION, "close"))
                .andExpect(jsonPath("$.message").value(PLUGIN_FAILURE + " (previous value restored)"));
    }

    @Test
    void aRejectedGlobalChangeKeepsItsOutcomeThroughTheTaskEnvelope() throws Exception {
        whenRestErrorDetailsAre(true);
        doThrow(insideTheTaskEnvelope(rejectedChange())).when(domibusPropertyResourceHelper)
                .setPropertyValue(PLUGIN_ENABLED, false, "false");

        setProperty("false")
                .andExpect(status().isBadRequest())
                .andExpect(header().string(HttpHeaders.CONNECTION, "close"))
                .andExpect(jsonPath("$.message").value(PLUGIN_FAILURE + " (previous value restored)"));
    }

    @Test
    void aRejectedGlobalResetKeepsItsOutcomeThroughTheTaskEnvelope() throws Exception {
        whenRestErrorDetailsAre(true);
        doThrow(insideTheTaskEnvelope(rejectedChange())).when(domibusPropertyResourceHelper)
                .resetPropertyValue(PLUGIN_ENABLED, false);

        mockMvc.perform(delete("/rest/internal/admin/configuration/properties/" + PLUGIN_ENABLED)
                        .param("isDomain", "false"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(PLUGIN_FAILURE + " (previous value restored)"));
    }

    /** With error details disabled the native generic message masks the whole text, outcome included. */
    @Test
    void aRejectedChangeIsMaskedWhenErrorDetailsAreDisabled() throws Exception {
        whenRestErrorDetailsAre(false);
        doThrow(insideTheTaskEnvelope(rejectedChange())).when(domibusPropertyResourceHelper)
                .setPropertyValue(PLUGIN_ENABLED, false, "false");

        setProperty("false")
                .andExpect(status().isBadRequest())
                .andExpect(header().string(HttpHeaders.CONNECTION, "close"))
                .andExpect(jsonPath("$.message").value(DEFAULT_MESSAGE_FOR_GENERIC_ERRORS));
    }

    @Test
    void anyOtherPropertyFailureKeepsTheRootCauseMessage() throws Exception {
        whenRestErrorDetailsAre(true);
        doThrow(listenerWrapper()).when(domibusPropertyResourceHelper).setPropertyValue(PLUGIN_ENABLED, true, "false");

        setProperty("true")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(PLUGIN_FAILURE));
    }

    private static DomibusPropertyException listenerWrapper() {
        return new DomibusPropertyException("Exception executing listener eu.domibus.core.property.PluginPropertyChangeListenerAdapter"
                + " for property " + PLUGIN_ENABLED, new IllegalStateException(PLUGIN_FAILURE));
    }

    private static HarmonyPropertyChangeException rejectedChange() {
        return new HarmonyPropertyChangeException(PLUGIN_ENABLED, "default", Outcome.RESTORED, listenerWrapper());
    }

    /** The shape the domain task executor gives a failure of the task it waited for. */
    private static DomainTaskException insideTheTaskEnvelope(RuntimeException failure) {
        return new DomainTaskException("Could not execute task", new ExecutionException(failure));
    }

    private void whenRestErrorDetailsAre(boolean enabled) {
        when(domibusPropertyProvider.getBooleanProperty(DOMIBUS_EXCEPTIONS_REST_ENABLE)).thenReturn(enabled);
    }

    private ResultActions setProperty(String isDomain) throws Exception {
        return mockMvc.perform(put("/rest/internal/admin/configuration/properties/" + PLUGIN_ENABLED)
                .param("isDomain", isDomain)
                .contentType(MediaType.TEXT_PLAIN)
                .content("false"));
    }

    private MockMvc mockMvc() {
        ErrorHandlerService errorHandlerService = new ErrorHandlerService(domibusPropertyProvider);
        return MockMvcBuilders
                .standaloneSetup(new DomibusPropertyResource(domibusPropertyResourceHelper, mock(DomibusPropertyMetadataMapper.class),
                        errorHandlerService, mock(SecurityUtilImpl.class), mock(GlobalPropertyMetadataManager.class)))
                .setControllerAdvice(new GlobalExceptionHandlerAdvice(errorHandlerService))
                .build();
    }
}
