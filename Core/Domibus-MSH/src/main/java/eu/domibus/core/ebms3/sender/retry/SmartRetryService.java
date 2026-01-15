package eu.domibus.core.ebms3.sender.retry;

import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.model.MessageStatus;
import eu.domibus.api.model.UserMessage;
import eu.domibus.api.model.UserMessageLog;
import eu.domibus.api.party.PartyNotReachableException;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.core.ebms3.sender.MessageSenderService;
import eu.domibus.core.message.reliability.PartyStatusDao;
import eu.domibus.core.message.reliability.PartyStatusEntity;
import eu.domibus.core.monitoring.ConnectionMonitoringHelper;
import eu.domibus.ext.domain.ErrorDTO;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SMART_RETRY_ENABLED;
import static eu.domibus.core.message.reliability.ReliabilityServiceImpl.SUCCESS;

@Service
public class SmartRetryService {

    private final static DomibusLogger LOG = DomibusLoggerFactory.getLogger(SmartRetryService.class);

    protected final ConnectionMonitoringHelper connectionMonitoringHelper;

    protected final MessageSenderService messageSenderService;

    protected final DomibusPropertyProvider domibusPropertyProvider;

    protected final PartyStatusDao partyStatusDao;

    public SmartRetryService(ConnectionMonitoringHelper connectionMonitoringHelper,
                             MessageSenderService messageSenderService,
                             DomibusPropertyProvider domibusPropertyProvider,
                             PartyStatusDao partyStatusDao) {
        this.connectionMonitoringHelper = connectionMonitoringHelper;
        this.messageSenderService = messageSenderService;
        this.domibusPropertyProvider = domibusPropertyProvider;
        this.partyStatusDao = partyStatusDao;
    }

    /**
     * Check if the smart retry feature is configured
     * @param partyName
     * @return true if smart retry feature is active
     */
    public boolean isSmartRetryEnabledForParty(String partyName) {
        String smartRetryPropVal = domibusPropertyProvider.getProperty(DOMIBUS_SMART_RETRY_ENABLED);
        if (StringUtils.isBlank(smartRetryPropVal)) {
            return false;
        }
        List<String> monitorEnabledParties = getMonitorEnabledParties();
        List<String> smartRetryEnabledParties = getSmartRetryEnabledParties(smartRetryPropVal);

        boolean presentInSmartList = smartRetryEnabledParties.contains(partyName);
        boolean presentInMonitoringList = monitorEnabledParties.contains(partyName);

        boolean smartRetryEnabledForParty = presentInSmartList && presentInMonitoringList;
        if (!smartRetryEnabledForParty) {
            LOG.debug("Smart retry is not enabled for party [{}]. Smart retry enabled parties: [{}]. Connection monitoring enabled parties: [{}]",
                    partyName, smartRetryPropVal, String.join(",", monitorEnabledParties));
        }

        if (presentInSmartList && !presentInMonitoringList) {
            LOG.warn("Smart retry is enabled for party [{}] but connection monitoring is not. Please enable connection monitoring for this party or disable smart retry.", partyName);
        }
        return smartRetryEnabledForParty;
    }

    private List<String> getSmartRetryEnabledParties(String smartRetryPropVal) {
        return Arrays.stream(smartRetryPropVal.split(","))
                .map(StringUtils::trim)
                .filter(StringUtils::isNotBlank)
                .distinct()
                .toList();
    }

    private List<String> getMonitorEnabledParties() {
        return connectionMonitoringHelper.getMonitorEnabledParties().stream()
                .map(s ->
                        StringUtils.substringAfterLast(s, ">"))
                .toList();
    }

    /**
     * Retrieve the connectivity status of a party
     * @param partyName - the name of the party
     * @return true if party is reachable (the connectivity status = SUCCESS)
     */
    public boolean isPartyReachable(String partyName) {
        PartyStatusEntity existingPs = partyStatusDao.findByName(partyName);
        if (existingPs != null) {
            return SUCCESS.equals(existingPs.getConnectivityStatus());
        }
        return true; //if no entry exists for the party in the status table, let the send attempt to execute for the first time
    }

    /**
     * If smart retry feature is activated then check the reachability of the destination party and
     * if not reachable avoid sending the user message.
     *
     * @param userMessage  the user message
     * @throws PartyNotReachableException if destination party connectivity status is not SUCCESS (set by monitoring feature)
     */
    public void smartCheckDestinationParty(final UserMessage userMessage, final UserMessageLog userMessageLog) {
        String destinationPartyName = userMessage.getPartyInfo().getToParty();
        if (isSmartRetryEnabledForParty(destinationPartyName)) {
            MessageStatus messageStatus = messageSenderService.getMessageStatus(userMessageLog);
            if (MessageStatus.WAITING_FOR_RETRY == messageStatus) {
                // check if the destination is available. If not, then don't do the retry (see EDELIVERY-9563, EDELIVERY-9084)
                if (!isPartyReachable(destinationPartyName)) {
                    LOG.debug("Destination party [{}] is not reachable (connectivity status: [{}])",
                            destinationPartyName, messageStatus.name());
                    throw new PartyNotReachableException(DomibusCoreErrorCode.DOM_010, messageStatus.name());
                } else {
                    LOG.info("Monitored party [{}] connectivity status is: [{}]", destinationPartyName, SUCCESS);
                }
            }
        }
    }

    /**
     * Validate the smart retry properties configuration
     * @return list of errors (parties configured for smart retry but not for monitoring)
     */
    public List<ErrorDTO> validateSmartRetryProperties() {
        String smartRetryPropVal = domibusPropertyProvider.getProperty(DOMIBUS_SMART_RETRY_ENABLED);
        if (StringUtils.isBlank(smartRetryPropVal)) {
            return List.of();
        }
        List<String> monitorEnabledParties = getMonitorEnabledParties();
        List<String> smartRetryEnabledParties = getSmartRetryEnabledParties(smartRetryPropVal);

        List<ErrorDTO> errors = new ArrayList<>();
        for (String partyName : smartRetryEnabledParties) {
            if (!monitorEnabledParties.contains(partyName)) {
                errors.add(new ErrorDTO(partyName));
            }
        }
        return errors;
    }
    /**
     * Update the connectivity status of a remote party
     * @param status - the state of connectivity
     * @param partyName - the name of the party
     */
    public void updatePartyState(String status, String partyName) {
        if (!partyStatusDao.existsWithName(partyName)) {
            PartyStatusEntity newPs = new PartyStatusEntity();
            newPs.setConnectivityStatus(status);
            newPs.setPartyName(partyName);
            partyStatusDao.create(newPs);
            LOG.debug("Connectivity status entry created for party [{}] with value: [{}]", partyName, status);
        } else {
            PartyStatusEntity existingPs = partyStatusDao.findByName(partyName);
            if (!existingPs.getConnectivityStatus().equals(status)) {
                existingPs.setConnectivityStatus(status);
                partyStatusDao.update(existingPs);
                LOG.debug("Connectivity status for party [{}] is now: [{}]", partyName, status);
            }
        }
    }
}
