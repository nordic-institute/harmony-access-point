package eu.domibus.core.property;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.property.DomibusPropertyException;
import eu.domibus.api.property.DomibusPropertyMetadata;
import mockit.Expectations;
import mockit.Injectable;
import mockit.Tested;
import mockit.Verifications;
import mockit.integration.junit5.JMockitExtension;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.core.env.ConfigurableEnvironment;

import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * @author Ion Perpegel
 * @since 5.0
 */
@SuppressWarnings("ConstantConditions")
@ExtendWith(JMockitExtension.class)
@Disabled("EDELIVERY-6896")
public class PropertyRetrieveManagerTest {

    @Tested
    PropertyRetrieveManager propertyRetrieveManager;

    @Injectable
    protected Properties domibusDefaultProperties;

    @Injectable
    GlobalPropertyMetadataManager globalPropertyMetadataManager;

    @Injectable
    ConfigurableEnvironment environment;

    @Injectable
    private PropertyProviderHelper propertyProviderHelper;

    private final String propertyName = "domibus.property.name";
    private final String propertyValue = "domibus.property.value";
    private final Domain domain = new Domain("domain1", "Domain 1");

    @Test
    public void getPropertyOnlyGlobal() {
        DomibusPropertyMetadata global = DomibusPropertyMetadata.getReadOnlyGlobalProperty(propertyName);

        new Expectations(propertyRetrieveManager) {{
            globalPropertyMetadataManager.getPropertyMetadata(propertyName);
            result = global;

            propertyRetrieveManager.getGlobalProperty(global, null);
            result = HarmonyResolvedValue.other(propertyValue);
        }};

        String result = propertyRetrieveManager.getInternalProperty(propertyName);
        assertEquals(propertyValue, result);

        new Verifications() {{
            propertyRetrieveManager.getGlobalProperty(global, null);
            times = 1;
            propertyProviderHelper.isMultiTenantAware();
            times = 0;
        }};
    }

    @Test
    public void getPropertySingleTenancy() {
        DomibusPropertyMetadata prop = new DomibusPropertyMetadata(propertyName, DomibusPropertyMetadata.Usage.GLOBAL_AND_DOMAIN, false);

        new Expectations(propertyRetrieveManager) {{
            globalPropertyMetadataManager.getPropertyMetadata(propertyName);
            result = prop;

            propertyProviderHelper.isMultiTenantAware();
            result = false;

            propertyRetrieveManager.getGlobalProperty(prop, null);
            result = HarmonyResolvedValue.other(propertyValue);
        }};

        String result = propertyRetrieveManager.getInternalProperty(propertyName);
        assertEquals(propertyValue, result);

        new Verifications() {{
            propertyRetrieveManager.getGlobalProperty(prop, null);
            times = 1;
            propertyProviderHelper.isMultiTenantAware();
            times = 1;
        }};
    }

    @Test
    public void getProperty_MultiTenancy_Domain() {
        DomibusPropertyMetadata prop = new DomibusPropertyMetadata(propertyName, DomibusPropertyMetadata.Usage.DOMAIN_AND_SUPER, true);

        new Expectations(propertyRetrieveManager) {{
            globalPropertyMetadataManager.getPropertyMetadata(propertyName);
            result = prop;

            propertyProviderHelper.isMultiTenantAware();
            result = true;

            propertyProviderHelper.getCurrentDomain();
            result = domain;

            propertyRetrieveManager.getDomainOrDefaultValue(prop, domain);
            result = HarmonyResolvedValue.other(propertyValue);
        }};

        String result = propertyRetrieveManager.getInternalProperty(propertyName);
        assertEquals(propertyValue, result);

        new Verifications() {{
            propertyRetrieveManager.getGlobalProperty(prop, null);
            times = 0;
            propertyProviderHelper.isMultiTenantAware();

            times = 1;
            propertyRetrieveManager.getDomainOrDefaultValue(prop, domain);
            times = 1;
        }};
    }

    @Test
    void getProperty_MultiTenancy_NotDomainProp() {
        DomibusPropertyMetadata prop = new DomibusPropertyMetadata(propertyName, DomibusPropertyMetadata.Usage.SUPER, true);

        new Expectations(propertyRetrieveManager) {{
            globalPropertyMetadataManager.getPropertyMetadata(propertyName);
            result = prop;

            propertyProviderHelper.isMultiTenantAware();
            result = true;

            propertyProviderHelper.getCurrentDomain();
            result = domain;
        }};

        Assertions.assertThrows(DomibusPropertyException.class, () -> propertyRetrieveManager.getInternalProperty(propertyName));


        new Verifications() {{
            propertyRetrieveManager.getGlobalProperty(prop, null);
            times = 0;
            propertyProviderHelper.isMultiTenantAware();
            times = 1;
            propertyRetrieveManager.getDomainOrDefaultValue(prop, domain);
            times = 0;
        }};
    }

