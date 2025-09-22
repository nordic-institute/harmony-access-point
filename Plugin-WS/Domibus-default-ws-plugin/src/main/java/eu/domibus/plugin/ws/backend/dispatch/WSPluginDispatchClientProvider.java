package eu.domibus.plugin.ws.backend.dispatch;

import eu.domibus.ext.domain.DomainDTO;
import eu.domibus.ext.services.DomainContextExtService;
import eu.domibus.ext.services.ProxyCxfUtilExtService;
import eu.domibus.ext.services.TLSGenericReaderExtService;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.plugin.ws.property.WSPluginPropertyManager;
import org.apache.cxf.configuration.jsse.TLSClientParameters;
import org.apache.cxf.endpoint.Client;
import org.apache.cxf.ext.logging.LoggingFeature;
import org.apache.cxf.jaxws.DispatchImpl;
import org.apache.cxf.transport.http.HTTPConduit;
import org.apache.cxf.transports.http.configuration.ConnectionType;
import org.apache.cxf.transports.http.configuration.HTTPClientPolicy;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import javax.net.ssl.SSLContext;
import javax.xml.namespace.QName;
import jakarta.xml.soap.SOAPMessage;
import jakarta.xml.ws.Dispatch;
import jakarta.xml.ws.soap.SOAPBinding;
import java.security.KeyManagementException;
import java.security.NoSuchAlgorithmException;
import java.util.concurrent.Executor;

import static eu.domibus.plugin.ws.property.WSPluginPropertyManager.*;
import static java.lang.Boolean.parseBoolean;
import static java.lang.Integer.parseInt;

import static eu.domibus.common.TaskExecutorConstants.DOMIBUS_TASK_EXECUTOR_BEAN_NAME;

/**
 * @author François Gautier
 * @since 5.0
 */
@Service
public class WSPluginDispatchClientProvider {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(WSPluginDispatchClientProvider.class);

    public static final String NAMESPACE_DOMIBUS = "eu.domibus";
    public static final QName SERVICE_NAME = new QName(NAMESPACE_DOMIBUS, "wsplugin-dispatch-service");
    public static final QName PORT_NAME = new QName(NAMESPACE_DOMIBUS, "wsplugin-dispatch");

    private final Executor executor;
    private final TLSGenericReaderExtService tlsGenericReaderExtService;
    private final ProxyCxfUtilExtService proxyUtilExtService;
    private final WSPluginPropertyManager wsPluginPropertyManager;
    private final LoggingFeature wsLoggingFeature;
    private final DomainContextExtService domainContextExtService;

    public WSPluginDispatchClientProvider(@Qualifier(DOMIBUS_TASK_EXECUTOR_BEAN_NAME) Executor executor,
                                          TLSGenericReaderExtService tlsGenericReaderExtService,
                                          ProxyCxfUtilExtService proxyUtilExtService,
                                          WSPluginPropertyManager wsPluginPropertyManager,
                                          @Qualifier("wsLoggingFeature") LoggingFeature wsLoggingFeature,
                                          DomainContextExtService domainContextExtService) {
        this.executor = executor;
        this.tlsGenericReaderExtService = tlsGenericReaderExtService;
        this.proxyUtilExtService = proxyUtilExtService;
        this.wsPluginPropertyManager = wsPluginPropertyManager;
        this.wsLoggingFeature = wsLoggingFeature;
        this.domainContextExtService = domainContextExtService;
    }

    public Dispatch<SOAPMessage> getClient(String endpoint) throws NoSuchAlgorithmException, KeyManagementException {
        DomainDTO currentDomain = domainContextExtService.getCurrentDomain();
        String currentDomainCode = currentDomain.getCode();
        LOG.debug("Getting the dispatch client for ws plugin endpoint [{}] on domain [{}]", endpoint, currentDomainCode);

        final Dispatch<SOAPMessage> dispatch = createWSServiceDispatcher(endpoint);
        final Client client = ((DispatchImpl<SOAPMessage>) dispatch).getClient();
        final HTTPConduit httpConduit = (HTTPConduit) client.getConduit();
        final HTTPClientPolicy httpClientPolicy = httpConduit.getClient();

        httpConduit.setClient(httpClientPolicy);
        setHttpClientPolicy(httpClientPolicy);

        if (endpoint.startsWith("https://")) {
            final SSLContext sslContext = tlsGenericReaderExtService.getTLSGenericSSLContext();
            final TLSClientParameters params = new TLSClientParameters();
            params.setSslContext(sslContext);
            httpConduit.setTlsClientParameters(params);
        }

        proxyUtilExtService.configureProxy(httpClientPolicy, httpConduit);
        LOG.debug("END getting the dispatch client for ws plugin endpoint [{}] on domain [{}]", endpoint, currentDomainCode);

        return dispatch;
    }

    protected Dispatch<SOAPMessage> createWSServiceDispatcher(String endpoint) {

        final jakarta.xml.ws.Service service = jakarta.xml.ws.Service.create(SERVICE_NAME);
        service.setExecutor(executor);
        service.addPort(PORT_NAME, SOAPBinding.SOAP12HTTP_BINDING, endpoint);
        return service.createDispatch(
                PORT_NAME,
                SOAPMessage.class,
                jakarta.xml.ws.Service.Mode.MESSAGE,
                wsLoggingFeature);
    }

    public void setHttpClientPolicy(HTTPClientPolicy httpClientPolicy) {
        httpClientPolicy.setConnectionTimeout(parseInt(wsPluginPropertyManager.getKnownPropertyValue(DISPATCHER_CONNECTION_TIMEOUT)));
        httpClientPolicy.setReceiveTimeout(parseInt(wsPluginPropertyManager.getKnownPropertyValue(DISPATCHER_RECEIVE_TIMEOUT)));
        httpClientPolicy.setAllowChunking(parseBoolean(wsPluginPropertyManager.getKnownPropertyValue(DISPATCHER_ALLOW_CHUNKING)));
        httpClientPolicy.setChunkingThreshold(parseInt(wsPluginPropertyManager.getKnownPropertyValue(DISPATCHER_CHUNKING_THRESHOLD)));

        ConnectionType connectionType = ConnectionType.CLOSE;
        if (parseBoolean(wsPluginPropertyManager.getKnownPropertyValue(DISPATCHER_CONNECTION_KEEP_ALIVE))) {
            connectionType = ConnectionType.KEEP_ALIVE;
        }
        httpClientPolicy.setConnection(connectionType);
    }
}
