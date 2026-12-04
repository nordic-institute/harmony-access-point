package eu.domibus.core.pmode.provider.dynamicdiscovery;

import eu.domibus.api.cache.DomibusLocalCacheService;
import eu.domibus.api.model.*;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.lock.DomibusSynchronizationException;
import eu.domibus.api.pki.CertificateService;
import eu.domibus.api.pki.MultiDomainCryptoService;
import eu.domibus.api.security.CertificatePurpose;
import eu.domibus.api.security.SecurityProfile;
import eu.domibus.api.security.SecurityProfileConfiguration;
import eu.domibus.api.security.SecurityProfileException;
import eu.domibus.common.ErrorCode;
import eu.domibus.common.model.configuration.*;
import eu.domibus.common.model.configuration.Process;
import eu.domibus.common.model.parties.DynamicIdentifier;
import eu.domibus.common.model.parties.DynamicParty;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.ebms3.EbMS3ExceptionBuilder;
import eu.domibus.core.ebms3.ws.policy.PolicyService;
import eu.domibus.core.exception.ConfigurationException;
import eu.domibus.core.message.MessageExchangeConfiguration;
import eu.domibus.core.message.UserMessageServiceHelper;
import eu.domibus.core.message.dictionary.PartyIdDictionaryService;
import eu.domibus.core.message.pull.MpcService;
import eu.domibus.core.party.DynamicPartyDao;
import eu.domibus.core.pmode.provider.CachingPModeProvider;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.messaging.PModeMismatchException;
import jakarta.persistence.PersistenceException;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.collections4.MapUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Validate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import javax.naming.InvalidNameException;
import java.security.KeyStoreException;
import java.security.cert.X509Certificate;
import java.util.*;
import java.util.stream.Collectors;

import static eu.domibus.api.cache.DomibusLocalCacheService.DYNAMIC_DISCOVERY_ENDPOINT;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;

/* This class is used for dynamic discovery of the parties participating in a message exchange.
 *
 * Dynamic discovery is activated when the pMode is configured with a dynamic
 * process (PMode.Initiator is not set and/or PMode.Responder is not set)
 *
 * The receiver of the message must be able to accept messages from previously unknown senders.
 * This requires the receiver to have one or more P-Modes configured for all registrations ii has in the SMP.
 * Therefore for each SMP Endpoint registration of the receiver with the type attribute set to 'bdxr-transport-ebms3-as4-v1p0'
 * there MUST exist a P-Mode that can handle a message with the following attributes:
 *      Service = ancestor::ServiceMetadata/ServiceInformation/Processlist/Process/ProcessIdentifier
 *      Service/@type = ancestor::ServiceMetadata/ServiceInformation/Processlist/Process/ProcessIdentifier/@scheme
 *      Action = ancestor::ServiceMetadata/ServiceInformation/DocumentIdentifier
 *
 * The sender must be able to send messages to unknown receivers. This requires that the sender performs a lookup to find
 * out the receivers details (partyId, type, endpoint address, public certificate - to encrypt the message).
 *
 * The sender may not register, it can send a message to a registered receiver even if he (the sender) is not registered.
 * Therefore, on the receiver there is no lookup for the sender. The message is accepted based on the root CA as long as the process matches.
 */

public class DynamicDiscoveryPModeProvider extends CachingPModeProvider {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(DynamicDiscoveryPModeProvider.class);

    @Autowired
    protected MultiDomainCryptoService multiDomainCertificateProvider;

    @Autowired
    protected DomainContextProvider domainProvider;

    @Autowired
    @Qualifier("dynamicDiscoveryServiceOASIS")
    private DynamicDiscoveryService dynamicDiscoveryServiceOASIS;

    @Autowired
    @Qualifier("dynamicDiscoveryServicePEPPOL")
    private DynamicDiscoveryService dynamicDiscoveryServicePEPPOL;

    protected DynamicDiscoveryService dynamicDiscoveryService = null;

    @Autowired
    protected CertificateService certificateService;

    @Autowired
    protected PartyIdDictionaryService partyIdDictionaryService;

    @Autowired
    protected DomibusLocalCacheService domibusLocalCacheService;

    @Autowired
    protected UserMessageServiceHelper userMessageServiceHelper;

    @Autowired
    protected PolicyService policyService;

    @Autowired
    protected DynamicPartyDao dynamicPartyDao;

    @Autowired
    private MpcService mpcService;

    @Autowired
    private DynamicDiscoveryHelper dynamicDiscoveryHelper;

    protected Collection<eu.domibus.common.model.configuration.Process> dynamicResponderProcesses;
    protected Collection<eu.domibus.common.model.configuration.Process> dynamicInitiatorProcesses;

    // default type in eDelivery profile
    protected static final String URN_TYPE_VALUE = "urn:oasis:names:tc:ebcore:partyid-type:unregistered";
    protected static final String DEFAULT_RESPONDER_ROLE = "http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/receiver";
    protected static final String MSH_ENDPOINT = "msh_endpoint";

    public DynamicDiscoveryPModeProvider(Domain domain) {
        super(domain);
    }

    @Override
    public void init() {
        load();
    }

    @Override
    protected void load() {
        super.load();

        LOG.debug("Initialising the dynamic discovery configuration.");
        dynamicResponderProcesses = findDynamicResponderProcesses();
        dynamicInitiatorProcesses = findDynamicSenderProcesses();
        if (DynamicDiscoveryClientSpecification.PEPPOL.getName().equalsIgnoreCase(domibusPropertyProvider.getProperty(DOMIBUS_DYNAMICDISCOVERY_CLIENT_SPECIFICATION))) {
            dynamicDiscoveryService = dynamicDiscoveryServicePEPPOL;
        } else { // OASIS client is used by default
            dynamicDiscoveryService = dynamicDiscoveryServiceOASIS;
        }
    }

    @Override
    public void propertyValueChanged(String domainCode, String propertyName, String propertyValue) {
        LOG.info("Clearing the dynamic discovery cache for the current domain due to change of property [{}]", propertyName);
        clearDynamicDiscoveryClientCacheIfPresent();
    }

    public void onTlsMshTrustStoreChanged() {
        LOG.info("Clearing the dynamic discovery cache for the current domain due to change of the TLS MSH truststore");
        clearDynamicDiscoveryClientCacheIfPresent();
    }

    public void onDomibusTrustStoreChanged() {
        LOG.info("Clearing the dynamic discovery cache for the current domain due to change of the truststore");
        clearDynamicDiscoveryClientCacheIfPresent();
    }

    // When dynamic discovery is disabled the service is never loaded, so there is no client
    // cache to clear and a change to a discovery property is a no-op rather than a failure.
    private void clearDynamicDiscoveryClientCacheIfPresent() {
        if (dynamicDiscoveryService != null) {
            dynamicDiscoveryService.clearDynamicDiscoveryClientCache();
        }
    }

    public Collection<eu.domibus.common.model.configuration.Process> getDynamicProcesses(ProcessingType processingType, final MSHRole mshRole) {
        // TODO investigate why the configuration is empty when these lists are initialized in the first place
        if (CollectionUtils.isEmpty(dynamicResponderProcesses) && CollectionUtils.isEmpty(dynamicInitiatorProcesses)) {
            // this is needed when the processes were not initialized in the init()
            LOG.debug("Refreshing the configuration.");
            refresh();
        }

        Collection<eu.domibus.common.model.configuration.Process> processes;
        if (processingType == ProcessingType.PUSH) {
            processes = MSHRole.SENDING == mshRole ? dynamicResponderProcesses : dynamicInitiatorProcesses;
        } else {
            processes = MSHRole.SENDING == mshRole ? dynamicInitiatorProcesses : dynamicResponderProcesses;
        }
        LOG.debug("Filtering dynamic processes for processingType [{}] and MSHRole [{}]. Found [{}] processes", processingType, mshRole, processes.size());
        processes = processes.stream()
                .filter(process -> getProcessingType(process) == processingType)
                .collect(Collectors.toList());
        LOG.debug("After filtering, found [{}] processes for processingType [{}] and MSHRole [{}]", processes.size(), processingType, mshRole);
        return processes;
    }

