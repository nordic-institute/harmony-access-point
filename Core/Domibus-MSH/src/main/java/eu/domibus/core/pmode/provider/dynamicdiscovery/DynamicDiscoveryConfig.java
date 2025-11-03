package eu.domibus.core.pmode.provider.dynamicdiscovery;

import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.pki.CertificateService;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.europa.ec.dynamicdiscovery.core.fetcher.impl.DefaultURLFetcher;
import eu.europa.ec.dynamicdiscovery.core.locator.dns.impl.DefaultDNSLookup;
import eu.europa.ec.dynamicdiscovery.core.locator.impl.DefaultBDXRLocator;
import eu.europa.ec.dynamicdiscovery.core.locator.impl.StaticMapMetadataLocator;
import eu.europa.ec.dynamicdiscovery.core.provider.impl.DefaultDocumentRequestProvider;
import eu.europa.ec.dynamicdiscovery.core.reader.impl.DefaultBDXRReader;
import eu.europa.ec.dynamicdiscovery.core.security.impl.DefaultProxy;
import eu.europa.ec.dynamicdiscovery.core.security.impl.DefaultSignatureValidator;
import eu.europa.ec.dynamicdiscovery.core.security.impl.JwtTokenCredentialProvider;
import eu.europa.ec.dynamicdiscovery.enums.DNSLookupType;
import eu.europa.ec.dynamicdiscovery.exception.ConnectionException;
import eu.europa.ec.dynamicdiscovery.model.SMPTransportProfile;
import eu.europa.ec.dynamicdiscovery.model.identifiers.SMPDocumentIdentifier;
import eu.europa.ec.dynamicdiscovery.model.identifiers.SMPParticipantIdentifier;
import eu.europa.ec.dynamicdiscovery.model.identifiers.SMPProcessIdentifier;
import jakarta.persistence.OptimisticLockException;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Scope;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.retry.backoff.FixedBackOffPolicy;
import org.springframework.retry.policy.SimpleRetryPolicy;
import org.springframework.retry.support.RetryTemplate;

import javax.net.ssl.SSLContext;
import java.net.URISyntaxException;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.NoSuchAlgorithmException;
import java.security.UnrecoverableKeyException;
import java.security.cert.X509Certificate;
import java.util.List;
import java.util.Map;

/**
 * A configuration containing definitions for dynamic discovery services.
 *
 * @author Sebastian-Ion TINCU
 * @since 5.0
 */
@Configuration
public class DynamicDiscoveryConfig {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(DynamicDiscoveryConfig.class);
    public static final String DYNAMIC_DISCOVERY_RETRY_TEMPLATE = "dynamicDiscoveryRetryTemplate";
    public static final int RETRY_MAX_ATTEMPTS = 5;

    @Bean(name = DYNAMIC_DISCOVERY_RETRY_TEMPLATE)
    public RetryTemplate dynamicDiscoveryRetryTemplate() {
        RetryTemplate retryTemplate = new RetryTemplate();

        SimpleRetryPolicy retryPolicy = new SimpleRetryPolicy(
                RETRY_MAX_ATTEMPTS, // max attempts
                getExpectedExceptions()
        );

        // Backoff policy: wait 2 seconds between retries
        FixedBackOffPolicy backOffPolicy = new FixedBackOffPolicy();
        backOffPolicy.setBackOffPeriod(2000); // milliseconds

        retryTemplate.setRetryPolicy(retryPolicy);
        retryTemplate.setBackOffPolicy(backOffPolicy);

        return retryTemplate;
    }

    private Map<Class<? extends Throwable>, Boolean> getExpectedExceptions() {
        Map<Class<? extends Throwable>, Boolean> retryableExceptions = new java.util.HashMap<>();
        retryableExceptions.put(DataIntegrityViolationException.class, true);
        retryableExceptions.put(OptimisticLockException.class, true);
        return retryableExceptions;
    }


    @Bean
    @Scope(BeanDefinition.SCOPE_PROTOTYPE)
    public DomibusCertificateValidator domibusCertificateValidator(CertificateService certificateService, KeyStore trustStore, String certRegex, List<String> allowedCertificatePolicyOIDs) {
        return new DomibusCertificateValidator(certificateService, trustStore, certRegex, allowedCertificatePolicyOIDs);
    }

