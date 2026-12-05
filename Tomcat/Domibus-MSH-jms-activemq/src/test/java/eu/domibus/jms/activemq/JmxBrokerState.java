package eu.domibus.jms.activemq;

import java.util.concurrent.atomic.AtomicInteger;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.ACTIVE_MQ_JMX_AUTHENTICATION;

enum JmxBrokerState {
    EMBEDDED_AUTHENTICATED, EMBEDDED_UNAUTHENTICATED, EXTERNAL;

    private static final AtomicInteger PRODUCTS = new AtomicInteger();

    /**
     * The provider's answer for the authentication key. No source carries the key beside an
     * external broker, and the provider throws for a boolean no source carries.
     */
    Object authentication() {
        if (this == EXTERNAL) {
            return new IllegalStateException("The default property [" + ACTIVE_MQ_JMX_AUTHENTICATION
                    + "] is required but was either not found inside the default properties or found having an invalid value");
        }
        return this == EMBEDDED_AUTHENTICATED;
    }

    /**
     * The factory's product for this state, given the accounts: a Harmony broker composed with
     * both channels under HARMONY, JMX on and the start disabled, or a plain object beside an
     * external broker.
     */
    Object product(HarmonyBrokerAccounts accounts) throws Exception {
        if (this == EXTERNAL) {
            return new Object();
        }
        HarmonyEmbeddedBrokerService broker = new HarmonyEmbeddedBrokerService();
        broker.setBrokerName("harmony-state-" + PRODUCTS.incrementAndGet());
        broker.setUseJmx(true);
        broker.setPersistent(false);
        broker.setSchedulerSupport(false);
        broker.setUseShutdownHook(false);
        broker.setStart(false);
        broker.setAccounts(accounts);
        broker.setJmsAuthentication("HARMONY");
        broker.setJmxAuthentication("HARMONY");
        broker.afterPropertiesSet();
        return broker;
    }
}
