package eu.domibus.core.ebms3.receiver.handler;

import eu.domibus.api.ebms3.model.Ebms3MessagingWithSecurityProfileMetadata;
import eu.domibus.core.ebms3.EbMS3Exception;

import jakarta.xml.soap.SOAPMessage;

/**
 * Defines the contract for message handlers responsible for handling incoming AS4 messages
 *
 * @author Cosmin Baciu
 * @since 4.1
 */
public interface IncomingMessageHandler {

    SOAPMessage processMessage(final SOAPMessage request, final Ebms3MessagingWithSecurityProfileMetadata messaging) throws EbMS3Exception;
}
