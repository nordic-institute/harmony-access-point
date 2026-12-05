package eu.domibus.core.property;

import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.core.property.env.HarmonyBootstrapRead;
import eu.domibus.core.property.env.HarmonyProvenance;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Map;

public class HarmonyMultitenancyDeterminationTest {

    private static final String GENERAL_SCHEMA_KEY = DomainService.GENERAL_SCHEMA_PROPERTY;

    private final HarmonyBootstrapRead bootstrapReads = new HarmonyBootstrapRead(
            HarmonyProvenance.fromIndexes(HarmonyProvenance.parseIndexes(Map.of()), Map.of(), Map.of()));

    @AfterEach
    public void clearBootstrapOverrides() {
        System.clearProperty(GENERAL_SCHEMA_KEY);
    }

    @Test
    public void fromBootstrap_honorsARawGeneralSchemaFeed() {
        System.setProperty(GENERAL_SCHEMA_KEY, "general_schema");

        Assertions.assertTrue(HarmonyMultitenancyDetermination.fromBootstrap(bootstrapReads).isMultiTenant());
    }

    @Test
    public void fromBootstrap_isSingleTenantOnABlankGeneralSchema() {
        System.setProperty(GENERAL_SCHEMA_KEY, "");

        Assertions.assertFalse(HarmonyMultitenancyDetermination.fromBootstrap(bootstrapReads).isMultiTenant());
    }
}
