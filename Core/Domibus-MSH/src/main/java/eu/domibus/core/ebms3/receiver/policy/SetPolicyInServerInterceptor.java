package eu.domibus.core.ebms3.receiver.policy;

import eu.domibus.api.ebms3.model.Ebms3Messaging;
import eu.domibus.api.ebms3.model.Ebms3MessagingWithSecurityProfileMetadata;
import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.model.MSHRole;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.pmode.PModeConstants;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.security.*;
import eu.domibus.api.ebms3.model.Ebms3SignalMessage;
import eu.domibus.api.ebms3.model.Ebms3UserMessage;
import eu.domibus.common.ErrorCode;
import eu.domibus.core.crypto.SecurityProfileHelper;
import eu.domibus.core.crypto.SecurityProfileProviderImpl;
import eu.domibus.core.crypto.SignaturePartsHelper;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.ebms3.EbMS3ExceptionBuilder;
import eu.domibus.core.ebms3.mapper.Ebms3Converter;
import eu.domibus.core.ebms3.receiver.interceptor.CheckEBMSHeaderInterceptor;
import eu.domibus.core.ebms3.receiver.interceptor.HeaderLoggingInterceptor;
import eu.domibus.core.ebms3.receiver.interceptor.SOAPMessageBuilderInterceptor;
import eu.domibus.core.ebms3.receiver.leg.LegConfigurationExtractor;
import eu.domibus.core.ebms3.receiver.leg.ServerInMessageLegConfigurationFactory;
import eu.domibus.core.ebms3.sender.client.DispatchClientDefaultProvider;
import eu.domibus.core.ebms3.sender.interceptor.CxfInterceptorsConfiguration;
import eu.domibus.core.message.SoapEnvelopeValidator;
import eu.domibus.core.message.TestMessageValidator;
import eu.domibus.core.message.UserMessageErrorCreator;
import eu.domibus.core.util.SoapUtil;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.logging.DomibusMessageCode;
import eu.domibus.messaging.MessageConstants;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.cxf.binding.soap.SoapMessage;
import org.apache.cxf.interceptor.Fault;
import org.apache.cxf.message.Attachment;
import org.apache.cxf.phase.PhaseInterceptorChain;
import org.apache.cxf.ws.security.wss4j.WSS4JInInterceptor;
import org.apache.neethi.builders.converters.ConverterException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.apache.wss4j.dom.WSConstants;

import javax.xml.transform.TransformerException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static eu.domibus.api.exceptions.DomibusCoreErrorCode.DOM_006;
import static eu.domibus.messaging.MessageConstants.RAW_MESSAGE_XML;


/**
 * @author Thomas Dussart
 * @author Cosmin Baciu
 * @since 4.1
 */
@Service
public class SetPolicyInServerInterceptor extends SetPolicyInInterceptor {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(SetPolicyInServerInterceptor.class);


    protected final ServerInMessageLegConfigurationFactory serverInMessageLegConfigurationFactory;
    protected final TestMessageValidator testMessageValidator;
    protected final Ebms3Converter ebms3Converter;
    private final HeaderLoggingInterceptor headerLoggingInterceptor;
    protected final UserMessageErrorCreator userMessageErrorCreator;
    protected final SecurityProfileProviderImpl securityProfileProvider;
    protected final DomibusPropertyProvider domibusPropertyProvider;
    protected final DomainContextProvider domainContextProvider;
    protected SecurityProfileHelper securityProfileHelper;
    protected WSS4JInInterceptor wss4JInInterceptor;
    protected SoapUtil soapUtil;
    protected SoapEnvelopeValidator soapEnvelopeValidator;