    public Collection<eu.domibus.common.model.configuration.Process> getDynamicProcesses(final MSHRole mshRole) {
        // TODO investigate why the configuration is empty when these lists are initialized in the first place
        if (CollectionUtils.isEmpty(dynamicResponderProcesses) && CollectionUtils.isEmpty(dynamicInitiatorProcesses)) {
            // this is needed when the processes were not initialized in the init()
            LOG.info("Refreshing the configuration.");
            refresh();
        }

        return MSHRole.SENDING.equals(mshRole) ? dynamicResponderProcesses : dynamicInitiatorProcesses;
    }

    protected Collection<eu.domibus.common.model.configuration.Process> findDynamicResponderProcesses() {
        final Collection<eu.domibus.common.model.configuration.Process> result = new ArrayList<>();
        for (final eu.domibus.common.model.configuration.Process process : this.doGetConfiguration().getBusinessProcesses().getProcesses()) {
            if (process.isDynamicResponder() && (process.isDynamicInitiator() || process.getInitiatorParties().contains(doGetConfiguration().getParty()))) {
                if (!process.getInitiatorParties().contains(doGetConfiguration().getParty())) {
                    throw new ConfigurationException(process + " does not contain self party " + doGetConfiguration().getParty() + " as an initiator party.");
                }
                LOG.debug("Found dynamic receiver process: " + process.getName());
                result.add(process);
            }
        }
        return result;
    }

    protected Collection<eu.domibus.common.model.configuration.Process> findDynamicSenderProcesses() {
        final Collection<eu.domibus.common.model.configuration.Process> result = new ArrayList<>();
        for (final eu.domibus.common.model.configuration.Process process : this.doGetConfiguration().getBusinessProcesses().getProcesses()) {
            if (process.isDynamicInitiator() && (process.isDynamicResponder() || process.getResponderParties().contains(doGetConfiguration().getParty()))) {
                if (!process.getResponderParties().contains(doGetConfiguration().getParty())) {
                    throw new ConfigurationException(process + " does not contain self party " + doGetConfiguration().getParty() + " as a responder party.");
                }
                LOG.debug("Found dynamic sender process: " + process.getName());
                result.add(process);
            }
        }
        return result;
    }

    /**
     * Method validates if dynamic discovery is enabled for current domain.
     *
     * @return true if domibus.dynamicdiscovery.useDynamicDiscovery is enabled for the current domain.
     */
    protected boolean useDynamicDiscovery() {
        return domibusPropertyProvider.getBooleanProperty(DOMIBUS_DYNAMICDISCOVERY_USE_DYNAMIC_DISCOVERY);
    }

    /* Method finds MessageExchangeConfiguration for the given parameters.
     * If property domibus.dynamicdiscovery.useDynamicDiscovery is false, only static search is done
     * else (if static search did not return result) also dynamic discovery is executed.
     * this call has the side effect of setting the partTo field in the userMessage, when dynamic discovery is used
     */
    @Override
    public MessageExchangeConfiguration findUserMessageExchangeContext(final UserMessage userMessage,
                                                                       final MSHRole mshRole,
                                                                       ProcessingType processingType,
                                                                       final SecurityProfile securityProfile,
                                                                       DynamicDiscoveryValueSource dynamicDiscoveryValueSource) throws EbMS3Exception {
        String logMessage = null;
        try {
            final MessageExchangeConfiguration exchangeConfig = super.findUserMessageExchangeContext(userMessage, mshRole, processingType, securityProfile, true);

            if (useDynamicDiscovery() && mshRole == MSHRole.SENDING) { // on the sending side only
                try {
                    verifyIfReceiverPublicCertificateIsInTheTruststore(userMessage, exchangeConfig);
                } catch (final EbMS3Exception e) {
                    // if the receiver's public certificate is not in the truststore, we just prepare the error message and rethrow the exception
                    logMessage = "Receiver public certificate not found in the truststore";
                    throw e;
                }
            }
            return exchangeConfig;
        } catch (final PModeMismatchException pme) {
            // we still throw an EBMS3Exception to the outside world
            throw EbMS3ExceptionBuilder.getInstance()
                    .cause(pme)
                    .build();
        } catch (final EbMS3Exception e) {
            LOG.debug("Error while finding UserMessageExchangeContext", e);

            String message = StringUtils.defaultIfBlank(logMessage, "pModeKey/" + (mshRole == MSHRole.SENDING ? "receiver" : "sender") + " not found");
            if (useDynamicDiscovery()) {
                LOG.info(message + ", starting the dynamic discovery process: [{}]", e.getMessage());
                doDynamicDiscovery(userMessage, mshRole, processingType, dynamicDiscoveryValueSource);
            } else {
                LOG.error(message + " and dynamic discovery is not enabled! Check property [{}] for current domain [{}]: [{}]", DOMIBUS_SMLZONE, domainProvider.getCurrentDomain(), e.getMessage());
                throw e;
            }
        }
        LOG.debug("Recalling findUserMessageExchangeContext after the dynamic discovery");
        return super.findUserMessageExchangeContext(userMessage, mshRole, processingType, securityProfile, false);
    }

    protected void verifyIfReceiverPublicCertificateIsInTheTruststore(final UserMessage userMessage, final MessageExchangeConfiguration exchangeConfig) throws EbMS3Exception {
        Party receiverParty = this.getPartyByName(exchangeConfig.getReceiverParty());

        if (receiverParty == null) { // the receiver party was not yet added to the PMode
            LOG.debug("Receiver party [{}] not found in the PMode", exchangeConfig.getReceiverParty());
            return;
        }

        if (!receiverParty.isDynamic()) {
            LOG.debug("Receiver party [{}] is not dynamic, skipping the verification of the public certificate", receiverParty.getName());
            return;
        }

        // only for dynamic parties that were added/found in the pmode:
        // the party could be discovered a while ago and is still cached in the PMode memory and found above;
        // we verify if the receiver's certificate is still in the truststore(someone could have overridden the truststore)
        LOG.info("Checking public certificate for dynamic receiver party [{}]", receiverParty.getName());

        //get the party name eg red_gw
        final String partyToNameValue = exchangeConfig.getReceiverParty();
        LegConfiguration legConfiguration = getLegConfigurationByName(exchangeConfig.getLeg());

        SecurityProfileConfiguration securityProfileConfiguration;
        try {
            securityProfileConfiguration = securityProfileProvider.getSecurityProfileConfigurationWithRSAAsDefault(legConfiguration.getSecurity().getSecurityProfile());
            Validate.notNull(securityProfileConfiguration, "Security configuration was not found");
        } catch (final SecurityProfileException | NullPointerException e) {
            throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0010)
                    .message("No security configuration found")
                    .mshRole(MSHRole.SENDING)
                    .cause(e)
                    .build();
        }

        //if no encryption is used, we don't need to check the receiver certificate in the truststore
        if (policyService.isNoSecurityPolicy(securityProfileConfiguration) || policyService.isNoEncryptionPolicy(securityProfileConfiguration)) {
            LOG.debug("Validation if public certificate of the receiver [{}] is present in the truststore: sign only/no security policy is used", partyToNameValue);
            return;
        }

        LOG.debug("Checking if public certificate for receiver party [{}] in the truststore", partyToNameValue);

