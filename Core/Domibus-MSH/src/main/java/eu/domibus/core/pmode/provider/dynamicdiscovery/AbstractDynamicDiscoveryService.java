package eu.domibus.core.pmode.provider.dynamicdiscovery;

import eu.domibus.api.cache.DomibusLocalCacheService;
import eu.domibus.api.crypto.TLSMshCertificateManager;
import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.model.DynamicDiscoveryValueSource;
import eu.domibus.api.model.UserMessage;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.pki.CertificateService;
import eu.domibus.api.pki.KeyStoreContentInfo;
import eu.domibus.api.pki.MultiDomainCryptoService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.proxy.DomibusProxy;
import eu.domibus.api.proxy.DomibusProxyService;
import eu.domibus.api.security.X509CertificateService;
import eu.domibus.api.spring.SpringContextProvider;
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
import eu.europa.ec.dynamicdiscovery.core.fetcher.impl.JWTAuthorizationTokenFetcher;
import eu.europa.ec.dynamicdiscovery.core.locator.IPublisherLocator;
import eu.europa.ec.dynamicdiscovery.core.locator.impl.DefaultBDXRLocator;
import eu.europa.ec.dynamicdiscovery.core.locator.impl.StaticMapMetadataLocator;
import eu.europa.ec.dynamicdiscovery.core.provider.impl.DefaultDocumentRequestProvider;
import eu.europa.ec.dynamicdiscovery.core.reader.impl.DefaultBDXRReader;
import eu.europa.ec.dynamicdiscovery.core.security.impl.DefaultProxy;
import eu.europa.ec.dynamicdiscovery.core.security.impl.DefaultSignatureValidator;
import eu.europa.ec.dynamicdiscovery.core.security.impl.JwtTokenCredentialProvider;
import eu.europa.ec.dynamicdiscovery.enums.DNSLookupType;
import eu.europa.ec.dynamicdiscovery.exception.ConnectionException;
import eu.europa.ec.dynamicdiscovery.exception.TechnicalException;
import eu.europa.ec.dynamicdiscovery.model.SMPEndpoint;
import eu.europa.ec.dynamicdiscovery.model.identifiers.SMPDocumentIdentifier;
import eu.europa.ec.dynamicdiscovery.model.identifiers.SMPParticipantIdentifier;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.collections4.MapUtils;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.time.DateFormatUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.ApplicationContext;