    public SetPolicyInServerInterceptor(ServerInMessageLegConfigurationFactory serverInMessageLegConfigurationFactory,
                                        TestMessageValidator testMessageValidator, Ebms3Converter ebms3Converter,
                                        UserMessageErrorCreator userMessageErrorCreator, SecurityProfileProviderImpl securityProfileProvider,
                                        DomibusPropertyProvider domibusPropertyProvider, DomainContextProvider domainContextProvider,
                                        SecurityProfileHelper securityProfileHelper,
                                        HeaderLoggingInterceptor headerLoggingInterceptor,
                                        @Qualifier(CxfInterceptorsConfiguration.WSS4J_IN_INTERCEPTOR)
                                        WSS4JInInterceptor wss4JInInterceptor,
                                        SoapUtil soapUtil,
                                        SoapEnvelopeValidator soapEnvelopeValidator) {
        this.serverInMessageLegConfigurationFactory = serverInMessageLegConfigurationFactory;
        this.testMessageValidator = testMessageValidator;
        this.ebms3Converter = ebms3Converter;
        this.headerLoggingInterceptor = headerLoggingInterceptor;
        this.userMessageErrorCreator = userMessageErrorCreator;
        this.securityProfileProvider = securityProfileProvider;
        this.domibusPropertyProvider = domibusPropertyProvider;
        this.domainContextProvider = domainContextProvider;
        this.securityProfileHelper = securityProfileHelper;
        this.wss4JInInterceptor = wss4JInInterceptor;
        this.soapUtil = soapUtil;
        this.soapEnvelopeValidator = soapEnvelopeValidator;
    }

