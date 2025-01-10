package eu.domibus.core.clustering;

import eu.domibus.api.cluster.ClusterNodeIdentifierService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.server.ServerInfoService;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.RandomUtils;
import org.apache.commons.lang3.StringUtils;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.persistence.PersistenceException;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_CLUSTER_NODE_ID_LENGTH;

/**
 * @author Ion Perpegel
 * @since 5.2
 */
@Service
public class ClusterNodeIdentifierServiceImpl implements ClusterNodeIdentifierService {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(ClusterNodeIdentifierServiceImpl.class);

    private final ClusterNodeIdentifierDao clusterNodeIdentifierDao;

    private final ServerInfoService serverInfoService;

    private final DomibusPropertyProvider domibusPropertyProvider;

    private int nodeId;

    public ClusterNodeIdentifierServiceImpl(ClusterNodeIdentifierDao clusterNodeIdentifierDao,
                                            ServerInfoService serverInfoService, DomibusPropertyProvider domibusPropertyProvider) {
        this.clusterNodeIdentifierDao = clusterNodeIdentifierDao;
        this.serverInfoService = serverInfoService;
        this.domibusPropertyProvider = domibusPropertyProvider;
    }

    @Override
    @Transactional
    public void fetchOrCreateNodeId() {
        String nodeName = serverInfoService.getServerName();
        nodeId = getOrCreate(nodeName);
    }

    @Override
    public int getNodeId() {
        return nodeId;
    }

    @Override
    public int getNodeIdLength() {
        return domibusPropertyProvider.getIntegerProperty(DOMIBUS_CLUSTER_NODE_ID_LENGTH);
    }

    private Integer getOrCreate(String nodeName) {
        ClusterNodeIdentifierEntity entity = clusterNodeIdentifierDao.findByNodeName(nodeName);
        if (entity != null) {
            LOG.debug("Node with name [{}] exists", nodeName);
            return entity.getNodeId();
        }
        Integer newId = create(nodeName, 10);
        return newId;
    }

    private Integer create(String nodeName, int attemptNo) {
        LOG.info("Creating new id for node [{}]", nodeName);
        int nodeId = getNewId();
        ClusterNodeIdentifierEntity entity = new ClusterNodeIdentifierEntity();
        entity.setNodeName(nodeName);
        entity.setNodeId(nodeId);
        try {
            clusterNodeIdentifierDao.create(entity);
            return nodeId;
        } catch (PersistenceException | DataIntegrityViolationException e) {
            return handlePersistenceException(nodeName, nodeId, attemptNo, e);
        } catch (Exception e) {
            throw new IllegalStateException("Could not insert node id [" + nodeId + "] for node [" + nodeName + "]", e);
        }
    }

    private Integer handlePersistenceException(String nodeName, int nodeId, int attemptNo, RuntimeException ex) {
        // ignore the exception only if the unique constraint was violated; throw in other cases
        if (ex.getCause() instanceof ConstraintViolationException) {
            final String constraintName = ((ConstraintViolationException) ex.getCause()).getConstraintName();
            // possible unique constraint names:
            // test_domain1.pk_cluster_node_id_INDEX_A (in h2)
            // TB_CLUSTER_NODE_ID.PK_CLUSTER_NODE_ID (in mysql)
            if (StringUtils.containsIgnoreCase(constraintName, ".PK_CLUSTER")) {
                if (attemptNo > 10) {
                    throw new IllegalStateException("Could not insert node id [" + nodeId + "] for node [" + nodeName + "] because it already exists. Giving up.", ex);
                }
                LOG.info("Could not insert node id [{}] for node [{}] because it already exists. Retrying [{}] time.", nodeId, nodeName, attemptNo + 1, ex);
                return create(nodeName, attemptNo + 1);
            }
        }
        throw ex;
    }

    private int getNewId() {
        double max = Math.pow(2, getNodeIdLength());
        return RandomUtils.nextInt(0, (int) max);
    }
}
