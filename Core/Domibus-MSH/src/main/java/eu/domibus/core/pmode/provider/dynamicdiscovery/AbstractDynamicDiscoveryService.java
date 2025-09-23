package eu.domibus.core.pmode.provider.dynamicdiscovery;

import eu.domibus.api.cache.DomibusLocalCacheService;
import eu.domibus.api.model.DynamicDiscoveryValueSource;
import eu.domibus.api.model.UserMessage;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.pki.CertificateService;
import eu.domibus.api.pki.MultiDomainCryptoService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.proxy.DomibusProxy;
import eu.domibus.api.proxy.DomibusProxyService;
import eu.domibus.api.security.X509CertificateService;
import eu.domibus.api.util.DateUtil;
import eu.domibus.api.util.DomibusStringUtil;
import eu.domibus.common.DomibusCacheConstants;
import eu.domibus.core.crypto.TLSGenericSSLContextImpl;
import eu.domibus.core.exception.ConfigurationException;
import eu.domibus.core.message.UserMessageServiceHelper;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.europa.ec.dynamicdiscovery.core.extension.IExtension;
import eu.europa.ec.dynamicdiscovery.core.fetcher.impl.DefaultURLFetcher;
import eu.europa.ec.dynamicdiscovery.core.locator.IPublisherLocator;
import eu.europa.ec.dynamicdiscovery.core.locator.impl.DefaultBDXRLocator;
import eu.europa.ec.dynamicdiscovery.core.locator.impl.StaticMapMetadataLocator;
import eu.europa.ec.dynamicdiscovery.core.provider.impl.DefaultDocumentRequestProvider;
import eu.europa.ec.dynamicdiscovery.core.reader.impl.DefaultBDXRReader;
import eu.europa.ec.dynamicdiscovery.core.security.impl.DefaultProxy;
import eu.europa.ec.dynamicdiscovery.core.security.impl.DefaultSignatureValidator;
import eu.europa.ec.dynamicdiscovery.enums.DNSLookupType;
import eu.europa.ec.dynamicdiscovery.exception.ConnectionException;
import eu.europa.ec.dynamicdiscovery.exception.TechnicalException;
import eu.europa.ec.dynamicdiscovery.model.SMPEndpoint;
import eu.europa.ec.dynamicdiscovery.model.identifiers.SMPDocumentIdentifier;
import eu.europa.ec.dynamicdiscovery.model.identifiers.SMPParticipantIdentifier;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.collections4.MapUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.time.DateFormatUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.Cacheable;

import javax.net.ssl.SSLContext;
import java.security.KeyManagementException;
import java.security.KeyStore;
import java.security.NoSuchAlgorithmException;
import java.security.cert.X509Certificate;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;

/**
 * Abstract class implement common methods for Oasis and Peppol dynamic discovery
 *
 * @author Joze Rihtarsic
 * @author Cosmin Baciu
 * @since 5.0
 */
public abstract class AbstractDynamicDiscoveryService implements DynamicDiscoveryService {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(AbstractDynamicDiscoveryService.class);

    private static final Pattern IDENTIFIER_PATTERN = Pattern.compile("^(?<scheme>.+?)::(?<value>.+)$");

    @Autowired
    protected UserMessageServiceHelper userMessageServiceHelper;

    @Autowired
    protected DomainContextProvider domainProvider;

    @Autowired
    DateUtil dateUtil;

    @Autowired
    DomibusStringUtil domibusStringUtil;

    @Autowired
    protected DynamicDiscoveryUtil dynamicDiscoveryUtil;

    @Autowired
    protected DomibusPropertyProvider domibusPropertyProvider;

    @Autowired
    protected MultiDomainCryptoService multiDomainCertificateProvider;

    @Autowired
    protected CertificateService certificateService;

    @Autowired
    protected DomibusProxyService domibusProxyService;

    @Autowired
    protected DomibusHttpRoutePlanner domibusHttpRoutePlanner;

    @Autowired
    private X509CertificateService x509CertificateService;

