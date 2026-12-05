package org.niis.harmony.jdbc.trust;

import org.junit.jupiter.api.Test;

import java.security.KeyStore;
import java.security.Provider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class HarmonyPemProviderTest {

    @Test
    void carriesTheNameTheUrlAndTheGuidesUse() {
        assertEquals("HarmonyPem", new HarmonyPemProvider().getName());
    }

    @Test
    void offersTheKeyStoreServiceOfItsOwnType() {
        Provider.Service service = new HarmonyPemProvider().getService("KeyStore", "HARMONY_PEM");

        assertNotNull(service);
        assertEquals(HarmonyPemKeyStore.class.getName(), service.getClassName());
    }

    @Test
    void servesAKeyStoreLookupAddressedToIt() throws Exception {
        HarmonyPemProvider provider = new HarmonyPemProvider();

        assertSame(provider, KeyStore.getInstance("HARMONY_PEM", provider).getProvider());
    }
}
