package eu.domibus.core.property;

import mockit.Expectations;
import mockit.Injectable;
import mockit.Tested;
import mockit.Verifications;
import mockit.integration.junit5.JMockitExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.PropertySource;

import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * @author Ion Perpegel
 */
@ExtendWith(JMockitExtension.class)
public class PropertyProviderHelperTest {

    @Tested
    PropertyProviderHelper propertyProviderHelper;

    @Injectable
    ConfigurableEnvironment environment;

    @Injectable
    HarmonyMultitenancyDetermination multitenancyDetermination;

    @Test
    public void multitenancyReflectsTheInjectedDetermination() {
        new Expectations() {{
            multitenancyDetermination.isMultiTenant();
            result = true;
            result = false;
        }};

        assertTrue(new PropertyProviderHelper(environment, multitenancyDetermination).isMultiTenantAware());
        assertFalse(new PropertyProviderHelper(environment, multitenancyDetermination).isMultiTenantAware());
    }

    @Test
    public void filterPropertiesName(@Injectable PropertySource propertySource,
                                     @Injectable Predicate<String> predicate) {
        MutablePropertySources propertySources = new MutablePropertySources();
        propertySources.addFirst(propertySource);

        new Expectations(propertyProviderHelper) {{
            environment.getPropertySources();
            result = propertySources;

            propertyProviderHelper.filterPropertySource((Predicate<String>) any, (PropertySource) any);
        }};

        propertyProviderHelper.filterPropertyNames(predicate);

        new Verifications() {{
            propertyProviderHelper.filterPropertySource(predicate, propertySource);
        }};
    }

}
