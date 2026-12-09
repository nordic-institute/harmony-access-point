package eu.domibus.ext.services;

import java.io.InputStream;

/**
 * Service used for operations related with Domibus Configuration.
 *
 * @author Tiago Miguel
 * @since 4.0
 */
public interface DomibusConfigurationExtService {

    /**
     * Checks if Domibus runs in multi tenancy mode
     *
     * @return true if Domibus runs in multi tenancy mode
     */
    boolean isMultiTenantAware();

    boolean isSingleTenantAware();

    boolean isSecuredLoginRequired();

    String getConfigLocation();

    InputStream getResource(String location) throws Exception;

    boolean isClusterDeployment();
}
