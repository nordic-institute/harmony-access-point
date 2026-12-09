package eu.domibus.core.ebms3.sender.client;

import eu.domibus.api.security.SecurityProfileConfiguration;
import eu.domibus.core.ehcache.IgnoreSizeOfWrapper;
import org.apache.neethi.Policy;

import jakarta.xml.soap.SOAPMessage;
import jakarta.xml.ws.Dispatch;

/**
 * @author Cosmin Baciu
 * @since 3.3
 */
public interface DispatchClientProvider {

    IgnoreSizeOfWrapper<Dispatch<SOAPMessage>> getClient(String domain,
                                                         String endpoint,
                                                         boolean hasAttachments,
                                                         SecurityProfileConfiguration securityProfileConfiguration,
                                                         final String pModeKey,
                                                         boolean cacheable);

    Dispatch<SOAPMessage> getLocalClient(String domain, String endpoint);
}
