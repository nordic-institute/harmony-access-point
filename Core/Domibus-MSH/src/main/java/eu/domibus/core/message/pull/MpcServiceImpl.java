package eu.domibus.core.message.pull;

import com.mchange.v2.lang.StringUtils;
import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.common.model.configuration.Identifier;
import eu.domibus.common.model.configuration.Party;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_PULL_FORCE_BY_MPC;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_PULL_MPC_INITIATOR_SEPARATOR;
import static org.apache.commons.lang3.StringUtils.*;

/**
 * @author idragusa
 * @since 4.1
 */
@Service
public class MpcServiceImpl implements MpcService {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(MpcServiceImpl.class);

    @Autowired
    protected DomibusPropertyProvider domibusPropertyProvider;

    @Override
    public boolean containsInitiatorParty(String mpcAttribute) {
        String separator = domibusPropertyProvider.getProperty(DOMIBUS_PULL_MPC_INITIATOR_SEPARATOR);
        if (isNotEmpty(mpcAttribute) && isNotEmpty(separator) && mpcAttribute.contains(separator)) {
            return true;
        }
        return false;
    }

    @Override
    public String extractInitiator(String mpcAttribute) {
        if (mpcAttribute == null) {
            return null;
        }
        String separator = domibusPropertyProvider.getProperty(DOMIBUS_PULL_MPC_INITIATOR_SEPARATOR);
        try {
            return mpcAttribute.substring(mpcAttribute.indexOf(separator) + separator.length() + 1); // +1 for the final '/'
        } catch (StringIndexOutOfBoundsException exc) {
            LOG.error("Invalid mpc value [{}]", mpcAttribute);
            throw new DomibusCoreException(DomibusCoreErrorCode.DOM_007, "Invalid mpc value " + mpcAttribute);
        }
    }

    @Override
    public String extractBaseMpc(String mpcValue) {
        if (isBlank(mpcValue)) {
            throw new DomibusCoreException(DomibusCoreErrorCode.DOM_007, "Invalid mpc value " + mpcValue
                    + ". The mpc value is null or empty.");
        }
        String separator = domibusPropertyProvider.getProperty(DOMIBUS_PULL_MPC_INITIATOR_SEPARATOR); // eg "EORI" or "/EORI/"
        if (isEmpty(separator)) {
            throw new DomibusCoreException(DomibusCoreErrorCode.DOM_007, "Invalid mpc value " + mpcValue
                    + ". The property " + DOMIBUS_PULL_MPC_INITIATOR_SEPARATOR + " is not set or empty.");
        }
        // eg "urn:fdc:ec.europa.eu:2019:eu_ics2_c2t/EORI/CBPull@DE6373283"
        if (!separator.startsWith("/")) {
            separator = "/" + separator;
        }
        if (!separator.endsWith("/")) {
            separator = separator + "/";
        }
        int separatorIndex = mpcValue.indexOf(separator);
        if (separatorIndex <= 0) {
            throw new DomibusCoreException(DomibusCoreErrorCode.DOM_007, "Invalid mpc value " + mpcValue +
                    ". The mpc value does not contain the separator " + separator
                    + ". Eg: 'urn:fdc:ec.europa.eu:2019:eu_ics2_c2t" + separator + "initiatorPartyId'");
        }

        return mpcValue.substring(0, separatorIndex);
    }

    @Override
    public Party createNewParty(String mpcAttribute) {
        if (mpcAttribute == null) {
            return null;
        }
        String extractedPartyId = extractInitiator(mpcAttribute);
        List<Identifier> identifiers = new ArrayList<>();
        Party party = new Party();
        Identifier identifier = new Identifier();
        identifiers.add(identifier);
        party.setIdentifiers(identifiers);
        identifier.setPartyId(extractedPartyId);
        party.setIdentifiers(identifiers);
        party.setName(extractedPartyId);

        return party;
    }
}