        final X509Certificate receiverCertificateFromTruststore = getCertificateFromTruststore(partyToNameValue, userMessage.getMessageId());
        if (receiverCertificateFromTruststore == null) {
            LOG.info("Could not find public certificate for receiver party [{}] in the truststore. Triggering dynamic discovery", partyToNameValue);
            throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0003)
                    .message("Could not find public certificate for receiver party [" + partyToNameValue + "] in the truststore. Triggering dynamic discovery")
                    .refToMessageId(userMessage.getMessageId())
                    .build();
        }
    }

    protected void doDynamicDiscovery(final UserMessage userMessage, final MSHRole mshRole, ProcessingType processingType, DynamicDiscoveryValueSource dynamicDiscoveryValueSource) throws EbMS3Exception {
        if (processingType == ProcessingType.PULL) {
            doDynamicDiscoveryForPull(userMessage, mshRole);
        } else {
            doDynamicDiscoveryForPush(userMessage, mshRole, dynamicDiscoveryValueSource);
        }
    }

    private void doDynamicDiscoveryForPush(UserMessage userMessage, MSHRole mshRole, DynamicDiscoveryValueSource dynamicDiscoveryValueSource) throws EbMS3Exception {
        if (MSHRole.RECEIVING.equals(mshRole)) {
            synchronizedCall(() -> addSenderParty(userMessage));
        } else {
            //MSHRole.SENDING
            Collection<Process> candidates = getCandidateProcesses(userMessage, ProcessingType.PUSH, mshRole);

            //if the user didn't provide a dynamicDiscoveryValueSource, we use the default configured one
            if (dynamicDiscoveryValueSource == null) {
                final String dynamicDiscoveryLookupSourceConfigurationValue = domibusPropertyProvider.getProperty(DOMIBUS_DYNAMICDISCOVERY_LOOKUP_SOURCE);
                dynamicDiscoveryValueSource = DynamicDiscoveryValueSource.valueOf(dynamicDiscoveryLookupSourceConfigurationValue);
                LOG.debug("Retrieved the configured dynamic discovery lookup source [{}]", dynamicDiscoveryValueSource);
            }

            final DynamicDiscoveryCheckResult dynamicDiscoveryCheckResult = checkIfDynamicDiscoveryShouldBePerformed(userMessage, candidates, dynamicDiscoveryValueSource);

            final String dynamicDiscoveryLookupCacheKey = dynamicDiscoveryCheckResult.getDynamicDiscoveryLookupCacheKey();
            if (dynamicDiscoveryCheckResult.isPerformDynamicDiscovery()) {
                // do the lookup
                lookupAndUpdateConfigurationForToPartyId(dynamicDiscoveryLookupCacheKey, userMessage, dynamicDiscoveryValueSource);
            } else {
                if (DynamicDiscoveryValueSource.FINAL_RECIPIENT == dynamicDiscoveryValueSource) {
                    LOG.debug("Skip DDC lookup and add 'To Party' to UserMessage retrieved from the cache using key [{}]", dynamicDiscoveryLookupCacheKey);

                    final Party receiverPartyFromPmode = dynamicDiscoveryCheckResult.getPmodeReceiverParty();
                    final PartyId receiverPartyTo = getPartyToIdForDynamicDiscovery(dynamicDiscoveryValueSource, receiverPartyFromPmode.getName(), null);

                    addPartyToInUserMessage(userMessage, receiverPartyTo);
                } else {
                    LOG.debug("Skip DDC lookup. No need to add the 'To Party' in the UserMessage, as it was already provided by the user at message submission");
                }
            }
        }
    }

    private void doDynamicDiscoveryForPull(UserMessage userMessage, MSHRole mshRole) throws EbMS3Exception {
        // for processingType PULL, we skip DDC lookup for both SENDING and RECEIVING modes
        // we just add the party to the pMode, and link it to the matching candidate process(es?)
        if (MSHRole.RECEIVING == mshRole) {
            LOG.info("Dynamic discovery is not performed for PULL processing type in RECEIVING mode.");
        } else {
            //MSHRole.SENDING
            PartyId partyId = userMessageServiceHelper.getPartyTo(userMessage);
            // if party to is not set, we try to extract it from the mpc value
            if (partyId == null) {
                if (mpcService.containsInitiatorParty(userMessage.getMpcValue())) {
                    LOG.debug("'To Party' not set in the UserMessage, trying to extract it from the MPC value [{}]", userMessage.getMpcValue());
                    String mpcToPartyId = mpcService.extractInitiator(userMessage.getMpcValue());
                    To to = dynamicDiscoveryHelper.getDynamicPartyTo(mpcToPartyId);
                    LOG.debug("Extracted 'To Party' [{}] from the MPC value [{}]", to, userMessage.getMpcValue());
                    userMessage.getPartyInfo().setTo(to);
                }
            }
            synchronizedCall(() -> addReceiverPartyInPull(userMessage, userMessageServiceHelper.getPartyTo(userMessage)));
        }
    }

    private Collection<Process> getCandidateProcesses(UserMessage userMessage, ProcessingType processingType, MSHRole mshRole) throws EbMS3Exception {
        Collection<Process> candidates = findDynamicCandidateProcesses(userMessage, processingType, mshRole);
        LOG.info("Found [{}] dynamic discovery process candidates: [{}]. Processing type:[{}], MSHRole: [{}]",
                candidates.size(), getProcessNames(candidates), processingType, mshRole);

        if (candidates.isEmpty()) {
            throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0010)
                    .message("No matching dynamic discovery processes found for message.")
                    .refToMessageId(userMessage.getMessageId())
                    .build();
        }

        LOG.info("Found [{}] dynamic discovery candidates: [{}]. MSHRole: [{}]", candidates.size(), getProcessNames(candidates), mshRole);
        return candidates;
    }

    protected void persistAndSignal(Party configurationParty) {
        final Configuration conf = doGetConfiguration(); // from memory
        // we persist the party so that it can be retrieved on any node
        dynamicPartyDao.persistDynamicParty(conf, configurationParty);

        // signal to the nodes in cluster
        signalService.signalPModePartyAdded(configurationParty.getName());
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void removePartiesAndPersist(List<String> partyNamesToDelete) {
        if (CollectionUtils.isEmpty(partyNamesToDelete)) {
            LOG.debug("No parties to delete");
            return;
        }

        LOG.info("Preparing to delete the following parties [{}] from pMode", partyNamesToDelete);
        try {
            synchronizedCall(() -> doRemovePartiesAndPersist(partyNamesToDelete));
        } catch (EbMS3Exception ignored) {
            LOG.trace("Ignored exception ", ignored);
        } catch (Exception ex) {
            LOG.error("Error occurred while removing parties and persisting the pMode", ex);
            throw new DomibusSynchronizationException("Error occurred while removing parties and persisting the pMode", ex);
        }
    }

    /**
     * Remove the provided parties from the PMode party list businessProcesses->parties and from each process initiator and responder parties
     */
    @Override
    public void removeParties(List<String> partyNames) {
        LOG.info("Preparing to remove the following  parties [{}] from pMode", partyNames);
        for (String partyName : partyNames) {
            LOG.info("Removing from the PMode the party with alias [{}]", partyName);

            removeParty(partyName);
        }
    }

    private void doRemovePartiesAndPersist(List<String> partyNamesToDelete) {
        removeParties(partyNamesToDelete);

        for (String partyName : partyNamesToDelete) {
            dynamicPartyDao.deleteByName(partyName);
        }

        LOG.info("Signaling deleted parties [{}] from pMode", partyNamesToDelete);
        signalService.signalDeletePmodeParties(partyNamesToDelete);
    }

    private void addSenderParty(UserMessage userMessage) throws EbMS3Exception {
        Collection<Process> candidates = getCandidateProcesses(userMessage, ProcessingType.PUSH, MSHRole.RECEIVING);

        PartyId fromPartyId = getFromPartyId(userMessage);
        Party party = createOrUpdateParty(fromPartyId.getValue(), fromPartyId.getType(), null, null);
        updateInitiatorPartiesInPmode(candidates, party);

        //we persist the party so that it can be retrieved on any node
        persistAndSignal(party);
    }

    private List<String> getProcessNames(Collection<Process> candidates) {
        return candidates.stream().map(Process::getName).collect(Collectors.toList());
    }

    protected DynamicDiscoveryCheckResult checkIfDynamicDiscoveryShouldBePerformed(final UserMessage userMessage,
                                                                                   Collection<eu.domibus.common.model.configuration.Process> foundProcesses,
                                                                                   DynamicDiscoveryValueSource dynamicDiscoveryValueSource) throws EbMS3Exception {
        DynamicDiscoveryCheckResult result = new DynamicDiscoveryCheckResult();
        String dynamicDiscoveryLookupCacheKey = dynamicDiscoveryService.getLookupKeyCacheKeyForDynamicDiscovery(userMessage, dynamicDiscoveryValueSource);
        result.setDynamicDiscoveryLookupCacheKey(dynamicDiscoveryLookupCacheKey);
        result.setDynamicDiscoveryValueSource(dynamicDiscoveryValueSource);

        EndpointInfo endpointInfo = (EndpointInfo) domibusLocalCacheService.getEntryFromCache(DYNAMIC_DISCOVERY_ENDPOINT, dynamicDiscoveryLookupCacheKey);
        result.setEndpointInfo(endpointInfo);

        //final recipient or party to was not previously discovered
        if (endpointInfo == null) {
            LOG.debug("Dynamic discovery will be performed: could not find EndpointInfo in the cache using lookup key key [{}]", dynamicDiscoveryLookupCacheKey);
            result.setPerformDynamicDiscovery(true);
            return result;
        }
        final PartyEndpointInfo partyEndpointInfo = getPartyEndpointInfo(endpointInfo, userMessage.getMessageId());
        result.setPartyEndpointInfo(partyEndpointInfo);

        final String dynamicDiscoveryPartyName = getDynamicDiscoveryPartyName(partyEndpointInfo, userMessage, dynamicDiscoveryValueSource);
        final Party pmodeReceiverParty = findPartyInTheProcessResponderParties(foundProcesses, dynamicDiscoveryPartyName);
        result.setPmodeReceiverParty(pmodeReceiverParty);

        //receiver party was not found in the Pmode receiver parties; it could be that the Pmode was overridden after the final recipient was discovered
        if (pmodeReceiverParty == null) {
            LOG.debug("Dynamic discovery will be performed: could not find Party [{}] in Pmode in none of the processes [{}]", dynamicDiscoveryPartyName, getProcessNames(foundProcesses));
            result.setPerformDynamicDiscovery(true);
            return result;
        }

        X509Certificate receiverCertificateFromTruststore = getCertificateFromTruststore(dynamicDiscoveryPartyName, userMessage.getMessageId());
        result.setReceiverCertificate(receiverCertificateFromTruststore);

        //the public certificate of the receiver was not found in the truststore; it could be that the truststore was overridden after the final recipient was discovered
        if (receiverCertificateFromTruststore == null) {
            LOG.debug("Dynamic discovery will be performed: could not find public certificate with alias [{}] in the truststore", dynamicDiscoveryPartyName);
            result.setPerformDynamicDiscovery(true);
            return result;
        }
        LOG.debug("Dynamic discovery will be skipped: found all details in cache/pmode/truststore");
        result.setPerformDynamicDiscovery(false);
        return result;
    }

    protected String getDynamicDiscoveryPartyName(PartyEndpointInfo partyEndpointInfo, UserMessage userMessage, DynamicDiscoveryValueSource dynamicDiscoveryValueSource) throws EbMS3Exception {
        if (DynamicDiscoveryValueSource.FINAL_RECIPIENT == dynamicDiscoveryValueSource) {
            final String certificateCn = partyEndpointInfo.getCertificateCn();
            LOG.debug("Using the certificate common name [{}] as the dynamic discovery party name", certificateCn);
            return certificateCn;
        }
        if (DynamicDiscoveryValueSource.PARTY_TO == dynamicDiscoveryValueSource) {
            final String toParty = userMessage.getPartyInfo().getToParty();
            LOG.debug("Using the party to [{}] as the dynamic discovery party name", toParty);
            return toParty;
        }
        throw EbMS3ExceptionBuilder.getInstance()
                .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0003)
                .message("Error while getting the party name for dynamic discovery")
                .refToMessageId(userMessage.getMessageId())
                .build();
    }

    protected X509Certificate getCertificateFromTruststore(String alias, String messageId) throws EbMS3Exception {
        Domain currentDomain = domainProvider.getCurrentDomain();
        try {
            return multiDomainCertificateProvider.getCertificateFromTruststore(currentDomain, alias);
        } catch (final KeyStoreException e) {
            LOG.error("Error while checking if public certificate for party [" + alias + "] is in the truststore", e);
            throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0003)
                    .message("Error while checking if public certificate for party [" + alias + "] is in the truststore")
                    .refToMessageId(messageId)
                    .cause(e)
                    .build();
        }
    }

    /**
     * Method lookups and updates pmode configuration and truststore
     *
     * @param lookupCacheKey cached key matches the key for lookup data
     * @param userMessage    lookupAndUpdateConfigurationForToPartyId   - user message which triggered the dynamic discovery search
     * @throws EbMS3Exception
     */
    public void lookupAndUpdateConfigurationForToPartyId(String lookupCacheKey, UserMessage userMessage, DynamicDiscoveryValueSource dynamicDiscoveryValueSource) throws EbMS3Exception {
        //we look up in SMP based on the combination of (domain, participantId, participantIdScheme, action, serviceValue, serviceType)
        //if the lookup was previously done, it is retrieved from cache
        //cache is domain specific
        EndpointInfo endpointInfo = performSmpLookup(lookupCacheKey, userMessage, dynamicDiscoveryValueSource);
        LOG.debug("Found endpoint [{}]. Configuring PMode and truststore", endpointInfo.getAddress());

        //extract the party information from the Endpoint eg X509 certificate, cn, endpoint URL
        final PartyEndpointInfo partyEndpointInfo = getPartyEndpointInfo(endpointInfo, userMessage.getMessageId());

        final X509Certificate signatureX509Certificate = partyEndpointInfo.getSignatureX509Certificate();
        final String certificateCn = partyEndpointInfo.getCertificateCn();

        //we create or get the partyTo based on the certificate common name
        final PartyId receiverParty = getPartyToIdForDynamicDiscovery(dynamicDiscoveryValueSource, certificateCn, userMessage);

        //we add the partyTo in the UserMessage only when using the final recipient
        //when using the partyTo, the user should have already provided it in the UserMessage
        if (DynamicDiscoveryValueSource.FINAL_RECIPIENT == dynamicDiscoveryValueSource) {
            addPartyToInUserMessage(userMessage, receiverParty);
        }

        //update party in the Pmode with the latest discovered values; synchronized
        final String partyName = receiverParty.getValue();
        final String partyType = receiverParty.getType();
        synchronizedCall(() -> addReceiverPartyInPush(userMessage, partyEndpointInfo, receiverParty));

        //save the final recipient value and URL in the database
        final String finalRecipientValue = userMessageServiceHelper.getFinalRecipientValue(userMessage);
        final String receiverURL = endpointInfo.getAddress();
        Collection<Process> processCandidates = getCandidateProcesses(userMessage, ProcessingType.PUSH, MSHRole.SENDING);
        final List<String> partyProcessNames = getProcessNames(processCandidates);

        //we add the certificate in the Domibus truststore, domain specific
        //save certificate in the truststore using synchronization
        addInTruststoreCertificatesReceivedFromSmp(userMessage, signatureX509Certificate, partyName, endpointInfo.getCertificates());

        if (CollectionUtils.isNotEmpty(pModeEventListeners)) {
            //we call the PMode event listeners
            pModeEventListeners.stream().forEach(pModeEventListener -> {
                try {
                    LOG.debug("Notifying listener [{}] for event afterDynamicDiscoveryLookup", pModeEventListener.getName());
                    pModeEventListener.afterDynamicDiscoveryLookup(finalRecipientValue, receiverURL, partyName, partyType, partyProcessNames, certificateCn, signatureX509Certificate, dynamicDiscoveryValueSource);
                } catch (Exception e) {
                    LOG.error("Error in PMode event listener [{}]: afterDynamicDiscoveryLookup", pModeEventListener.getName(), e);
                }
            });
        }
    }

    private void addReceiverPartyInPush(UserMessage userMessage, PartyEndpointInfo partyEndpointInfo, PartyId party) throws EbMS3Exception {
        addReceiverParty(ProcessingType.PUSH, userMessage, party.getValue(), party.getType(), partyEndpointInfo.getEndpointUrl(), partyEndpointInfo.getSecurityProfile());
    }

    private void addReceiverPartyInPull(UserMessage userMessage, PartyId partyId) throws EbMS3Exception {
        if (partyId == null) {
            LOG.warn("No partyId found in the UserMessage [{}], skipping adding the receiver party in the PMode for PULL processing type", userMessage.getMessageId());
            return;
        }
        addReceiverParty(ProcessingType.PULL, userMessage, partyId.getValue(), partyId.getType(), null, null);
    }

    private void addReceiverParty(ProcessingType processingType, UserMessage userMessage, String partyName, String partyType,
                                  String partyEndpointUrl, String partySecurityProfile) throws EbMS3Exception {
        Collection<Process> processes = getCandidateProcesses(userMessage, processingType, MSHRole.SENDING);

        Party party = createOrUpdateParty(partyName, partyType, partyEndpointUrl, partySecurityProfile);

        //party is added in the responder parties only if it doesn't exist; synchronized
        updateToPartyInPmodeResponderParties(processes, party);

        //we persist the newly added party so that it can be retrieved on any node
        persistAndSignal(party);
    }

    /**
     * @param userMessage          User message
     * @param signatureCertificate Signature certificate
     * @param certificateCn        Common name of the signature certificate
     * @param allCertificates      In case of security profiles, it will contain the signature and encryption certificate
     * @throws EbMS3Exception
     */
    private void addInTruststoreCertificatesReceivedFromSmp(UserMessage userMessage,
                                                            X509Certificate signatureCertificate,
                                                            String certificateCn,
                                                            Map<String, X509Certificate> allCertificates) throws EbMS3Exception {
        //it is important to call the findUserMessageExchangeContext from the super class so that we avoid recursion(endless loop)
        final MessageExchangeConfiguration exchangeConfig = super.findUserMessageExchangeContext(userMessage, MSHRole.SENDING, ProcessingType.PUSH /* TODO: EDELIVERY-14841 */, null /* securityProfile */, false /* beforeDynamicDiscovery */);
        LegConfiguration legConfiguration = getLegConfigurationByName(exchangeConfig.getLeg());
        LOG.debug("Found leg [{}] for message exchange configuration [{}]", legConfiguration.getName(), exchangeConfig);


        SecurityProfileConfiguration securityProfileConfiguration;
        try {
            securityProfileConfiguration = securityProfileProvider.getSecurityProfileConfigurationWithRSAAsDefault(legConfiguration.getSecurity().getSecurityProfile());
            Validate.notNull(securityProfileConfiguration, "Security configuration was not found");
        } catch (final SecurityProfileException | NullPointerException e) {
            throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0010)
                    .message("No security configuration found")
                    .mshRole(MSHRole.SENDING)
                    .cause(e)
                    .build();
        }

        if (securityProfileConfiguration.isLegacyConfiguration()) {
            String alias = securityProfileService.getCertificateAliasForPurpose(certificateCn, securityProfileConfiguration, CertificatePurpose.SIGN);
            addCertificate(alias, signatureCertificate);
        } else {
            String signatureAlias = securityProfileService.getCertificateAliasForPurpose(certificateCn, securityProfileConfiguration, CertificatePurpose.SIGN);
            addCertificate(signatureAlias, signatureCertificate);

            if (securityProfileConfiguration.isEncryptionEnabled()) {
                String encryptionAlias = securityProfileService.getCertificateAliasForPurpose(certificateCn, securityProfileConfiguration, CertificatePurpose.ENCRYPT);
                final X509Certificate encryptionCertificate = getEncryptionCertificate(allCertificates);
                if (encryptionCertificate == null) {
                    throw EbMS3ExceptionBuilder.getInstance()
                            .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0010)
                            .message("Could not find the encryption certificate")
                            .mshRole(MSHRole.SENDING)
                            .build();
                }
                addCertificate(encryptionAlias, encryptionCertificate);
            }
        }
    }

    /**
     * Method adds certificate to the store. Currently, it is not possible to move this method to CertificateService since
     * MultiDomainCryptoService contains a bean of type CertificateService which would cause a circular dependency
     *
     * @param certificate - the certificate which is added to the store
     */
    private void addCertificate(String alias, final X509Certificate certificate) {
        //we log with info level since this is a critical operation; we exclude the certificate being logged to avoid log pollution
        LOG.info("Adding public certificate with alias [{}] to the truststore", alias);
        LOG.debug("Adding public certificate [{}] with alias [{}] to the truststore", certificate, alias);

        Domain currentDomain = domainProvider.getCurrentDomain();
        boolean added = multiDomainCertificateProvider.addCertificate(currentDomain, certificate, alias, true);
        if (added) {
            LOG.info("Added public certificate [{}] with alias [{}] to the truststore for domain [{}]", certificate, alias, currentDomain);
        }
    }

    protected PartyEndpointInfo getPartyEndpointInfo(EndpointInfo endpointInfo, String messageId) throws EbMS3Exception {
        final X509Certificate signatureCertificate = getSignatureCertificate(endpointInfo.getCertificates());
        if (signatureCertificate == null) {
            throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0010)
                    .message("Invalid endpoint metadata received from the dynamic discovery process.")
                    .refToMessageId(messageId)
                    .build();
        }
        //according to the SMP specification, we need to get the common name from the signature certificate
        final String certificateCn = getCommonNameFromCertificate(messageId, signatureCertificate);

        final String transportProfile = endpointInfo.getTransportProfile();
        final SecurityProfile securityProfileBasedOnTransportProfile = securityProfileProvider.getSecurityProfileBasedOnTransportProfile(transportProfile);
        if (securityProfileBasedOnTransportProfile == null) {
            throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0010)
                    .message("Could not determine the security profile based on transport profile [" + transportProfile + "]")
                    .refToMessageId(messageId)
                    .build();
        }

        return new PartyEndpointInfo(certificateCn, signatureCertificate, endpointInfo.getAddress(), securityProfileBasedOnTransportProfile.getCode());
    }

    protected X509Certificate getSignatureCertificate(Map<String, X509Certificate> certificates) {
        if (MapUtils.isEmpty(certificates)) {
            LOG.debug("No certificates found in the list of SMP certificates");
            return null;
        }
        if (certificates.size() == 1) {
            LOG.debug("Found only one certificate in the list of SMP certificates. Getting the certificate for signature");
            return certificates.values().iterator().next();
        }

        final String certificateTypeSignature = domibusPropertyProvider.getProperty(DOMIBUS_DYNAMICDISCOVERY_SMP_CERTIFICATE_TYPE_SIGNATURE);
        final X509Certificate signatureX509Certificate = certificates.get(certificateTypeSignature);
        if (signatureX509Certificate == null) {
            LOG.error("No certificate found in the list of SMP certificates for type [{}]", certificateTypeSignature);
        }
        return signatureX509Certificate;
    }

    protected X509Certificate getEncryptionCertificate(Map<String, X509Certificate> certificates) {
        if (MapUtils.isEmpty(certificates)) {
            LOG.debug("No certificates found in the list of SMP certificates");
            return null;
        }
        if (certificates.size() == 1) {
            LOG.debug("Found only one certificate in the list of SMP certificates. Getting the certificate for encryption");
            return certificates.values().iterator().next();
        }

        final String certificateTypeEncryption = domibusPropertyProvider.getProperty(DOMIBUS_DYNAMICDISCOVERY_SMP_CERTIFICATE_TYPE_ENCRYPTION);
        final X509Certificate encryptionX509Certificate = certificates.get(certificateTypeEncryption);
        if (encryptionX509Certificate != null) {
            LOG.debug("Found encryption certificate [{}] for type [{}]", encryptionX509Certificate, certificateTypeEncryption);
            return encryptionX509Certificate;
        } else {
            LOG.debug("No certificate found in the list of SMP certificates for type [{}]", certificateTypeEncryption);
        }

        final String certificateTypeExchange = domibusPropertyProvider.getProperty(DOMIBUS_DYNAMICDISCOVERY_SMP_CERTIFICATE_TYPE_EXCHANGE);
        final X509Certificate exchangeX509Certificate = certificates.get(certificateTypeExchange);
        if (exchangeX509Certificate != null) {
            LOG.debug("Found exchange certificate [{}] for type [{}]", exchangeX509Certificate, certificateTypeExchange);
            return exchangeX509Certificate;
        } else {
            LOG.debug("No certificate found in the list of SMP certificates for type [{}]", certificateTypeExchange);
        }

        return null;
    }

    protected PartyId getFromPartyId(UserMessage userMessage) throws EbMS3Exception {
        PartyId from = null;
        String messageId = getMessageId(userMessage);
        if (userMessage != null) {
            from = userMessageServiceHelper.getPartyFrom(userMessage);
        }
        if (from == null) {
            throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0003)
                    .message("Invalid From party identifier")
                    .refToMessageId(messageId)
                    .build();
        }

        return from;
    }

    protected String getMessageId(UserMessage userMessage) {
        if (userMessage == null) {
            return null;
        }
        return userMessage.getMessageId();
    }

    /**
     * Update party in the in-memory Pmode with the latest discovered values
     */
    protected synchronized Party createOrUpdateParty(String name, String partyType, String endpoint, String securityProfile) {
        LOG.info("Update the configuration party with [{}] [{}] [{}] [{}]", name, partyType, endpoint, securityProfile);
        // get the party type from Pmode; add it if party type doesn't exist
        PartyIdType partyIdType = getOrAddPartyIdTypeInPmode(partyType);

        // search if the party exists in the pMode
        Party party = doGetConfiguration().getBusinessProcesses().getParties()
                .stream().filter(p -> StringUtils.equalsIgnoreCase(p.getName(), name))
                .findFirst().orElse(null);

        // set the new endpoint if exists, otherwise copy the old one if exists
        String newEndpoint = endpoint;
        if (newEndpoint == null) {
            newEndpoint = MSH_ENDPOINT;
            if (party != null && party.getEndpoint() != null) {
                newEndpoint = party.getEndpoint();
                LOG.debug("Setting the existing party endpoint from the Pmode [{}]", newEndpoint);
            }
        }
        LOG.debug("New endpoint is [{}]", newEndpoint);

        if (party != null) {
            LOG.debug("Party [{}] exists in the in-memory Pmode", party.getName());

            final Identifier partyIdentifier = new Identifier();
            partyIdentifier.setPartyId(name);
            partyIdentifier.setPartyIdType(partyIdType);

            party.setIdentifiers(Arrays.asList(partyIdentifier));
            party.setEndpoint(newEndpoint);
            party.setSecurityProfile(securityProfile);
            party.setDynamic(true);
            party.setModificationTime(new Date());

            LOG.debug("Updated existing configuration party in the in-memory Pmode [{}]", party);

            return party;
        } else {
            //add the party in the pMode
            Party newParty = buildNewDynamicParty(name, partyIdType, newEndpoint, securityProfile);
            LOG.debug("Add new configuration party in the in-memory Pmode [{}]", newParty);
            doGetConfiguration().getBusinessProcesses().addParty(newParty);
            return newParty;
        }
    }

    @Override
    protected List<DynamicParty> onBeforePModeUpdate() {
        List<DynamicParty> dynamicParties = dynamicPartyDao.findDynamicParties();
        if (CollectionUtils.isEmpty(dynamicParties)) {
            LOG.debug("No dynamic parties found in the database before updating pmode");
            return dynamicParties;
        }

        Configuration configuration = doGetConfiguration(); // existing in-memory configuration
        dynamicParties.forEach(dynamicParty -> enrichDynamicParty(dynamicParty, configuration));

        LOG.debug("Found [{}] dynamic parties in the database before updating pmode", dynamicParties.size());
        return dynamicParties;
    }

    @Override
    protected synchronized void onAfterPModeUpdate(final List<DynamicParty> allDynamicParties) {
        //take all dynamic parties re-add them to the db (including party identifiers and links to processes)
        if (CollectionUtils.isEmpty(allDynamicParties)) {
            LOG.debug("No dynamic parties retrieved from the database before updating pmode");
            return;
        }

        final Configuration conf = doGetConfiguration(); // from memory

        // skip dynamic parties that are now present in the static pmode (e.g. because they were added manually in the pmode xml)
        List<Party> staticParties = conf.getBusinessProcesses().getParties().stream()
                .filter(party -> !party.isDynamic())
                .collect(Collectors.toList());
        LOG.debug("[{}] static parties in the the pmode: [{}]", staticParties.size(), staticParties.stream().map(Party::getName).collect(Collectors.joining(", ")));

        List<DynamicParty> dynamicPartiesToAdd = allDynamicParties.stream()
                .filter(dynamicParty -> staticParties.stream()
                        .noneMatch(p -> StringUtils.equalsIgnoreCase(p.getName(), dynamicParty.getName())))
                .collect(Collectors.toList());

        if (CollectionUtils.isEmpty(dynamicPartiesToAdd)) {
            LOG.debug("No dynamic parties retrieved from the database need to be added back to the pmode");
            return;
        }
        LOG.debug("[{}] dynamic parties to be re-added after updating the pmode: [{}]", dynamicPartiesToAdd.size(), dynamicPartiesToAdd.stream().map(DynamicParty::getName).collect(Collectors.joining(", ")));

        // add the dynamic parties to the in-memory pmode:
        List<Party> addedParties = dynamicPartiesToAdd.stream()
                .map(dynamicParty -> addDynamicParty(dynamicParty))
                .collect(Collectors.toList());

        try {
            // add the dynamic parties to the db:
            addedParties.forEach(addedParty -> dynamicPartyDao.persistDynamicParty(conf, addedParty));
        } catch (PersistenceException | DataIntegrityViolationException e) {
            LOG.warn("Could not persist dynamic parties [{}]", addedParties, e);
        }
    }


    @Override
    public void addAlreadyPersistedParty(String partyName) {
        DynamicParty dynamicParty = dynamicPartyDao.findDynamicParty(partyName);
        if (dynamicParty == null) {
            LOG.warn("Dynamic party [{}] is no longer present in the database", partyName);
            return;
        }

        Configuration configuration = doGetConfiguration(); // existing in-memory configuration
        enrichDynamicParty(dynamicParty, configuration);

        addDynamicParty(dynamicParty);
    }

    /**
     * Add dynamic party to the in-memory pmode
     */
    private Party addDynamicParty(DynamicParty dynamicParty) {
        Configuration configuration = doGetConfiguration(); // existing in-memory configuration

        final List<DynamicIdentifier> identifiers = dynamicParty.getIdentifiers();
        final DynamicIdentifier firstIdentifier = identifiers.get(0);
        if (CollectionUtils.size(identifiers) > 1) {
            LOG.warn("Multiple identifiers found for dynamic party [{}]. Only the first one will be used: [{}]", dynamicParty.getName(), firstIdentifier);
        }

        Party configurationParty = createOrUpdateParty(dynamicParty.getName(), firstIdentifier.getPartyIdTypeValue(), dynamicParty.getEndpoint(), dynamicParty.getSecurityProfile());

        // update the initiator and responder parties in the in-memory processes
        dynamicParty.getProcessNamesWherePartyIsInitiator().forEach(processName -> {
            Optional<Process> destProc = getProcessByName(configuration.getBusinessProcesses(), processName);
            destProc.ifPresent(process -> {
                if (partyIsInitiator(configurationParty, process)) {
                    LOG.debug("Party [{}] is already an initiator for process [{}]: no action", configurationParty, process);
                } else {
                    process.getInitiatorParties().add(configurationParty);
                }
            });
        });
        dynamicParty.getProcessNamesWherePartyIsResponder().forEach(processName -> {
            Optional<Process> destProc = getProcessByName(configuration.getBusinessProcesses(), processName);
            destProc.ifPresent(process -> {
                if (partyIsResponder(configurationParty, process)) {
                    LOG.debug("Party [{}] is already a responder for process [{}]: no action", configurationParty, process);
                } else {
                    process.getResponderParties().add(configurationParty);
                }
            });
        });

        return configurationParty;
    }

    private void enrichDynamicParty(DynamicParty dynamicParty, Configuration configuration) {
        // enrich dynamic parties with names of linked processes:
        List<String> initiatorProcessNames = configuration.getBusinessProcesses().getProcesses().stream()
                .filter(process -> process.getInitiatorParties().stream()
                        .anyMatch(p -> p.getName().equalsIgnoreCase(dynamicParty.getName())) || dynamicParty.isInitiatorForProcess(process))
                .map(Process::getName)
                .collect(Collectors.toList());
        dynamicParty.setProcessNamesWherePartyIsInitiator(initiatorProcessNames);

        List<String> responderProcessNames = configuration.getBusinessProcesses().getProcesses().stream()
                .filter(process -> process.getResponderParties().stream()
                        .anyMatch(p -> p.getName().equalsIgnoreCase(dynamicParty.getName())) || dynamicParty.isResponderForProcess(process))
                .map(Process::getName)
                .collect(Collectors.toList());
        dynamicParty.setProcessNamesWherePartyIsResponder(responderProcessNames);

        // enrich identifiers with the value of the partyIdType:
        dynamicParty.getIdentifiers().forEach(identifier -> {
            String partyIdTypeValue = configuration.getBusinessProcesses().getPartyIdTypes().stream()
                    .filter(partyIdType -> partyIdType.getEntityId() == identifier.getPartyIdType())
                    .findFirst().get().getValue();
            identifier.setPartyIdTypeValue(partyIdTypeValue);
        });
    }

    private Optional<Process> getProcessByName(BusinessProcesses processes, String processName) {
        return processes.getProcesses().stream()
                .filter(process -> StringUtils.equalsIgnoreCase(process.getName(), processName))
                .findAny();
    }

    private boolean partyIsInitiator(Party newParty, Process process) {
        return process.getInitiatorParties().stream().anyMatch(p -> p.getName().equals(newParty.getName()));
    }

    private boolean partyIsResponder(Party newParty, Process process) {
        return process.getInitiatorParties().stream().anyMatch(p -> p.getName().equals(newParty.getName()));
    }

    protected Party buildNewDynamicParty(String name, PartyIdType configurationType, String endpoint, String securityProfile) {
        Party newConfigurationParty = new Party();
        final Identifier partyIdentifier = new Identifier();
        partyIdentifier.setPartyId(name);
        partyIdentifier.setPartyIdType(configurationType);

        newConfigurationParty.setName(name);
        newConfigurationParty.getIdentifiers().add(partyIdentifier);
        newConfigurationParty.setEndpoint(endpoint);
        newConfigurationParty.setSecurityProfile(securityProfile);

        newConfigurationParty.setDynamic(true);
        Date creationTime = new Date();
        newConfigurationParty.setCreationTime(creationTime);
        newConfigurationParty.setModificationTime(creationTime);

        return newConfigurationParty;
    }

    protected PartyIdType getOrAddPartyIdTypeInPmode(String partyType) {
        BusinessProcesses businessProcesses = doGetConfiguration().getBusinessProcesses();
        Set<PartyIdType> partyIdTypes = businessProcesses.getPartyIdTypes();
        if (partyIdTypes == null) {
            LOG.info("Empty partyIdTypes set");
            partyIdTypes = new HashSet<>();
        }

        PartyIdType partyIdType = null;
        for (final PartyIdType t : partyIdTypes) {
            if (StringUtils.equalsIgnoreCase(t.getValue(), partyType)) {
                LOG.debug("PartyIdType exists in the pmode [{}]", partyType);
                partyIdType = t;
            }
        }
        // add to partyIdType list
        if (partyIdType == null) {
            LOG.debug("Add new PartyIdType [{}]", partyType);
            partyIdType = new PartyIdType();
            partyIdType.setName(partyType);
            partyIdType.setValue(partyType);
            partyIdTypes.add(partyIdType);
            businessProcesses.setPartyIdTypes(partyIdTypes);

            this.dynamicPartyDao.persistDynamicPartyIdType(businessProcesses, partyIdType);
        }
        return partyIdType;
    }

    //party is added in the responder parties only if it doesn't exist
    protected synchronized void updateToPartyInPmodeResponderParties(Collection<eu.domibus.common.model.configuration.Process> candidates, Party configurationParty) {
        LOG.debug("Update Pmode processes->responderParties with party [{}]", configurationParty.getName());

        for (final Process candidate : candidates) {
            final Party responderParty = findResponderPartyInProcess(candidate, configurationParty.getName());
            if (responderParty == null) {
                LOG.info("Adding party [{}] in the process responder parties of candidate process [{}]", configurationParty.getName(), candidate.getName());
                candidate.getResponderParties().add(configurationParty);
            }
        }
    }

    protected Party findPartyInTheProcessResponderParties(Collection<eu.domibus.common.model.configuration.Process> candidates, String partyName) {
        for (final Process candidate : candidates) {
            final Party responderParty = findResponderPartyInProcess(candidate, partyName);
            if (responderParty != null) {
                LOG.info("Found existing party [{}] in the process responder parties [{}]", partyName, candidate.getName());
                return responderParty;
            }
        }
        return null;
    }

    protected Party findResponderPartyInProcess(eu.domibus.common.model.configuration.Process process, String partyName) {
        for (final Party party : process.getResponderParties()) {
            if (StringUtils.equalsIgnoreCase(partyName, party.getName())) {
                LOG.debug("Party [{}] found as responder in process [{}]", partyName, process.getName());
                return party;
            }
        }

        return null;
    }

    protected synchronized void updateInitiatorPartiesInPmode(Collection<eu.domibus.common.model.configuration.Process> candidates, Party configurationParty) {
        LOG.debug("Update InitiatorParties in Pmode with party [{}] for [{}] candidate processes", configurationParty.getName(), candidates.size());
        for (final Process candidate : candidates) {
            boolean partyFound = false;
            for (final Party party : candidate.getInitiatorParties()) {
                if (StringUtils.equalsIgnoreCase(configurationParty.getName(), party.getName())) {
                    partyFound = true;
                    LOG.debug("Party [{}] already found as initiator in candidate process [{}]", party.getName(), candidate.getName());
                    break;
                }
            }
            if (!partyFound) {
                candidate.getInitiatorParties().add(configurationParty);
                LOG.info("Party [{}] added as initiator in candidate process [{}]", configurationParty.getName(), candidate.getName());
            }
        }
    }

    /**
     * Set partyTo in UserMessage
     */
    protected void addPartyToInUserMessage(UserMessage userMessage, PartyId receiverParty) {
        LOG.debug("Adding partyTo in the UserMessage [{}]", receiverParty);

        To toPartyInfo = userMessage.getPartyInfo().getTo();
        toPartyInfo.setToPartyId(receiverParty);
        if (toPartyInfo.getToRole() == null) {
            PartyRole partyRole = dynamicDiscoveryHelper.getDynamicPartyRole();
            LOG.debug("Adding partyTo role in the UserMessage [{}]", partyRole.getValue());
            toPartyInfo.setToRole(partyRole);
        }
    }

    /**
     * It creates or gets the receiver party based on the certificate common name
     */
    private PartyId getPartyToIdForDynamicDiscovery(DynamicDiscoveryValueSource dynamicDiscoveryValueSource, String certificateCn, UserMessage userMessage) throws EbMS3Exception {
        String partyName = null;
        String partyType = null;
        if (DynamicDiscoveryValueSource.FINAL_RECIPIENT == dynamicDiscoveryValueSource) {
            partyName = certificateCn;
            LOG.debug("DDC: using certificate common name [{}] as party name", partyName);

            String configuredPartyType = dynamicDiscoveryService.getPartyIdType();
            LOG.debug("DDC: using configured party type [{}]", configuredPartyType);

            // double check not to add empty value as a type
            // because it is invalid by the oasis messaging  xsd
            if (StringUtils.isNotBlank(configuredPartyType)) {
                LOG.debug("DDC: using configured party type [{}]", configuredPartyType);
                partyType = configuredPartyType;
            }
        }
        if (DynamicDiscoveryValueSource.PARTY_TO == dynamicDiscoveryValueSource) {
            final PartyId partyTo = userMessageServiceHelper.getPartyTo(userMessage);
            if (partyTo == null) {
                throw EbMS3ExceptionBuilder.getInstance()
                        .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0010)
                        .message("Could not find PartyTo in UserMessage")
                        .refToMessageId(userMessage.getMessageId())
                        .build();
            }
            partyName = partyTo.getValue();
            LOG.debug("DDC: using PartyTo value as party name [{}]", partyName);
            partyType = partyTo.getType();
            LOG.debug("DDC: using PartyTo type as party type [{}]", partyType);
        }

        final PartyId receiverParty = partyIdDictionaryService.findOrCreateParty(partyName, partyType);
        return receiverParty;
    }

    private String getCommonNameFromCertificate(String messageId, X509Certificate certificate) throws EbMS3Exception {
        try {
            //parse certificate for common name = toPartyId
            String cn = certificateService.extractCommonName(certificate);
            LOG.debug("Extracted the common name [{}]", cn);
            return cn;
        } catch (final InvalidNameException e) {
            LOG.error("Error while extracting CommonName from certificate", e);
            throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0003)
                    .message("Error while extracting CommonName from certificate")
                    .refToMessageId(messageId)
                    .cause(e)
                    .build();
        }
    }

    protected EndpointInfo performSmpLookup(String lookupCacheKey, UserMessage userMessage, DynamicDiscoveryValueSource dynamicDiscoveryValueSource) throws EbMS3Exception {
        final String dynamicDiscoveryIdentifierValue = getDynamicDiscoveryIdentifierValue(userMessage, dynamicDiscoveryValueSource);
        final String dynamicDiscoveryIdentifierType = getDynamicDiscoveryIdentifierType(userMessage, dynamicDiscoveryValueSource);

        if (StringUtils.isBlank(dynamicDiscoveryIdentifierValue)) {
            String errorMessage = "Dynamic discovery processes found for message but finalRecipient information is missing in messageProperties.";
            if (DynamicDiscoveryValueSource.PARTY_TO == dynamicDiscoveryValueSource) {
                errorMessage = "Dynamic discovery process found and lookup source is set to [PARTY_TO] but PartyTo is missing.";
            }

            throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0010)
                    .message(errorMessage)
                    .refToMessageId(userMessage.getMessageId())
                    .build();
        }
        LOG.info("Perform lookup by identifier type [{}] and value [{}]", dynamicDiscoveryIdentifierType, dynamicDiscoveryIdentifierValue);

        //lookup sml/smp - result is cached
        final EndpointInfo endpoint = dynamicDiscoveryService.lookupInformation(lookupCacheKey, dynamicDiscoveryIdentifierValue,
                dynamicDiscoveryIdentifierType,
                userMessage.getActionValue(),
                userMessage.getService().getValue(),
                userMessage.getService().getType());

        // The SMP entries missing this info are not for the use of Domibus
        if (StringUtils.isEmpty(endpoint.getAddress()) || MapUtils.isEmpty(endpoint.getCertificates())) {
            throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0010)
                    .message("Invalid endpoint metadata received from the dynamic discovery process.")
                    .refToMessageId(userMessage.getMessageId())
                    .build();
        }
        LOG.debug("Lookup successful: [{}]", endpoint.getAddress());
        return endpoint;
    }

    protected String getDynamicDiscoveryIdentifierValue(UserMessage userMessage, DynamicDiscoveryValueSource dynamicDiscoveryValueSource) {
        if (DynamicDiscoveryValueSource.FINAL_RECIPIENT == dynamicDiscoveryValueSource) {
            final String finalRecipientValue = userMessageServiceHelper.getFinalRecipientValue(userMessage);
            LOG.debug("Dynamic discovery identifier for FINAL_RECIPIENT: [{}]", finalRecipientValue);
            return finalRecipientValue;
        }
        if (DynamicDiscoveryValueSource.PARTY_TO == dynamicDiscoveryValueSource) {
            final String toParty = userMessage.getPartyInfo().getToParty();
            LOG.debug("Dynamic discovery identifier for PARTY_TO: [{}]", toParty);
            return toParty;
        }
        LOG.error("Dynamic discovery identifier is not supported for value source [{}]", dynamicDiscoveryValueSource);
        return null;
    }

    protected String getDynamicDiscoveryIdentifierType(UserMessage userMessage, DynamicDiscoveryValueSource dynamicDiscoveryValueSource) {
        if (DynamicDiscoveryValueSource.FINAL_RECIPIENT == dynamicDiscoveryValueSource) {
            final String finalRecipientType = userMessageServiceHelper.getFinalRecipientType(userMessage);
            LOG.debug("Dynamic discovery identifier type for FINAL_RECIPIENT: [{}]", finalRecipientType);
            return finalRecipientType;
        }
        if (DynamicDiscoveryValueSource.PARTY_TO == dynamicDiscoveryValueSource) {
            PartyId partyTo = userMessageServiceHelper.getPartyTo(userMessage);
            if (partyTo == null) {
                LOG.warn("Could not find PartyTo in UserMessage");
                return null;
            }
            final String toPartyType = partyTo.getType();
            LOG.debug("Dynamic discovery identifier type for PARTY_TO: [{}]", toPartyType);
            return toPartyType;
        }
        LOG.error("Dynamic discovery type is not supported for value source [{}]", dynamicDiscoveryValueSource);
        return null;
    }

    /*
     * Check all dynamic processes to find candidates for dynamic discovery lookup.
     */
    protected Collection<eu.domibus.common.model.configuration.Process> findDynamicCandidateProcesses(UserMessage userMessage,
                                                                                                      ProcessingType processingType, final MSHRole mshRole) {
        LOG.debug("Finding dynamic candidate processes for msh role [{}]", mshRole);
        Collection<eu.domibus.common.model.configuration.Process> candidates = new HashSet<>();
        Collection<eu.domibus.common.model.configuration.Process> processes = getDynamicProcesses(processingType, mshRole);
        LOG.debug("[{}] dynamic processes for msh role [{}]", CollectionUtils.size(processes), mshRole);

        for (final Process process : processes) {
            if (matchDynamicProcess(process, mshRole)) {
                LOG.debug("Dynamic process matched: [{}] [{}]", process.getName(), mshRole);
                for (final LegConfiguration legConfiguration : process.getLegs()) {
                    if (StringUtils.equalsIgnoreCase(legConfiguration.getService().getValue(), userMessage.getService().getValue()) &&
                            StringUtils.equalsIgnoreCase(legConfiguration.getAction().getValue(), userMessage.getActionValue())) {
                        LOG.debug("Leg [{}] of process [{}] matched, adding process.", legConfiguration.getName(), process.getName());
                        candidates.add(process); // this is a set, so the process is only added once, event if multiple legs happen to match
                    }
                }
            }
        }

        return candidates;
    }

    /*
     * On the receiving, the initiator is unknown, on the sending side the responder is unknown.
     */
    protected boolean matchDynamicProcess(final Process process, MSHRole mshRole) {
        if (MSHRole.RECEIVING.equals(mshRole)) {
            return process.isDynamicInitiator() || process.getInitiatorParties().contains(this.doGetConfiguration().getParty());
        } else { // MSHRole.SENDING
            return process.isDynamicResponder() || process.getResponderParties().contains(this.doGetConfiguration().getParty());
        }
    }

    public DynamicDiscoveryService getDynamicDiscoveryService() {
        return dynamicDiscoveryService;
    }


}
