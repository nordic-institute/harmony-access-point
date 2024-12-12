package eu.domibus.core.ebms3.sender.client;

import eu.domibus.api.crypto.TLSMshCertificateManager;
import eu.domibus.api.pmode.PModeConstants;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.proxy.DomibusProxy;
import eu.domibus.api.proxy.DomibusProxyService;
import eu.domibus.api.security.SecurityProfileConfiguration;
import eu.domibus.core.cxf.DomibusBus;
import eu.domibus.core.cxf.DomibusHTTPConduitFactory;
import eu.domibus.core.proxy.ProxyCxfUtil;
import mockit.*;
import mockit.integration.junit5.JMockitExtension;
import org.apache.cxf.configuration.jsse.TLSClientParameters;
import org.apache.cxf.endpoint.Client;
import org.apache.cxf.endpoint.Endpoint;
import org.apache.cxf.endpoint.EndpointException;
import org.apache.cxf.jaxws.DispatchImpl;
import org.apache.cxf.service.ServiceImpl;
import org.apache.cxf.service.model.EndpointInfo;
import org.apache.cxf.transport.http.HTTPConduit;
import org.apache.cxf.transports.http.configuration.ConnectionType;
import org.apache.cxf.transports.http.configuration.HTTPClientPolicy;
import org.apache.cxf.ws.policy.PolicyConstants;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import javax.xml.soap.SOAPMessage;
import javax.xml.ws.Dispatch;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Executor;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_DISPATCHER_CONNECTION_KEEP_ALIVE;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * @author Cosmin Baciu
 * @since 4.1
 */
@SuppressWarnings({"DataFlowIssue"})
@ExtendWith(JMockitExtension.class)
public class DispatchClientDefaultProviderTest {

    @Injectable
    private TLSMshCertificateManager tlsMshCertificateManager;

    @Injectable
    private Executor taskExecutor;

    @Injectable
    protected DomibusPropertyProvider domibusPropertyProvider;

    @Injectable
    protected DomibusProxyService domibusProxyService;

    @Injectable
    protected ProxyCxfUtil proxyUtil;

    @Injectable
    protected DomibusHTTPConduitFactory domibusHTTPConduitFactory;

    @Tested
    DispatchClientDefaultProvider dispatchClientDefaultProvider;

    String connectionTimeout = "10";
    String receiveTimeout = "60";
    String allowChunking = "true";
    String keepAlive = "true";
    String chunkingThreshold = "100";

    private void prepareHTTPClientPolicyExpectations() {
        new Expectations() {{
            domibusPropertyProvider.getProperty(DispatchClientDefaultProvider.DOMIBUS_DISPATCHER_CONNECTIONTIMEOUT);
            result = connectionTimeout;

            domibusPropertyProvider.getProperty(DispatchClientDefaultProvider.DOMIBUS_DISPATCHER_RECEIVETIMEOUT);
            result = receiveTimeout;

            domibusPropertyProvider.getProperty(DispatchClientDefaultProvider.DOMIBUS_DISPATCHER_ALLOWCHUNKING);
            result = allowChunking;

            domibusPropertyProvider.getProperty(DispatchClientDefaultProvider.DOMIBUS_DISPATCHER_CHUNKINGTHRESHOLD);
            result = chunkingThreshold;

            domibusPropertyProvider.getProperty(DOMIBUS_DISPATCHER_CONNECTION_KEEP_ALIVE);
            result = keepAlive;
        }};
    }

    @Test
    public void testSetHttpClientPolicy(@Injectable HTTPClientPolicy httpClientPolicy) {

        prepareHTTPClientPolicyExpectations();

        dispatchClientDefaultProvider.setHttpClientPolicy(httpClientPolicy);

        new Verifications() {{
            httpClientPolicy.setConnectionTimeout(Integer.parseInt(connectionTimeout));
            httpClientPolicy.setReceiveTimeout(Integer.parseInt(receiveTimeout));
            httpClientPolicy.setAllowChunking(Boolean.parseBoolean(allowChunking));
            httpClientPolicy.setConnection(ConnectionType.KEEP_ALIVE);
            httpClientPolicy.setChunkingThreshold(Integer.parseInt(chunkingThreshold));
        }};
    }

    @SuppressWarnings("WriteOnlyObject")
    @Test
    public void testGetClient(@Injectable org.apache.neethi.Policy policy,
                              @Injectable TLSClientParameters tlsClientParameters,
                              @Injectable DispatchImpl<SOAPMessage> dispatch,
                              @Injectable Client client,
                              @Injectable HTTPConduit httpConduit,
                              @Injectable HTTPClientPolicy httpClientPolicy,
                              @Injectable SecurityProfileConfiguration securityProfileConfiguration) throws EndpointException {

        Map<String, Object> requestContext = new HashMap<>();
        Endpoint clientEndpoint = new org.apache.cxf.endpoint.EndpointImpl(new DomibusBus(), new ServiceImpl(), new EndpointInfo());
        String endpoint = "https://tbd";
        String algorithm = "algorithm";
        String pModeKey = "pModeKey";
        DomibusProxy domibusProxy = new DomibusProxy();
        domibusProxy.setEnabled(true);
        domibusProxy.setHttpProxyHost("localhost");
        domibusProxy.setHttpProxyPort(8090);
        domibusProxy.setHttpProxyUser("proxyuser");
        domibusProxy.setHttpProxyPassword("proxypassword");
        domibusProxy.setNonProxyHosts("localhost,127.0.0.1");

        final String domain = "default";

        new Expectations(dispatchClientDefaultProvider) {{
            dispatchClientDefaultProvider.createWSServiceDispatcher(endpoint);
            times = 1;
            result = dispatch;

            dispatch.getRequestContext();
            times = 3;
            result = requestContext;

            dispatch.getClient();
            times = 1;
            result = client;

            client.getEndpoint();
            times = 1;
            result = clientEndpoint;

            client.getConduit();
            times = 1;
            result = httpConduit;

            httpConduit.getClient();
            times = 1;
            result = httpClientPolicy;

            dispatchClientDefaultProvider.setHttpClientPolicy(httpClientPolicy);
            times = 1;

            tlsMshCertificateManager.getTlsClientParameters(domain);
            times = 1;
            result = tlsClientParameters;

        }};

        Dispatch<SOAPMessage> result = dispatchClientDefaultProvider.getClient(domain, endpoint, securityProfileConfiguration, pModeKey, false).get();

        new FullVerifications() {{

            httpConduit.setClient(httpClientPolicy);
            times = 1;

            httpConduit.setTlsClientParameters(tlsClientParameters);
            times = 1;

            proxyUtil.configureProxy(((HTTPClientPolicy) any), ((HTTPConduit) any));
            times = 1;
        }};

        assertEquals(dispatch, result);

        assertEquals(requestContext.get(PolicyConstants.POLICY_OVERRIDE), policy);
        assertEquals(requestContext.get(DispatchClientDefaultProvider.ASYMMETRIC_SIG_ALGO_PROPERTY), algorithm);
        assertEquals(requestContext.get(PModeConstants.PMODE_KEY_CONTEXT_PROPERTY), pModeKey);
    }
}
