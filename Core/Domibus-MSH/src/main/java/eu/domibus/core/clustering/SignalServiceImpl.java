package eu.domibus.core.clustering;

import eu.domibus.api.cluster.Command;
import eu.domibus.api.cluster.CommandProperty;
import eu.domibus.api.cluster.SignalService;
import eu.domibus.api.crypto.TlsMshCertificateListener;
import eu.domibus.api.jms.JMSManager;
import eu.domibus.api.jms.JMSMessageBuilder;
import eu.domibus.api.jms.JmsMessage;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.pki.DomibusCertificateListener;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.messaging.MessageConstants;
import jakarta.jms.Topic;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_DEPLOYMENT_CLUSTERED;

/**
 * Implementation for {@link SignalService}
 * We are using a {@JMS topic} implementation
 *
 * @author Catalin Enache
 * @since 4.1
 */
@Service
public class SignalServiceImpl implements SignalService {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(SignalServiceImpl.class);

    protected final JMSManager jmsManager;

    protected final Topic clusterCommandTopic;

    protected final DomainContextProvider domainContextProvider;

    protected final DomibusPropertyProvider domibusPropertyProvider;

    protected List<TlsMshCertificateListener> tlsMshCertificateListeners;

    protected List<DomibusCertificateListener> domibusCertificateListeners;

    public SignalServiceImpl(JMSManager jmsManager,
                             Topic clusterCommandTopic,
                             DomainContextProvider domainContextProvider,
                             DomibusPropertyProvider domibusPropertyProvider,
                             @Lazy//to avoid circular dependencies triggered by the listeners
                             List<TlsMshCertificateListener> tlsMshCertificateListeners,
                             @Lazy//to avoid circular dependencies triggered by the listeners
                             List<DomibusCertificateListener> domibusCertificateListeners) {
        this.jmsManager = jmsManager;
        this.clusterCommandTopic = clusterCommandTopic;
        this.domainContextProvider = domainContextProvider;
        this.domibusPropertyProvider = domibusPropertyProvider;
        this.tlsMshCertificateListeners = tlsMshCertificateListeners;
        this.domibusCertificateListeners = domibusCertificateListeners;
    }

    @Override
    public void signalTrustStoreUpdate(Domain domain) {
        LOG.debug("Signaling truststore update on [{}] domain", domain);

        Map<String, String> commandProperties = new HashMap<>();
        commandProperties.put(Command.COMMAND, Command.RELOAD_TRUSTSTORE);
        commandProperties.put(MessageConstants.DOMAIN, domain.getCode());

        sendMessage(commandProperties);

        // Notify local listeners
        if (CollectionUtils.isNotEmpty(domibusCertificateListeners)) {
            for (DomibusCertificateListener listener : domibusCertificateListeners) {
                try {
                    listener.onDomibusTrustStoreChanged(domain);
                } catch (Exception e) {
                    LOG.error("Error notifying DomibusCertificateListener [{}] for domain [{}]", listener.getClass().getName(), domain.getCode(), e);
                }
            }
        }
    }

    @Override
    public void signalKeyStoreUpdate(Domain domain) {
        LOG.debug("Signaling keystore update on [{}] domain", domain);

        Map<String, String> commandProperties = new HashMap<>();
        commandProperties.put(Command.COMMAND, Command.RELOAD_KEYSTORE);
        commandProperties.put(MessageConstants.DOMAIN, domain.getCode());

        sendMessage(commandProperties);
    }

    @Override
    public void signalPModeUpdate() {
        LOG.debug("Signaling PMode update on [{}] domain", domainContextProvider.getCurrentDomain().getCode());

        Map<String, String> commandProperties = new HashMap<>();
        commandProperties.put(Command.COMMAND, Command.RELOAD_PMODE);
        commandProperties.put(MessageConstants.DOMAIN, domainContextProvider.getCurrentDomain().getCode());

        sendMessage(commandProperties);
    }

    @Override
    public void signalDeletePmodeParties(List<String> partyNames) {
        if (CollectionUtils.isEmpty(partyNames)) {
            LOG.debug("Skip signaling of Pmode parties deletion: parties parameter is empty");
            return;
        }

        LOG.debug("Signaling delete of parties [{}] from Pmode for [{}] domain", partyNames, domainContextProvider.getCurrentDomain().getCode());

        Map<String, String> commandProperties = new HashMap<>();
        commandProperties.put(Command.COMMAND, Command.DELETE_PMODE_PARTIES);
        commandProperties.put(CommandProperty.PMODE_PARTY_NAMES, StringUtils.join(partyNames, ","));
        commandProperties.put(MessageConstants.DOMAIN, domainContextProvider.getCurrentDomain().getCode());

        sendMessage(commandProperties);
    }

    @Override
    public void signalDeleteFinalRecipientCache(List<String> finalRecipients) {
        if (CollectionUtils.isEmpty(finalRecipients)) {
            LOG.debug("Skip signaling of final recipient cache deletion: final recipients parameter is empty");
            return;
        }

        LOG.debug("Signaling delete of final recipients [{}] from cache for [{}] domain", finalRecipients, domainContextProvider.getCurrentDomain().getCode());

        Map<String, String> commandProperties = new HashMap<>();
        commandProperties.put(Command.COMMAND, Command.DELETE_FINAL_RECIPIENTS_CACHE);
        commandProperties.put(CommandProperty.FINAL_RECIPIENTS, StringUtils.join(finalRecipients, ","));
        commandProperties.put(MessageConstants.DOMAIN, domainContextProvider.getCurrentDomain().getCode());

        sendMessage(commandProperties);
    }