import javax.net.ssl.SSLContext;
import java.security.*;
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
// TODO: this class has a per-domain map, it needs to implement DomainAware interface: EDELIVERY-15709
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

    @Autowired
    TLSMshCertificateManager tlsMshCertificateManager;

    protected final Map<Domain, eu.europa.ec.dynamicdiscovery.service.impl.DynamicDiscoveryService> dynamicDiscoveryClientPerDomainMap = new HashMap<>();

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

    protected abstract List<IExtension> getSMPExtensions();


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
        eu.europa.ec.dynamicdiscovery.service.impl.DynamicDiscoveryService smpClientService = getDynamicDiscoveryClient();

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

    @Override
    public void clearDynamicDiscoveryClientCache() {
        Domain currentDomain = domainProvider.getCurrentDomain();
        LOG.info("Clearing the dynamic discovery client cache for domain [{}]", currentDomain);

        synchronized (this.dynamicDiscoveryClientPerDomainMap) {
            this.dynamicDiscoveryClientPerDomainMap.remove(currentDomain);
        }
    }

    protected eu.europa.ec.dynamicdiscovery.service.impl.DynamicDiscoveryService getDynamicDiscoveryClient() {
        Domain currentDomain = domainProvider.getCurrentDomain();
        LOG.debug("Retrieving dynamic discovery client for domain: [{}]", currentDomain);
        if (this.dynamicDiscoveryClientPerDomainMap.get(currentDomain) == null) {
            synchronized (this.dynamicDiscoveryClientPerDomainMap) {
                if (this.dynamicDiscoveryClientPerDomainMap.get(currentDomain) == null) {
                    eu.europa.ec.dynamicdiscovery.service.impl.DynamicDiscoveryService client = createDynamicDiscoveryClient();
                    this.dynamicDiscoveryClientPerDomainMap.put(currentDomain, client);
                }
            }
        }
        eu.europa.ec.dynamicdiscovery.service.impl.DynamicDiscoveryService dynamicDiscoveryService = this.dynamicDiscoveryClientPerDomainMap.get(currentDomain);
        LOG.debug("Retrieved dynamic discovery client for domain: [{}]", currentDomain);
        return dynamicDiscoveryService;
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
            DomibusCertificateValidator domibusSMPCertificateValidator = domibusCertificateValidators.getObject(certificateService, trustStore, certRegex, allowedCertificatePolicyIDs);

            final IPublisherLocator metadataLocator = createMetadataLocator();
            final DefaultURLFetcher urlFetcher = createDefaultURLFetcher();

            final DefaultSignatureValidator defaultSignatureValidator = signatureValidators.getObject(domibusSMPCertificateValidator);
            final DefaultBDXRReader metadataReader = bdxrReaders.getObject(defaultSignatureValidator);

            final DefaultDocumentRequestProvider defaultProvider = defaultProviders.getObject();

            final List<IExtension> smpDocumentExtensions = getSMPExtensions();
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

    protected DefaultURLFetcher createDefaultURLFetcher() throws NoSuchAlgorithmException, KeyManagementException, ConnectionException {
        LOG.debug("Creating default URLFetcher");

        SSLContext sslContext = tlsGenericSSLContext.getNewTLSGenericSSLContext();
        String[] supportedProtocols = tlsGenericSSLContext.getSupportedProtocols();
        DefaultProxy defaultProxy = getConfiguredProxy();
        LOG.debug("Creating SMP client [{}] proxy.", (defaultProxy != null ? "with" : "without"));

        KeyStore mTlsKeystore = null;
        String mTlsPrivateCertificateAlias = null;
        char[] mTlsPrivateCertificatePasswordBytes = null;
        KeyStore mTlsTruststore = null;

        final Boolean smpMtlsActive = domibusPropertyProvider.getBooleanProperty(DOMIBUS_DYNAMICDISCOVERY_CLIENT_SMP_MTLS_ACTIVE);
        if (BooleanUtils.toBoolean(smpMtlsActive)) {
            LOG.debug("Using SMP mtls enabled");

            final KeyStoreContentInfo truststoreContent = tlsMshCertificateManager.getTruststoreContent();
            mTlsTruststore = truststoreContent.loadKeyStore();

            mTlsPrivateCertificateAlias = domibusPropertyProvider.getProperty(DOMIBUS_DYNAMICDISCOVERY_CLIENT_SMP_MTLS_PRIVATE_CERTIFICATE_ALIAS);
            LOG.debug("Using the mTLS for connecting to the SMP with private certificate alias [{}] ", mTlsPrivateCertificateAlias);
            mTlsKeystore = tlsMshCertificateManager.getKeyStore();
            String mTlsPrivateCertificatePassword = domibusPropertyProvider.getProperty(DOMIBUS_DYNAMICDISCOVERY_CLIENT_SMP_MTLS_PRIVATE_CERTIFICATE_PASSWORD);

            if (StringUtils.isNotBlank(mTlsPrivateCertificatePassword)) {
                LOG.debug("Configuring the mTLS certificate password for the URL fetcher");
                mTlsPrivateCertificatePasswordBytes = mTlsPrivateCertificatePassword.toCharArray();
            }
        }

        JwtTokenCredentialProvider jwtCredentialProvider = null;
        final Boolean jwtAuthorization = domibusPropertyProvider.getBooleanProperty(DOMIBUS_DYNAMICDISCOVERY_CLIENT_JWT_AUTHORIZATION_ACTIVE);
        if (BooleanUtils.toBoolean(jwtAuthorization)) {
            LOG.debug("Using JWT authorization enabled");

            String clientId = domibusPropertyProvider.getProperty(DOMIBUS_DYNAMICDISCOVERY_CLIENT_JWT_AUTHORIZATION_CLIENT_ID);
            LOG.debug("Using JWT authorization id [{}]", clientId);

            String scope = domibusPropertyProvider.getProperty(DOMIBUS_DYNAMICDISCOVERY_CLIENT_JWT_AUTHORIZATION_SCOPE);
            LOG.debug("Using JWT authorization scope [{}]", scope);

            String authorizationUrl = domibusPropertyProvider.getProperty(DOMIBUS_DYNAMICDISCOVERY_CLIENT_JWT_AUTHORIZATION_SERVER_URL);
            LOG.debug("Using JWT authorization url [{}]", authorizationUrl);

            // configure JWT authorization token fetcher
            final JWTAuthorizationTokenFetcher.Builder jWTAuthorizationTokenFetcherBuilder = new JWTAuthorizationTokenFetcher.Builder()
                    .clientId("clientId")
                    .scopes(scope);


            final Boolean jwtAuthorizationMtlsActive = domibusPropertyProvider.getBooleanProperty(DOMIBUS_DYNAMICDISCOVERY_CLIENT_JWT_AUTHORIZATION_MTLS_ACTIVE);
            if (BooleanUtils.toBoolean(jwtAuthorizationMtlsActive)) {
                LOG.debug("JWT authorization mtls is enabled");
                try {
                    jWTAuthorizationTokenFetcherBuilder
                            .tlsKeystore(mTlsKeystore, mTlsPrivateCertificateAlias, mTlsPrivateCertificatePasswordBytes)
                            .tlsTruststore(mTlsTruststore);
                } catch (NoSuchAlgorithmException | KeyStoreException | UnrecoverableKeyException e) {
                    throw new DomibusCoreException(DomibusCoreErrorCode.DOM_001, "Could not read the keytstore for mTLS authentication", e);
                }
            }

            JWTAuthorizationTokenFetcher fetcher = jWTAuthorizationTokenFetcherBuilder.build();
            // configure JWTCredentialProvider
            jwtCredentialProvider = new JwtTokenCredentialProvider.Builder()
                    .jwtFetcher(fetcher)
                    .authorizationServerURI(authorizationUrl)
                    .build();
        }

        final DefaultURLFetcher urlFetcher = urlFetchers.getObject(
                domibusHttpRoutePlanner,
                defaultProxy,
                sslContext,
                supportedProtocols,
                mTlsKeystore,
                mTlsPrivateCertificateAlias,
                mTlsPrivateCertificatePasswordBytes,
                mTlsTruststore,
                jwtCredentialProvider);
        return urlFetcher;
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

        final String dnsServer = domibusPropertyProvider.getProperty(DOMIBUS_DYNAMICDISCOVERY_DNS_SERVER);
        final String dnsPortValue = domibusPropertyProvider.getProperty(DOMIBUS_DYNAMICDISCOVERY_DNS_PORT);
        Integer dnsPort = null;
        if (StringUtils.isNotBlank(dnsPortValue)) {
            try {
                dnsPort = Integer.valueOf(dnsPortValue.trim());
            } catch (final NumberFormatException invalidPort) {
                throw new ConfigurationException("Property [" + DOMIBUS_DYNAMICDISCOVERY_DNS_PORT
                        + "] must be a port number but it is [" + dnsPortValue + "]", invalidPort);
            }
        }

        final DefaultBDXRLocator bdxrLocator = this.bdxrLocators.getObject(smlInfoList, dnsLookupTypes, dnsServer, dnsPort);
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
        final List<String> dnsLookupTypesListString = domibusPropertyProvider.getCommaSeparatedPropertyValues(DOMIBUS_DYNAMICDISCOVERY_CLIENT_DNS_LOOKUP_TYPES);

        List<DNSLookupType> result = new ArrayList<>();
        dnsLookupTypesListString.stream()
                .forEach(dnsLookupTypeString -> {
                    final DNSLookupType dnsLookupType = DNSLookupType.valueOf(dnsLookupTypeString);
                    result.add(dnsLookupType);
                });
        LOG.debug("Using DNS custom lookup schemes [{}]", result);
        return result;
    }

    protected List<IExtension> getSMPExtensions(String documentExtensionsPropertyName) {
        List<IExtension> result = new ArrayList<>();

        final Map<String, List<String>> extensionConfigurationList = parseLookupExtensions(documentExtensionsPropertyName);
        LOG.info("Found [{}] extension bean names: [{}] retrieved using property [{}]", extensionConfigurationList.size(), extensionConfigurationList.keySet(), documentExtensionsPropertyName);

        final Set<Map.Entry<String, List<String>>> extensionConfigurationEntries = extensionConfigurationList.entrySet();
        for (Map.Entry<String, List<String>> extensionConfigurationEntry : extensionConfigurationEntries) {
            final String extensionBeanName = extensionConfigurationEntry.getKey();
            final List<String> extensionServices = extensionConfigurationEntry.getValue();
            final ApplicationContext applicationContext = SpringContextProvider.getApplicationContext();
            LOG.info("Retrieving extension bean [{}] from application context using services [{}]", extensionBeanName, extensionServices);
            final IExtension documentExtension = (IExtension) applicationContext.getBean(extensionBeanName, extensionServices);
            result.add(documentExtension);
        }

        return result;
    }

    private Map<String, List<String>> parseLookupExtensions(String extensionPropertyName) {
        LOG.debug("Parsing document extensions for property [{}]", extensionPropertyName);

        final String propertyValue = domibusPropertyProvider.getProperty(extensionPropertyName);

        Map<String, List<String>> result = new HashMap<>();

        if (propertyValue == null || propertyValue.trim().isEmpty()) {
            LOG.warn("Input string is null or empty. Returning empty extensions map.");
            return result;
        }

        // Split by semicolon to separate different extensions
        String[] extensionConfigurations = propertyValue.split(";");
        LOG.debug("Found [{}] extension configurations in the input.", extensionConfigurations.length);

        for (String extension : extensionConfigurations) {
            LOG.debug("Found [{}] extension configuration in the input.", extension);

            // Split by equals to separate key and value
            String[] parts = extension.split("=", 2);
            if (parts.length != 2) {
                LOG.warn("Invalid extension in the input [{}], skipping it.", extension);
                continue; // Skip malformed entries
            }

            String extensionBeanName = parts[0].trim();
            // Remove square brackets and split values by comma
            String extensionServiceValue = parts[1].trim();
            List<String> extensionServiceList = new ArrayList<>();

            if (!extensionServiceValue.isEmpty()) {
                for (String value : extensionServiceValue.split(",")) {
                    extensionServiceList.add(value.trim());
                }
            }

            LOG.debug("Added extension [{}] with services [{}]", extensionBeanName, extensionServiceList);
            result.put(extensionBeanName, extensionServiceList);
        }

        return result;
    }
}
