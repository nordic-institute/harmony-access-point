package eu.domibus.core.ebms3.sender.interceptor;

import eu.domibus.api.pki.SecurityProfileService;
import eu.domibus.api.pmode.PModeConstants;
import eu.domibus.api.security.CertificatePurpose;
import eu.domibus.api.security.SecurityProfileConfiguration;
import eu.domibus.common.model.configuration.Party;
import eu.domibus.core.crypto.SecurityProfileHelper;
import eu.domibus.core.ebms3.sender.client.MSHDispatcher;
import eu.domibus.core.message.MessageExchangeConfiguration;
import eu.domibus.core.pmode.provider.PModeProvider;
import eu.domibus.core.util.SoapUtil;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.logging.DomibusMessageCode;
import jakarta.xml.soap.SOAPMessage;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.cxf.binding.soap.SoapMessage;
import org.apache.cxf.binding.soap.interceptor.AbstractSoapInterceptor;
import org.apache.cxf.interceptor.Fault;
import org.apache.cxf.phase.Phase;
import org.apache.cxf.ws.policy.PolicyOutInterceptor;
import org.apache.cxf.ws.policy.PolicyVerificationOutInterceptor;
import org.apache.cxf.ws.security.SecurityConstants;
import org.apache.wss4j.common.ConfigurationConstants;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * This interceptor is responsible for discovery and setup of WS-Security Policies for outgoing messages
 *
 * @author Christian Koch, Stefan Mueller
 * @since 3.0
 */
@Service("setPolicyOutInterceptor")
public class SetPolicyOutInterceptor extends AbstractSoapInterceptor {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(SetPolicyOutInterceptor.class);

    @Autowired
    private PModeProvider pModeProvider;

    @Autowired
    protected SecurityProfileHelper securityProfileHelper;

    @Autowired
    protected SecurityProfileService securityProfileService;

    @Autowired
    protected SoapUtil soapUtil;

    public SetPolicyOutInterceptor() {
        super(Phase.SETUP);
        this.addBefore(PolicyOutInterceptor.class.getName());
    }

    /**
     * Intercepts a message.
     * Interceptors should NOT invoke handleMessage or handleFault
     * on the next interceptor - the interceptor chain will
     * take care of this.
     *
     * @param message the message to handle
     */
    @Override
    public void handleMessage(final SoapMessage message) throws Fault {
        LOG.debug("SetPolicyOutInterceptor");
        String pModeKey = (String) message.getContextualProperty(PModeConstants.PMODE_KEY_CONTEXT_PROPERTY);
        // FIXME: refactor here EDELIVERY-14841
        if (StringUtils.isBlank(pModeKey)) {
            pModeKey = (String) message.getExchange().get(PModeConstants.PMODE_KEY_CONTEXT_PROPERTY);
        }
        LOG.debug("Using pModeKey [{}]", pModeKey);

        message.getExchange().put(PModeConstants.PMODE_KEY_CONTEXT_PROPERTY, pModeKey);
        message.getInterceptorChain().add(new PrepareAttachmentInterceptor());

        final MessageExchangeConfiguration exchangeConfig = StringUtils.isBlank(pModeKey) ? null : MessageExchangeConfiguration.fromPmodeKey(pModeKey);
        final SecurityProfileConfiguration securityProfileConfiguration = (SecurityProfileConfiguration) message.getContextualProperty(PModeConstants.SECURITY_PROFILE_CONFIGURATION);
        final boolean attachmentsOrSoapBodyPresent = messageHasAttachments(message, securityProfileConfiguration);
        message.getExchange().put(PModeConstants.SECURITY_PROFILE_CONFIGURATION, securityProfileConfiguration);
        LOG.debug("Setting the security profile configuration [{}] on message", securityProfileConfiguration);

        String receiverPartyName = extractReceiverPartyName(exchangeConfig);
        setSecurityPropertiesOnMessage(message, securityProfileConfiguration, attachmentsOrSoapBodyPresent, receiverPartyName);
    }

