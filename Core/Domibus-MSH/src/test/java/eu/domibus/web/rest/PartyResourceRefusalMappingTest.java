package eu.domibus.web.rest;

import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.party.PartyService;
import eu.domibus.api.pki.CertificateService;
import eu.domibus.api.multitenancy.lock.DomibusSynchronizationException;
import eu.domibus.api.exceptions.HarmonyImmutableDeliveryException;
import eu.domibus.api.exceptions.HarmonyImmutableDeliveryException.DeliveryShape;
import eu.domibus.api.pki.MultiDomainCryptoService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.property.HarmonyPropertyLockedException;
import eu.domibus.configuration.spi.DomibusConfigurationManagerSpiException;
import eu.domibus.core.converter.PartyCoreMapper;
import eu.domibus.core.crypto.spi.CryptoSpiException;
import eu.domibus.core.pmode.validation.PModeValidationHelper;
import eu.domibus.web.rest.error.ErrorHandlerService;
import eu.domibus.web.rest.error.GlobalExceptionHandlerAdvice;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.Paths;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_EXCEPTIONS_REST_ENABLE;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PartyResourceRefusalMappingTest {

    private static final String STORE_NAME = "domibus.truststore";

    private static final String DELIVERED_STORE = "/var/lib/harmony-ap/delivered/delivered-truststore.p12";

    private static final String BACKUP_FAILURE =
            "Could not backup file [/security/ap-truststore.p12] to [/security/backups]";

    private final PartyService partyService = mock(PartyService.class);

    private final DomibusPropertyProvider domibusPropertyProvider = mock(DomibusPropertyProvider.class);

    private final ErrorHandlerService errorHandlerService = spy(new ErrorHandlerService(domibusPropertyProvider));

    private final MockMvc mockMvc = MockMvcBuilders
            .standaloneSetup(new PartyResource(mock(PartyCoreMapper.class), partyService,
                    mock(CertificateService.class), mock(PModeValidationHelper.class),
                    mock(MultiDomainCryptoService.class), mock(DomainContextProvider.class)))
            .setControllerAdvice(new GlobalExceptionHandlerAdvice(errorHandlerService))
            .build();

    @Test
    void aPropertyLockAnswersConflictWithTheLockFieldsOnly() throws Exception {
        whenTheUpdateThrows(new HarmonyPropertyLockedException(
                "domibus.security.truststore.location", "OPERATOR", "HARMONY_IDENTITY_TRUSTSTORE_PATH",
                HarmonyPropertyLockedException.Reason.DECLARED, null));

        updateParties()
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.propertyName").value("domibus.security.truststore.location"))
                .andExpect(jsonPath("$.lockedByChannel").value("OPERATOR"))
                .andExpect(jsonPath("$.lockedByVariable").value("HARMONY_IDENTITY_TRUSTSTORE_PATH"))
                .andExpect(jsonPath("$.message").doesNotExist());
        verifyNoInteractions(errorHandlerService);
    }

    /**
     * An arbitration failure is not a refusal before effects: it is not answered as a conflict and
     * its body claims nothing about the store being unchanged.
     */
    @Test
    void anArbitrationFailureIsNotAnsweredAsARefusal() throws Exception {
        when(domibusPropertyProvider.getBooleanProperty(DOMIBUS_EXCEPTIONS_REST_ENABLE)).thenReturn(true);
        whenTheUpdateThrows(new DomibusSynchronizationException("Could not acquire the store lock",
                new IllegalStateException("lock wait timeout")));

        updateParties()
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.lockedByChannel").doesNotExist())
                .andExpect(jsonPath("$.deliveryShape").doesNotExist())
                .andExpect(jsonPath("$.message").value(not(containsString("unchanged"))));
    }

    /**
     * The write layer never learns what file it was handed, so the store is named by this
     * controller.
     */
    @Test
    void aReadOnlyDeliveryAnswersConflictNamingTheTruststore() throws Exception {
        whenTheUpdateThrows(new HarmonyImmutableDeliveryException(Paths.get(DELIVERED_STORE),
                DeliveryShape.READ_ONLY_DELIVERY, new IOException("Read-only file system")));

        updateParties()
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.store").value(STORE_NAME))
                .andExpect(jsonPath("$.path").value(DELIVERED_STORE))
                .andExpect(jsonPath("$.deliveryShape").value("READ_ONLY_DELIVERY"));
        verifyNoInteractions(errorHandlerService);
    }

    /** A backup that cannot be written holds neither refusal, so the advice answers it as it always has. */
    @Test
    void aFailureHoldingNeitherRefusalStillReachesTheAdvice() throws Exception {
        when(domibusPropertyProvider.getBooleanProperty(DOMIBUS_EXCEPTIONS_REST_ENABLE)).thenReturn(true);
        whenTheUpdateThrows(new CryptoSpiException(new DomibusConfigurationManagerSpiException(
                BACKUP_FAILURE, new AccessDeniedException("/security/backups"))));

        updateParties()
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value(
                        "eu.domibus.configuration.spi.DomibusConfigurationManagerSpiException: " + BACKUP_FAILURE));
    }

    private void whenTheUpdateThrows(RuntimeException failure) {
        when(partyService.updateParties(any(), any())).thenThrow(failure);
    }

    private ResultActions updateParties() throws Exception {
        return mockMvc.perform(put("/rest/internal/admin/party/update")
                .contentType(MediaType.APPLICATION_JSON)
                .content("[]"));
    }
}
