package eu.domibus.api.property;

import eu.domibus.api.multitenancy.Domain;

import java.io.InputStream;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;

/**
 * @author Cosmin Baciu
 * @since 3.3
 */
public interface DomibusConfigurationService {

    String CLUSTER_DEPLOYMENT = DOMIBUS_DEPLOYMENT_CLUSTERED;
    String EXTERNAL_AUTH_PROVIDER = DOMIBUS_SECURITY_EXT_AUTH_PROVIDER_ENABLED;
    String PAYLOAD_ENCRYPTION_PROPERTY = DOMIBUS_PAYLOAD_ENCRYPTION_ACTIVE;
    String PASSWORD_ENCRYPTION_ACTIVE_PROPERTY = DOMIBUS_PASSWORD_ENCRYPTION_ACTIVE; //NOSONAR

    String getConfigLocation();

    boolean isClusterDeployment();

    DataBaseEngine getDataBaseEngine();

    boolean isMultiTenantAware();

    boolean isSingleTenantAware();

    String getConfigurationFileName();

    String getConfigurationFileName(Domain domain);

    InputStream getResource(String location) throws Exception;

    String getSuperConfigurationFileName();
}
