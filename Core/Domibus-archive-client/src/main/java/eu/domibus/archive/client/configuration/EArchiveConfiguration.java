package eu.domibus.archive.client.configuration;

import com.fasterxml.jackson.databind.ObjectMapper;
import eu.domibus.api.crypto.TLSGenericSSLContext;
import eu.domibus.api.earchive.DomibusEArchiveException;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.proxy.DomibusProxy;
import eu.domibus.api.proxy.DomibusProxyService;
import eu.domibus.archive.client.api.ArchiveWebhookApi;
import eu.domibus.archive.client.invoker.ApiClient;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
//import org.apache.http.HttpHost;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManager;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.http.HttpHost;
//import org.apache.http.auth.AuthScope;
import org.apache.hc.client5.http.auth.AuthScope;
import org.apache.hc.client5.http.auth.UsernamePasswordCredentials;
import org.apache.hc.client5.http.auth.CredentialsProvider;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.ssl.SSLConnectionSocketFactory;
//import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
//import org.apache.http.impl.client.HttpClientBuilder;
import org.apache.hc.client5.http.impl.classic.HttpClientBuilder;
import org.apache.hc.client5.http.impl.auth.BasicCredentialsProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Scope;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.web.client.RestTemplate;

import java.security.KeyManagementException;
import java.security.NoSuchAlgorithmException;
import java.util.concurrent.TimeUnit;

import static eu.domibus.api.property.DomibusGeneralConstants.JSON_MAPPER_BEAN;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;
import static org.springframework.beans.factory.config.BeanDefinition.SCOPE_PROTOTYPE;

/**
 * @author Gabriel Maier
 * @since 5.1
 */
@Configuration
public class EArchiveConfiguration {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(EArchiveConfiguration.class);

    public static final String EARCHIVING_CLIENT_BEAN = "eArchiveClientApi";

    public static final String EARCHIVING_REST_TEMPLATE_BEAN = "eArchiveRestTemplate";

    private final DomibusPropertyProvider domibusPropertyProvider;

    private final DomibusProxyService domibusProxyService;

    private final ObjectMapper objectMapper;

    private final DomainContextProvider domainContextProvider;

    private final TLSGenericSSLContext tlsGenericSSLContext;

    public EArchiveConfiguration(DomibusPropertyProvider domibusPropertyProvider,
                                 DomibusProxyService domibusProxyService,
                                 @Qualifier(JSON_MAPPER_BEAN) ObjectMapper objectMapper,
                                 DomainContextProvider domainContextProvider,
                                 TLSGenericSSLContext tlsGenericSSLContext) {
        this.domibusPropertyProvider = domibusPropertyProvider;
        this.domibusProxyService = domibusProxyService;
        this.objectMapper = objectMapper;
        this.domainContextProvider = domainContextProvider;
        this.tlsGenericSSLContext = tlsGenericSSLContext;
    }

    // EDELIVERY-10563 to tro to get rid ofprimary annotation
    @Bean(EARCHIVING_CLIENT_BEAN)
    @Scope(SCOPE_PROTOTYPE)
    @Primary
    public ArchiveWebhookApi getEarchivingClientApi() throws NoSuchAlgorithmException, KeyManagementException {
        String restUrl = domibusPropertyProvider.getProperty(DOMIBUS_EARCHIVE_NOTIFICATION_URL);
        Boolean isEarchiveActive = domibusPropertyProvider.getBooleanProperty(DOMIBUS_EARCHIVE_ACTIVE);
        if (BooleanUtils.isTrue(isEarchiveActive) && StringUtils.isBlank(restUrl)) {
            throw new DomibusEArchiveException("eArchive client endpoint not configured");
        }
        LOG.debug("Initializing eArchive client api with endpoint [{}]...", restUrl);

        RestTemplate restTemplate = restTemplate();
        ApiClient apiClient = new ApiClient(restTemplate);
        apiClient.setBasePath(restUrl);

        ArchiveWebhookApi eArchivingClientApi = new ArchiveWebhookApi();
        eArchivingClientApi.setApiClient(apiClient);

        String username = domibusPropertyProvider.getProperty(DOMIBUS_EARCHIVE_NOTIFICATION_USERNAME);
        if (StringUtils.isNotBlank(username)) {
            eArchivingClientApi.getApiClient().setUsername(username);
            String password = domibusPropertyProvider.getProperty(DOMIBUS_EARCHIVE_NOTIFICATION_PASSWORD);
            eArchivingClientApi.getApiClient().setPassword(password);
        }
        return eArchivingClientApi;
    }

    // EDELIVERY-10563 to tro to remove the bean annotation altogether
    @Bean(EARCHIVING_REST_TEMPLATE_BEAN)
    @Scope(SCOPE_PROTOTYPE)
    public RestTemplate restTemplate() throws NoSuchAlgorithmException, KeyManagementException {
        if (domainContextProvider.getCurrentDomainSafely() == null) {
            return new RestTemplate();
        }

        int timeout = domibusPropertyProvider.getIntegerProperty(DOMIBUS_EARCHIVE_NOTIFICATION_TIMEOUT);
        RequestConfig config = RequestConfig.custom()
                .setConnectTimeout(timeout, TimeUnit.MILLISECONDS)
                .setConnectionRequestTimeout(timeout, TimeUnit.MILLISECONDS)
                .setResponseTimeout(timeout, TimeUnit.MILLISECONDS)
                .build();

        final SSLConnectionSocketFactory sslConnectionSocketFactory = tlsGenericSSLContext.getNewSSLHttpClient5ConnectionSocketFactory();

        PoolingHttpClientConnectionManager connManager = PoolingHttpClientConnectionManagerBuilder.create()
                .setSSLSocketFactory(sslConnectionSocketFactory)
                .build();

        HttpClientBuilder clientBuilder = HttpClientBuilder.create()
//                .setSSLSocketFactory(sslConnectionSocketFactory)
                .setConnectionManager(connManager)
                .setDefaultRequestConfig(config);

        Boolean useProxy = domibusPropertyProvider.getBooleanProperty(DOMIBUS_EARCHIVE_NOTIFICATION_USEPROXY);
        if (useProxy && domibusProxyService.useProxy()) {
            DomibusProxy domibusProxy = domibusProxyService.getDomibusProxy();

            LOG.debug("Using proxy at [{}:{}] to notify e-archiving client", domibusProxy.getHttpProxyHost(), domibusProxy.getHttpProxyPort());
            clientBuilder.setProxy(new HttpHost(domibusProxy.getHttpProxyHost(), domibusProxy.getHttpProxyPort()));

            if (BooleanUtils.isTrue(domibusProxyService.isProxyUserSet())) {
                BasicCredentialsProvider credsProvider = new BasicCredentialsProvider();
                credsProvider.setCredentials(
                        new AuthScope(domibusProxy.getHttpProxyHost(), domibusProxy.getHttpProxyPort()),
                        new UsernamePasswordCredentials(domibusProxy.getHttpProxyUser(), domibusProxy.getHttpProxyPassword().toCharArray())
                );
                clientBuilder.setDefaultCredentialsProvider(credsProvider);
            }
        }

        CloseableHttpClient client = clientBuilder.build();
        HttpComponentsClientHttpRequestFactory requestFactory = new HttpComponentsClientHttpRequestFactory(client);
        RestTemplate restTemplate = new RestTemplate(requestFactory);

        MappingJackson2HttpMessageConverter converter = new MappingJackson2HttpMessageConverter();
        converter.setObjectMapper(objectMapper);
        restTemplate.getMessageConverters().add(0, converter);

        return restTemplate;
    }
}
