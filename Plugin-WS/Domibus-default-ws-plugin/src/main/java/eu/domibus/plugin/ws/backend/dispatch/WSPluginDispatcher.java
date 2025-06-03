
package eu.domibus.plugin.ws.backend.dispatch;

import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.plugin.ws.exception.WSPluginException;
import eu.domibus.plugin.ws.property.WSPluginPropertyManager;
import org.springframework.stereotype.Service;

import jakarta.xml.soap.SOAPMessage;
import jakarta.xml.ws.Dispatch;
import jakarta.xml.ws.WebServiceException;
import jakarta.xml.ws.handler.MessageContext;
import java.net.ConnectException;
import java.security.KeyManagementException;
import java.security.NoSuchAlgorithmException;
import java.util.*;

import static org.apache.commons.lang3.StringUtils.isNoneBlank;

/**
 * @author François Gautier
 * @since 5.0
 */
@Service
public class WSPluginDispatcher {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(WSPluginDispatcher.class);

    private final WSPluginDispatchClientProvider wsPluginDispatchClientProvider;
    private final WSPluginPropertyManager wsPluginPropertyManager;

    public WSPluginDispatcher(WSPluginDispatchClientProvider wsPluginDispatchClientProvider,
                              WSPluginPropertyManager wsPluginPropertyManager) {
        this.wsPluginDispatchClientProvider = wsPluginDispatchClientProvider;
        this.wsPluginPropertyManager = wsPluginPropertyManager;
    }

    public SOAPMessage dispatch(final SOAPMessage soapMessage, String endpoint) {
        final SOAPMessage result;
        try {
            final Dispatch<SOAPMessage> dispatch = wsPluginDispatchClientProvider.getClient(endpoint);

            // adding basic authentication when notifying C4 via push events
            String username = wsPluginPropertyManager.getKnownPropertyValue(WSPluginPropertyManager.DISPATCHER_PUSH_AUTH_USERNAME);
            String password = wsPluginPropertyManager.getKnownPropertyValue(WSPluginPropertyManager.DISPATCHER_PUSH_AUTH_PASSWORD);
            if (isNoneBlank(username, password)) {
                String credentials = username+":"+password;
                String encodedCredentials = Base64.getEncoder().encodeToString(credentials.getBytes());

                Map<String, List<String>> requestHeaders = (Map<String, List<String>>) dispatch.getRequestContext().get(MessageContext.HTTP_REQUEST_HEADERS);
                if (requestHeaders == null) {
                    requestHeaders = new HashMap<>();
                }
                requestHeaders.put("Authorization", Arrays.asList("Basic " + encodedCredentials));

                dispatch.getRequestContext().put(MessageContext.HTTP_REQUEST_HEADERS, requestHeaders);
                LOG.debug("Authorization header added for user [{}]", username);
            }

            result = dispatch.invoke(soapMessage);
        } catch (final WebServiceException e) {
            Exception exception = e;
            if (e.getCause() instanceof ConnectException) {
                exception = new WebServiceException("Error dispatching message to [" + endpoint + "]: possible reason is that the receiver is not available", e);
            }
            throw new WSPluginException("Error dispatching message to " + endpoint, exception);
        } catch (NoSuchAlgorithmException | KeyManagementException e) {
            throw new WSPluginException("Error getting TLS Generic configuration for dispatching message to " + endpoint, e);
        }
        return result;
    }
}