    @Autowired
    protected TLSGenericSSLContextImpl tlsGenericSSLContext;

    @Autowired
    protected ObjectProvider<SMPDocumentIdentifier> documentIdentifiers;

    @Autowired
    protected ObjectProvider<SMPParticipantIdentifier> participantIdentifiers;

    @Autowired
    protected ObjectProvider<DefaultProxy> proxies;

    @Autowired
    protected ObjectProvider<StaticMapMetadataLocator> staticMapMetadataLocators;

    @Autowired
    protected ObjectProvider<DefaultBDXRLocator> bdxrLocators;

    @Autowired
    protected ObjectProvider<DomibusCertificateValidator> domibusCertificateValidators;

    @Autowired
    protected ObjectProvider<DefaultURLFetcher> urlFetchers;

    @Autowired
    protected ObjectProvider<DefaultBDXRReader> bdxrReaders;

    @Autowired
    protected ObjectProvider<DefaultDocumentRequestProvider> defaultProviders;

    @Autowired
    protected ObjectProvider<DefaultSignatureValidator> signatureValidators;

    @Autowired
    protected ObjectProvider<EndpointInfo> endpointInfos;

    /**
     * Get Default Discovery partyId type specific to implementation of the dynamic discovery service
     *
     * @return discovery party type
     */
    protected abstract String getPartyIdTypePropertyName();

    /**
     * Get responder role specific to implementation of the dynamic discovery service
     *
     * @return responder role
     */
    protected abstract String getPartyIdResponderRolePropertyName();

    protected abstract String getRegexCertificateSubjectValidationPropertyName();

    protected abstract List<IExtension> getSMPDocumentExtensions();


    @Cacheable(cacheManager = DomibusCacheConstants.CACHE_MANAGER, value = DomibusLocalCacheService.DYNAMIC_DISCOVERY_ENDPOINT, key = "#lookupKey")
    public EndpointInfo lookupInformation(final String lookupKey,
                                          final String dynamicDiscoveryIdentifierValue,
                                          final String dynamicDiscoveryIdentifierType,
                                          final String documentId,
                                          final String processId,
                                          final String processIdScheme) {

        LOG.info("[SMP] Do the lookup by participant identifier [{}] and scheme [{}], document identifier [{}], process identifier [{}] and scheme [{}]",
                dynamicDiscoveryIdentifierValue,
                dynamicDiscoveryIdentifierType,
                documentId,
                processId,
                processIdScheme);

        try {
            final SMPEndpoint endpoint = discoverEndpoint(dynamicDiscoveryIdentifierValue, dynamicDiscoveryIdentifierType, documentId, processId, processIdScheme);

            final Map<String, X509Certificate> certificates = endpoint.getCertificates();
            checkForEmptyCertificates(certificates, dynamicDiscoveryIdentifierValue, dynamicDiscoveryIdentifierType);

            x509CertificateService.validateClientX509Certificates(certificates.values().toArray(new X509Certificate[0]));

            return endpointInfos.getObject(endpoint.getTransportProfile().getIdentifier(), endpoint.getAddress(), certificates);
        } catch (TechnicalException exc) {
            String msg = "Could not fetch metadata from SMP for documentId [" + documentId + "] and processId [" + processId + "]";
            // log error, because cause in ConfigurationException is consumed.
            LOG.error(msg, exc);
            throw new ConfigurationException(msg, exc);
        }
    }