    @Bean
    @Scope(BeanDefinition.SCOPE_PROTOTYPE)
    public DefaultBDXRLocator bdxrLocator(List<String> smlInfoList,
                                          List<DNSLookupType> dnsLookupTypes,
                                          String dnsServer,
                                          Integer dnsServerPort) {
        final DefaultBDXRLocator.Builder builder = new DefaultBDXRLocator.Builder()
                .addDnsLookupTypes(dnsLookupTypes)
                .addTopDnsDomains(smlInfoList);
        if (StringUtils.isNotBlank(dnsServer)) {
            LOG.debug("Using DNS Server [{}] and DNS Server port [{}]", dnsServer, dnsServerPort);
            builder.dnsLookup(
                    new DefaultDNSLookup.Builder()
                            .nameserverPort(dnsServerPort)
                            .nameserver(dnsServer).build()
            );

        }
        return builder.build();
    }

    @Bean
    @Scope(BeanDefinition.SCOPE_PROTOTYPE)
    public StaticMapMetadataLocator staticBdxrLocator(String smpUrl) throws URISyntaxException {
        return new StaticMapMetadataLocator(smpUrl);
    }

    @Bean
    @Scope(BeanDefinition.SCOPE_PROTOTYPE)
    public DefaultDocumentRequestProvider defaultProvider() {
        return new DefaultDocumentRequestProvider.Builder().build();
    }

    @Bean
    @Scope(BeanDefinition.SCOPE_PROTOTYPE)
    public DefaultURLFetcher urlFetcher(DomibusHttpRoutePlanner domibusHttpRoutePlanner,
                                        DefaultProxy proxy,
                                        SSLContext sslContext,
                                        String[] supportedSSLProtocols,
                                        KeyStore mTlsKeystore,
                                        String mTlsPrivateCertificateAlias,
                                        char[] mTlsPrivateCertificatePasswordBytes,
                                        KeyStore mTlsTruststore,
                                        JwtTokenCredentialProvider jwtCredentialProvider) {
        LOG.debug("Creating default URLFetcher" );
        try {
            DefaultURLFetcher.Builder builder = new DefaultURLFetcher.Builder(sslContext)
                    .routePlanner(domibusHttpRoutePlanner)
                    .tlsVersions(supportedSSLProtocols)
                    .credentialProvider(jwtCredentialProvider)
                    .proxyConfiguration(proxy);

            if (mTlsKeystore != null) {
                LOG.debug("Configuring mTLS for the URL fetcher" );

                builder.tlsKeystore(mTlsKeystore, mTlsPrivateCertificateAlias, mTlsPrivateCertificatePasswordBytes)
                        .tlsTruststore(mTlsTruststore);
            }
            return builder.build();
        } catch (NoSuchAlgorithmException | KeyStoreException | UnrecoverableKeyException e) {
            throw new DomibusCoreException(DomibusCoreErrorCode.DOM_001, "Could not read the keytstore for mTLS authentication", e);
        }

    }

    @Bean
    @Scope(BeanDefinition.SCOPE_PROTOTYPE)
    public DefaultBDXRReader bdxrReader(DefaultSignatureValidator defaultSignatureValidator) {
        return new DefaultBDXRReader.Builder()
                .signatureValidator(defaultSignatureValidator)
                .build();
    }

    @Bean
    @Scope(BeanDefinition.SCOPE_PROTOTYPE)
    public DefaultSignatureValidator defaultSignatureValidator(DomibusCertificateValidator domibusCertificateValidator) {
        return new DefaultSignatureValidator(domibusCertificateValidator);
    }

    @Bean
    @Scope(BeanDefinition.SCOPE_PROTOTYPE)
    public SMPDocumentIdentifier documentIdentifier(String identifier, String scheme) {
        return new SMPDocumentIdentifier(identifier, scheme);
    }

    @Bean
    @Scope(BeanDefinition.SCOPE_PROTOTYPE)
    public SMPParticipantIdentifier participantIdentifier(String identifier, String scheme) {
        return new SMPParticipantIdentifier(identifier, scheme);
    }

    @Bean
    @Scope(BeanDefinition.SCOPE_PROTOTYPE)
    public SMPProcessIdentifier processIdentifier(String identifier, String scheme) {
        return new SMPProcessIdentifier(identifier, scheme);
    }

    @Bean
    @Scope(BeanDefinition.SCOPE_PROTOTYPE)
    public SMPTransportProfile transportProfile(String identifier) {
        return new SMPTransportProfile(identifier);
    }

    @Bean
    @Scope(BeanDefinition.SCOPE_PROTOTYPE)
    public DefaultProxy proxy(String serverAddress, int serverPort, String user, String password, String nonProxyHosts) throws ConnectionException {
        return new DefaultProxy(serverAddress, serverPort, user, password, nonProxyHosts);
    }

    @Bean
    @Scope(BeanDefinition.SCOPE_PROTOTYPE)
    public EndpointInfo endpointInfo(String transportProfile, String address, Map<String, X509Certificate> certificates) {
        return new EndpointInfo(transportProfile, address, certificates);
    }


}