    @Test
    public void getProperty_MultiTenancy_NullDomain_GlobalProp() {
        DomibusPropertyMetadata prop = new DomibusPropertyMetadata(propertyName, DomibusPropertyMetadata.Usage.GLOBAL_AND_DOMAIN, true);

        new Expectations(propertyRetrieveManager) {{
            globalPropertyMetadataManager.getPropertyMetadata(propertyName);
            result = prop;

            propertyProviderHelper.isMultiTenantAware();
            result = true;

            propertyProviderHelper.getCurrentDomain();
            result = null;

            propertyRetrieveManager.getGlobalProperty(prop, null);
            result = HarmonyResolvedValue.other(propertyValue);
        }};

        String result = propertyRetrieveManager.getInternalProperty(propertyName);
        assertEquals(propertyValue, result);

        new Verifications() {{
            propertyRetrieveManager.getGlobalProperty(prop, null);
            times = 1;
            propertyProviderHelper.isMultiTenantAware();
            times = 1;
            propertyRetrieveManager.getDomainOrDefaultValue(prop, domain);
            times = 0;
        }};
    }

    @Test
    public void getProperty_MultiTenancy_NullDomain_SuperProp() {
        DomibusPropertyMetadata prop = new DomibusPropertyMetadata(propertyName, DomibusPropertyMetadata.Usage.DOMAIN_AND_SUPER, true);

        new Expectations(propertyRetrieveManager) {{
            globalPropertyMetadataManager.getPropertyMetadata(propertyName);
            result = prop;

            propertyProviderHelper.isMultiTenantAware();
            result = true;

            propertyProviderHelper.getCurrentDomain();
            result = null;

            propertyRetrieveManager.getSuperOrDefaultValue(prop);
            result = HarmonyResolvedValue.other(propertyValue);
        }};

        String result = propertyRetrieveManager.getInternalProperty(propertyName);
        assertEquals(propertyValue, result);

        new Verifications() {{
            propertyRetrieveManager.getGlobalProperty(prop, null);
            times = 0;
            propertyProviderHelper.isMultiTenantAware();
            times = 1;
            propertyRetrieveManager.getSuperOrDefaultValue(prop);
            times = 1;
        }};
    }

    @Test
    void getProperty_MultiTenancy_NullDomain_DomainProp() {
        DomibusPropertyMetadata prop = new DomibusPropertyMetadata(propertyName, DomibusPropertyMetadata.Usage.DOMAIN, true);

        new Expectations(propertyRetrieveManager) {{
            globalPropertyMetadataManager.getPropertyMetadata(propertyName);
            result = prop;

            propertyProviderHelper.isMultiTenantAware();
            result = true;

            propertyProviderHelper.getCurrentDomain();
            result = null;
        }};

        Assertions.assertThrows(DomibusPropertyException.class, () -> propertyRetrieveManager.getInternalProperty(propertyName));

        new Verifications() {{
            propertyRetrieveManager.getGlobalProperty(prop, null);
            times = 0;
            propertyProviderHelper.isMultiTenantAware();
            times = 1;
            propertyRetrieveManager.getSuperOrDefaultValue(prop);
            times = 0;
        }};
    }

    @Test
    public void getDomainProperty_SingleTenancy() {
        DomibusPropertyMetadata prop = new DomibusPropertyMetadata(propertyName, DomibusPropertyMetadata.Usage.DOMAIN, true);

        new Expectations(propertyRetrieveManager) {{
            globalPropertyMetadataManager.getPropertyMetadata(propertyName);
            result = prop;

            propertyProviderHelper.isMultiTenantAware();
            result = false;

            propertyRetrieveManager.getGlobalProperty(prop, null);
            result = HarmonyResolvedValue.other(propertyValue);
        }};

        String result = propertyRetrieveManager.getInternalProperty(domain, propertyName);
        assertEquals(propertyValue, result);
        new Verifications() {{
            propertyRetrieveManager.getGlobalProperty(prop, null);
            times = 1;
            propertyProviderHelper.isMultiTenantAware();
            times = 1;
        }};
    }

