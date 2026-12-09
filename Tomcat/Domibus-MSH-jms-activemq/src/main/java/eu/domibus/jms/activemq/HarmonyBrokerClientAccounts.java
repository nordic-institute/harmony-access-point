package eu.domibus.jms.activemq;

import eu.domibus.api.property.HarmonyPropertyProvenance;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.activemq.broker.BrokerService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.ACTIVE_MQ_JMXURL;

/**
 * What the Access Point's two clients present to the message broker the native factory
 * selected.
 *
 * <p>The factory's product is the single statement of which broker runs. A Harmony broker
 * answers, per channel, the account it installed where it installed one and the configured
 * account otherwise. Another embedded broker receives no Harmony authentication, so its
 * clients present the configured accounts and the start says so once. Beside an external
 * broker there is no broker object at all, and the configured accounts are presented in
 * silence.
 *
 * <p>The management client receives a Harmony-generated JMX account only for a DERIVED URL.
 * An explicit URL names a broker the operator chose, and the configured account is the only
 * one the client may present there.
 */
@Service
public class HarmonyBrokerClientAccounts {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(HarmonyBrokerClientAccounts.class);

    private final HarmonyEmbeddedBrokerService harmonyBroker;
    private final HarmonyBrokerAccounts accounts;
    private final HarmonyPropertyProvenance harmonyProvenance;

    public HarmonyBrokerClientAccounts(@Qualifier("brokerFactory") Object selectedBroker, HarmonyBrokerAccounts accounts,
                                       HarmonyPropertyProvenance harmonyProvenance) {
        this.harmonyBroker = selectedBroker instanceof HarmonyEmbeddedBrokerService harmony ? harmony : null;
        this.accounts = accounts;
        this.harmonyProvenance = harmonyProvenance;
        if (harmonyBroker == null && selectedBroker instanceof BrokerService) {
            LOG.warn("Harmony installs no authentication on the selected message broker and the Access Point clients present the configured credentials.");
        }
    }

    public String jmsPassword() {
        return harmonyBroker != null && harmonyBroker.installedJmsPassword() != null
                ? harmonyBroker.installedJmsPassword()
                : accounts.jmsPassword();
    }

    /**
     * The account the management client presents: the one Harmony installed, under a DERIVED
     * URL only, and otherwise the configured one, which may be absent.
     */
    HarmonyBrokerAccounts.JmxAccount jmxAccount() {
        boolean derivedUrl = harmonyProvenance.isDerived(ACTIVE_MQ_JMXURL);
        HarmonyBrokerAccounts.JmxAccount account = derivedUrl && jmxAuthenticatorInstalled()
                ? harmonyBroker.installedJmxAccount() : accounts.jmxAccount();
        if (!derivedUrl && account == null && jmxAuthenticatorInstalled()) {
            LOG.warn("JMX authentication is on for the embedded broker and no account is set: the monitoring client presents no credentials to the explicit JMX URL");
        }
        return account;
    }

    private boolean jmxAuthenticatorInstalled() {
        return harmonyBroker != null && harmonyBroker.installedJmxAccount() != null;
    }
}