    protected SMPEndpoint discoverEndpoint(String dynamicDiscoveryIdentifierValue, String dynamicDiscoveryIdentifierType, String documentId, String processId, String processIdScheme) throws TechnicalException {
        eu.europa.ec.dynamicdiscovery.service.impl.DynamicDiscoveryService smpClientService = createDynamicDiscoveryClient();

        LOG.debug("Getting Request details for ServiceMetadata");
        final SMPParticipantIdentifier participantIdentifier = participantIdentifiers.getObject(dynamicDiscoveryIdentifierValue, dynamicDiscoveryIdentifierType);
        final SMPDocumentIdentifier documentIdentifier = createDocumentIdentifier(documentId);
        LOG.debug("Getting ServiceMetadata using Participant Identifier [{}] and scheme [{}], Document Identifier [{}] and scheme [{}]",
                participantIdentifier.getIdentifier(),
                participantIdentifier.getScheme(),
                documentIdentifier.getIdentifier(),
                documentIdentifier.getScheme());

        List<String> transportProfiles = dynamicDiscoveryUtil.getAvailableTransportProfileForHighestRankingSecurityProfile();
        LOG.debug("Getting the endpoint for {}", transportProfiles);

        final SMPEndpoint endpoint = smpClientService.discoverEndpoint(participantIdentifier, documentIdentifier, processId, processIdScheme, transportProfiles);
        LOG.debug("Endpoint for transport profile [{}] - [{}]", transportProfiles, endpoint);

        if (endpoint == null || StringUtils.isBlank(endpoint.getAddress())) {
            throw new ConfigurationException("Could not fetch metadata for: " + dynamicDiscoveryIdentifierValue + " " + dynamicDiscoveryIdentifierType + " " + documentId +
                    " " + processId + " " + processIdScheme + " using the AS4 Protocol " + transportProfiles);
        }
        return endpoint;
    }

    protected void checkForEmptyCertificates(Map<String, X509Certificate> certificates, String finalRecipientValue, String finalRecipientType) {
        if (MapUtils.isEmpty(certificates)) {
            throw new ConfigurationException("Could not validate certificate: certificate is empty for participant identifier [" + finalRecipientValue + "] and scheme [" + finalRecipientType + "]");
        }
        for (Map.Entry<String, X509Certificate> entry : certificates.entrySet()) {
            if (entry.getValue() == null) {
                String message = String.format("Could not validate certificate: certificate is empty for code [%s], participant identifier [%s], and scheme [%s]",
                        entry.getKey(), finalRecipientValue, finalRecipientType);
                throw new ConfigurationException(message);
            }
        }
    }

    protected eu.europa.ec.dynamicdiscovery.service.impl.DynamicDiscoveryService createDynamicDiscoveryClient() {
        final String regexCertificateSubjectValidationPropertyName = getRegexCertificateSubjectValidationPropertyName();
        final String certRegex = domibusPropertyProvider.getProperty(regexCertificateSubjectValidationPropertyName);
        if (StringUtils.isBlank(certRegex)) {
            LOG.debug("The value for property [{}] is empty.", regexCertificateSubjectValidationPropertyName);
        }

        final List<String> allowedCertificatePolicyIDs = getAllowedSMPCertificatePolicyOIDs();

        LOG.debug("Load truststore for the smpClient");
        KeyStore trustStore = multiDomainCertificateProvider.getTrustStore(domainProvider.getCurrentDomain());
        try {
            DefaultProxy defaultProxy = getConfiguredProxy();
            DomibusCertificateValidator domibusSMPCertificateValidator = domibusCertificateValidators.getObject(certificateService, trustStore, certRegex, allowedCertificatePolicyIDs);

            LOG.debug("Creating SMP client [{}] proxy.", (defaultProxy != null ? "with" : "without"));

            final IPublisherLocator metadataLocator = createMetadataLocator();
            SSLContext sslContext = tlsGenericSSLContext.getNewTLSGenericSSLContext();
            String[] supportedProtocols = tlsGenericSSLContext.getSupportedProtocols();
            final DefaultURLFetcher urlFetcher = urlFetchers.getObject(domibusHttpRoutePlanner, defaultProxy, sslContext, supportedProtocols);

            final DefaultSignatureValidator defaultSignatureValidator = signatureValidators.getObject(domibusSMPCertificateValidator);
            final DefaultBDXRReader metadataReader = bdxrReaders.getObject(defaultSignatureValidator);

            final DefaultDocumentRequestProvider defaultProvider = defaultProviders.getObject();

            final List<IExtension> smpDocumentExtensions = getSMPDocumentExtensions();
            LOG.debug("Using SMP document extensions [{}]", smpDocumentExtensions);

            final String[] wildcardDocumentSchemes = getWildcardDocumentSchemes();
            LOG.debug("Creating the dynamic discovery client using wildcard document schemes [{}]", wildcardDocumentSchemes);

            eu.europa.ec.dynamicdiscovery.service.impl.DynamicDiscoveryService service = new eu.europa.ec.dynamicdiscovery.service.impl.DynamicDiscoveryService.Builder()
                    .documentFetcher(urlFetcher)
                    .publisherLocator(metadataLocator)
                    .documentReader(metadataReader)
                    .documentRequestProvider(defaultProvider)
                    .wildcardSubresourceSchemes(wildcardDocumentSchemes)
                    .addExtensions(smpDocumentExtensions)
                    .build();

            final boolean redirectionEnabled = domibusPropertyProvider.getBooleanProperty(domainProvider.getCurrentDomain(), DOMIBUS_DYNAMICDISCOVERY_REDIRECTION_ENABLED);
            service.setRedirectionEnabled(redirectionEnabled);

            return service;
        } catch (TechnicalException | NoSuchAlgorithmException | KeyManagementException exc) {
            throw new ConfigurationException("Could not create smp client to fetch metadata from SMP", exc);
        }
    }

