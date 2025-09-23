package eu.domibus.core.pmode.provider.dynamicdiscovery;

import eu.domibus.api.model.DynamicDiscoveryValueSource;
import eu.domibus.api.model.UserMessage;

/**
 * @author Ioana Dragusanu (idragusa)
 * @since 3.2.5
 */
public interface DynamicDiscoveryService {

    EndpointInfo lookupInformation(String lookupCacheKey,
                                   final String dynamicDiscoveryIdentifierValue,
                                   final String dynamicDiscoveryIdentifierType,
                                   final String documentId,
                                   final String processId,
                                   final String processIdScheme);

    void clearDynamicDiscoveryClientCache();

    String getPartyIdType();
    String getResponderRole();

    String getLookupKeyCacheKeyForDynamicDiscovery(UserMessage userMessage, DynamicDiscoveryValueSource dynamicDiscoveryValueSource);

}
