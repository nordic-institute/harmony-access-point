package org.niis.harmony.jdbc.trust;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.security.KeyStore;
import java.security.Provider;
import java.security.Security;
import java.util.Arrays;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class HarmonyPemProviderTransformTest {

    @AfterEach
    void removeProvider() {
        Security.removeProvider("HarmonyPem");
    }

    @Test
    void handsTheConnectionPropertiesBackUntouched() {
        Properties properties = new Properties();
        properties.setProperty("sslMode", "VERIFY_IDENTITY");

        Properties answered = new HarmonyPemProviderTransform().transformProperties(properties);

        assertSame(properties, answered);
        assertEquals(1, answered.size());
        assertEquals("VERIFY_IDENTITY", answered.getProperty("sslMode"));
    }

    @Test
    void registersTheProviderSoATypeOnlyLookupResolves() throws Exception {
        new HarmonyPemProviderTransform().transformProperties(new Properties());

        assertNotNull(Security.getProvider("HarmonyPem"));
        assertNotNull(KeyStore.getInstance("HARMONY_PEM"));
    }

    @Test
    void installsNoSecondInstanceOnASecondCall() {
        HarmonyPemProviderTransform transform = new HarmonyPemProviderTransform();
        transform.transformProperties(new Properties());
        transform.transformProperties(new Properties());

        long installed = Arrays.stream(Security.getProviders())
                .map(Provider::getName)
                .filter("HarmonyPem"::equals)
                .count();
        assertEquals(1, installed);
    }
}
