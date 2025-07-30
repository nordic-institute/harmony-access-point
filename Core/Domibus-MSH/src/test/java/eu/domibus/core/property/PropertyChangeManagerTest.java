package eu.domibus.core.property;

import eu.domibus.api.cache.DomibusLocalCacheService;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.api.property.DomibusPropertyChangeNotifier;
import eu.domibus.api.property.DomibusPropertyException;
import eu.domibus.api.property.DomibusPropertyMetadata;
import eu.domibus.api.util.RegexUtil;
import eu.domibus.core.converter.DomibusCoreMapper;
import eu.domibus.core.util.backup.BackupService;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MutablePropertySources;

import java.util.Arrays;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Collectors;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class PropertyChangeManagerTest {

    @InjectMocks
    @Spy
    PropertyChangeManager propertyChangeManager;

    @Mock
    GlobalPropertyMetadataManager globalPropertyMetadataManager;

    @Mock
    PropertyRetrieveManager propertyRetrieveManager;

    @Mock
    PropertyProviderHelper propertyProviderHelper;

    @Mock
    ConfigurableEnvironment environment;

    @Mock
    DomibusPropertyChangeNotifier propertyChangeNotifier;

    @Mock
    @Qualifier("domibusProperties")
    protected Properties domibusProperties;

    @Mock
    DomibusLocalCacheService domibusLocalCacheService;

    @Mock
    DomibusCoreMapper coreMapper;

    @Mock
    BackupService backupService;

    @Mock
    DomibusConfigurationService domibusConfigurationService;

    @Mock
    RegexUtil regexUtil;
    ;

    Map<String, DomibusPropertyMetadata> props;
    String domainCode = "domain1";
    Domain domain = new Domain(domainCode, "DomainName1");

    private String propertyName = "domibus.property.name";
    private String propertyValue = "domibus.property.value";
    private MutablePropertySources propertySources;
    private DomibusPropertiesPropertySource propertySourceName;
    private DomibusPropertiesPropertySource propertySourceUpdated;

    @BeforeEach
    public void setUp() {
        props = Arrays.stream(new DomibusPropertyMetadata[]{
                new DomibusPropertyMetadata(DOMIBUS_UI_TITLE_NAME, DomibusPropertyMetadata.Usage.DOMAIN, true),
                new DomibusPropertyMetadata(DOMIBUS_UI_SUPPORT_TEAM_NAME, DomibusPropertyMetadata.Usage.DOMAIN, true),
                new DomibusPropertyMetadata(DOMIBUS_UI_SUPPORT_TEAM_EMAIL, DomibusPropertyMetadata.Usage.DOMAIN, true),
                new DomibusPropertyMetadata(DOMIBUS_SEND_MESSAGE_MESSAGE_ID_PATTERN, DomibusPropertyMetadata.Usage.DOMAIN, false),
                DomibusPropertyMetadata.getGlobalProperty(DOMIBUS_MAIL_SMTP_PORT),
        }).collect(Collectors.toMap(DomibusPropertyMetadata::getName, x -> x));

        propertySources = new MutablePropertySources();
        propertySourceName = new DomibusPropertiesPropertySource(DomibusPropertiesPropertySource.NAME, new Properties());
        propertySources.addLast(propertySourceName);
        propertySourceUpdated = new DomibusPropertiesPropertySource(DomibusPropertiesPropertySource.UPDATED_PROPERTIES_NAME, new Properties());
        propertySources.addLast(propertySourceUpdated);
    }

    @Test
    public void setPropertyValue() {
        String propValue = "propValue";
        String propertyName = DOMIBUS_SEND_MESSAGE_MESSAGE_ID_PATTERN;
        DomibusPropertyMetadata propMeta = props.get(DOMIBUS_SEND_MESSAGE_MESSAGE_ID_PATTERN);
        String oldValue = "old_value";

        // Mockito stubbing
        when(globalPropertyMetadataManager.getPropertyMetadata(propertyName))
                .thenReturn(props.get(DOMIBUS_SEND_MESSAGE_MESSAGE_ID_PATTERN));
        when(propertyRetrieveManager.getInternalProperty(domain, propertyName))
                .thenReturn(oldValue);
        when(environment.getPropertySources())
                .thenReturn(propertySources);

        doNothing()
                .when(propertyChangeManager).saveInFileOrExternalRepository(
                        any(),
                        anyString(),
                        anyString(),
                        anyString());

        propertyChangeManager.setPropertyValue(domain, propertyName, propValue, true);

        verify(propertyChangeManager).doSetPropertyValue(domain, propMeta, propertyName, propValue);
        verify(propertyChangeManager).signalPropertyValueChanged(domain, propertyName, propValue, true, propMeta, oldValue);
    }

    @Test
    public void setPropertyValue_MultiTenancy_Domain_DomainProp() {
        DomibusPropertyMetadata prop = new DomibusPropertyMetadata(propertyName, DomibusPropertyMetadata.Usage.DOMAIN, true);
        String propKey = domain.getCode() + "." + propertyName;

        when(propertyProviderHelper.isMultiTenantAware()).thenReturn(true);
        when(globalPropertyMetadataManager.getPropertyMetadata(propertyName)).thenReturn(prop);
        when(propertyProviderHelper.getPropertyKeyForDomain(domain, propertyName)).thenReturn(propKey);

        doNothing().when(propertyChangeManager).setValueInDomibusPropertySource(propKey, propertyValue);
        doNothing().when(propertyChangeManager).saveInFileOrExternalRepository(eq(domain), eq(propertyName), eq(propertyValue), anyString());

        propertyChangeManager.doSetPropertyValue(domain, prop, propertyName, propertyValue);

        verify(propertyChangeManager, times(1)).setValueInDomibusPropertySource(propKey, propertyValue);
    }

    @Test
    void setPropertyValue_MultiTenancy_Domain_NoDomainProp() {
        DomibusPropertyMetadata prop = new DomibusPropertyMetadata(propertyName, DomibusPropertyMetadata.Usage.GLOBAL, false);

        when(propertyProviderHelper.isMultiTenantAware()).thenReturn(true);
        when(globalPropertyMetadataManager.getPropertyMetadata(propertyName)).thenReturn(prop);

        when(environment.getPropertySources())
                .thenReturn(propertySources);

        Assertions.assertThrows(DomibusPropertyException.class,
                () -> propertyChangeManager.doSetPropertyValue(domain, prop, propertyName, propertyValue));

        verify(domibusProperties, times(0)).setProperty(domain.getCode() + "." + propertyName, propertyValue);
    }

    @Test
    public void setPropertyValue_MultiTenancy_NoDomain_SuperProp() {
        DomibusPropertyMetadata prop = new DomibusPropertyMetadata(propertyName, DomibusPropertyMetadata.Usage.DOMAIN_AND_SUPER, true);
        String propKey = "super." + propertyName;

        when(propertyProviderHelper.isMultiTenantAware()).thenReturn(true);
        when(globalPropertyMetadataManager.getPropertyMetadata(propertyName)).thenReturn(prop);
        when(propertyProviderHelper.getPropertyKeyForSuper(propertyName)).thenReturn(propKey);

        doNothing().when(propertyChangeManager).setValueInDomibusPropertySource(propKey, propertyValue);
        doNothing().when(propertyChangeManager).saveInFileOrExternalRepository(eq(null), eq(propertyName), eq(propertyValue), anyString());

        propertyChangeManager.doSetPropertyValue(null, prop, propertyName, propertyValue);

        verify(propertyChangeManager, times(1)).setValueInDomibusPropertySource(propKey, propertyValue);
    }

    @Test
    public void setPropertyValue_MultiTenancy_NoDomain_GlobalProp() {
        DomibusPropertyMetadata prop = new DomibusPropertyMetadata(propertyName, DomibusPropertyMetadata.Usage.GLOBAL_AND_DOMAIN, true);

        when(propertyProviderHelper.isMultiTenantAware()).thenReturn(true);
        when(globalPropertyMetadataManager.getPropertyMetadata(propertyName)).thenReturn(prop);

        doNothing().when(propertyChangeManager).setValueInDomibusPropertySource(propertyName, propertyValue);
        doNothing().when(propertyChangeManager).saveInFileOrExternalRepository(eq(null), eq(propertyName), eq(propertyValue), anyString());

        propertyChangeManager.doSetPropertyValue(null, prop, propertyName, propertyValue);

        verify(propertyChangeManager, times(1)).setValueInDomibusPropertySource(propertyName, propertyValue);
    }

    @Test
    void setPropertyValue_MultiTenancy_NoDomain_DomainProp() {
        DomibusPropertyMetadata prop = new DomibusPropertyMetadata(propertyName, DomibusPropertyMetadata.Usage.DOMAIN, true);

        when(propertyProviderHelper.isMultiTenantAware()).thenReturn(true);
        when(globalPropertyMetadataManager.getPropertyMetadata(propertyName)).thenReturn(prop);

        Assertions.assertThrows(DomibusPropertyException.class,
                () -> propertyChangeManager.doSetPropertyValue(null, prop, propertyName, propertyValue));

        verify(domibusProperties, times(0)).setProperty(propertyName, propertyValue);
    }

    @Test
    public void setPropertyValue_SingleTenancy() {
        when(propertyProviderHelper.isMultiTenantAware()).thenReturn(false);

        doNothing().when(propertyChangeManager).setValueInDomibusPropertySource(propertyName, propertyValue);
        doNothing().when(propertyChangeManager).saveInFileOrExternalRepository(eq(domain), eq(propertyName), eq(propertyValue), anyString());

        propertyChangeManager.doSetPropertyValue(domain, null, propertyName, propertyValue);

        verify(propertyChangeManager, times(1)).setValueInDomibusPropertySource(propertyName, propertyValue);
    }

    @Test
    public void setValueInDomibusPropertySource() {

        when(environment.getPropertySources())
                .thenReturn(propertySources);

        propertyChangeManager.setValueInDomibusPropertySource(propertyName, propertyValue);

        assertEquals(propertyValue, propertySourceName.getProperty(propertyName));
        assertEquals(propertyValue, propertySourceUpdated.getProperty(propertyName));
    }

    @Test
    public void getPropertyValueAsInteger() {
        String propertyName = DOMIBUS_PROPERTY_BACKUP_PERIOD_MIN;
        String propertyValue = "12.555";
        Integer defaultValue = 24;

        when(propertyChangeManager.getInternalPropertyValue(domain, propertyName)).thenReturn(propertyValue);

        Integer propIntValue = propertyChangeManager.getPropertyValueAsInteger(domain, propertyName, defaultValue);
        assertEquals(defaultValue, propIntValue);
    }
}
