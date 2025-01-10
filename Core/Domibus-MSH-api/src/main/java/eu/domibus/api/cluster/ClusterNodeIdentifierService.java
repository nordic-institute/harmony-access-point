package eu.domibus.api.cluster;

/**
 * @author Ion Perpegel
 * @since 5.2
 */
public interface ClusterNodeIdentifierService {

    public void fetchOrCreateNodeId();

    public int getNodeId();

    int getNodeIdLength();
}