    @Test
    void getDomainProperty_MultiTenancy_NoDomainProp() {
        DomibusPropertyMetadata prop = new DomibusPropertyMetadata(propertyName, DomibusPropertyMetadata.Usage.GLOBAL, true);

        new Expectations(propertyRetrieveManager) {{
            globalPropertyMetadataManager.getPropertyMetadata(propertyName);
            result = prop;

            propertyProviderHelper.isMultiTenantAware();
            result = true;
        }};

        Assertions.assertThrows(DomibusPropertyException.class, () -> propertyRetrieveManager.getInternalProperty(domain, propertyName));

        new Verifications() {{
            propertyProviderHelper.isMultiTenantAware();

            times = 1;
            propertyRetrieveManager.getGlobalProperty(prop, null);
            times = 0;
        }};
    }

    @Test
    public void getDomainProperty_MultiTenancy_DomainProp() {
        DomibusPropertyMetadata prop = new DomibusPropertyMetadata(propertyName, DomibusPropertyMetadata.Usage.DOMAIN, true);

        new Expectations(propertyRetrieveManager) {{
            globalPropertyMetadataManager.getPropertyMetadata(propertyName);
            result = prop;

            propertyProviderHelper.isMultiTenantAware();
            result = true;

            propertyRetrieveManager.getDomainOrDefaultValue(prop, domain);
            result = HarmonyResolvedValue.other(propertyValue);
        }};

        String result = propertyRetrieveManager.getInternalProperty(domain, propertyName);
        assertEquals(propertyValue, result);

        new Verifications() {{
            propertyProviderHelper.isMultiTenantAware();
            times = 1;
            propertyRetrieveManager.getDomainOrDefaultValue(prop, domain);
            times = 1;
        }};
    }

    @Test
    public void getDomainOrDefaultValue_SpecificValue() {
        DomibusPropertyMetadata prop = new DomibusPropertyMetadata(propertyName, DomibusPropertyMetadata.Usage.DOMAIN, true);

        String propertyKey = domain.getCode() + "." + propertyName;
        new Expectations(propertyRetrieveManager) {{
            propertyProviderHelper.getPropertyKeyForDomain(domain, prop.getName());
            result = propertyKey;
            propertyRetrieveManager.getPropertyValue(propertyKey, null, prop);
            result = HarmonyResolvedValue.other(propertyValue);
        }};

        String res = HarmonyResolvedValue.textOf(propertyRetrieveManager.getDomainOrDefaultValue(prop, domain));

        assertEquals(propertyValue, res);

        new Verifications() {{
            propertyRetrieveManager.getPropertyValue(prop.getName(), null, prop);
            times = 0;
        }};
    }

    @Test
    public void getDomainOrDefaultValue_Fallback() {
        DomibusPropertyMetadata prop = new DomibusPropertyMetadata(propertyName, DomibusPropertyMetadata.Usage.DOMAIN, true);

        String propertyKey = domain.getCode() + "." + propertyName;
        new Expectations(propertyRetrieveManager) {{
            propertyProviderHelper.getPropertyKeyForDomain(domain, prop.getName());
            result = propertyKey;
            propertyRetrieveManager.getPropertyValue(propertyKey, null, prop);
            result = null;
            propertyRetrieveManager.getPropertyValue(prop.getName(), null, prop);
            result = HarmonyResolvedValue.other(propertyValue);
        }};

        String res = HarmonyResolvedValue.textOf(propertyRetrieveManager.getDomainOrDefaultValue(prop, domain));

        assertEquals(propertyValue, res);

        new Verifications() {{
            propertyRetrieveManager.getPropertyValue(prop.getName(), null, prop);
            times = 1;
        }};
    }

    @Test
    public void getDomainOrDefaultValue_NoFallback() {
        DomibusPropertyMetadata prop = new DomibusPropertyMetadata(propertyName, DomibusPropertyMetadata.Usage.DOMAIN, false);

        String propertyKey = domain.getCode() + "." + propertyName;
        new Expectations(propertyRetrieveManager) {{
            propertyProviderHelper.getPropertyKeyForDomain(domain, prop.getName());
            result = propertyKey;
            propertyRetrieveManager.getPropertyValue(propertyKey, null, prop);
            result = null;
        }};

        String res = HarmonyResolvedValue.textOf(propertyRetrieveManager.getDomainOrDefaultValue(prop, domain));

        assertNull(res);

        new Verifications() {{
            propertyRetrieveManager.getPropertyValue(prop.getName(), null, prop);
            times = 0;
        }};
    }

}