    protected IPublisherLocator createMetadataLocator() {
        LOG.debug("Getting the dynamic discovery metadata locator");
        final String smpUrl = domibusPropertyProvider.getProperty(DOMIBUS_DYNAMICDISCOVERY_SMP_URL);
        if (StringUtils.isNotBlank(smpUrl)) {
            LOG.debug("Getting the dynamic discovery static metadata locator");
            return createStaticMapMetadataLocator(smpUrl);
        }
        LOG.debug("Getting the dynamic discovery  metadata locator");
        return createDefaultBDXRLocator();
    }

    protected StaticMapMetadataLocator createStaticMapMetadataLocator(String smpUrl) {
        return this.staticMapMetadataLocators.getObject(smpUrl);
    }

    protected DefaultBDXRLocator createDefaultBDXRLocator() {
        final List<String> smlInfoList = domibusPropertyProvider.getCommaSeparatedPropertyValues(DOMIBUS_SMLZONE);
        if (CollectionUtils.isEmpty(smlInfoList)) {
            throw new ConfigurationException("SML Zone missing. Configure property [" + DOMIBUS_SMLZONE + "] in domibus configuration!");
        }
        final List<DNSLookupType> dnsLookupTypes = getDnsLookupTypes();
        if (CollectionUtils.isEmpty(dnsLookupTypes)) {
            throw new ConfigurationException("DNS lookup types must be specified");
        }
        final String naptrBindingsValue = domibusPropertyProvider.getProperty(DOMIBUS_DYNAMICDISCOVERY_CLIENT_DNS_LOOKUP_NAPTR_BINDINGS);
        Map<String, String> dnsLookupTypeMap = domibusStringUtil.keyValuesToMap(naptrBindingsValue, ";");
        final DefaultBDXRLocator bdxrLocator = this.bdxrLocators.getObject(smlInfoList, dnsLookupTypes, dnsLookupTypeMap);
        return bdxrLocator;
    }

    protected SMPDocumentIdentifier createDocumentIdentifier(String documentId) {
        try {
            String scheme = extract(documentId, "scheme");
            String value = extract(documentId, "value");
            return documentIdentifiers.getObject(value, scheme);
        } catch (IllegalStateException ise) {
            LOG.debug("Could not extract @scheme and @value from [{}], DocumentIdentifier will be created with empty scheme", documentId, ise);
            return documentIdentifiers.getObject(documentId, "");
        }
    }

    protected String extract(String doubleColonDelimitedId, String groupName) {
        Matcher m = IDENTIFIER_PATTERN.matcher(doubleColonDelimitedId);
        m.matches();
        return m.group(groupName);
    }

