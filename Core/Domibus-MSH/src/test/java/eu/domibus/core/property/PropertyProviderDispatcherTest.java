package eu.domibus.core.property;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.property.DomibusPropertyException;
import eu.domibus.api.property.DomibusPropertyMetadata;
import eu.domibus.api.util.ClassUtil;
import eu.domibus.ext.services.DomibusPropertyManagerExt;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PropertyProviderDispatcherTest {
    @InjectMocks PropertyProviderDispatcher dispatcher;
    @Mock ClassUtil classUtil;
    @Mock GlobalPropertyMetadataManager metadata;
    @Mock PropertyChangeManager changes;
    @Mock PropertyRetrieveManager retrieval;
    @Mock PropertyProviderHelper helper;
    @Mock DomibusPropertyMetadata propMeta;
    @Mock DomibusPropertyManagerExt manager;

    private final String name = "domibus.property.name";
    private final String value = "domibus.property.value";
    private final Domain domain = new Domain("domain1", "Domain 1");

    @Test
    void getInternalOrExternalProperty_internal() {
        when(metadata.getPropertyMetadata(name)).thenReturn(propMeta);
        when(propMeta.isStoredGlobally()).thenReturn(true);
        var resolved = new HarmonyResolvedValue(value, HarmonyResolvedValue.Tier.CURATED);
        when(retrieval.resolveInternalProperty(domain, name)).thenReturn(resolved);
        assertSame(resolved, dispatcher.getInternalOrExternalProperty(name, domain));
        verify(metadata, never()).getManagerForProperty(name);
    }

    @Test
    void getInternalOrExternalProperty_external() {
        external();
        when(manager.getKnownPropertyValue(domain.getCode(), name)).thenReturn(value);
        assertEquals(HarmonyResolvedValue.other(value), dispatcher.getInternalOrExternalProperty(name, domain));
        verifyNoInteractions(retrieval);
    }

    @Test
    void getInternalOrExternalProperty_external_error() {
        when(metadata.getPropertyMetadata(name)).thenReturn(propMeta);
        assertThrows(DomibusPropertyException.class, () -> dispatcher.getInternalOrExternalProperty(name, domain));
        verifyNoInteractions(manager, retrieval);
    }

    @Test
    void setInternalOrExternalProperty_internal() {
        when(metadata.getPropertyMetadata(name)).thenReturn(propMeta);
        when(propMeta.isStoredGlobally()).thenReturn(true);
        dispatcher.setInternalOrExternalProperty(domain, name, value, true);
        verify(changes).setPropertyValue(domain, name, value, true);
        verify(metadata, never()).getManagerForProperty(name);
    }

    @Test
    void setInternalOrExternalProperty_external() {
        external();
        dispatcher.setInternalOrExternalProperty(domain, name, value, true);
        verify(manager).setKnownPropertyValue(domain.getCode(), name, value, true);
        verifyNoInteractions(changes);
    }

    @Test
    void setInternalOrExternalProperty_external_error() {
        when(metadata.getPropertyMetadata(name)).thenReturn(propMeta);
        assertThrows(DomibusPropertyException.class, () -> dispatcher.setInternalOrExternalProperty(domain, name, value, true));
        verifyNoInteractions(manager, changes);
    }

    @Test
    void getPropertyValueSupportsBothExternalManagerSignatures() {
        when(classUtil.isMethodDefined(manager, "getKnownPropertyValue", new Class[]{String.class})).thenReturn(true, false);
        when(helper.getCurrentDomainCode()).thenReturn("default");
        dispatcher.getExternalModulePropertyValue(manager, name);
        verify(manager).getKnownPropertyValue(name);
        dispatcher.getExternalModulePropertyValue(manager, name);
        verify(manager).getKnownPropertyValue("default", name);
    }

    @Test
    void getExternalPropertyValue_noDomain() {
        when(classUtil.isMethodDefined(manager, "getKnownPropertyValue", new Class[]{String.class})).thenReturn(true);
        when(manager.getKnownPropertyValue(name)).thenReturn(value);
        assertEquals(value, dispatcher.getExternalPropertyValue(name, null, manager));
    }

    @Test
    void getExternalPropertyValue_domain() {
        when(manager.getKnownPropertyValue(domain.getCode(), name)).thenReturn(value);
        assertEquals(value, dispatcher.getExternalPropertyValue(name, domain, manager));
    }

    private void external() {
        when(metadata.getPropertyMetadata(name)).thenReturn(propMeta);
        when(metadata.getManagerForProperty(name)).thenReturn(manager);
    }
}