    @Override
    public void signalLoggingSetLevel(String name, String level) {

        Map<String, String> commandProperties = new HashMap<>();
        commandProperties.put(Command.COMMAND, Command.LOGGING_SET_LEVEL);
        commandProperties.put(CommandProperty.LOG_NAME, name);
        commandProperties.put(CommandProperty.LOG_LEVEL, level);

        sendMessage(commandProperties);
    }

    @Override
    public void signalLoggingReset() {

        Map<String, String> commandProperties = new HashMap<>();
        commandProperties.put(Command.COMMAND, Command.LOGGING_RESET);

        sendMessage(commandProperties);
    }

    @Override
    public void signalDomibusPropertyChange(String domainCode, String propertyName, String propertyValue) {
        LOG.debug("Signaling [{}] property change on [{}] domain", propertyName, domainCode);
        Map<String, String> commandProperties = new HashMap<>();
        commandProperties.put(Command.COMMAND, Command.DOMIBUS_PROPERTY_CHANGE);
        commandProperties.put(MessageConstants.DOMAIN, domainCode);
        commandProperties.put(CommandProperty.PROPERTY_NAME, propertyName);
        commandProperties.put(CommandProperty.PROPERTY_VALUE, propertyValue);

        sendMessage(commandProperties);
    }

    @Override
    public void sendMessage(Map<String, String> commandProperties) {
        if (!domibusPropertyProvider.getBooleanProperty(DOMIBUS_DEPLOYMENT_CLUSTERED)) {
            LOG.debug("No cluster deployment: no need to signal command [{}]", commandProperties.get(Command.COMMAND));
            return;
        }

        JmsMessage jmsMessage = JMSMessageBuilder.create().properties(commandProperties).build();

        // Sends a command message to topic cluster
        jmsManager.sendMessageToTopic(jmsMessage, clusterCommandTopic, true);
    }

    @Override
    public void signalMessageFiltersUpdated() {
        String domainCode = domainContextProvider.getCurrentDomain().getCode();

        signalOperation(domainCode, Command.MESSAGE_FILTER_UPDATE);
    }

    @Override
    public void signalSessionInvalidation(String userName) {
        LOG.debug("Signaling user session invalidation for user [{}]", userName);
        Map<String, String> commandProperties = new HashMap<>();
        commandProperties.put(Command.COMMAND, Command.USER_SESSION_INVALIDATION);
        commandProperties.put(CommandProperty.USER_NAME, userName);

        sendMessage(commandProperties);
    }

    @Override
    public void signalClearCaches() {
        Domain domain = domainContextProvider.getCurrentDomainSafely();
        String domainCode = domain == null ? null : domain.getCode();

        signalOperation(domainCode, Command.EVICT_CACHES);
    }

    @Override
    public void signalClear2LCCaches() {
        Domain domain = domainContextProvider.getCurrentDomainSafely();
        String domainCode = domain == null ? null : domain.getCode();

        signalOperation(domainCode, Command.EVICT_2LC_CACHES);
    }

    @Override
    public void signalTLSTrustStoreUpdate(Domain domain) {
        String domainCode = domain == null ? null : domain.getCode();
        signalOperation(domainCode, Command.RELOAD_TLS_TRUSTSTORE);

        // Notify local listeners
        if (CollectionUtils.isNotEmpty(tlsMshCertificateListeners)) {
            for (TlsMshCertificateListener listener : tlsMshCertificateListeners) {
                try {
                    listener.onTlsMshTrustStoreChanged(domain);
                } catch (Exception e) {
                    LOG.error("Error notifying TlsMshCertificateListener [{}] for domain [{}]", listener.getClass().getName(), domain.getCode(), e);
                }
            }
        }
    }

    @Override
    public void signalTLSGenericTrustStoreUpdate(Domain domain) {
        String domainCode = domain == null ? null : domain.getCode();
        signalOperation(domainCode, Command.RELOAD_TLS_GENERIC_TRUSTSTORE);
    }

    @Override
    public void signalDomainsAdded(String domainCode) {
        signalDomainOperation(domainCode, Command.DOMAIN_ADDED);
    }

    @Override
    public void signalDomainsRemoved(String domainCode) {
        signalDomainOperation(domainCode, Command.DOMAIN_REMOVED);
    }

    @Override
    public void signalPModePartyAdded(String partyName) {
        if (StringUtils.isEmpty(partyName)) {
            LOG.debug("Skip signaling of Pmode party added: party name parameter is empty");
            return;
        }

        LOG.debug("Signaling adding of party [{}] to Pmode for [{}] domain", partyName, domainContextProvider.getCurrentDomain().getCode());

        Map<String, String> commandProperties = new HashMap<>();
        commandProperties.put(Command.COMMAND, Command.ADD_PMODE_PARTY);
        commandProperties.put(CommandProperty.PMODE_PARTY_NAME, partyName);
        commandProperties.put(MessageConstants.DOMAIN, domainContextProvider.getCurrentDomain().getCode());

        sendMessage(commandProperties);
    }

    private void signalOperation(String domainCode, String command) {
        LOG.debug("Signaling [{}] command on [{}] domain", command, domainCode);

        Map<String, String> commandProperties = new HashMap<>();
        commandProperties.put(Command.COMMAND, command);
        commandProperties.put(MessageConstants.DOMAIN, domainCode);

        sendMessage(commandProperties);
    }

    private void signalDomainOperation(String domainCode, String command) {
        LOG.debug("Signaling [{}] command for [{}] domain", command, domainCode);

        Map<String, String> commandProperties = new HashMap<>();
        commandProperties.put(Command.COMMAND, command);
        commandProperties.put(CommandProperty.UPDATED_DOMAIN, domainCode);

        sendMessage(commandProperties);
    }
}
