package org.niis.harmony.jdbc.trust;

import java.security.Provider;

/**
 * Security provider offering a single service, a read-only key store of type
 * {@value #TYPE} whose material is a PEM file of X.509 certificates. The MySQL
 * driver reads the operator's CA file through it, so the platform derives no key
 * store on disk before a connection can verify the server.
 *
 * <p>The provider carries no state beyond the service descriptor its constructor
 * installs, writes no log and reads no configuration. Any instance answers like
 * any other.
 */
public final class HarmonyPemProvider extends Provider {

    /** The name this provider registers itself under inside a JVM. */
    public static final String NAME = "HarmonyPem";

    /** The key store type this provider serves. */
    public static final String TYPE = "HARMONY_PEM";

    private static final long serialVersionUID = 1L;

    public HarmonyPemProvider() {
        super(NAME, "1.0", "Harmony read-only trust store over PEM certificate files");
        putService(new Service(this, "KeyStore", TYPE, HarmonyPemKeyStore.class.getName(), null, null));
    }
}
