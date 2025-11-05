package eu.domibus.core.pmode.provider.dynamicdiscovery;

import eu.domibus.api.cluster.SignalService;
import eu.domibus.api.dynamicdyscovery.DynamicDiscoveryLookupEntity;
import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.model.DynamicDiscoveryValueSource;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.pki.CertificateService;
import eu.domibus.api.pki.MultiDomainCryptoService;
import eu.domibus.api.pmode.PModeEventListener;
import eu.domibus.core.pmode.provider.PModeProvider;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.collections.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.time.DateUtils;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.retry.RecoveryCallback;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.stereotype.Service;

import java.security.cert.X509Certificate;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

import static eu.domibus.core.pmode.provider.dynamicdiscovery.DynamicDiscoveryConfig.DYNAMIC_DISCOVERY_RETRY_TEMPLATE;
import static java.lang.String.format;

/**
 * @author Cosmin Baciu
 * @since 5.1.1
 */
@Service
public class DynamicDiscoveryLookupService implements PModeEventListener {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(DynamicDiscoveryLookupService.class);

    private static final String PMODE_EVENT_LISTENER_NAME = DynamicDiscoveryLookupService.class.getName();

    private final Map<String, String> finalRecipientAccessPointUrls = new ConcurrentHashMap<>();

    protected DynamicDiscoveryLookupDao dynamicDiscoveryLookupDao;
    protected CertificateService certificateService;
    protected MultiDomainCryptoService multiDomainCryptoService;
    protected DomainContextProvider domainProvider;
    protected DynamicDiscoveryLookupHelper dynamicDiscoveryLookupHelper;
    protected PModeProvider pModeProvider;
    protected SignalService signalService;
    protected RetryTemplate dynamicDiscoveryRetryTemplate;

    public DynamicDiscoveryLookupService(DynamicDiscoveryLookupDao dynamicDiscoveryLookupDao,
                                         CertificateService certificateService,
                                         MultiDomainCryptoService multiDomainCryptoService,
                                         DomainContextProvider domainProvider,
                                         DynamicDiscoveryLookupHelper dynamicDiscoveryLookupHelper,
                                         PModeProvider pModeProvider,
                                         SignalService signalService,
                                         @Qualifier(DYNAMIC_DISCOVERY_RETRY_TEMPLATE) RetryTemplate dynamicDiscoveryRetryTemplate) {
        this.dynamicDiscoveryLookupDao = dynamicDiscoveryLookupDao;
        this.certificateService = certificateService;
        this.multiDomainCryptoService = multiDomainCryptoService;
        this.domainProvider = domainProvider;
        this.dynamicDiscoveryLookupHelper = dynamicDiscoveryLookupHelper;
        this.pModeProvider = pModeProvider;
        this.signalService = signalService;
        this.dynamicDiscoveryRetryTemplate = dynamicDiscoveryRetryTemplate;
    }

    @Override
    public String getName() {
        return PMODE_EVENT_LISTENER_NAME;
    }

    @Override
    public void onRefreshPMode() {
        LOG.info("Clearing the final recipient cache");

        //TODO do we need to clear this cache on PMode refresh?
        clearFinalRecipientAccessPointUrlsCache();
    }

    /**
     * Save the final recipient URL in the database and in the memory cache.
     * Save the time when the DDC lookup was performed last time.
     * We use the discovered time as retention parameter to clean up using a job the dynamically discovered certificates and parties.
     */
    @Override
    public void afterDynamicDiscoveryLookup(String finalRecipientValue,
                                            String finalRecipientUrl,
                                            String partyName,
                                            String partyType,
                                            List<String> partyProcessNames,
                                            String certificateCn,
                                            X509Certificate x509Certificate,
                                            DynamicDiscoveryValueSource dynamicDiscoveryValueSource) {
        dynamicDiscoveryRetryTemplate.execute(
                context -> {
                    dynamicDiscoveryLookupHelper.saveDynamicDiscoveryLookupTime(finalRecipientValue, finalRecipientUrl, partyName, partyType, partyProcessNames, certificateCn, x509Certificate, dynamicDiscoveryValueSource);
                    return null;
                },
                (RecoveryCallback<String>) context -> {
                    //DataIntegrityViolationException is expected here (defined in
                    Throwable lastThrowable = context.getLastThrowable();
                    //in a cluster environment, a DDC lookup entity can be created/updated in parallel and a unique constraint is raised but the retry will solve the issue
                    String message = format("Could not create or update DDC lookup entity with finalRecipientValue [%s], " +
                                    "partyName [%s], " +
                                    "dynamicDiscoveryValueSource [%s]. " +
                                    "It could be that another node updated the same entity in parallel. " +
                                    "Retried [%s] times.",
                            finalRecipientValue,
                            partyName,
                            dynamicDiscoveryValueSource,
                            context.getRetryCount());
                    throw new DomibusCoreException(DomibusCoreErrorCode.DOM_001, message, lastThrowable);
                }
        );
        //update the final recipient URL cache
        finalRecipientAccessPointUrls.put(finalRecipientValue, finalRecipientUrl);

    }

