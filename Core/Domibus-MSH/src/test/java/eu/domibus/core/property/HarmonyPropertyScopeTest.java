package eu.domibus.core.property;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.property.DomibusPropertyMetadata;
import eu.domibus.api.property.DomibusPropertyMetadata.Usage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The one rule every caller derives the resolution scope of an operation with: the store keys
 * its rows by it, the ladder serves them under it and the lock is resolved in it.
 */
@ExtendWith(MockitoExtension.class)
class HarmonyPropertyScopeTest {

    private static final String PROPERTY = "domibus.property.name";

    @Mock
    PropertyProviderHelper propertyProviderHelper;

    @Mock
    GlobalPropertyMetadataManager globalPropertyMetadataManager;

    @InjectMocks
    HarmonyPropertyScope harmonyPropertyScope;

    private final Domain domain = new Domain("red", "Red");

    private void multiTenant(Usage usage) {
        when(propertyProviderHelper.isMultiTenantAware()).thenReturn(true);
        when(globalPropertyMetadataManager.getPropertyMetadata(PROPERTY))
                .thenReturn(new DomibusPropertyMetadata(PROPERTY, DomibusPropertyMetadata.Type.STRING, true, usage, false));
    }

    /** Single tenancy has one configuration scope, whatever the usage or the operation's domain says. */
    @Test
    void singleTenancyResolvesEveryPropertyInTheGlobalScope() {
        when(propertyProviderHelper.isMultiTenantAware()).thenReturn(false);

        assertEquals(HarmonyPropertyScope.GLOBAL_SENTINEL, harmonyPropertyScope.effectiveScope(domain, PROPERTY));
        assertEquals(HarmonyPropertyScope.GLOBAL_SENTINEL, harmonyPropertyScope.effectiveScope(null, PROPERTY));
        verifyNoInteractions(globalPropertyMetadataManager);
    }

    @Test
    void aDomainPropertyResolvesInTheOperationsDomainAndGloballyWithoutOne() {
        multiTenant(Usage.DOMAIN);

        assertEquals("red", harmonyPropertyScope.effectiveScope(domain, PROPERTY));
        assertEquals(HarmonyPropertyScope.GLOBAL_SENTINEL, harmonyPropertyScope.effectiveScope(null, PROPERTY));
    }

    @Test
    void aSuperPropertyResolvesInTheSuperScopeEvenUnderADomain() {
        multiTenant(Usage.SUPER);

        assertEquals(HarmonyPropertyScope.SUPER_SENTINEL, harmonyPropertyScope.effectiveScope(domain, PROPERTY));
        assertEquals(HarmonyPropertyScope.SUPER_SENTINEL, harmonyPropertyScope.effectiveScope(null, PROPERTY));
    }

    @Test
    void aGlobalOnlyPropertyKeepsTheGlobalScopeUnderADomainContext() {
        multiTenant(Usage.GLOBAL);

        assertEquals(HarmonyPropertyScope.GLOBAL_SENTINEL, harmonyPropertyScope.effectiveScope(domain, PROPERTY));
    }

    @Test
    void servedKeyMirrorsTheResolutionKeyOfEveryScope() {
        assertEquals(PROPERTY, HarmonyPropertyScope.servedKey(HarmonyPropertyScope.GLOBAL_SENTINEL, PROPERTY));
        assertEquals("super." + PROPERTY, HarmonyPropertyScope.servedKey(HarmonyPropertyScope.SUPER_SENTINEL, PROPERTY));
        assertEquals("red." + PROPERTY, HarmonyPropertyScope.servedKey("red", PROPERTY));
    }
}
