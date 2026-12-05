package eu.domibus.tomcat;

import eu.domibus.api.property.DomibusPropertyMetadata;
import eu.domibus.api.property.DomibusPropertyMetadata.Type;
import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;

import java.util.Arrays;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * @author Ion Perpegel
 * @since 4.2
 * <p>
 * Property manager for the Tomcat servers specific properties.
 */
public class TomcatCommonPropertyMetadataManager implements DomibusPropertyMetadataManagerSPI {

    String module;

    public TomcatCommonPropertyMetadataManager(String module) {
        this.module = module;
    }

    private Map<String, DomibusPropertyMetadata> knownProperties = Arrays.asList(

            DomibusPropertyMetadata.getReadOnlyGlobalProperty(DOMIBUS_DATASOURCE_DRIVER_CLASS_NAME, Type.CLASS),
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(DOMIBUS_DATASOURCE_URL, Type.URI),
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(DOMIBUS_DATASOURCE_USER),
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(DOMIBUS_DATASOURCE_PASSWORD, Type.PASSWORD, true),
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(DOMIBUS_DATASOURCE_MAX_LIFETIME, Type.NUMERIC),
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(DOMIBUS_DATASOURCE_MAX_POOL_SIZE, Type.NUMERIC),
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(DOMIBUS_DATASOURCE_CONNECTION_TIMEOUT, Type.NUMERIC),
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(DOMIBUS_DATASOURCE_IDLE_TIMEOUT, Type.NUMERIC),
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(DOMIBUS_DATASOURCE_MINIMUM_IDLE, Type.NUMERIC),
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(DOMIBUS_DATASOURCE_POOL_NAME, Type.STRING),
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(DOMIBUS_DATASOURCE_JNDI_NAME, Type.STRING),

            DomibusPropertyMetadata.getReadOnlyGlobalProperty(DOMIBUS_DATASOURCE_REPLICA_DRIVER_CLASS_NAME, Type.CLASS),
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(DOMIBUS_DATASOURCE_REPLICA_URL, Type.URI),
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(DOMIBUS_DATASOURCE_REPLICA_USER),
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(DOMIBUS_DATASOURCE_REPLICA_PASSWORD, Type.PASSWORD, true),
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(DOMIBUS_DATASOURCE_REPLICA_MAX_LIFETIME, Type.NUMERIC),
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(DOMIBUS_DATASOURCE_REPLICA_MAX_POOL_SIZE, Type.NUMERIC),
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(DOMIBUS_DATASOURCE_REPLICA_CONNECTION_TIMEOUT, Type.NUMERIC),
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(DOMIBUS_DATASOURCE_REPLICA_IDLE_TIMEOUT, Type.NUMERIC),
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(DOMIBUS_DATASOURCE_REPLICA_MINIMUM_IDLE, Type.NUMERIC),
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(DOMIBUS_DATASOURCE_REPLICA_POOL_NAME, Type.STRING),
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(DOMIBUS_DATASOURCE_REPLICA_JNDI_NAME, Type.STRING),

            DomibusPropertyMetadata.getReadOnlyGlobalProperty(DOMIBUS_QUARTZ_DATASOURCE_DRIVER_CLASS_NAME, Type.CLASS),
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(DOMIBUS_QUARTZ_DATASOURCE_URL, Type.URI),
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(DOMIBUS_QUARTZ_DATASOURCE_USER),
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(DOMIBUS_QUARTZ_DATASOURCE_PASSWORD, Type.PASSWORD, true),
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(DOMIBUS_QUARTZ_DATASOURCE_MAX_LIFETIME, Type.NUMERIC),
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(DOMIBUS_QUARTZ_DATASOURCE_MAX_POOL_SIZE, Type.NUMERIC),
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(DOMIBUS_QUARTZ_DATASOURCE_CONNECTION_TIMEOUT, Type.NUMERIC),
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(DOMIBUS_QUARTZ_DATASOURCE_IDLE_TIMEOUT, Type.NUMERIC),
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(DOMIBUS_QUARTZ_DATASOURCE_MINIMUM_IDLE, Type.NUMERIC),
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(DOMIBUS_QUARTZ_DATASOURCE_POOL_NAME, Type.STRING),
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(DOMIBUS_QUARTZ_DATASOURCE_JNDI_NAME, Type.STRING),

            DomibusPropertyMetadata.getReadOnlyGlobalProperty(DOMIBUS_JMS_CONNECTION_FACTORY_MAX_POOL_SIZE, Type.NUMERIC, module),

            DomibusPropertyMetadata.getReadOnlyGlobalProperty(ACTIVE_MQ_BROKER_HOST, module), //cannot find the usage
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(ACTIVE_MQ_BROKER_NAME, Type.COMMA_SEPARATED_LIST, module), //move the usage from xml ?
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(ACTIVE_MQ_EMBEDDED_CONFIGURATION_FILE, Type.URI, module),
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(ACTIVE_MQ_JMXURL, Type.COMMA_SEPARATED_LIST, module), //move the usage from xml ?
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(ACTIVE_MQ_JMX_USER, Type.COMMA_SEPARATED_LIST, module),
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(ACTIVE_MQ_JMX_PASSWORD, Type.PASSWORD, true, module),
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(ACTIVE_MQ_CONNECTOR_PORT, Type.NUMERIC, module), //move the usage from xml ?
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(ACTIVE_MQ_TRANSPORT_CONNECTOR_URI, Type.URI, module), //move the usage from xml ?
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(ACTIVE_MQ_USERNAME, module), //move the usage from xml ?
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(ACTIVE_MQ_PASSWORD, Type.PASSWORD, true, module), //move the usage from xml ?
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(ACTIVE_MQ_PERSISTENT, Type.BOOLEAN, module), //move the usage from xml ?
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(ACTIVE_MQ_CONNECTION_CLOSE_TIMEOUT, Type.NUMERIC, module), //move the usage from xml ?
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(ACTIVE_MQ_CONNECTION_CONNECT_RESPONSE_TIMEOUT, Type.NUMERIC, module), //move the usage from xml ?
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(ACTIVE_MQ_TLS_MODE, module),
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(ACTIVE_MQ_TLS_CA_FILE, module),
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(ACTIVE_MQ_TLS_KEY_STORE, module),
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(ACTIVE_MQ_TLS_KEY_STORE_PASSWORD, Type.PASSWORD, true, module),
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(ACTIVE_MQ_JMX_TLS_MODE, module),
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(ACTIVE_MQ_JMX_TLS_CA_FILE, module),
            DomibusPropertyMetadata.getReadOnlyGlobalProperty(ACTIVE_MQ_JMX_AUTHENTICATION, Type.BOOLEAN, module)
    ).stream().collect(Collectors.toMap(DomibusPropertyMetadata::getName, Function.identity()));

    @Override
    public Map<String, DomibusPropertyMetadata> getKnownProperties() {
        return knownProperties;
    }

    @Override
    public boolean hasKnownProperty(String name) {
        return getKnownProperties().containsKey(name);
    }
}