    public String getEndpointURL(String finalRecipient) {
        if (finalRecipient == null) {
            LOG.debug("No final recipient provided");
            return null;
        }
        String finalRecipientAPUrl = finalRecipientAccessPointUrls.get(finalRecipient);

        if (StringUtils.isNotBlank(finalRecipientAPUrl)) {
            LOG.debug("Getting from cache the endpoint URL for final recipient [{}]", finalRecipient);
            return finalRecipientAPUrl;
        }
        LOG.debug("Checking from database the endpoint URL for final recipient [{}]", finalRecipient);
        final DynamicDiscoveryLookupEntity lookupEntity = dynamicDiscoveryLookupDao.findByFinalRecipient(finalRecipient);
        if (lookupEntity == null) {
            LOG.debug("No endpoint URL found in the database for final recipient [{}]", finalRecipient);
            return null;
        }
        finalRecipientAPUrl = lookupEntity.getFinalRecipientUrl();
        LOG.debug("Updating the cache from database for final recipient [{}] with endpoint URL [{}]", finalRecipient, finalRecipientAPUrl);
        finalRecipientAccessPointUrls.put(finalRecipient, finalRecipientAPUrl);
        return finalRecipientAPUrl;
    }

    public void clearFinalRecipientAccessPointUrlsCache() {
        finalRecipientAccessPointUrls.clear();
    }

    public Map<String, String> getFinalRecipientAccessPointUrls() {
        return finalRecipientAccessPointUrls;
    }


    /**
     * Cleans the dynamically discovered entries which were not discovered more recently than the specified number of hours
     * It deletes the DCC entries from the truststore/PMode/database
     */
    public void deleteDDCLookupEntriesNotDiscoveredInTheLastPeriod(int retentionInHours, BooleanSupplier shouldStop) {
        Date dateLimit = DateUtils.addHours(new Date(), retentionInHours * -1);

        deleteDDCLookupEntriesNotDiscoveredInTheLastPeriod(dateLimit, shouldStop);
    }

    public void deleteDDCLookupEntriesNotDiscoveredInTheLastPeriod(Date dateLimit, BooleanSupplier shouldStop) {
        //clean expired DDC certificates from the truststore
        deleteFromTruststoreExpiredDdcCertificates(dateLimit);

        if (shouldStop != null && shouldStop.getAsBoolean()) {
            LOG.info("Delete DDC lookup entries not discovered in the last period needs to stop now.");
            return;
        }

        //clean expired DDC parties from the PMode
        deleteFromPmodeExpiredDdcParties(dateLimit);

        if (shouldStop != null && shouldStop.getAsBoolean()) {
            LOG.info("Delete DDC lookup entries not discovered in the last period needs to stop now.");
            return;
        }

        //clean expired DDC final recipients from the database and from the cache
        deleteExpiredDdcFinalRecipients(dateLimit);
    }

    protected void deleteFromTruststoreExpiredDdcCertificates(Date dateLimit) {
        //DDC certificates
        LOG.info("Getting the DDC certificates which were not discovered more recently than [{}]", dateLimit);
        final List<String> certificateCNs = dynamicDiscoveryLookupDao.findCertificatesNotDiscoveredInTheLastPeriod(dateLimit);
        if (CollectionUtils.isEmpty(certificateCNs)) {
            LOG.info("No DDC certificates not discovered more recently than [{}] found", dateLimit);
            return;
        }

        LOG.info("Deleting [{}] from truststore the DDC certificates not discovered more recently than [{}] with the following CNs: [{}]", certificateCNs.size(), dateLimit, certificateCNs);
        deleteCertificatesFromTruststore(certificateCNs);
    }

    protected void deleteFromPmodeExpiredDdcParties(Date dateLimit) {
        LOG.info("Getting the DDC parties which were not discovered more recently than [{}]", dateLimit);
        List<String> partyNames = dynamicDiscoveryLookupDao.findPartiesNotDiscoveredInTheLastPeriod(dateLimit);
        final String accessPointPartyName = pModeProvider.getGatewayParty().getName();
        List<String> partyNamesToDelete = partyNames.stream().filter(partyName -> !StringUtils.equalsIgnoreCase(partyName, accessPointPartyName)).collect(Collectors.toList());

        if (CollectionUtils.isEmpty(partyNamesToDelete)) {
            LOG.info("No DDC parties not discovered more recently than [{}] found", dateLimit);
            return;
        }

        LOG.info("Deleting [{}] from PMode the DDC parties not discovered more recently than [{}] with the following party names: [{}]", partyNamesToDelete.size(), dateLimit, partyNamesToDelete);
        pModeProvider.removePartiesAndPersist(partyNamesToDelete);
    }

    public void deleteExpiredDdcFinalRecipients(Date dateLimit) {
        final List<DynamicDiscoveryLookupEntity> dynamicDiscoveryLookupEntities = dynamicDiscoveryLookupHelper.deleteFromDatabaseExpiredDdcFinalRecipients(dateLimit);
        if (CollectionUtils.isEmpty(dynamicDiscoveryLookupEntities)) {
            LOG.debug("There are no expired DDC final recipients entities to delete");
            return;
        }

        final List<String> finalRecipients = dynamicDiscoveryLookupEntities.stream().map(discoveryLookupEntity -> discoveryLookupEntity.getFinalRecipientValue()).collect(Collectors.toList());

        //removing from the URL cache the final recipients value and signal to delete it also from the other members from the cluster
        deleteFinalRecipientsFromCache(finalRecipients);
        signalService.signalDeleteFinalRecipientCache(finalRecipients);
    }

    public void deleteFinalRecipientsFromCache(List<String> finalRecipients) {
        for (String finalRecipient : finalRecipients) {
            finalRecipientAccessPointUrls.remove(finalRecipient);
        }
    }

    protected void deleteCertificatesFromTruststore(List<String> certificateCNs) {
        final Domain currentDomain = domainProvider.getCurrentDomain();
        multiDomainCryptoService.removeCertificate(currentDomain, certificateCNs);
    }

}
