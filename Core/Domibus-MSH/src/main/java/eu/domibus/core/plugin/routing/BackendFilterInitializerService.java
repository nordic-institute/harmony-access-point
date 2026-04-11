package eu.domibus.core.plugin.routing;

import eu.domibus.api.multitenancy.*;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.security.AuthRole;
import eu.domibus.api.security.AuthUtils;
import eu.domibus.core.exception.ConfigurationException;
import eu.domibus.core.plugin.BackendConnectorProvider;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * @author Cosmin Baciu
 * @since 4.2
 */
@Service
public class BackendFilterInitializerService implements DomainsAware {

    public static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(BackendFilterInitializerService.class);

    protected DomibusPropertyProvider domibusPropertyProvider;
    protected BackendConnectorProvider backendConnectorProvider;
    protected AuthUtils authUtils;
    protected DomibusTaskExecutor domainTaskExecutor;
    protected DomainService domainService;
    protected RoutingService routingService;

    public BackendFilterInitializerService(DomibusPropertyProvider domibusPropertyProvider,
                                           BackendConnectorProvider backendConnectorProvider,
                                           AuthUtils authUtils,
                                           DomibusTaskExecutor domainTaskExecutor,
                                           DomainService domainService,
                                           RoutingService routingService) {
        this.domibusPropertyProvider = domibusPropertyProvider;
        this.backendConnectorProvider = backendConnectorProvider;
        this.authUtils = authUtils;
        this.domainTaskExecutor = domainTaskExecutor;
        this.domainService = domainService;
        this.routingService = routingService;
    }

    /**
     * Updates the backend filters from the database based on the configured plugins
     */
    public void updateMessageFilters() {
        LOG.info("Checking and updating the configured plugins");

        if (CollectionUtils.isEmpty(backendConnectorProvider.getBackendConnectors())) {
            throw new ConfigurationException("No Plugin available! Please configure at least one backend plugin in order to run domibus");
        }

        if (domibusPropertyProvider.isSingleTenantAware()) {
            LOG.info("Creating plugin backend filters in single tenancy environment");
            authUtils.runWithDomibusSecurityContext(routingService::createBackendFilters, AuthRole.ROLE_ADMIN, true);
            LOG.info("Finished checking and updating the configured plugins");
            return;
        }

        LOG.info("Creating plugin backend filters in multi tenancy environment");
        // multitenancy
        final List<Domain> domains = domainService.getDomains();
        createBackendFilters(domains);

        LOG.info("Finished checking and updating the configured plugins");
    }

    @Override
    public void onDomainAdded(final Domain domain) {
        createBackendFilters(domain);
    }

    @Override
    public void onDomainRemoved(Domain domain) {
        // todo nothing for now; should we?
    }

    protected void createBackendFilters(List<Domain> domains) {
        LOG.info("Checking and updating the configured plugins for all the domains in MultiTenancy environment");
        for (Domain domain : domains) {
            createBackendFilters(domain);
        }
        LOG.info("Finished checking and updating the configured plugins for all the domains in MultiTenancy environment");
    }

    protected void createBackendFilters(Domain domain) {
        LOG.info("Checking and updating the configured plugins for domain [{}]", domain);

        Runnable wrappedCreateBackendFilters = () -> authUtils.runWithDomibusSecurityContext(routingService::createBackendFilters, AuthRole.ROLE_AP_ADMIN, true);
        //wait 3 minutes to complete the task; the actual execution of the business logic is fast but
        //sometime at server startup it might take a while to have enough threads available
        domainTaskExecutor.submit(wrappedCreateBackendFilters, domain, ExecutorWaitPolicy.WAIT, 3L, TimeUnit.MINUTES);

        LOG.info("Finished checking and updating the configured plugins for domain [{}]", domain);
    }

    protected void removeBackendFilters(Domain domain) {
        Runnable task = () -> authUtils.runWithDomibusSecurityContext(routingService::removeBackendFilters, AuthRole.ROLE_AP_ADMIN, true);
        domainTaskExecutor.submit(task, domain, ExecutorWaitPolicy.WAIT, 3L, TimeUnit.MINUTES);
    }
}
