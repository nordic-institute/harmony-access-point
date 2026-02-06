package eu.domibus.core.ebms3.receiver.policy;

import eu.domibus.api.model.MessageType;
import eu.domibus.api.pmode.PModeConstants;
import eu.domibus.api.security.SecurityProfileConfiguration;
import eu.domibus.core.crypto.SecurityProfileHelper;
import eu.domibus.core.ebms3.sender.client.MSHDispatcher;
import eu.domibus.core.ebms3.sender.interceptor.SetPolicyOutInterceptor;
import eu.domibus.core.message.MessageExchangeConfiguration;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.cxf.binding.soap.SoapMessage;
import org.apache.cxf.interceptor.Fault;
import org.apache.cxf.message.Exchange;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * @author Thomas Dussart
 * @since 3.3
 * In case of a pulled message, the outgoing is a user message with attachments which should
 * receive the same processing as the outPut of a push message.
 */
@Service
public class SetPolicyOutInterceptorServer extends SetPolicyOutInterceptor {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(SetPolicyOutInterceptorServer.class);

    @Autowired
    SecurityProfileHelper securityProfileHelper;

    @Override
    public void handleMessage(final SoapMessage message) throws Fault {
        final Exchange exchange = message.getExchange();
        Object messageType = exchange.get(MSHDispatcher.MESSAGE_TYPE_OUT);
        if (MessageType.USER_MESSAGE.equals(messageType)) {
            super.handleMessage(message);
        } else {//Signal with non-repudiation
            SecurityProfileConfiguration originalSecurityProfileConfiguration = (SecurityProfileConfiguration) exchange.get(PModeConstants.SECURITY_PROFILE_CONFIGURATION);
            //we make a copy of the configuration because we modify the encryption property and to avoid modifying the original configuration.
            final SecurityProfileConfiguration securityProfileConfiguration = originalSecurityProfileConfiguration.copy();

            final boolean encryptionEnabledForSignalWithNonRepudiation = securityProfileHelper.isSoapBodyEncryptionEnabled(securityProfileConfiguration);
            //normally there is no body payload for signal messages with NRR so encryption; encryption is activate only if Soap Body encryption is active eg domibus.security.profile.rsa.out.encryption.parts={}cid:Attachments;{Content}{http://www.w3.org/2003/05/soap-envelope}Body
            securityProfileConfiguration.encryptionEnabled(encryptionEnabledForSignalWithNonRepudiation);
            final String pModeKey = (String) exchange.get(PModeConstants.PMODE_KEY_CONTEXT_PROPERTY);

            final MessageExchangeConfiguration messageExchangeConfiguration = MessageExchangeConfiguration.fromPmodeKey(pModeKey);

            //in case Soap Body encryption is active, we get the sender's party name to encrypt the body
            final String senderPartyName = extractSenderPartyName(messageExchangeConfiguration);
            setSecurityPropertiesOnMessage(message, securityProfileConfiguration, encryptionEnabledForSignalWithNonRepudiation, senderPartyName);
        }
    }


}
