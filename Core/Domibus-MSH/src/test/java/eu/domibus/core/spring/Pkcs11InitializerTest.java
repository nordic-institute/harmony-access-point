package eu.domibus.core.spring;

import mockit.*;
import mockit.integration.junit5.JMockitExtension;
import org.hibernate.jdbc.Expectation;
import org.junit.Test;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.core.env.PropertySource;

import java.security.Provider;
import java.security.Security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * @author G. Maier
 * @since 5.2
 */
@ExtendWith(JMockitExtension.class)
public class Pkcs11InitializerTest {
    @Injectable
    private PropertySource propertySource;
    @Tested
    private Pkcs11Initializer pkcs11Initializer;

    @Test
    public void registerShouldAddAAndConfigureANewProvider(@Mocked Security security) {
        new Expectations() {{
            final Provider provider = new Provider(anyString, anyString, anyString) {
                @Override
                public Provider configure(String configArg) {
                    return this;
                }
            };
            Security.getProvider(withEqual(Pkcs11Initializer.SUN_PKCS_11));
            result = provider;
            Security.addProvider(provider);
            result = 1;
        }};
        Provider actualProvider = pkcs11Initializer.register();
        new Verifications() {{
           assertNotNull(actualProvider);
        }};
    }
}