    protected DefaultProxy getConfiguredProxy() throws ConnectionException {
        if (!domibusProxyService.useProxy()) {
            return null;
        }
        DomibusProxy domibusProxy = domibusProxyService.getDomibusProxy();
        if (StringUtils.isBlank(domibusProxy.getHttpProxyUser())) {
            LOG.debug("Creating a proxy without credentials using the following details: [{}]", domibusProxy);
            return proxies.getObject(domibusProxy.getHttpProxyHost(), domibusProxy.getHttpProxyPort(), null, null, domibusProxy.getNonProxyHosts());
        }
        LOG.debug("Creating a proxy with credentials using the following details: [{}]", domibusProxy);
        return proxies.getObject(domibusProxy.getHttpProxyHost(), domibusProxy.getHttpProxyPort(), domibusProxy.getHttpProxyUser(), domibusProxy.getHttpProxyPassword(), domibusProxy.getNonProxyHosts());
    }

    protected String[] getWildcardDocumentSchemes() {
        final String wildcardDocumentSchemePropertyName = DOMIBUS_DYNAMICDISCOVERY_CLIENT_WILDCARD_DOCUMENT_SCHEMES;
        final List<String> wildcardSchemes = domibusPropertyProvider.getCommaSeparatedPropertyValues(wildcardDocumentSchemePropertyName);
        if (CollectionUtils.isEmpty(wildcardSchemes)) {
            LOG.debug("No wildcard schemes were configured for property [{}]", wildcardDocumentSchemePropertyName);
            return null;
        }
        return wildcardSchemes.toArray(new String[0]);
    }

    /**
     * get allowed SMP certificate policy OIDs
     *
     * @return list of certificate policy OIDs
     */
    protected List<String> getAllowedSMPCertificatePolicyOIDs() {
        final String allowedCertificatePolicyId = dynamicDiscoveryUtil.getTrimmedDomibusProperty(DOMIBUS_DYNAMICDISCOVERY_CLIENT_CERTIFICATE_POLICY_OID_VALIDATION);
        if (StringUtils.isBlank(allowedCertificatePolicyId)) {
            LOG.debug("The value for property [{}] is empty.", DOMIBUS_DYNAMICDISCOVERY_CLIENT_CERTIFICATE_POLICY_OID_VALIDATION);
            return Collections.emptyList();
        } else {
            return Arrays.asList(allowedCertificatePolicyId.split("\\s*,\\s*"));
        }
    }

    public String getPartyIdType() {
        String propertyName = getPartyIdTypePropertyName();
        // if is null - this means property is commented-out and default value must be set.
        // else if is empty - property is set in domibus.properties as empty string and the right value for the
        // ebMS 3.0  PartyId/@type is null value!
        return StringUtils.trimToNull(dynamicDiscoveryUtil.getTrimmedDomibusProperty(propertyName));
    }

    public String getResponderRole() {
        String propertyName = getPartyIdResponderRolePropertyName();
        return dynamicDiscoveryUtil.getTrimmedDomibusProperty(propertyName);
    }

    /**
     * Method validates serviceActivationDate and serviceExpirationDate dates.
     * A missing/null activation date is interpreted as “valid".
     * A missing/null expiration date is interpreted as “valid until eternity”.
     *
     * @param serviceActivationDateOffset activate date from element Endpoint/ServiceActivationDate
     * @param serviceExpirationDateOffset expiration date from element Endpoint/ServiceExpirationDate
     * @return true if the endpoint is valid for the current date. Else return false.
     */
    public boolean isValidEndpoint(OffsetDateTime serviceActivationDateOffset, OffsetDateTime serviceExpirationDateOffset) {
        final Date serviceActivationStartDate = dateUtil.convertOffsetDateTimeToDate(serviceActivationDateOffset);
        Date currentDate = Calendar.getInstance().getTime();
        if (serviceActivationStartDate != null && currentDate.before(serviceActivationStartDate)) {
            LOG.warn("Found endpoint which is not yet activated! Endpoint's activation date: [{}]!", DateFormatUtils.ISO_8601_EXTENDED_DATETIME_FORMAT.format(serviceActivationStartDate));
            return false;
        }

        final Date serviceExpirationDate = dateUtil.convertOffsetDateTimeToDate(serviceExpirationDateOffset);
        if (serviceExpirationDate != null && currentDate.after(serviceExpirationDate)) {
            LOG.warn("Found endpoint, which is expired! Endpoint's expiration date: [{}]!", DateFormatUtils.ISO_8601_EXTENDED_DATETIME_FORMAT.format(serviceExpirationDate));
            return false;
        }
        return true;
    }

