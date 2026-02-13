package eu.domibus.core.ebms3.receiver.policy;

import eu.domibus.api.model.MSHRole;
import eu.domibus.api.security.ElementPart;
import eu.domibus.api.security.SecurityProfileConfiguration;
import eu.domibus.api.security.SignatureParts;
import eu.domibus.common.ErrorCode;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.ebms3.EbMS3ExceptionBuilder;
import eu.domibus.core.util.SignatureValidationUtil;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.StringUtils;
import org.apache.cxf.binding.soap.SoapMessage;
import org.apache.cxf.message.Attachment;
import org.apache.wss4j.dom.WSConstants;
import org.springframework.stereotype.Service;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

@Service
public class SignaturePartsValidator {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(SignaturePartsValidator.class);

    protected final SignatureValidationUtil signatureValidationUtil;

    public SignaturePartsValidator(SignatureValidationUtil signatureValidationUtil) {
        this.signatureValidationUtil = signatureValidationUtil;
    }

    public void validateSignatureParts(SoapMessage message, Element soapEnvelopeElement,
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
        Element element = signatureValidationUtil.findElementByQName(soapEnvelopeElement, elementPart.getNamespace(), elementPart.getLocalName());
        if (element == null) {
            throw buildSignatureException("Required signature part not found in SOAP envelope: {" + elementPart.getNamespace() + "}" + elementPart.getLocalName(), messageId);
        }
        String elementId = signatureValidationUtil.getElementId(element);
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
            String attachmentId = signatureValidationUtil.normalizeContentId(attachment.getId());
            if (StringUtils.isBlank(attachmentId)) {
                LOG.debug("Skipping attachment without Content-ID");
                continue;
            }
            if (!hasReferenceToContentId(signatureReferenceUris, attachmentId)) {
                throw buildSignatureException("Attachment not signed: " + attachmentId, messageId);
            }
        }
    }

    protected boolean hasReferenceToId(Set<String> signatureReferenceUris, String elementId) {
        for (String referenceUri : signatureReferenceUris) {
            if (signatureValidationUtil.compareReferenceIgnoreHashtag(referenceUri, elementId)) {
                return true;
            }
        }
        return false;
    }

    protected boolean hasReferenceToContentId(Set<String> signatureReferenceUris, String contentId) {
        String normalizedContentId = signatureValidationUtil.normalizeContentId(contentId);
        for (String referenceUri : signatureReferenceUris) {
            if (StringUtils.isBlank(referenceUri)) {
                LOG.debug("Skipping empty Reference URI while checking attachments");
                continue;
            }
            String normalizedReference = signatureValidationUtil.normalizeContentId(referenceUri);
            if (normalizedContentId.equals(normalizedReference)) {
                return true;
            }
        }
        return false;
    }

    protected EbMS3Exception buildSignatureException(String message, String messageId) {
        return EbMS3ExceptionBuilder.getInstance()
                .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0103)
                .message(message)
                .refToMessageId(StringUtils.defaultIfBlank(messageId, "unknown"))
                .mshRole(MSHRole.RECEIVING)
                .build();
    }
}
