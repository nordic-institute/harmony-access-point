package eu.domibus.core.pmode;

import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.model.DynamicDiscoveryValueSource;
import eu.domibus.api.model.NotificationStatus;
import eu.domibus.api.model.UserMessage;
import eu.domibus.api.pmode.*;
import eu.domibus.api.pmode.domain.LegConfiguration;
import eu.domibus.api.pmode.domain.ReceptionAwareness;
import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.pmode.provider.PModeProvider;
import eu.domibus.core.pmode.provider.dynamicdiscovery.DynamicDiscoveryLookupService;
import eu.domibus.core.pmode.validation.PModeValidationHelper;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.messaging.PModeMismatchException;
import eu.domibus.messaging.XmlProcessingException;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * @author Cosmin Baciu
 * @since 3.3
 */
@Service
public class PModeDefaultService implements PModeService {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(PModeDefaultService.class);

    private final PModeProvider pModeProvider;

    private final PModeValidationHelper pModeValidationHelper;

    protected final DomibusPropertyProvider domibusPropertyProvider;

    private final DynamicDiscoveryLookupService dynamicDiscoveryLookupService;

    public PModeDefaultService(PModeProvider pModeProvider,
                               PModeValidationHelper pModeValidationHelper,
                               DomibusPropertyProvider domibusPropertyProvider,
                               DynamicDiscoveryLookupService dynamicDiscoveryLookupService) {
        this.pModeProvider = pModeProvider;
        this.pModeValidationHelper = pModeValidationHelper;
        this.domibusPropertyProvider = domibusPropertyProvider;
        this.dynamicDiscoveryLookupService = dynamicDiscoveryLookupService;
    }

    @Override
    @Transactional
    public LegConfiguration getLegConfiguration(String legName) {
        eu.domibus.common.model.configuration.LegConfiguration legConfigurationEntity = pModeProvider.getLegConfigurationByName(legName);
        return convert(legConfigurationEntity);
    }

    @Override
    public byte[] getPModeFile(long id) {
        return pModeProvider.getPModeFile(id);
    }

    @Override
    public PModeArchiveInfo getCurrentPMode() {
        return pModeProvider.getCurrentPmode();
    }

    @Transactional
    @Override
    public List<ValidationIssue> updatePModeFile(byte[] bytes, String description) throws PModeValidationException {
        try {
            return pModeProvider.updatePModes(bytes, description);
        } catch (XmlProcessingException e) {
            LOG.warn("Xml processing issue while trying to upload pmode with description [{}]", description, e);
            throw pModeValidationHelper.getPModeValidationException(e, "Failed to upload the PMode file due to: ");
        }
    }

    @Override
    public String findPartyName(String partyId, String partyIdType) {
        try {
            return pModeProvider.findPartyName(partyId, partyIdType);
        } catch (EbMS3Exception e) {
            throw new PModeException(DomibusCoreErrorCode.DOM_001, "Could not find party for id:[" + partyId + "] and type:[" + partyIdType + "]", e);
        }

    }

    @Override
    public String findActionName(String action) {
        try {
            return pModeProvider.findActionName(action);
        } catch (PModeException e) {
            throw new PModeException(DomibusCoreErrorCode.DOM_001, "Could not find action for value:[" + action + "]", e);
        }
    }

    @Override
    public String findServiceName(String service, String serviceType) {
        try {
            return pModeProvider.findServiceName(service, serviceType);
        } catch (PModeMismatchException e) {
            throw new PModeException(DomibusCoreErrorCode.DOM_001, "Could not find service:[" + service + "] with type:[" + serviceType + "]", e);
        }
    }

    @Override
    public String findMpcName(String mpc) {
        try {
            return pModeProvider.findMpcName(mpc);
        } catch (PModeMismatchException e) {
            throw new PModeException(DomibusCoreErrorCode.DOM_001, "Could not find mpc:[" + mpc + "]", e);
        }

    }

    protected LegConfiguration convert(eu.domibus.common.model.configuration.LegConfiguration legConfigurationEntity) {
        if (legConfigurationEntity == null) {
            return null;
        }
        final LegConfiguration result = new LegConfiguration();
        result.setReceptionAwareness(convert(legConfigurationEntity.getReceptionAwareness()));
        return result;
    }

    protected ReceptionAwareness convert(eu.domibus.common.model.configuration.ReceptionAwareness receptionAwarenessEntity) {
        if (receptionAwarenessEntity == null) {
            return null;
        }
        ReceptionAwareness result = new ReceptionAwareness();
        result.setDuplicateDetection(receptionAwarenessEntity.getDuplicateDetection());
        result.setName(receptionAwarenessEntity.getName());
        result.setRetryCount(receptionAwarenessEntity.getRetryCount());
        result.setRetryTimeout(receptionAwarenessEntity.getRetryTimeout());
        return result;
    }

    public NotificationStatus getNotificationStatus(eu.domibus.common.model.configuration.LegConfiguration legConfiguration) {
        return legConfiguration.getErrorHandling().isBusinessErrorNotifyProducer() ? NotificationStatus.REQUIRED : NotificationStatus.NOT_REQUIRED;
    }

    @Override
    public String getReceiverPartyEndpoint(String partyName, String partyEndpoint, boolean isDynamicParty, String finalRecipient, DynamicDiscoveryValueSource dynamicDiscoveryValueSource) {
        final boolean useDynamicDiscovery = BooleanUtils.isTrue(domibusPropertyProvider.getBooleanProperty(DomibusPropertyMetadataManagerSPI.DOMIBUS_DYNAMICDISCOVERY_USE_DYNAMIC_DISCOVERY));
        if (useDynamicDiscovery && isDynamicParty) {
            if (DynamicDiscoveryValueSource.PARTY_TO == dynamicDiscoveryValueSource) {
                LOG.debug("Dynamic discovery is enabled and the dynamic discovery value source is PARTY_TO, using the party endpoint [{}]", partyEndpoint);
                return partyEndpoint;
            }

            //try to get the party URL from the cached final participant URLs
            String finalRecipientAPUrl = dynamicDiscoveryLookupService.getEndpointURL(finalRecipient);

            if (StringUtils.isNotBlank(finalRecipientAPUrl)) {
                LOG.debug("Determined from cache the endpoint URL [{}] for party [{}] and final recipient [{}]", finalRecipientAPUrl, partyName, finalRecipient);
                return finalRecipientAPUrl;
            }
        }
        //in case of dynamic discovery (if above the URL was not determined based on the final recipient), we default to the endpoint from the PMode which is added dynamically at runtime
        final String receiverPartyEndpoint = partyEndpoint;
        LOG.debug("Determined from PMode the endpoint URL [{}] for party [{}]", receiverPartyEndpoint, partyName);
        return receiverPartyEndpoint;
    }

    @Override
    public String findProcessingType(UserMessage userMessage) throws EbMS3Exception {
        return pModeProvider.findProcessingType(userMessage).name();
    }
}
