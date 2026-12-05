package eu.domibus.core.clustering;

import eu.domibus.api.cluster.ClusterNodeIdentifierService;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.core.multitenancy.lock.SynchronizationService;
import eu.domibus.core.spring.DomibusApplicationContextListener;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Assigns this node its cluster node identifier before the first row is persisted. Every primary
 * key the application generates carries the node identifier in its node bits on a clustered
 * deployment, and the identifier generator reads it from the node service as it stands, so a row
 * persisted before the assignment would carry the node bits of an unassigned node. The assignment
 * runs in the current thread under the bootstrap lock the context listener's initialization also
 * takes, inside that lock's transaction, and returns only once the identifier is
 * confirmed. On a single node no identifier is assigned, because the generator uses none there.
 * A failure propagates: a node that cannot confirm its identifier must not persist anything.
 */
@Service
public class HarmonyClusterNodeAssignment {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(HarmonyClusterNodeAssignment.class);

    private final DomibusConfigurationService domibusConfigurationService;

    private final ClusterNodeIdentifierService clusterNodeIdentifierService;

    private final SynchronizationService synchronizationService;

    public HarmonyClusterNodeAssignment(DomibusConfigurationService domibusConfigurationService,
                                        ClusterNodeIdentifierService clusterNodeIdentifierService,
                                        SynchronizationService synchronizationService) {
        this.domibusConfigurationService = domibusConfigurationService;
        this.clusterNodeIdentifierService = clusterNodeIdentifierService;
        this.synchronizationService = synchronizationService;
    }

    /** Fetches or creates this node's identifier under the bootstrap lock on a clustered deployment. */
    public void assignNodeIdentifier() {
        if (!domibusConfigurationService.isClusterDeployment()) {
            LOG.debug("Single node deployment: no cluster node identifier is assigned");
            return;
        }
        synchronizationService.execute(clusterNodeIdentifierService::fetchOrCreateNodeId,
                DomibusApplicationContextListener.SYNC_LOCK_KEY, null);
        LOG.info("The cluster node identifier of this node is assigned");
    }
}
