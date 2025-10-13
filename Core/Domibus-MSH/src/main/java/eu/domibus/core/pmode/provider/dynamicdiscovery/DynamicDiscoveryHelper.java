package eu.domibus.core.pmode.provider.dynamicdiscovery;

import eu.domibus.api.model.PartyId;
import eu.domibus.api.model.PartyRole;
import eu.domibus.api.model.To;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.core.message.dictionary.PartyIdDictionaryService;
import eu.domibus.core.message.dictionary.PartyRoleDictionaryService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_DYNAMICDISCOVERY_CLIENT_SPECIFICATION;

/**
 * @author Ion Perpegel
 * @since 5.2
 */
@Service
public class DynamicDiscoveryHelper {
    private final DynamicDiscoveryService dynamicDiscoveryService;

    private final PartyIdDictionaryService partyIdDictionaryService;

    private final PartyRoleDictionaryService partyRoleDictionaryService;

    private final DomibusPropertyProvider domibusPropertyProvider;

    private final DynamicDiscoveryService dynamicDiscoveryServiceOASIS;

    private final DynamicDiscoveryService dynamicDiscoveryServicePEPPOL;

    public DynamicDiscoveryHelper(PartyIdDictionaryService partyIdDictionaryService,
                                  PartyRoleDictionaryService partyRoleDictionaryService,
                                  DomibusPropertyProvider domibusPropertyProvider,
                                  @Qualifier("dynamicDiscoveryServiceOASIS") DynamicDiscoveryService dynamicDiscoveryServiceOASIS,
                                  @Qualifier("dynamicDiscoveryServicePEPPOL") DynamicDiscoveryService dynamicDiscoveryServicePEPPOL) {
        this.partyIdDictionaryService = partyIdDictionaryService;
        this.partyRoleDictionaryService = partyRoleDictionaryService;
        this.domibusPropertyProvider = domibusPropertyProvider;
        this.dynamicDiscoveryServiceOASIS = dynamicDiscoveryServiceOASIS;
        this.dynamicDiscoveryServicePEPPOL = dynamicDiscoveryServicePEPPOL;

        String dynamicDiscoveryClient = domibusPropertyProvider.getProperty(DOMIBUS_DYNAMICDISCOVERY_CLIENT_SPECIFICATION);
        if (DynamicDiscoveryClientSpecification.PEPPOL.getName().equalsIgnoreCase(dynamicDiscoveryClient)) {
            dynamicDiscoveryService = this.dynamicDiscoveryServicePEPPOL;
        } else {
            dynamicDiscoveryService = this.dynamicDiscoveryServiceOASIS;
        }

    }

    public To getDynamicPartyTo(String toPartyId) {
        final PartyId receiverParty = getDynamicPartyId(toPartyId);
        final PartyRole partyRole = getDynamicPartyRole();
        To to = new To();
        to.setToPartyId(receiverParty);
        to.setToRole(partyRole);
        return to;
    }

    private PartyId getDynamicPartyId(String toPartyId) {
        String configuredPartyType = dynamicDiscoveryService.getPartyIdType();
        final PartyId receiverParty = partyIdDictionaryService.findOrCreateParty(toPartyId, configuredPartyType);
        return receiverParty;
    }

    private PartyRole getDynamicPartyRole() {
        String responderRoleValue = dynamicDiscoveryService.getResponderRole();
        PartyRole partyRole = partyRoleDictionaryService.findOrCreateRole(responderRoleValue);
        return partyRole;
    }

}
