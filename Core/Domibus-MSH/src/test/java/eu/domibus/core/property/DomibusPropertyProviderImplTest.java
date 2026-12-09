package eu.domibus.core.property;

import eu.domibus.api.cache.DomibusLocalCacheService;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.api.property.DomibusPropertyException;
import eu.domibus.api.property.DomibusPropertyMetadata;
import eu.domibus.api.property.encryption.PasswordDecryptionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;

import java.util.List;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMAIN_TITLE;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DomibusPropertyProviderImplTest {
    @InjectMocks DomibusPropertyProviderImpl provider;
    @Mock GlobalPropertyMetadataManager metadata;
    @Mock ConfigurableEnvironment environment;
    @Mock PropertyProviderDispatcher dispatcher;
    @Mock PrimitivePropertyTypesManager primitives;
    @Mock NestedPropertiesManager nested;
    @Mock PropertyProviderHelper helper;
    @Mock PasswordDecryptionService decryption;
    @Mock AnnotationConfigWebApplicationContext context;
    @Mock DomibusConfigurationService configuration;
    @Mock DomibusLocalCacheService cache;
    @Mock DomibusPropertyMetadata propMeta;

    private final String name = "domibus.property.name";
    private final String value = "domibus.property.value";
    private final Domain domain = new Domain("domain1", "Domain 1");

    @Test
    void getPropertyWithDomain() {
        when(metadata.getPropertyMetadata(name)).thenReturn(propMeta);
        resolved(domain, value);
        assertEquals(value, provider.getProperty(domain, name));
    }

    @Test
    void setPropertyWithDomain() {
        provider.setProperty(domain, name, value, true);
        verify(dispatcher).setInternalOrExternalProperty(domain, name, value, true);
    }

    @Test
    void getDomainProperty_NullDomain() {
        assertThrows(DomibusPropertyException.class, () -> provider.getProperty(null, name));
        verifyNoInteractions(metadata);
    }

    @Test
    void getIntegerProperty() {
        typed(DomibusPropertyMetadata.Type.POSITIVE_INTEGER);
        resolved(null, "2");
        when(primitives.getIntegerValue(name, "2")).thenReturn(2);
        assertEquals(2, provider.getIntegerProperty(name));
    }

    @Test
    void getLongProperty() {
        typed(DomibusPropertyMetadata.Type.NUMERIC);
        resolved(null, "2");
        when(primitives.getLongValue(name, "2")).thenReturn(2L);
        assertEquals(2L, provider.getLongProperty(name));
    }

    @Test
    void getBooleanProperty() {
        typed(DomibusPropertyMetadata.Type.BOOLEAN);
        resolved(null, "true");
        when(primitives.getBooleanValue(name, "true")).thenReturn(true);
        assertTrue(provider.getBooleanProperty(name));
    }

    @Test
    void getBooleanDomainProperty() {
        typed(DomibusPropertyMetadata.Type.BOOLEAN);
        resolved(domain, "true");
        when(primitives.getBooleanValue(name, "true")).thenReturn(true);
        assertTrue(provider.getBooleanProperty(domain, name));
    }

    @Test
    void otherEnvelopeIsDecryptedInTheDeploymentContext() {
        when(metadata.getPropertyMetadata(name)).thenReturn(propMeta);
        when(propMeta.isEncrypted()).thenReturn(true);
        resolved(domain, "ENC(stored)");
        when(decryption.isValueEncrypted("ENC(stored)")).thenReturn(true);
        when(decryption.decryptProperty(null, name, "ENC(stored)")).thenReturn("opened");
        assertEquals("opened", provider.getPropertyValue(name, domain));
        assertEquals("ENC(stored)", provider.getRawPropertyValue(name, domain));
    }

    @Test
    void curatedEnvelopeIsLiteralEvenForEncryptedMetadata() {
        when(metadata.getPropertyMetadata(name)).thenReturn(propMeta);
        lenient().when(propMeta.isEncrypted()).thenReturn(true);
        when(dispatcher.getInternalOrExternalProperty(name, domain)).thenReturn(
                new HarmonyResolvedValue("ENC(operator-literal)", HarmonyResolvedValue.Tier.CURATED));
        assertEquals("ENC(operator-literal)", provider.getPropertyValue(name, domain));
        assertEquals("ENC(operator-literal)", provider.getRawPropertyValue(name, domain));
        verifyNoInteractions(decryption);
    }

    @Test
    void commaSeparatedValuesRejectOtherTypes() {
        typed(DomibusPropertyMetadata.Type.NUMERIC);
        DomibusPropertyException exception = assertThrows(DomibusPropertyException.class,
                () -> provider.getCommaSeparatedPropertyValues(name));
        assertEquals("Cannot get the individual parts for property " + name + " because its type NUMERIC is not a comma separated list one",
                exception.getMessage());
    }

    @Test
    void commaSeparatedNullIsEmpty() {
        typed(DomibusPropertyMetadata.Type.COMMA_SEPARATED_LIST);
        assertEquals(List.of(), provider.getCommaSeparatedPropertyValues(name));
    }

    @Test
    void commaSeparatedEmptyIsEmpty() {
        typed(DomibusPropertyMetadata.Type.COMMA_SEPARATED_LIST);
        resolved(null, "");
        assertEquals(List.of(), provider.getCommaSeparatedPropertyValues(name));
    }

    @Test
    void commaSeparatedBlankIsEmpty() {
        typed(DomibusPropertyMetadata.Type.COMMA_SEPARATED_LIST);
        resolved(null, "   ");
        assertEquals(List.of(), provider.getCommaSeparatedPropertyValues(name));
    }

    @Test
    void commaSeparatedValuesAreSplitAndTrimmed() {
        typed(DomibusPropertyMetadata.Type.COMMA_SEPARATED_LIST);
        resolved(null, "value1,value2,value3,,value4, value5 ,");
        assertEquals(List.of("value1", "value2", "value3", "value4", "value5"), provider.getCommaSeparatedPropertyValues(name));
    }

    @Test
    void getDomainTitle() {
        when(metadata.getPropertyMetadata(DOMAIN_TITLE)).thenReturn(propMeta);
        when(dispatcher.getInternalOrExternalProperty(DOMAIN_TITLE, domain)).thenReturn(HarmonyResolvedValue.other("X".repeat(52)));
        assertEquals("X".repeat(50), provider.getDomainTitle(domain));
    }

    private void typed(DomibusPropertyMetadata.Type type) {
        when(metadata.getPropertyMetadata(name)).thenReturn(propMeta);
        when(propMeta.getTypeAsEnum()).thenReturn(type);
    }

    private void resolved(Domain selectedDomain, String text) {
        when(dispatcher.getInternalOrExternalProperty(name, selectedDomain)).thenReturn(HarmonyResolvedValue.other(text));
    }
}
