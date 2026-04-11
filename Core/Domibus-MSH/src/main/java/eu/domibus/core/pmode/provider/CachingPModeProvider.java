package eu.domibus.core.pmode.provider;

import com.google.common.collect.Lists;
import eu.domibus.api.ebms3.MessageExchangePattern;
import eu.domibus.api.model.PartyId;
import eu.domibus.api.model.ProcessingType;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.lock.DomibusSynchronizationException;
import eu.domibus.api.pki.SecurityProfileService;
import eu.domibus.api.pmode.PModeEventListener;
import eu.domibus.api.pmode.PModeException;
import eu.domibus.api.pmode.ValidationIssue;
import eu.domibus.common.ErrorCode;
import eu.domibus.common.model.configuration.Process;
import eu.domibus.common.model.configuration.*;
import eu.domibus.core.crypto.SecurityProfileHelper;
import eu.domibus.core.crypto.SecurityProfileProviderImpl;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.ebms3.EbMS3ExceptionBuilder;
import eu.domibus.core.exception.ConfigurationException;
import eu.domibus.core.pmode.CallableMethod;
import eu.domibus.core.pmode.LongestMatchWithWildcard;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.logging.DomibusMessageCode;
import eu.domibus.messaging.PModeMismatchException;
import eu.domibus.messaging.XmlProcessingException;
import jakarta.persistence.OptimisticLockException;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.stream.Collectors;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_PARTYINFO_ROLES_VALIDATION_ENABLED;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_PMODE_UPDATE_LOCK_OPTIMISTIC_ATTEMPTS_MAX;
import static org.apache.commons.lang3.StringUtils.*;

/**
 * @author Cosmin Baciu, Thomas Dussart, Ioana Dragusanu
 */
public abstract class CachingPModeProvider extends PModeProvider {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(CachingPModeProvider.class);
    private static final String DOES_NOT_MATCH_END_STRING = "] does not match";
    private static final String CURRENTLY_UNAVAILABLE = "currently unavailable";

    @Autowired
    protected SecurityProfileHelper securityProfileHelper;

    @Autowired
    protected SecurityProfileService securityProfileService;

    //Don't access directly, use getter instead
    private volatile Configuration configuration;

    @Autowired
    protected List<PModeEventListener> pModeEventListeners;

    @Autowired
    protected SecurityProfileProviderImpl securityProfileProvider;

    //pull processes cache.
    private final Map<Party, List<Process>> pullProcessesByInitiatorCache = new HashMap<>();

    private final Map<String, List<Process>> pullProcessByMpcCache = new HashMap<>();

    private final Object configurationLock;

    public CachingPModeProvider(Domain domain) {
        this.domain = domain;
        configurationLock = ConfigurationLockContainer.getForDomain(domain);
    }

    public Configuration doGetConfiguration() {
        if (this.configuration == null) {
            synchronized (configurationLock) {
                if (this.configuration == null) {
                    this.init();
                }
            }
        }
        return this.configuration;
    }

    @Transactional(readOnly = true)
    public Configuration getConfiguration() {
        return this.doGetConfiguration();
    }

    @Override
    public Party getGatewayParty() {
        return doGetConfiguration().getParty();
    }

    @Override
    protected void init() {
        if (!this.configurationDAO.configurationExists()) {
            throw new IllegalStateException("No processing modes found. To exchange messages, upload configuration file through the web gui.");
        }
        load();
    }

    protected void load() {
        LOG.debug("Initialising the configuration");

        this.configuration = this.configurationDAO.readEager();
        if (this.configuration == null) {
            throw new ConfigurationException("Could not load the pMode. Please ensure there is a pMode uploaded.");
        }
        LOG.info("PMode Configuration initialized: [{}]", this.configuration.getEntityId());

        initPullProcessesCache();
    }

    private void initPullProcessesCache() {
        final Set<Mpc> mpcs = doGetConfiguration().getMpcs();
        for (Mpc mpc : mpcs) {
            final String qualifiedName = mpc.getQualifiedName();
            final List<Process> pullProcessByMpc = getPullProcessByMpc(qualifiedName);
            pullProcessByMpcCache.put(qualifiedName, pullProcessByMpc);
        }

        Set<Party> initiatorsForPullProcesses = getInitiatorsForPullProcesses();
        for (Party initiator : initiatorsForPullProcesses) {
            final List<Process> pullProcessesByInitiator = getPullProcessesWithInitiator(initiator);
            pullProcessesByInitiatorCache.put(initiator, pullProcessesByInitiator);
        }
    }

    protected List<Process> getPullProcessesWithInitiator(Party initiator) {
        final List<Process> pullProcesses = getAllPullProcesses();
        return pullProcesses.stream()
                .filter(process -> matchInitiator(process, initiator.getName()))
                .collect(Collectors.toList());
    }

