package eu.domibus.core.proxy;

import eu.domibus.api.proxy.DomibusProxy;
import eu.domibus.api.proxy.DomibusProxyService;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.http.HttpHost;
import org.apache.http.auth.AuthScope;
import org.apache.http.auth.UsernamePasswordCredentials;
import org.apache.http.client.CredentialsProvider;
import org.apache.http.impl.client.BasicCredentialsProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * @author idragusa
 */
@Component
public class ProxyUtil {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(ProxyUtil.class);

    @Autowired
    DomibusProxyService domibusProxyService;

    public HttpHost getConfiguredProxy() {
        if (BooleanUtils.isTrue(domibusProxyService.useProxy())) {
            DomibusProxy domibusProxy = domibusProxyService.getDomibusProxy();
            LOG.debug("Proxy enabled, get configured proxy [{}] [{}]", domibusProxy.getHttpProxyHost(), domibusProxy.getHttpProxyPort());
            return new HttpHost(domibusProxy.getHttpProxyHost(), domibusProxy.getHttpProxyPort());
        }
        LOG.debug("Proxy not enabled, configured proxy is null");
        return null;
    }

    public CredentialsProvider getConfiguredCredentialsProvider() {

        if(domibusProxyService.useProxy() && domibusProxyService.isProxyUserSet()) {
            DomibusProxy domibusProxy = domibusProxyService.getDomibusProxy();
            LOG.debug("Proxy enabled, configure credentials provider for [{}]", domibusProxy.getHttpProxyUser());
            CredentialsProvider credsProvider = new BasicCredentialsProvider();
            credsProvider.setCredentials(new AuthScope(domibusProxy.getHttpProxyHost(), domibusProxy.getHttpProxyPort()),
                    new UsernamePasswordCredentials(domibusProxy.getHttpProxyUser(), domibusProxy.getHttpProxyPassword()));

            return credsProvider;
        }
        LOG.debug("Proxy not enabled, credentials provider is null");
        return null;
    }

    public org.apache.hc.client5.http.impl.auth.BasicCredentialsProvider getConfiguredBasicCredentialsProvider() {

        if(domibusProxyService.useProxy() && domibusProxyService.isProxyUserSet()) {
            DomibusProxy domibusProxy = domibusProxyService.getDomibusProxy();
            LOG.debug("Proxy enabled, configure basic credentials provider for [{}]", domibusProxy.getHttpProxyUser());
            org.apache.hc.client5.http.impl.auth.BasicCredentialsProvider credsProvider = new org.apache.hc.client5.http.impl.auth.BasicCredentialsProvider();
            credsProvider.setCredentials(
                    new org.apache.hc.client5.http.auth.AuthScope(domibusProxy.getHttpProxyHost(), domibusProxy.getHttpProxyPort()),
                    new org.apache.hc.client5.http.auth.UsernamePasswordCredentials(domibusProxy.getHttpProxyUser(), domibusProxy.getHttpProxyPassword().toCharArray()));

            return credsProvider;
        }
        LOG.debug("Proxy not enabled, basic credentials provider is null");
        return null;
    }
}
