package eu.domibus.jms.activemq;

import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.jms.DomibusJMSException;
import eu.domibus.api.property.DomibusPropertyException;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.activemq.broker.jmx.BrokerViewMBean;
import org.apache.activemq.broker.jmx.QueueViewMBean;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import jakarta.annotation.PostConstruct;
import javax.management.MBeanServerConnection;
import javax.management.ObjectName;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;

/**
 * Connection manager that handles reconnections in case of a Master-Slave ActiveMQ cluster.
 *
 * @author Sebastian-Ion TINCU
 * @since 5.0.1
 */
@Service
public class DomibusJMSActiveMQConnectionManager {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(DomibusJMSActiveMQConnectionManager.class);

    private final List<DomibusJMSActiveMQBroker> brokerCluster = new ArrayList<>();

    private final DomibusPropertyProvider domibusPropertyProvider;
    private final HarmonyBrokerClientAccounts clientAccounts;

    private final ObjectProvider<MBeanServerConnection> mBeanServerConnections;

    private final ObjectProvider<BrokerViewMBean> mBeanProxyFactoryBeans;

    private final ObjectProvider<DomibusJMSActiveMQBroker> domibusJMSActiveMQBrokers;

    /**
     * The management TLS collaborator is a constructor dependency and nothing more: it installs
     * the management posture before the first RMI socket the brokers below open, and that order
     * is guaranteed only while this constructor names it.
     */
    public DomibusJMSActiveMQConnectionManager(DomibusPropertyProvider domibusPropertyProvider,
                                               ObjectProvider<MBeanServerConnection> mBeanServerConnections,
                                               ObjectProvider<BrokerViewMBean> mBeanProxyFactoryBeans,
                                               ObjectProvider<DomibusJMSActiveMQBroker> domibusJMSActiveMQBrokers,
                                               HarmonyBrokerManagementTls harmonyBrokerManagementTls,
                                               HarmonyBrokerClientAccounts clientAccounts) {
        this.domibusPropertyProvider = domibusPropertyProvider;
        this.clientAccounts = clientAccounts;
        this.mBeanServerConnections = mBeanServerConnections;
        this.mBeanProxyFactoryBeans = mBeanProxyFactoryBeans;
        this.domibusJMSActiveMQBrokers = domibusJMSActiveMQBrokers;
    }

    @PostConstruct
    public void init() {
        List<String> serviceUrls = domibusPropertyProvider.getCommaSeparatedPropertyValues(ACTIVE_MQ_JMXURL);
        LOG.info("Configured serviceUrls {}", serviceUrls);

        List<String> brokerNames = domibusPropertyProvider.getCommaSeparatedPropertyValues(ACTIVE_MQ_BROKER_NAME);
        LOG.info("Configured brokerNames {}", brokerNames);

        HarmonyBrokerAccounts.JmxAccount account = clientAccounts.jmxAccount();
        String username = account == null ? null : account.username();
        String password = account == null ? null : account.password();

        if (brokerNames.isEmpty()) {
            LOG.debug("At least one ActiveMQ broker configuration is required");
            throw new DomibusPropertyException("At least one ActiveMQ broker configuration is required");
        }

        if (serviceUrls.size() != brokerNames.size()) {
            LOG.debug("The number of ActiveMQ service URLs [{}] is different than the number of broker names [{}]", serviceUrls.size(), brokerNames.size());
            throw new DomibusPropertyException("The number of ActiveMQ service URLs is different than the number of broker names");
        }

        IntStream.range(0, brokerNames.size())
                .forEach(index -> {
                    String serviceUrl = serviceUrls.get(index);
                    String brokerName = brokerNames.get(index);

                    LOG.trace("Creating an ActiveMQ broker using the service URL [{}] and the broker name [{}]", serviceUrl, brokerName);
                    brokerCluster.add(domibusJMSActiveMQBrokers.getObject(brokerName, serviceUrl, username, password, mBeanServerConnections, mBeanProxyFactoryBeans));
                });
    }

    public Map<String, ObjectName> getQueueMap() {
        return getMasterDomibusActiveMQBroker().getQueueMap();
    }

    public QueueViewMBean getQueueViewMBean(ObjectName name) {
        return getMasterDomibusActiveMQBroker().getQueueViewMBean(name);
    }

    public QueueViewMBean getQueueViewMBean(String name) {
        return getMasterDomibusActiveMQBroker().getQueueViewMBean(name);
    }

    public DomibusJMSActiveMQBroker getMasterDomibusActiveMQBroker() {
        if (brokerCluster.isEmpty()) {
            LOG.debug("At least one ActiveMQ broker instance is required");
            throw new DomibusJMSException(DomibusCoreErrorCode.DOM_001, "At least one ActiveMQ broker instance is required");
        }

        Optional<DomibusJMSActiveMQBroker> domibusActiveMQBroker = brokerCluster.stream()
                .filter(DomibusJMSActiveMQBroker::isOnline)
                .filter(this::isMasterSafely)
                .findFirst();

        return domibusActiveMQBroker.orElseThrow(() -> {
            LOG.debug("No master ActiveMQ broker available at this time");

            refreshBrokerCluster();

            return new DomibusJMSException(DomibusCoreErrorCode.DOM_001, "No master ActiveMQ broker available");
        });
    }

    private void refreshBrokerCluster() {
        LOG.debug("Refreshing broker cluster");
        brokerCluster.forEach(DomibusJMSActiveMQBroker::refresh);
    }

    private boolean isMasterSafely(DomibusJMSActiveMQBroker currentBroker) {
        boolean master = false;
        try {
            master = currentBroker.isMaster();
        } catch(Throwable e) { // NOSONAR: org.springframework.jmx.access.MBeanClientInterceptor.doInvoke(MethodInvocation) throws Throwable
            LOG.warn("Treating the current broker [{}] as slave because it is not reachable" , currentBroker.getBrokerDetails(), e);
            currentBroker.setOffline();
        }
        return master;
    }
}
