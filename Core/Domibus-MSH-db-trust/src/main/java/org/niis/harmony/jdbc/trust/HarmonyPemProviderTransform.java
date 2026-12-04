package org.niis.harmony.jdbc.trust;

import com.mysql.cj.conf.ConnectionPropertiesTransform;

import java.security.Provider;
import java.security.Security;
import java.util.Properties;

/**
 * Registers the PEM trust provider inside the JVM before the driver builds its
 * first connection, and hands the connection properties back untouched. The JDBC
 * URL names this class in its {@code propertiesTransform} parameter, so the
 * driver instantiates it through its own class loader, which is why the jar
 * holding it sits in the directory beside the driver and never inside a web
 * application.
 *
 * <p>The registration is idempotent and the witness line goes to standard
 * output. The JVMs this class runs in have no logging framework of the
 * platform's configured yet, the Liquibase command line holding its own logging
 * at a level that would swallow a record, while standard output reaches the
 * container log, the boot log and the service journal in every one of them.
 */
public final class HarmonyPemProviderTransform implements ConnectionPropertiesTransform {

    public HarmonyPemProviderTransform() {
        // The driver instantiates this class reflectively through its no-argument constructor.
    }

    @Override
    public Properties transformProperties(Properties properties) {
        registerProvider();
        return properties;
    }

    private void registerProvider() {
        Provider installed = Security.getProvider(HarmonyPemProvider.NAME);
        if (installed != null) {
            return;
        }
        int position = Security.addProvider(new HarmonyPemProvider());
        if (position < 0) {
            // Two threads can pass the check above together. The JDK installs one
            // instance and answers minus one to the loser, so the line below is the
            // witness of an effective insertion and one JVM never prints it twice.
            return;
        }
        System.out.println("Harmony PEM trust provider " + HarmonyPemProvider.NAME
                + " registered for keystore type " + HarmonyPemProvider.TYPE
                + " in process " + ProcessHandle.current().pid()
                + " at position " + position);
    }
}
