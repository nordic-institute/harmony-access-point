package eu.domibus.jms.activemq;

import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.activemq.security.AuthenticationUser;
import org.apache.activemq.security.SimpleAuthenticationPlugin;
import org.apache.activemq.xbean.XBeanBrokerService;
import org.apache.commons.lang3.ArrayUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.InitializingBean;

import javax.management.remote.JMXConnectorServer;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The embedded message broker as its configuration declares it, with the authentication of the
 * channels that configuration assigns to Harmony installed before the native initialization.
 *
 * <p>The configuration names this type as its root element and sets three inputs on it: the
 * configured accounts, by reference to the parent context's bean, and one choice per channel,
 * {@code HARMONY} or {@code OPERATOR}. Under {@code HARMONY} the broker installs that channel's
 * authentication itself and generates a secret for this start when none is configured. Under
 * {@code OPERATOR} the channel stays exactly as the configuration declares it.
 *
 * <p>Secrets travel as objects. No account value is XML text, a bean definition value or a
 * placeholder, which is what keeps every byte of a configured secret usable. The JMX
 * authentication flag carries a value only beside the embedded broker, so it is asked for here,
 * while a JMX channel under {@code HARMONY} is composed, and nowhere earlier.
 *
 * <p>The native initialization, the start and the stop are the parent class's. The composition
 * happens once, on the first initialization callback, whatever else the configuration registers.
 */
public class HarmonyEmbeddedBrokerService extends XBeanBrokerService implements InitializingBean, DisposableBean {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(HarmonyEmbeddedBrokerService.class);

    private static final String JMS_ATTRIBUTE = "jmsAuthentication";
    private static final String JMX_ATTRIBUTE = "jmxAuthentication";
    private static final String GENERATED_JMX_USERNAME = "harmony-ap";
    private static final String USERS_GROUP = "users";

    private enum Authentication { HARMONY, OPERATOR }

    private HarmonyBrokerAccounts accounts;
    private String jmsAuthentication;
    private String jmxAuthentication;
    private boolean composed;
    private String installedJmsPassword;
    private HarmonyBrokerAccounts.JmxAccount installedJmxAccount;

    public void setAccounts(HarmonyBrokerAccounts accounts) {
        this.accounts = accounts;
    }

    public void setJmsAuthentication(String jmsAuthentication) {
        this.jmsAuthentication = jmsAuthentication;
    }

    public void setJmxAuthentication(String jmxAuthentication) {
        this.jmxAuthentication = jmxAuthentication;
    }

    @Override
    public void afterPropertiesSet() throws Exception {
        if (!composed) {
            compose();
            composed = true;
        }
        super.afterPropertiesSet();
    }

    /** The password the installed JMS authentication checks, null when Harmony installed none. */
    String installedJmsPassword() {
        return installedJmsPassword;
    }

    /** The account the installed JMX authenticator checks, null when Harmony installed none. */
    HarmonyBrokerAccounts.JmxAccount installedJmxAccount() {
        return installedJmxAccount;
    }

    /** Every refusal comes before the first generation, so a refused start settles no secret. */
    private void compose() {
        if (accounts == null) {
            throw new IllegalStateException("The HarmonyEmbeddedBrokerService element needs accounts set to a reference to the harmonyBrokerAccounts bean.");
        }
        Authentication jms = choice(jmsAuthentication, JMS_ATTRIBUTE);
        Authentication jmx = choice(jmxAuthentication, JMX_ATTRIBUTE);
        boolean protectJmxConnector = jmx == Authentication.HARMONY && jmxConnectorToProtect();
        if (protectJmxConnector && managementContextHasAuthenticator()) {
            throw new IllegalStateException("The management context of the embedded message broker already carries a JMX authenticator while jmxAuthentication is HARMONY: remove that authenticator or set jmxAuthentication to OPERATOR.");
        }
        if (jms == Authentication.HARMONY) {
            installJmsAuthentication();
        }
        if (protectJmxConnector) {
            installJmxAuthentication();
        }
    }

    private static Authentication choice(String value, String attribute) {
        for (Authentication candidate : Authentication.values()) {
            if (candidate.name().equals(value)) {
                return candidate;
            }
        }
        throw new IllegalStateException("The HarmonyEmbeddedBrokerService element needs " + attribute + " set to HARMONY or OPERATOR.");
    }

    private boolean jmxConnectorToProtect() {
        if (!accounts.jmxAuthenticationEnabled()) {
            return false;
        }
        if (!isUseJmx()) {
            LOG.warn("JMX authentication is selected but JMX is disabled on the embedded broker, HARMONY_BROKER_JMX_ENABLED=false: there is no connector to protect");
            return false;
        }
        return true;
    }

    private boolean managementContextHasAuthenticator() {
        Map<String, ?> environment = getManagementContext().getEnvironment();
        return environment != null && environment.containsKey(JMXConnectorServer.AUTHENTICATOR);
    }

    private void installJmsAuthentication() {
        String password = StringUtils.isNotEmpty(accounts.jmsPassword()) ? accounts.jmsPassword() : accounts.generatePassword();
        SimpleAuthenticationPlugin plugin = new SimpleAuthenticationPlugin(
                List.of(new AuthenticationUser(accounts.jmsUsername(), password, USERS_GROUP)));
        plugin.setAnonymousAccessAllowed(false);
        setPlugins(ArrayUtils.addFirst(getPlugins(), plugin));
        installedJmsPassword = password;
        LOG.debug("Installed the JMS authentication of user [{}] on the embedded message broker", accounts.jmsUsername());
    }

    private void installJmxAuthentication() {
        HarmonyBrokerAccounts.JmxAccount account = accounts.jmxAccount() != null
                ? accounts.jmxAccount()
                : new HarmonyBrokerAccounts.JmxAccount(GENERATED_JMX_USERNAME, accounts.generatePassword());
        Map<String, Object> environment = new HashMap<>();
        if (getManagementContext().getEnvironment() != null) {
            environment.putAll(getManagementContext().getEnvironment());
        }
        environment.put(JMXConnectorServer.AUTHENTICATOR, new HarmonyEmbeddedJmxAuthentication(account.username(), account.password()));
        getManagementContext().setEnvironment(environment);
        installedJmxAccount = account;
        LOG.debug("Installed the JMX authentication of account [{}] on the embedded message broker's management connector", account.username());
    }
}