    @Override
    public void handleMessage(SoapMessage message) throws Fault {
        SecurityProfile securityProfile = null;
        String messageId = null;
        Ebms3Messaging ebms3Messaging = null;

        try {
            final Element soapEnvelopeElement = soapService.getSoapEnvelope(message);

            Ebms3MessagingWithSecurityProfileMetadata ebms3MessagingWithSecurityProfileMetadata = soapService.getMessageWithSecurityProfileMetadata(soapEnvelopeElement);
            ebms3Messaging = ebms3MessagingWithSecurityProfileMetadata.getEbms3Messaging();
            messageId = getMessageId(ebms3Messaging);

            //validate Soap Body
            soapEnvelopeValidator.validateIfSoapBodyIsEmpty(soapEnvelopeElement, ebms3Messaging != null ? messageId : "unknown");

            message.getExchange().put(MessageConstants.EMBS3_MESSAGING_OBJECT, ebms3Messaging);
            message.put(DispatchClientDefaultProvider.MESSAGING_WITH_SECURITY_PROFILE_METADATA, ebms3MessagingWithSecurityProfileMetadata);
            message.put(DispatchClientDefaultProvider.MESSAGING_KEY_CONTEXT_PROPERTY, ebms3Messaging);
            LegConfigurationExtractor legConfigurationExtractor = serverInMessageLegConfigurationFactory.getConfigurationExtractor(message, ebms3Messaging);
            if (legConfigurationExtractor == null) {
                throw new DomibusCoreException("Could not determine leg for the incoming message");
            }

            securityProfile = getSecurityProfile(ebms3MessagingWithSecurityProfileMetadata);

            if (securityProfile == null) {
                throw new DomibusCoreException("Could not determine security profile for the incoming message");
            }

            //we need to call this method so that it sets the PModeConstants.PMODE_KEY_CONTEXT_PROPERTY on the message and message exchange
            legConfigurationExtractor.extractMessageConfiguration(securityProfile);

            LOG.businessInfo(DomibusMessageCode.BUS_SECURITY_POLICY_INCOMING_USE, securityProfile);

            message.getInterceptorChain().add(new CheckEBMSHeaderInterceptor());
            message.getInterceptorChain().add(new SOAPMessageBuilderInterceptor());
            message.getInterceptorChain().add(wss4JInInterceptor);

            final SecurityProfileConfiguration securityProfileConfiguration = securityProfileProvider.getSecurityProfileConfigurationWithRSAAsDefault(securityProfile.getCode());
            if (securityProfileConfiguration == null) {
                throw new DomibusCoreException("Could not determine security profile configuration for security profile [" + securityProfile.getCode() + "] for the incoming message");
            }

            message.getExchange().put(PModeConstants.SECURITY_PROFILE_CONFIGURATION, securityProfileConfiguration);

            boolean attachmentsPresent = soapUtil.attachmentExists(message);
            final boolean soapBodyEncryptionEnabled = securityProfileHelper.isSoapBodyEncryptionEnabled(securityProfileConfiguration);
            boolean attachmentsOrSoapBodyPresent = attachmentsPresent || soapBodyEncryptionEnabled;

            validateSignatureParts(message, soapEnvelopeElement, securityProfileConfiguration, attachmentsPresent, messageId);

            final Map<String, Object> incomingSecurityConfigurationAsMap = securityProfileHelper.getIncomingSecurityConfigurationAsMap(securityProfileConfiguration, attachmentsOrSoapBodyPresent);
            LOG.debug("Using the security profile configuration for the incoming message [{}]", incomingSecurityConfigurationAsMap);
            for (Map.Entry<String, Object> entry : incomingSecurityConfigurationAsMap.entrySet()) {
                message.put(entry.getKey(), entry.getValue());
            }

            saveRawMessageMessageContext(message);
        } catch (EbMS3Exception ex) {
            headerLoggingInterceptor.handleMessage(PhaseInterceptorChain.getCurrentMessage());

            setBindingOperation(message);
            LOG.debug("", ex); // Those errors are expected (no PMode found, therefore DEBUG)
            logIncomingMessagingException(message, ex);
            throw new Fault(ex);
        } catch (DomibusCoreException | IOException e) {
            headerLoggingInterceptor.handleMessage(PhaseInterceptorChain.getCurrentMessage());

            setBindingOperation(message);
            LOG.businessError(DomibusMessageCode.BUS_SECURITY_POLICY_INCOMING_NOT_FOUND, e, securityProfile); // Those errors are not expected
            throw new Fault(EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0010)
                    .message("no valid security policy found")
                    .refToMessageId(ebms3Messaging != null ? messageId : "unknown")
                    .cause(e)
                    .mshRole(MSHRole.RECEIVING)
                    .build());
        }
    }

    private SecurityProfile getSecurityProfile(Ebms3MessagingWithSecurityProfileMetadata ebms3MessagingWithSecurityProfileMetadata) {
        SecurityProfileMetadata securityProfileMetadata = ebms3MessagingWithSecurityProfileMetadata.getSecurityProfileMetadata();
        return securityProfileProvider.determineSecurityProfile(securityProfileMetadata);
    }

    protected void saveRawMessageMessageContext(SoapMessage message) throws IOException {
        final InputStream inputStream = message.getContent(InputStream.class);
        if (inputStream instanceof ByteArrayInputStream) {
            LOG.trace("Saving the raw message envelope content (to have the encrypted data section)");
            String rawXMLMessage = IOUtils.toString(inputStream, "UTF-8");
            ((ByteArrayInputStream) inputStream).reset();

            message.getExchange().put(RAW_MESSAGE_XML, rawXMLMessage);
        } else {
            throw new DomibusCoreException(DOM_006, "Could not get the message content since it is not a byteArray stream.");
        }
    }

    protected void logIncomingMessagingException(SoapMessage message, EbMS3Exception ex) {
        if (message == null) {
            LOG.debug("SoapMessage is null");
            return;
        }
        try {
            String xml = soapService.getMessagingAsRAWXmlForLogging(message);
            LOG.error("EbMS3Exception [{}] caused by incoming message: [{}]", ex, xml);
        } catch (ConverterException | IOException | EbMS3Exception | TransformerException e) {
            LOG.error("Error while getting Soap Envelope", e);
        }
    }

    protected void validateSignatureParts(SoapMessage message, Element soapEnvelopeElement,
                                          SecurityProfileConfiguration securityProfileConfiguration,
                                          boolean attachmentsPresent, String messageId) throws EbMS3Exception {
        if (!securityProfileConfiguration.isSignatureEnabled()) {
            LOG.debug("Signature validation skipped because signature is disabled for security profile [{}]", securityProfileConfiguration.getSecurityProfile());
            return;
        }

        final SignatureParts signatureParts = securityProfileConfiguration.getSignatureInSignedParts();
        if (signatureParts == null) {
            LOG.debug("Signature parts configuration is empty for security profile [{}]", securityProfileConfiguration.getSecurityProfile());
            return;
        }

        final Set<String> signatureReferenceUris = extractSignatureReferenceUris(soapEnvelopeElement, messageId);

        for (ElementPart elementPart : signatureParts.getElementParts()) {
            validateElementSigned(soapEnvelopeElement, elementPart, signatureReferenceUris, messageId);
        }

        if (signatureParts.isAttachmentsRequired() && attachmentsPresent) {
            validateAttachmentsSigned(message.getAttachments(), signatureReferenceUris, messageId);
        }
    }

    protected Set<String> extractSignatureReferenceUris(Element soapEnvelopeElement, String messageId) throws EbMS3Exception {
        NodeList signatureNodes = soapEnvelopeElement.getElementsByTagNameNS(WSConstants.SIG_NS, WSConstants.SIG_LN);
        if (signatureNodes == null || signatureNodes.getLength() == 0) {
            throw buildSignatureException("No ds:Signature element found in Security header", messageId);
        }

        Set<String> referenceUris = new HashSet<>();
        boolean signedInfoFound = false;
        for (int i = 0; i < signatureNodes.getLength(); i++) {
            Node signatureNode = signatureNodes.item(i);
            if (!(signatureNode instanceof Element)) {
                LOG.debug("Skipping non-element Signature node");
                continue;
            }
            Element signatureElement = (Element) signatureNode;
            NodeList signedInfoNodes = signatureElement.getElementsByTagNameNS(WSConstants.SIG_NS, WSConstants.SIG_INFO_LN);
            if (signedInfoNodes == null || signedInfoNodes.getLength() == 0) {
                LOG.debug("Signature element without SignedInfo");
                continue;
            }
            signedInfoFound = true;
            Node signedInfoNode = signedInfoNodes.item(0);
            if (!(signedInfoNode instanceof Element)) {
                LOG.debug("Skipping non-element SignedInfo node");
                continue;
            }
            Element signedInfoElement = (Element) signedInfoNode;
            NodeList referenceNodes = signedInfoElement.getElementsByTagNameNS(WSConstants.SIG_NS, WSConstants.REF_LN);
            for (int j = 0; j < referenceNodes.getLength(); j++) {
                Node referenceNode = referenceNodes.item(j);
                if (referenceNode == null || referenceNode.getAttributes() == null) {
                    LOG.debug("Skipping Reference node without attributes");
                    continue;
                }
                Node uriAttribute = referenceNode.getAttributes().getNamedItem("URI");
                if (uriAttribute == null) {
                    LOG.debug("Skipping Reference node without URI attribute");
                    continue;
                }
                String uriValue = StringUtils.trimToNull(uriAttribute.getTextContent());
                if (uriValue != null) {
                    referenceUris.add(uriValue);
                }
            }
        }

        if (!signedInfoFound) {
            throw buildSignatureException("No ds:SignedInfo element found in ds:Signature", messageId);
        }

        if (referenceUris.isEmpty()) {
            throw buildSignatureException("No ds:Reference elements found in ds:SignedInfo", messageId);
        }

        return referenceUris;
    }

    protected void validateElementSigned(Element soapEnvelopeElement, ElementPart elementPart, Set<String> signatureReferenceUris, String messageId) throws EbMS3Exception {
        Element element = findElementByQName(soapEnvelopeElement, elementPart.getNamespace(), elementPart.getLocalName());
        if (element == null) {
            throw buildSignatureException("Required signature part not found in SOAP envelope: {" + elementPart.getNamespace() + "}" + elementPart.getLocalName(), messageId);
        }
        String elementId = getElementId(element);
        if (StringUtils.isBlank(elementId)) {
            throw buildSignatureException("Required signature part does not have wsu:Id attribute: {" + elementPart.getNamespace() + "}" + elementPart.getLocalName(), messageId);
        }
        if (!hasReferenceToId(signatureReferenceUris, elementId)) {
            throw buildSignatureException("Required signature part not signed: {" + elementPart.getNamespace() + "}" + elementPart.getLocalName(), messageId);
        }
    }

    protected void validateAttachmentsSigned(Collection<Attachment> attachments, Set<String> signatureReferenceUris, String messageId) throws EbMS3Exception {
        if (attachments == null || attachments.isEmpty()) {
            LOG.debug("No attachments found; skipping attachment signature validation");
            return;
        }

        for (Attachment attachment : attachments) {
            String attachmentId = normalizeContentId(attachment.getId());
            if (StringUtils.isBlank(attachmentId)) {
                LOG.debug("Skipping attachment without Content-ID");
                continue;
            }
            if (!hasReferenceToContentId(signatureReferenceUris, attachmentId)) {
                throw buildSignatureException("Attachment not signed: " + attachmentId, messageId);
            }
        }
    }

    protected Element findElementByQName(Element root, String namespace, String localName) {
        if (root == null || StringUtils.isBlank(localName)) {
            LOG.debug("Cannot find element: root or localName is missing");
            return null;
        }
        NodeList nodeList;
        if (StringUtils.isBlank(namespace)) {
            nodeList = root.getElementsByTagName(localName);
        } else {
            nodeList = root.getElementsByTagNameNS(namespace, localName);
        }
        if (nodeList == null || nodeList.getLength() == 0) {
            LOG.debug("Element not found for namespace [{}] and local name [{}]", namespace, localName);
            return null;
        }
        Node node = nodeList.item(0);
        return node instanceof Element ? (Element) node : null;
    }

    protected String getElementId(Element element) {
        String id = element.getAttributeNS(WSConstants.WSU_NS, "Id");
        if (StringUtils.isNotBlank(id)) {
            return id;
        }
        id = element.getAttribute("Id");
        return StringUtils.trimToNull(id);
    }

    protected boolean hasReferenceToId(Set<String> signatureReferenceUris, String elementId) {
        for (String referenceUri : signatureReferenceUris) {
            if (compareReferenceIgnoreHashtag(referenceUri, elementId)) {
                return true;
            }
        }
        return false;
    }

    protected boolean hasReferenceToContentId(Set<String> signatureReferenceUris, String contentId) {
        String normalizedContentId = normalizeContentId(contentId);
        for (String referenceUri : signatureReferenceUris) {
            if (StringUtils.isBlank(referenceUri)) {
                continue;
            }
            String normalizedReference = normalizeContentId(referenceUri);
            if (normalizedContentId.equals(normalizedReference)) {
                return true;
            }
        }
        return false;
    }

    protected String normalizeContentId(String contentId) {
        if (StringUtils.isBlank(contentId)) {
            LOG.debug("Content-ID is blank; cannot normalize");
            return null;
        }
        String normalized = StringUtils.trim(contentId);
        if (StringUtils.startsWithIgnoreCase(normalized, "cid:")) {
            normalized = normalized.substring(4);
        }
        if (StringUtils.startsWith(normalized, "<") && StringUtils.endsWith(normalized, ">")) {
            normalized = normalized.substring(1, normalized.length() - 1);
        }
        return normalized;
    }

    protected boolean compareReferenceIgnoreHashtag(String referenceUri, String idValue) {
        if (StringUtils.isBlank(referenceUri) || StringUtils.isBlank(idValue)) {
            LOG.debug("Cannot compare reference to id: referenceUri=[{}], idValue=[{}]", referenceUri, idValue);
            return false;
        }
        String reference = referenceUri;
        if (reference.startsWith("#")) {
            reference = reference.substring(1);
        }
        return idValue.equals(reference);
    }

    protected EbMS3Exception buildSignatureException(String message, String messageId) {
        return EbMS3ExceptionBuilder.getInstance()
                .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0103)
                .message(message)
                .refToMessageId(StringUtils.defaultIfBlank(messageId, "unknown"))
                .mshRole(MSHRole.RECEIVING)
                .build();
    }

    protected String getMessageId(Ebms3Messaging ebms3Messaging) {
        if (ebms3Messaging == null) {
            LOG.debug("No messaging provided when extracting message id");
            return null;
        }
        Ebms3UserMessage userMessage = ebms3Messaging.getUserMessage();
        if (userMessage != null && userMessage.getMessageInfo() != null) {
            return userMessage.getMessageInfo().getMessageId();
        }
        Ebms3SignalMessage signalMessage = ebms3Messaging.getSignalMessage();
        if (signalMessage != null && signalMessage.getMessageInfo() != null) {
            return signalMessage.getMessageInfo().getMessageId();
        }
        return null;
    }





}