    protected List<Process> getAllPullProcesses() {
        final List<Process> processes = doGetConfiguration().getBusinessProcesses().getProcesses();
        return processes.stream()
                .filter(process -> getProcessingType(process) == ProcessingType.PULL)
                .collect(Collectors.toList());
    }

    protected Set<Party> getInitiatorsForPullProcesses() {
        Set<Party> initiators = new HashSet<>();
        final List<Process> pullProcesses = getAllPullProcesses();
        pullProcesses.stream()
                .map(Process::getInitiatorParties)
                .forEach(initiators::addAll);
        return initiators;
    }

    protected List<Process> getPullProcessByMpc(final String mpcQualifiedName) {
        List<Process> result = new ArrayList<>();

        final List<Process> pullProcesses = getAllPullProcesses();
        for (Process process : pullProcesses) {
            if (isProcessMatchingMpcLeg(process, mpcQualifiedName)) {
                LOG.debug("Matched pull process [{}] with mpc [{}]", process.getName(), mpcQualifiedName);
                result.add(process);
            }
        }
        return result;
    }

    protected boolean isProcessMatchingMpcLeg(Process process, final String mpcQualifiedName) {
        Set<LegConfiguration> legConfigurations = process.getLegs();
        if (legConfigurations == null) {
            return false;
        }
        return legConfigurations.stream()
                .anyMatch(legConfiguration -> StringUtils.equals(legConfiguration.getDefaultMpc().getQualifiedName(), mpcQualifiedName));
    }


    /**
     * @param action
     * @return the first action name found in the PMode whose value is equal (ignoring case) to <code>action</code>;
     * if no exact match exists then it returns the first action name found in the PMode that satisfies all conditions:
     * <li>it's value ends with a wildcard</li>
     * <li><code>action</code> starts with the found PMode action value (ignoring case)</li>
     * <li>the found PMode action value is the longest value</li>
     * @throws EbMS3Exception if no match found
     */
    @Override
    public String findActionName(final String action) throws PModeMismatchException {
        LongestMatchWithWildcard longestMatchWithWildcard = new LongestMatchWithWildcard();

        for (final Action pmodeAction : this.doGetConfiguration().getBusinessProcesses().getActions()) {
            if (equalsIgnoreCase(pmodeAction.getValue(), action)) {
                return pmodeAction.getName();
            }
            longestMatchWithWildcard.storeForLongestMatch(action, pmodeAction.getValue(), pmodeAction.getName());
        }
        if (longestMatchWithWildcard.getStoredValue() != null) {
            LOG.debug("Found matching action [{}] having the longest wildcard value [{}]", longestMatchWithWildcard.getStoredValue(), longestMatchWithWildcard.getLongestPmodeValue());
            return longestMatchWithWildcard.getStoredValue();
        }
        throw new PModeMismatchException(ErrorCode.EbMS3ErrorCode.EBMS_0001, "No matching action found [" + action + "]");
    }

    @Override
    public Mpc findMpc(final String mpcValue) throws PModeMismatchException {
        for (final Mpc mpc : this.doGetConfiguration().getMpcs()) {
            if (equalsIgnoreCase(mpc.getQualifiedName(), mpcValue)) {
                return mpc;
            }
        }
        throw new PModeMismatchException(ErrorCode.EbMS3ErrorCode.EBMS_0001, "No matching mpc found [" + mpcValue + "]");
    }

