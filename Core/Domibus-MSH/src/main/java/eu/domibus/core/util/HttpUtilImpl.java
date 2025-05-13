package eu.domibus.core.util;

import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.proxy.DomibusProxyService;
import eu.domibus.api.util.HttpUtil;
import eu.domibus.core.crypto.TLSGenericSSLContextImpl;
import eu.domibus.core.proxy.ProxyUtil;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.time.DateUtils;
import org.apache.http.Header;
import org.apache.http.HttpHost;
import org.apache.http.client.CredentialsProvider;
import org.apache.http.client.config.RequestConfig;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.client.methods.HttpPost;
import org.apache.http.client.methods.HttpRequestBase;
import org.apache.http.conn.ssl.SSLConnectionSocketFactory;
import org.apache.http.entity.ByteArrayEntity;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.impl.client.HttpClientBuilder;
import org.apache.http.impl.client.HttpClients;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.security.KeyManagementException;
import java.security.NoSuchAlgorithmException;
import java.util.List;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_CERTIFICATE_CRL_HTTP_TIMEOUT;

/**
 * Created by Cosmin Baciu on 12-Jul-16.
 */
@Service
public class HttpUtilImpl implements HttpUtil {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(HttpUtilImpl.class);

    final DomibusProxyService domibusProxyService;

    final ProxyUtil proxyUtil;

    // we have a cyclic dependency: TLSGenericSSLContext -> TLSGenericSSLContext -> TLSGenericTrustManager->TLSGenericCertificateManager->CertificateServiceImpl->CRLServiceImpl->CRLUtil->HttpUtilImpl
    final TLSGenericSSLContextImpl tlsGenericSSLContext;

    final DomibusPropertyProvider domibusPropertyProvider;

    public HttpUtilImpl(DomibusProxyService domibusProxyService, ProxyUtil proxyUtil,
                        @Lazy TLSGenericSSLContextImpl tlsGenericSSLContext, DomibusPropertyProvider domibusPropertyProvider) {
        this.domibusProxyService = domibusProxyService;
        this.proxyUtil = proxyUtil;
        this.tlsGenericSSLContext = tlsGenericSSLContext;
        this.domibusPropertyProvider = domibusPropertyProvider;
    }


    @Override
    public ByteArrayInputStream postBytes(String url, List<Header> headers, byte[] bytesToSend) throws IOException, NoSuchAlgorithmException, KeyManagementException {
        HttpClientBuilder httpClientBuilder = getHttpClientBuilder(url);
        try (CloseableHttpClient httpClient = httpClientBuilder.build()) {
            RequestConfig.Builder builder = getRequestConfigBuilder();

            RequestConfig config = builder.build();
            HttpPost httpPost = new HttpPost(url);
            httpPost.setConfig(config);
            if (headers != null) {
                headers.forEach(httpPost::addHeader);
            }
            httpPost.setEntity(new ByteArrayEntity(bytesToSend));

            return getByteArrayInputStream(httpClient, httpPost);
        }
    }

    @Override
    public ByteArrayInputStream downloadURL(String url) throws IOException, NoSuchAlgorithmException, KeyManagementException {
        HttpClientBuilder httpClientBuilder = getHttpClientBuilder(url);
        try (CloseableHttpClient httpClient = httpClientBuilder.build()) {
            RequestConfig.Builder builder = getRequestConfigBuilder();

            RequestConfig config = builder.build();
            HttpGet httpGet = new HttpGet(url);
            httpGet.setConfig(config);

            return getByteArrayInputStream(httpClient, httpGet);
        }
    }

    private RequestConfig.Builder getRequestConfigBuilder() {
        RequestConfig.Builder builder = RequestConfig.custom();
        int httpTimeout = domibusPropertyProvider.getIntegerProperty(DOMIBUS_CERTIFICATE_CRL_HTTP_TIMEOUT);
        if (httpTimeout > 0) {
            LOG.debug("Configure the http client with httpTimeout: [{}]", httpTimeout);
            int httpTimeoutMilis = (int) (httpTimeout * DateUtils.MILLIS_PER_SECOND);
            builder.setConnectTimeout(httpTimeoutMilis)
                    .setConnectionRequestTimeout(httpTimeoutMilis)
                    .setSocketTimeout(httpTimeoutMilis);
        }

        HttpHost proxy = null;
        if (BooleanUtils.isTrue(domibusProxyService.useProxy())) {
            proxy = proxyUtil.getConfiguredProxy();
            LOG.debug("Configure http client with proxy: [{}]", proxy);
            builder.setProxy(proxy);
        }
        return builder;
    }

    private ByteArrayInputStream getByteArrayInputStream(CloseableHttpClient httpclient, HttpRequestBase httpRequest) throws IOException {
        if (httpRequest.getConfig() != null && httpRequest.getConfig().getProxy() != null) {
            LOG.debug("Executing request [{}] via [{}]", httpRequest.getRequestLine(), httpRequest.getConfig().getProxy());
        } else {
            LOG.debug("Executing request [{}] via no proxy", httpRequest.getRequestLine());
        }

        try (CloseableHttpResponse response = httpclient.execute(httpRequest)) {
            return new ByteArrayInputStream(IOUtils.toByteArray(response.getEntity().getContent()));
        }
    }

    private HttpClientBuilder getHttpClientBuilder(String url) throws NoSuchAlgorithmException, KeyManagementException {
        HttpClientBuilder httpClientBuilder = HttpClients.custom();
        if (StringUtils.startsWith(url, "https")) {
            LOG.debug("Https client builder for [{}]", url);
            final SSLConnectionSocketFactory sslConnectionSocketFactory = tlsGenericSSLContext.getNewSSLConnectionSocketFactory();
            httpClientBuilder.setSSLSocketFactory(sslConnectionSocketFactory);
        }
        CredentialsProvider credentialsProvider = proxyUtil.getConfiguredCredentialsProvider();
        if (credentialsProvider != null) {
            httpClientBuilder.setDefaultCredentialsProvider(credentialsProvider);
        }
        return httpClientBuilder;
    }
}