    /**
     * Method returns cache key for dynamic discovery lookup.
     *
     * @param userMessage
     * @return the lookup cache key for dynamic discovery.
     */
    @Override
    public String getLookupKeyCacheKeyForDynamicDiscovery(UserMessage userMessage, DynamicDiscoveryValueSource dynamicDiscoveryValueSource) {
        if (DynamicDiscoveryValueSource.FINAL_RECIPIENT == dynamicDiscoveryValueSource) {
            return getFinalRecipientLookupKeyForDynamicDiscovery(userMessage);
        }
        if (DynamicDiscoveryValueSource.PARTY_TO == dynamicDiscoveryValueSource) {
            return getPartyToLookupKeyForDynamicDiscovery(userMessage);
        }
        throw new ConfigurationException("Could not get lookup key for dynamic discovery. Unrecognized DynamicDiscoveryValueSource: " + dynamicDiscoveryValueSource);
    }


    /**
     * Method returns cache key for dynamic discovery lookup when using final recipient.
     *
     * @param userMessage
     * @return cache key string with format: #domain + #participantId + #participantIdScheme + #documentId + #processId + #processIdScheme";
     */
    protected String getFinalRecipientLookupKeyForDynamicDiscovery(UserMessage userMessage) {
        final String finalRecipientValue = userMessageServiceHelper.getFinalRecipientValue(userMessage);
        final String finalRecipientType = userMessageServiceHelper.getFinalRecipientType(userMessage);

        // create key
        //"#domain + #participantId + #participantIdScheme + #documentId + #processId + #processIdScheme";
        String cacheKey = domainProvider.getCurrentDomain().getCode() +
                finalRecipientValue +
                finalRecipientType +
                userMessage.getActionValue() +
                userMessage.getService().getValue() +
                userMessage.getService().getType();
        return cacheKey;
    }

    /**
     * Method returns cache key for dynamic discovery lookup when using final recipient.
     *
     * @param userMessage
     * @return cache key string with format: #domain + #partyTo + #documentId + #processId + #processIdScheme";
     */
    private String getPartyToLookupKeyForDynamicDiscovery(UserMessage userMessage) {
        final String toParty = userMessage.getPartyInfo().getToParty();

        // create key
        //"#domain + #partyTo + #documentId + #processId + #processIdScheme";
        String cacheKey = domainProvider.getCurrentDomain().getCode() +
                toParty +
                userMessage.getActionValue() +
                userMessage.getService().getValue() +
                userMessage.getService().getType();
        return cacheKey;
    }

    protected List<DNSLookupType> getDnsLookupTypes() {
        String dnsLookupTypePropertyName = DOMIBUS_DYNAMICDISCOVERY_CLIENT_DNS_LOOKUP_TYPES;
        final List<String> dnsLookupTypesListString = domibusPropertyProvider.getCommaSeparatedPropertyValues(dnsLookupTypePropertyName);

        List<DNSLookupType> result = new ArrayList<>();
        dnsLookupTypesListString.stream()
                .forEach(dnsLookupTypeString -> {
                    final DNSLookupType dnsLookupType = DNSLookupType.valueOf(dnsLookupTypeString);
                    result.add(dnsLookupType);
                });
        LOG.debug("Using DNS custom lookup schemes [{}]", result);
        return result;
    }
}