    @Override
    public Mpc getMpcByName(final String mpcName) throws EbMS3Exception {
        for (final Mpc mpc : this.doGetConfiguration().getMpcs()) {
            if (equalsIgnoreCase(mpc.getName(), mpcName)) {
                return mpc;
            }
        }
        throw EbMS3ExceptionBuilder.getInstance()
                .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0001)
                .message("No matching mpc found [" + mpcName + "]")
                .build();
    }

    /**
     * @param service
     * @param serviceType
     * @return the first service name found in the PMode whose value and type are equal (ignoring case) to <code>service</code> and <code>serviceType</code>, respectively;
     * if no exact match exists then it returns the first service name found in the PMode that satisfies all conditions:
     * <li>it's value ends with a wildcard</li>
     * <li><code>service</code> starts with the found PMode service value (ignoring case)</li>
     * <li>the found PMode service value is the longest value</li>
     * <li>the <code>serviceType</code> is equal (ignoring case) to the PMode service type</li>
     * @throws EbMS3Exception if no match found
     */
    public String findServiceName(String service, String serviceType) throws PModeMismatchException {
        final String trimmedServiceType = trimToEmpty(serviceType);
        LongestMatchWithWildcard longestMatchWithWildcard = new LongestMatchWithWildcard();

        for (final Service pmodeService : this.doGetConfiguration().getBusinessProcesses().getServices()) {
            BooleanSupplier serviceTypeEqualityCheck = () -> equalsIgnoreCase(trimmedServiceType, trimToEmpty(pmodeService.getServiceType()));
            if (serviceMatching(service, pmodeService, serviceTypeEqualityCheck)) {
                return pmodeService.getName();
            }
            longestMatchWithWildcard.storeForLongestMatch(service, pmodeService.getValue(), serviceTypeEqualityCheck, pmodeService.getName());
        }
        if (longestMatchWithWildcard.getStoredValue() != null) {
            LOG.debug("Found matching service [{}] having the longest wildcard value [{}]", longestMatchWithWildcard.getStoredValue(), longestMatchWithWildcard.getLongestPmodeValue());
            return longestMatchWithWildcard.getStoredValue();
        }
        throw new PModeMismatchException(ErrorCode.EbMS3ErrorCode.EBMS_0001, "No matching service found for type [" + serviceType + "] and value [" + service + "]");
    }

    private boolean serviceMatching(String serviceValue, Service pmodeService, BooleanSupplier secondCondition) {
        return equalsIgnoreCase(serviceValue, pmodeService.getValue())
                &&
                secondCondition.getAsBoolean();
    }

    @Override
    public String findPartyName(final PartyId partyId) throws EbMS3Exception {
        return findPartyName(partyId.getValue(), partyId.getType());
    }

    @Override
    public String findPartyName(String partyId, String partyIdType) throws EbMS3Exception {
        validateURI(partyId, partyIdType);
        List<Party> parties = new ArrayList<>(this.doGetConfiguration().getBusinessProcesses().getParties());
        for (final Party party : parties) {
            if (identifiersMatching(partyId, partyIdType, party.getIdentifiers())) {
                return party.getName();
            }
        }
        throw EbMS3ExceptionBuilder.getInstance()
                .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0003)
                .message("No matching party found for type [" + partyIdType + "] and value [" + partyId + "]")
                .build();
    }

    protected boolean identifiersMatching(String partyId, String partyIdType, List<Identifier> identifiers) {
        for (final Identifier identifier : identifiers) {
            if (identifierMatching(partyId, partyIdType, identifier)) return true;
        }
        return false;
    }

    private boolean identifierMatching(String partyId, String partyIdType, Identifier identifier) {
        String identifierPartyIdType = getIdentifierPartyIdType(identifier);
        LOG.debug("Find party with type:[{}] and identifier:[{}] by comparing with pmode id type:[{}] and pmode identifier:[{}]", partyIdType, partyId, identifierPartyIdType, identifier.getPartyId());
        if (isPartyIdTypeMatching(partyIdType, identifierPartyIdType) && equalsIgnoreCase(partyId, identifier.getPartyId())) {
            LOG.trace("Party with type:[{}] and identifier:[{}] matched", partyIdType, partyId);
            return true;
        }
        return false;
    }

    /**
     * PartyIdType can be null or empty string
     */
    protected boolean isPartyIdTypeMatching(String partyIdType, String identifierPartyIdType) {
        return (isEmpty(partyIdType) && isEmpty(identifierPartyIdType)) || equalsIgnoreCase(partyIdType, identifierPartyIdType);
    }

    protected String getIdentifierPartyIdType(Identifier identifier) {
        if (identifier.getPartyIdType() != null &&
                StringUtils.isNotEmpty(identifier.getPartyIdType().getValue())) {
            return identifier.getPartyIdType().getValue();
        }
        return null;
    }

    protected void validateURI(String partyId, String partyIdType) throws EbMS3Exception {
        if (partyIdType == null) {
            return;
        }
        try {
            URI.create(partyIdType);
        } catch (final IllegalArgumentException e) {
            throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0003)
                    .message("no matching party found | PartyId " + partyId + " is not a valid URI [CORE]")
                    .cause(e)
                    .build();
        }
    }

    @Override
    public String findAgreementName(final String agreementValue, final String agreementType) throws PModeMismatchException {
        if (StringUtils.isEmpty(agreementValue)) {
            return null;
        }

        for (final Agreement agreement : this.doGetConfiguration().getBusinessProcesses().getAgreements()) {
            // TODO: check condition if agreementType is empty, but agreementType from pmode is not empty
            if ((StringUtils.isEmpty(agreementType) || equalsIgnoreCase(agreement.getType(), agreementType))
                    && equalsIgnoreCase(agreementValue, agreement.getValue())) {
                return agreement.getName();
            }
        }
        throw new PModeMismatchException(ErrorCode.EbMS3ErrorCode.EBMS_0001, "No matching agreement found for type [" + agreementType + "] and value [" + agreementValue + "]");
    }

    @Override
    public Party getPartyByIdentifier(String partyIdentifier) {
        for (final Party party : this.doGetConfiguration().getBusinessProcesses().getParties()) {
            final List<Identifier> identifiers = party.getIdentifiers();
            for (Identifier identifier : identifiers) {
                if (equalsIgnoreCase(identifier.getPartyId(), partyIdentifier)) {
                    return party;
                }
            }
        }
        return null;
    }


    /**
     * Removes party from the list of responderParties from all processes->responderParties
     */
    private synchronized void removeReceiverParty(String partyName) {
        //Removes party from the list of responderParties from all processes->responderParties
        final List<Process> allProcesses = findAllProcesses();
        for (Process process : allProcesses) {
            final Party removedParty = process.removeResponder(partyName);
            if (removedParty != null) {
                LOG.info("Removed party [{}] from process [{}] ->responderParties", partyName, process.getName());
            }
        }
    }

    /**
     * Removes party from the list of initiatorParties from all processes->initiatorParties
     */
    private synchronized void removeInitiatorParty(String partyName) {
        //Removes party from the list of initiatorParties from all processes->initiatorParties
        final List<Process> allProcesses = findAllProcesses();
        for (Process process : allProcesses) {
            final Party removedParty = process.removeInitiator(partyName);
            if (removedParty != null) {
                LOG.info("Removed party [{}] from process [{}] -> initiatorParties", partyName, process.getName());
            }
        }
    }

    protected synchronized Party removeParty(String partyName) {
        Party party = doRemoveParty(partyName);
        if (party == null) {
            LOG.info("Could not remove party [{}]", partyName);
            return null;
        }
        removeReceiverParty(partyName);
        removeInitiatorParty(partyName);
        return party;
    }

    private Party doRemoveParty(String partyName) {
        //remove from businessProcesses->parties
        final List<Party> partyList = this.doGetConfiguration().getBusinessProcesses().getParties();
        final Iterator<Party> partyIterator = partyList.iterator();
        while (partyIterator.hasNext()) {
            Party party = partyIterator.next();
            if (StringUtils.equalsIgnoreCase(partyName, party.getName())) {
                partyIterator.remove();
                LOG.info("Removed party [{}] from the party list: businessProcesses->parties", partyName);
                return party;
            }
        }
        LOG.debug("Could not find party [{}] to remove in the party list: businessProcesses->parties", partyName);
        return null;
    }

    /**
     * Search for the party in the Pmode parties list
     */
    @Override
    public Party getPartyByName(final String partyName) {
        LOG.debug("Finding party by name [{}]", partyName);
        for (final Party party : this.doGetConfiguration().getBusinessProcesses().getParties()) {
            if (equalsIgnoreCase(party.getName(), partyName)) {
                LOG.debug("Found party by name [{}]", partyName);
                return party;
            }
        }
        LOG.debug("Could not find party by name [{}]", partyName);
        return null;
    }

    @Override
    public LegConfiguration getLegConfigurationByName(String legName) {
        LOG.trace("Finding leg configuration with name [{}]", legName);
        for (final LegConfiguration legConfiguration : this.doGetConfiguration().getBusinessProcesses().getLegConfigurations()) {
            if (equalsIgnoreCase(legConfiguration.getName(), legName)) {
                LOG.trace("Found legConfiguration [{}]", legName);
                return legConfiguration;
            }
        }
        return null;
    }

    @Override
    public List<String> getMpcURIList() {
        final List<String> result = new ArrayList<>();
        for (final Mpc mpc : this.doGetConfiguration().getMpcs()) {
            result.add(mpc.getQualifiedName());
        }
        return result;
    }

    @Override
    public Role getBusinessProcessRole(String roleValue) throws PModeMismatchException {
        for (Role role : this.doGetConfiguration().getBusinessProcesses().getRoles()) {
            if (equalsIgnoreCase(role.getValue(), roleValue)) {
                LOG.debug("Found role [{}]", roleValue);
                return role;
            }
        }
        boolean rolesEnabled = domibusPropertyProvider.getBooleanProperty(DOMIBUS_PARTYINFO_ROLES_VALIDATION_ENABLED);
        if (rolesEnabled) {
            LOG.businessError(DomibusMessageCode.BUS_PARTY_ROLE_NOT_FOUND, roleValue);
            throw new PModeMismatchException(ErrorCode.EbMS3ErrorCode.EBMS_0003, "No matching role found with value: " + roleValue);
        } else {
            LOG.debug("No Role with value [{}] has been found", roleValue);
        }

        return null;
    }

    @Override
    public void refresh() {
        synchronized (configurationLock) {
            this.configuration = null;

            this.pullProcessByMpcCache.clear();
            this.pullProcessesByInitiatorCache.clear();

            notifyListeners();

            //add here a listener when clearing the pmode cache
            this.init(); //reloads the config
        }
    }

    private void notifyListeners() {
        if (CollectionUtils.isNotEmpty(pModeEventListeners)) {
            //we call the pmode event listeners
            pModeEventListeners.stream().forEach(pModeEventListener -> {
                try {
                    pModeEventListener.onRefreshPMode();
                } catch (Exception e) {
                    LOG.error("Error in PMode event listener [{}]: onRefreshPMode", pModeEventListener.getName(), e);
                }
            });
        }
    }

    @Override
    public void propertyValueChanged(String domainCode, String propertyName, String propertyValue) {
        LOG.debug("Nothing to do for update property [{}] with value [{}] and domain [{}]", propertyName, propertyValue, domainCode);
    }

    @Override
    public boolean hasLegWithSplittingConfiguration() {
        final BusinessProcesses businessProcesses = doGetConfiguration().getBusinessProcesses();
        final Set<eu.domibus.common.model.configuration.LegConfiguration> legConfigurations = businessProcesses.getLegConfigurations();
        if (CollectionUtils.isEmpty(legConfigurations)) {
            LOG.debug("No splitting configuration found: no legs found");
            return false;
        }
        final long legsCountHavingSplittingConfiguration = legConfigurations.stream()
                .filter(legConfiguration -> legConfiguration.getSplitting() != null)
                .count();
        return legsCountHavingSplittingConfiguration > 0;
    }

    @Override
    public boolean isConfigurationLoaded() {
        if (this.configuration != null) return true;
        return configurationDAO.configurationExists();
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public List<ValidationIssue> updatePModes(final byte[] bytes, String description) throws XmlProcessingException, PModeException {
        return super.updatePModes(bytes, description);
    }

    /**
     * Calls a method that tries to persist the pMode by using optimistic locking; needed for synchronization between nodes in the cluster
     * If more than one node tries to add some parties, the last one overrites the parties added by others
     *
     * @param method a method that persists the pMode
     * @return number of attempts
     * @throws EbMS3Exception
     */
    public int synchronizedCall(CallableMethod method) throws EbMS3Exception {
        synchronized (configurationLock) {
            int maxAttempts = domibusPropertyProvider.getIntegerProperty(DOMIBUS_PMODE_UPDATE_LOCK_OPTIMISTIC_ATTEMPTS_MAX);
            // always try at least once
            maxAttempts = maxAttempts <= 0 ? 1 : maxAttempts;

            for (int attemptNo = 0; attemptNo < maxAttempts; attemptNo++) {
                try {
                    LOG.trace("Executing method [{}] at attempt no [{}]", method.getClass(), attemptNo);

                    method.execute();

                    LOG.trace("Executed method [{}] at attempt no [{}]", method.getClass(), attemptNo);
                    return attemptNo;
                } catch (OptimisticLockException | ObjectOptimisticLockingFailureException ex) {
                    // checks here to avoid unnecessary refresh
                    if (attemptNo == maxAttempts - 1) {
                        throw new DomibusSynchronizationException("Could not persist pMode after " + maxAttempts + " retrials", ex);
                    }
                    LOG.warn("Could not execute [{}] due to conflict (optimistic locking failed); retrying [{}] time...", method.getClass(), attemptNo + 1, ex);
                    refresh();
                }
            }
            throw new DomibusSynchronizationException("Could not persist pMode after " + maxAttempts + " attempts");
        }
    }

    @Override
    public List<Process> findPullProcessesByInitiator(final Party party) {
        final List<Process> processes = pullProcessesByInitiatorCache.get(party);
        if (processes == null) {
            return Lists.newArrayList();
        }
        // return list with no duplicates
        return Lists.newArrayList(new HashSet<>(processes));
    }

    @Override
    public List<Process> findPullProcessByMpc(final String mpcQualifiedName) {
        List<Process> processes = pullProcessByMpcCache.get(mpcQualifiedName);
        if (processes == null) {
            return Lists.newArrayList();
        }
        return Lists.newArrayList(processes);
    }

    @Override
    public List<Process> findAllProcesses() {
        try {
            return Lists.newArrayList(doGetConfiguration().getBusinessProcesses().getProcesses());
        } catch (IllegalArgumentException e) {
            return Lists.newArrayList();
        }
    }

    @Override
    public List<Party> findAllParties() {
        try {
            List<Party> parties = doGetConfiguration().getBusinessProcesses().getParties();
            parties.sort(Comparator.comparing(Party::isDynamic));
            return Lists.newArrayList(parties);
        } catch (IllegalArgumentException e) {
            return Lists.newArrayList();
        }
    }

    @Override
    public List<String> findPartiesByInitiatorServiceAndAction(String initiatingPartyId, final String service, final String action, final List<MessageExchangePattern> meps) {
        return findPartiesByParameters(initiatingPartyId, Process::getInitiatorParties, Process::getResponderParties, service, action, meps);
    }

    @Override
    public List<String> findPartiesByResponderServiceAndAction(String responderPartyId, final String service, final String action, final List<MessageExchangePattern> meps) {
        return findPartiesByParameters(responderPartyId, Process::getResponderParties, Process::getInitiatorParties, service, action, meps);
    }

    protected List<String> findPartiesByParameters(String partyId, Function<Process, Set<Party>> getProcessPartiesByRoleFn, Function<Process, Set<Party>> getCorrespondingPartiesFn,
                                                   String service, String action, List<MessageExchangePattern> meps) {
        List<String> result = new ArrayList<>();
        List<Process> processes = filterProcessesByMep(meps).stream()
                .filter(proc -> getProcessPartiesByRoleFn.apply(proc).stream().
                        anyMatch(initParty -> initParty.getIdentifiers().stream().
                                anyMatch(id -> StringUtils.equals(id.getPartyId(), partyId))))
                .collect(Collectors.toList());
        for (Process process : processes) {
            for (LegConfiguration legConfiguration : process.getLegs()) {
                LOG.trace("Find Party in leg [{}]", legConfiguration.getName());
                if (equalsIgnoreCase(legConfiguration.getService().getValue(), service)
                        && equalsIgnoreCase(legConfiguration.getAction().getValue(), action)) {
                    result.addAll(getProcessPartiesId(process, getCorrespondingPartiesFn));
                }
            }
        }
        return result.stream().distinct().collect(Collectors.toList());
    }

    protected List<String> getProcessPartiesId(Process process, Function<Process, Set<Party>> getProcessPartiesByRoleFn) {
        List<String> result = new ArrayList<>();
        Comparator<Identifier> comp = Comparator.comparing(Identifier::getPartyId);
        for (Party party : getProcessPartiesByRoleFn.apply(process)) {
            List<String> partyIds = party.getIdentifiers().stream()
                    .sorted(comp)
                    .map(Identifier::getPartyId)
                    .collect(Collectors.toList());
            result.addAll(partyIds);
        }
        return result;
    }


    protected List<Process> filterProcessesByMep(final List<MessageExchangePattern> meps) {
        List<Process> processes = this.doGetConfiguration().getBusinessProcesses().getProcesses();
        processes = processes.stream().filter(process -> isMEPMatch(process, meps)).collect(Collectors.toList());

        return processes;
    }

    protected boolean isMEPMatch(Process process, final List<MessageExchangePattern> meps) {
        if (CollectionUtils.isEmpty(meps)) { // process can have any mep
            return true;
        }

        if (process == null || process.getMepBinding() == null  // invalid process
                || process.getMepBinding().getValue() == null) {
            return false;
        }

        for (MessageExchangePattern mep : meps) {
            if (mep.getUri().equals(process.getMepBinding().getValue())) {
                LOG.trace("Found match for mep [{}]", mep.getUri());
                return true;
            }
        }

        return false;
    }

    @Override
    public String getPartyIdType(String partyIdentifier) {
        for (Party party : doGetConfiguration().getBusinessProcesses().getParties()) {
            String partyIdTypeHandleParty = getPartyIdTypeHandleParty(party, partyIdentifier);
            if (partyIdTypeHandleParty != null) {
                return partyIdTypeHandleParty;
            }
        }
        return null;
    }

    private String getPartyIdTypeHandleParty(Party party, String partyIdentifier) {
        for (Identifier identifier : party.getIdentifiers()) {
            if (equalsIgnoreCase(identifier.getPartyId(), partyIdentifier)) {
                return identifier.getPartyIdType().getValue();
            }
        }
        return null;
    }

    @Override
    public String getServiceType(String serviceValue) {
        for (Service service : doGetConfiguration().getBusinessProcesses().getServices()) {
            if (equalsIgnoreCase(service.getValue(), serviceValue)) {
                return service.getServiceType();
            }
        }
        return null;
    }

    public List<Process> findMatchingProcesses(String initiatorPartyId, String responderPartyId, String testService) {
        Party initiatorParty = getInitiatorParty(initiatorPartyId);

        Party responderParty = getResponderParty(responderPartyId);

        List<Process> processes = doGetConfiguration().getBusinessProcesses().getProcesses();
        return processes.stream()
                .filter(process -> matchesSenderReceiverAndService(testService, initiatorParty, responderParty, process))
                .collect(Collectors.toList());
    }

    private Party getInitiatorParty(String initiatorPartyId) {
        Party initiatorParty = getPartyByIdentifier(initiatorPartyId);
        if (initiatorParty == null) {
            throw new ConfigurationException("No matching party found with identifier: " + initiatorPartyId);
        }
        return initiatorParty;
    }

    private Party getResponderParty(String responderPartyId) {
        Party responderParty = null;
        if (responderPartyId != null) {
            responderParty = getPartyByIdentifier(responderPartyId);
            if (responderParty == null) {
                throw new ConfigurationException("No matching party found with identifier: " + responderPartyId);
            }
        }
        return responderParty;
    }

    private boolean matchesSenderReceiverAndService(String testService, Party initiatorParty, Party responderParty, Process process) {
        return process.getLegs().stream().anyMatch(legConfiguration -> equalsIgnoreCase(legConfiguration.getService().getValue(), testService))
                && process.getInitiatorParties().stream().anyMatch(party -> equalsIgnoreCase(party.getName(), initiatorParty.getName()))
                && (responderParty == null || process.getResponderParties().stream().anyMatch(party -> equalsIgnoreCase(party.getName(), responderParty.getName())));
    }

    @Override
    public LegConfigurationPerMpc getAllLegConfigurations() {
        Map<String, List<LegConfiguration>> result = new HashMap<>();
        for (LegConfiguration legConfiguration : doGetConfiguration().getBusinessProcesses().getLegConfigurations()) {
            List<LegConfiguration> legs = result.computeIfAbsent(legConfiguration.getDefaultMpc().getName(), k -> new ArrayList<>());
            legs.add(legConfiguration);
        }
        return new LegConfigurationPerMpc(result);
    }

    @Override
    public int getMaxRetryTimeout(eu.domibus.api.model.ProcessingType processingType) {
        final List<Process> processes = getConfiguration().getBusinessProcesses().getProcesses().stream()
                .filter(process -> getProcessingType(process) == processingType)
                .collect(Collectors.toList());

        final Set<LegConfiguration> legConfigurations = new HashSet<>();

        getAllLegConfigurations().values().stream().forEach(legConfigurationList -> {
            legConfigurationList.stream().filter(legConfiguration -> {
                // keep only leg configurations that match the selected processes
                return processes.stream().anyMatch(process -> process.getLegs().stream()
                        .anyMatch(leg -> StringUtils.equals(leg.getName(), legConfiguration.getName())));
            }).forEach(legConfigurations::add);
        });

        int maxRetry = legConfigurations.stream()
                .map(legConfiguration -> legConfiguration.getReceptionAwareness().getRetryTimeout())
                .max(Comparator.naturalOrder())
                .orElse(-1);

        LOG.debug("Got max retryTimeout [{}] for processing type [{}]", maxRetry, processingType);
        return maxRetry;
    }

    @Override
    public ErrorHandling getDefaultErrorHandling() {
        return this.doGetConfiguration().getBusinessProcesses().getErrorHandlings().stream()
                .filter(eh -> BooleanUtils.isTrue(eh.isDefault()))
                .findFirst()
                .orElse(null);
    }

    @Override
    public void logCurrentPMode() {
        LOG.info("Current PMode: [{}]", this.configuration);
        if (this.configuration == null) {
            return;
        }

        StringBuilder sb = new StringBuilder();

        if (CollectionUtils.isEmpty(this.configuration.getMpcs())) {
            sb.append("No Mpcs\n");
        } else {
            for (Mpc mpc : this.configuration.getMpcs()) {
                sb.append("Mpc: [").append(mpc.getName()).append("]\n");
                sb.append("     QualifiedName: [").append(mpc.getQualifiedName()).append("]\n");
                sb.append("     RetentionDownloaded: [").append(mpc.getRetentionDownloaded()).append("]\n");
                sb.append("     RetentionUndownloaded: [").append(mpc.getRetentionUndownloaded()).append("]\n");
                sb.append("     RetentionSent: [").append(mpc.getRetentionSent()).append("]\n");
                sb.append("     DeleteMessageMetadata: [").append(mpc.isDeleteMessageMetadata()).append("]\n");
                sb.append("     MaxBatchDelete: [").append(mpc.getMaxBatchDelete()).append("]\n");
                sb.append("     MetadataRetentionOffset: [").append(mpc.getMetadataRetentionOffset()).append("]\n");
            }
        }

        if (this.configuration.getBusinessProcesses() == null || CollectionUtils.isEmpty(this.configuration.getBusinessProcesses().getProcesses())) {
            sb.append("No Processes\n");
        } else {
            for (Process process : this.configuration.getBusinessProcesses().getProcesses()) {
                sb.append("Process: [").append(process.getName()).append("]\n");
                sb.append("     Initiator Role: [").append(process.getInitiatorRole()).append("]\n");
                sb.append("     Responder Role: [").append(process.getResponderRole()).append("]\n");
                sb.append("     Initiator Parties: [").append(CollectionUtils.isEmpty(process.getInitiatorParties()) ? "" : process.getInitiatorParties().stream().map(p -> p.getName()).collect(Collectors.joining(","))).append("]\n");
                sb.append("     Responder Parties: [").append(CollectionUtils.isEmpty(process.getResponderParties()) ? "" : process.getResponderParties().stream().map(p -> p.getName()).collect(Collectors.joining(","))).append("]\n");
                sb.append("     Mep: [").append(process.getMep() == null ? "null" : "value: " + process.getMep().getValue() + " name: " + process.getMep().getName()).append("]\n");
                sb.append("     Mep Binding: [").append(process.getMepBinding() == null ? "null" : "value: " + process.getMepBinding().getValue() + " type: " + process.getMepBinding().getName()).append("]\n");
                sb.append("     Agreement: [").append(process.getAgreement() == null ? "null" : "value: " + process.getAgreement().getValue() + " type: " + process.getAgreement().getType()).append("]\n");
                sb.append("     Legs: [").append(CollectionUtils.isEmpty(process.getLegs()) ? "" : process.getLegs().stream().map(leg -> leg.getName()).collect(Collectors.joining(","))).append("]\n");
            }
        }

        if (this.configuration.getBusinessProcesses() == null || CollectionUtils.isEmpty(this.configuration.getBusinessProcesses().getLegConfigurations())) {
            sb.append("No Leg Configurations\n");
        } else {
            for (LegConfiguration legConfiguration : this.configuration.getBusinessProcesses().getLegConfigurations()) {
                sb.append("Leg Configuration: [").append(legConfiguration.getName()).append("]\n");
                sb.append("     Default Mpc: [").append(legConfiguration.getDefaultMpc() == null ? "null" : legConfiguration.getDefaultMpc().getName()).append("]\n");
                sb.append("     ReceptionAwareness: [").append(legConfiguration.getReceptionAwareness() == null ? "null" : legConfiguration.getReceptionAwareness().getName()).append("]\n");
                sb.append("     Service: [").append(legConfiguration.getService() == null ? "null" : legConfiguration.getService().getName()).append("]\n");
                sb.append("     Action: [").append(legConfiguration.getAction() == null ? "null" : legConfiguration.getAction().getName()).append("]\n");
                sb.append("     CompressPayloads: [").append(legConfiguration.isCompressPayloads()).append("]\n");
                sb.append("     Splitting: [").append(legConfiguration.getSplitting() == null ? "null" : legConfiguration.getSplitting().getName()).append("]\n");
                sb.append("     ErrorHandling: [").append(legConfiguration.getErrorHandling() == null ? "null" : legConfiguration.getErrorHandling().getName()).append("]\n");
                sb.append("     AsyncNotification: [").append(legConfiguration.isAsyncNotification() == null ? "null" : (legConfiguration.isAsyncNotification() ? "async" : "sync")).append("]\n");
                sb.append("     Security: [").append(legConfiguration.getSecurity() == null ? "null" : legConfiguration.getSecurity().getName()).append("]\n");
                sb.append("     PayloadProfile: [").append(legConfiguration.getPayloadProfile() == null ? "null" : legConfiguration.getPayloadProfile().getName()).append("]\n");
                sb.append("     PropertySet: [").append(legConfiguration.getPropertySet() == null ? "null" : legConfiguration.getPropertySet().getName()).append("]\n");
            }
        }

        if (this.configuration.getBusinessProcesses() == null || CollectionUtils.isEmpty(this.configuration.getBusinessProcesses().getParties())) {
            sb.append("No Parties\n");
        } else {
            for (Party party : this.configuration.getBusinessProcesses().getParties()) {
                sb.append("Party: [").append(party.getName()).append("]\n");
                sb.append("     Identifiers: [").append(CollectionUtils.isEmpty(party.getIdentifiers()) ? "" : party.getIdentifiers().stream().map(id -> id.getPartyId()).collect(Collectors.joining(","))).append("]\n");
                sb.append("     Endpoint: [").append(party.getEndpoint()).append("]\n");
            }
        }

        if (pullProcessesByInitiatorCache == null || pullProcessesByInitiatorCache.isEmpty()) {
            sb.append("No Pull Processes by Initiator cached\n");
        } else {
            for (Map.Entry<Party, List<Process>> entry : pullProcessesByInitiatorCache.entrySet()) {
                sb.append("Pull Processes by Initiator: [").append(entry.getKey().getName()).append("]\n");
                sb.append("     Processes: [").append(CollectionUtils.isEmpty(entry.getValue()) ? "" : entry.getValue().stream().map(p -> p.getName()).collect(Collectors.joining(","))).append("]\n");
            }
        }

        if (pullProcessByMpcCache == null || pullProcessByMpcCache.isEmpty()) {
            sb.append("No Pull Processes by Mpc cached\n");
        } else {
            for (Map.Entry<String, List<Process>> entry : pullProcessByMpcCache.entrySet()) {
                sb.append("Pull Processes by Mpc: [").append(entry.getKey()).append("]\n");
                sb.append("     Processes: [").append(CollectionUtils.isEmpty(entry.getValue()) ? "" : entry.getValue().stream().map(p -> p.getName()).collect(Collectors.joining(","))).append("]\n");
            }
        }

        LOG.info("Current PMode content: \n[{}]", sb);
    }

}