    protected boolean messageHasAttachments(SoapMessage message, SecurityProfileConfiguration securityProfileConfiguration) {
        //for pushed messages, "write.attachments" is true if the message has attachments; we cannot use this property for pulled messages because it is not yet set by CXF when this interceptor is executed
        final boolean writeAttachments = BooleanUtils.toBoolean((Boolean) message.getContextualProperty("write.attachments"));

        //for pulled messages, this property is true if the message has attachments; we cannot use this pushed messages because we don't have access to PhaseInterceptorChain.getCurrentMessage().getExchange() when we send the message
        final boolean messageHasAttachments = BooleanUtils.toBoolean((Boolean) message.getExchange().get(MSHDispatcher.MESSAGE_HAS_ATTACHMENTS));

        //also consider Soap Body encryption as a reason to enable attachment processing
        final boolean soapBodyEncryptionEnabled = securityProfileHelper.isSoapBodyEncryptionEnabled(securityProfileConfiguration.getEncryptionOutEncryptionParts());

        //message has attachments if either write.attachments or messageHasAttachments is true
        return writeAttachments || messageHasAttachments || soapBodyEncryptionEnabled;
    }


    protected void setSecurityPropertiesOnMessage(SoapMessage message, SecurityProfileConfiguration securityProfileConfiguration, boolean attachmentsOrSoapBodyPresent, String receiverPartyName) {
        final Map<String, Object> securityConfigurationAsMap = securityProfileHelper.getOutgoingSecurityConfigurationAsMap(securityProfileConfiguration, attachmentsOrSoapBodyPresent);
        LOG.debug("Using the outgoing security configuration map [{}]", securityConfigurationAsMap);
        for (Map.Entry<String, Object> entry : securityConfigurationAsMap.entrySet()) {
            message.put(entry.getKey(), entry.getValue());
        }

        LOG.businessDebug(DomibusMessageCode.BUS_SECURITY_ALGORITHM_OUTGOING_USE, securityProfileConfiguration.getSignatureOutSignatureAlgorithm());

        LOG.businessInfo(DomibusMessageCode.BUS_SECURITY_POLICY_OUTGOING_USE, securityProfileConfiguration.isLegacyConfiguration(), securityProfileConfiguration.getSignaturePrivateKeyAlias(), securityProfileConfiguration.getEncryptionPrivateKeyAlias(), securityProfileConfiguration.getSecurityProfile().getCode(), securityProfileConfiguration.isUsePkiPath(), securityProfileConfiguration.getSignatureOutKeyIdentifier());

        if (attachmentsOrSoapBodyPresent && securityProfileConfiguration.isEncryptionEnabled()) {
            message.put(SecurityConstants.USE_ATTACHMENT_ENCRYPTION_CONTENT_ONLY_TRANSFORM, true);

            String encryptionAlias = securityProfileService.getCertificateAliasForPurpose(receiverPartyName, securityProfileConfiguration, CertificatePurpose.ENCRYPT);

            message.put(ConfigurationConstants.ENCRYPTION_USER, encryptionAlias);
            LOG.businessInfo(DomibusMessageCode.BUS_SECURITY_USER_OUTGOING_USE, encryptionAlias);
        }
    }

    protected String extractReceiverPartyName(MessageExchangeConfiguration exchangeConfig) {
        String receiverPartyName = exchangeConfig == null ? null : exchangeConfig.getReceiverParty();

        final Party receiverPartyByPartyName = pModeProvider.getPartyByName(receiverPartyName);
        if (receiverPartyByPartyName != null) {
            receiverPartyName = receiverPartyByPartyName.getName();
            LOG.debug("Receiver party name found in pMode: [{}]", receiverPartyName);
        } else {
            LOG.info("Receiver party was not found, will use party name [{}] extracted from pModeKey.", receiverPartyName);
        }
        return receiverPartyName;
    }

    protected String extractSenderPartyName(MessageExchangeConfiguration exchangeConfig) {
        String senderPartyName = exchangeConfig == null ? null : exchangeConfig.getSenderParty();

        final Party receiverPartyByPartyName = pModeProvider.getPartyByName(senderPartyName);
        if (receiverPartyByPartyName != null) {
            senderPartyName = receiverPartyByPartyName.getName();
            LOG.debug("Sender party name found in pMode: [{}]", senderPartyName);
        } else {
            LOG.info("Sender party was not found, will use party name [{}] extracted from pModeKey.", senderPartyName);
        }
        return senderPartyName;
    }

    public static class LogAfterPolicyCheckInterceptor extends AbstractSoapInterceptor {
        public LogAfterPolicyCheckInterceptor() {
            super(Phase.POST_STREAM);
            this.addAfter(PolicyVerificationOutInterceptor.class.getName());
        }

        @Override
        public void handleMessage(final SoapMessage message) throws Fault {

            final SOAPMessage soapMessage = message.getContent(SOAPMessage.class);
            soapMessage.removeAllAttachments();
        }
    }
}
