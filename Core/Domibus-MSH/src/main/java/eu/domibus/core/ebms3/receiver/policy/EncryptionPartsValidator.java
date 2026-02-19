package eu.domibus.core.ebms3.receiver.policy;

import eu.domibus.api.model.MSHRole;
import eu.domibus.api.security.ElementPart;
import eu.domibus.api.security.SecurityProfileConfiguration;
import eu.domibus.api.security.MessageSecurityParts;
import eu.domibus.common.ErrorCode;
import eu.domibus.core.crypto.MessageSecurityPartsParser;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.ebms3.EbMS3ExceptionBuilder;
import eu.domibus.core.util.SoapSecurityUtil;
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
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * @author Silvia Perpegel
 * @since 5.2
 */
@Service
public class EncryptionPartsValidator {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(EncryptionPartsValidator.class);

    protected final SoapSecurityUtil soapSecurityUtil;
    protected final MessageSecurityPartsParser messageSecurityPartsParser;

    public EncryptionPartsValidator(SoapSecurityUtil soapSecurityUtil, MessageSecurityPartsParser messageSecurityPartsParser) {
        this.soapSecurityUtil = soapSecurityUtil;
        this.messageSecurityPartsParser = messageSecurityPartsParser;
    }

    public void validateEncryptionParts(SoapMessage message, Element soapEnvelopeElement,
                                        SecurityProfileConfiguration securityProfileConfiguration,
                                        boolean attachmentsPresent, String messageId) throws EbMS3Exception {
        if (!securityProfileConfiguration.isEncryptionEnabled()) {
            LOG.debug("Encryption validation skipped because encryption is disabled for security profile [{}]", securityProfileConfiguration.getSecurityProfile());
            return;
        }
        final String encryptionPartsRawValue = securityProfileConfiguration.getEncryptionInEncryptionParts();
        if (StringUtils.isBlank(encryptionPartsRawValue)) {
            LOG.debug("Encryption parts configuration is empty for security profile [{}]", securityProfileConfiguration.getSecurityProfile());
            return;
        }
        final MessageSecurityParts messageSecurityParts = messageSecurityPartsParser.parseMessageParts(encryptionPartsRawValue);
        if (messageSecurityParts == null) {
            LOG.debug("Encryption parts configuration is empty for security profile [{}]", securityProfileConfiguration.getSecurityProfile());
            return;
        }

        final Set<String> encryptedDataReferences = extractEncryptedDataReferenceIds(soapEnvelopeElement, messageId);
        final Map<String, String> attachmentCipherReferencesByEncryptedDataId = extractAttachmentCipherReferences(soapEnvelopeElement);

        for (ElementPart elementPart : messageSecurityParts.getElementParts()) {
            validateElementEncrypted(soapEnvelopeElement, elementPart, encryptedDataReferences, messageId);
        }

        if (messageSecurityParts.isAttachmentsRequired() && attachmentsPresent) {
            validateAttachmentsEncrypted(message.getAttachments(), encryptedDataReferences, attachmentCipherReferencesByEncryptedDataId, messageId);
        }
    }

    protected Set<String> extractEncryptedDataReferenceIds(Element soapEnvelopeElement, String messageId) throws EbMS3Exception {
        NodeList encryptedKeyNodes = soapEnvelopeElement.getElementsByTagNameNS(WSConstants.ENC_NS, "EncryptedKey");
        if (encryptedKeyNodes == null || encryptedKeyNodes.getLength() == 0) {
            LOG.debug("No xenc:EncryptedKey element found in Security header");
            return new HashSet<>();
        }

        Set<String> referencedEncryptedDataIds = new HashSet<>();
        for (int i = 0; i < encryptedKeyNodes.getLength(); i++) {
            Node encryptedKeyNode = encryptedKeyNodes.item(i);
            if (!(encryptedKeyNode instanceof Element)) {
                LOG.debug("Skipping non-element EncryptedKey node");
                continue;
            }
            Element encryptedKeyElement = (Element) encryptedKeyNode;
            NodeList dataReferenceNodes = encryptedKeyElement.getElementsByTagNameNS(WSConstants.ENC_NS, "DataReference");
            for (int j = 0; j < dataReferenceNodes.getLength(); j++) {
                Node dataReferenceNode = dataReferenceNodes.item(j);
                if (!(dataReferenceNode instanceof Element)) {
                    LOG.debug("Skipping non-element DataReference node");
                    continue;
                }
                Element dataReferenceElement = (Element) dataReferenceNode;
                String uri = StringUtils.trimToNull(dataReferenceElement.getAttribute("URI"));
                if (StringUtils.isBlank(uri)) {
                    LOG.debug("Skipping DataReference without URI attribute");
                    continue;
                }
                if (uri.startsWith("#")) {
                    uri = uri.substring(1);
                }
                referencedEncryptedDataIds.add(uri);
            }
        }

        if (referencedEncryptedDataIds.isEmpty()) {
            throw buildEncryptionException("No xenc:DataReference elements found in xenc:ReferenceList", messageId);
        }

        return referencedEncryptedDataIds;
    }

    protected Map<String, String> extractAttachmentCipherReferences(Element soapEnvelopeElement) {
        Map<String, String> referencesByEncryptedDataId = new HashMap<>();
        NodeList encryptedDataNodes = soapEnvelopeElement.getElementsByTagNameNS(WSConstants.ENC_NS, "EncryptedData");
        for (int i = 0; i < encryptedDataNodes.getLength(); i++) {
            Node encryptedDataNode = encryptedDataNodes.item(i);
            if (!(encryptedDataNode instanceof Element)) {
                LOG.debug("Skipping non-element EncryptedData node");
                continue;
            }
            Element encryptedDataElement = (Element) encryptedDataNode;
            String encryptedDataId = StringUtils.trimToNull(encryptedDataElement.getAttribute("Id"));
            if (StringUtils.isBlank(encryptedDataId)) {
                LOG.debug("Skipping EncryptedData without Id attribute");
                continue;
            }
            NodeList cipherReferenceNodes = encryptedDataElement.getElementsByTagNameNS(WSConstants.ENC_NS, "CipherReference");
            if (cipherReferenceNodes == null || cipherReferenceNodes.getLength() == 0) {
                continue;
            }
            Node cipherReferenceNode = cipherReferenceNodes.item(0);
            if (!(cipherReferenceNode instanceof Element)) {
                LOG.debug("Skipping non-element CipherReference node");
                continue;
            }
            Element cipherReferenceElement = (Element) cipherReferenceNode;
            String cipherReferenceUri = StringUtils.trimToNull(cipherReferenceElement.getAttribute("URI"));
            if (StringUtils.isBlank(cipherReferenceUri)) {
                LOG.debug("Skipping CipherReference without URI attribute");
                continue;
            }
            referencesByEncryptedDataId.put(encryptedDataId, cipherReferenceUri);
        }
        return referencesByEncryptedDataId;
    }

    protected void validateElementEncrypted(Element soapEnvelopeElement, ElementPart elementPart, Set<String> encryptedDataReferences, String messageId) throws EbMS3Exception {
        Element element = soapSecurityUtil.findElementByQName(soapEnvelopeElement, elementPart.getNamespace(), elementPart.getLocalName());
        if (element == null) {
            throw buildEncryptionException("Required encrypted part not found in SOAP envelope: {" + elementPart.getNamespace() + "}" + elementPart.getLocalName(), messageId);
        }
        Element encryptedDataElement;
        if (WSConstants.ENC_NS.equals(element.getNamespaceURI()) && "EncryptedData".equals(element.getLocalName())) {
            encryptedDataElement = element;
        } else {
            NodeList encryptedDataNodes = element.getElementsByTagNameNS(WSConstants.ENC_NS, "EncryptedData");
            if (encryptedDataNodes == null || encryptedDataNodes.getLength() == 0 || !(encryptedDataNodes.item(0) instanceof Element)) {
                throw buildEncryptionException("Required encrypted part not encrypted: {" + elementPart.getNamespace() + "}" + elementPart.getLocalName(), messageId);
            }
            encryptedDataElement = (Element) encryptedDataNodes.item(0);
        }

        String encryptedDataId = StringUtils.trimToNull(encryptedDataElement.getAttribute("Id"));
        if (StringUtils.isBlank(encryptedDataId)) {
            throw buildEncryptionException("EncryptedData for required part has no Id attribute: {" + elementPart.getNamespace() + "}" + elementPart.getLocalName(), messageId);
        }

        if (!hasReferenceToId(encryptedDataReferences, encryptedDataId)) {
            throw buildEncryptionException("Required encrypted part not referenced by EncryptedKey: {" + elementPart.getNamespace() + "}" + elementPart.getLocalName(), messageId);
        }
    }

    protected void validateAttachmentsEncrypted(Collection<Attachment> attachments, Set<String> encryptedDataReferences,
                                                Map<String, String> attachmentCipherReferencesByEncryptedDataId, String messageId) throws EbMS3Exception {
        if (attachments == null || attachments.isEmpty()) {
            LOG.debug("No attachments found; skipping attachment encryption validation");
            return;
        }

        Set<String> encryptedAttachmentIds = new HashSet<>();
        for (Map.Entry<String, String> entry : attachmentCipherReferencesByEncryptedDataId.entrySet()) {
            String encryptedDataId = entry.getKey();
            if (!hasReferenceToId(encryptedDataReferences, encryptedDataId)) {
                continue;
            }
            String normalizedAttachmentId = soapSecurityUtil.normalizeContentId(entry.getValue());
            if (StringUtils.isNotBlank(normalizedAttachmentId)) {
                encryptedAttachmentIds.add(normalizedAttachmentId);
            }
        }

        for (Attachment attachment : attachments) {
            String attachmentId = soapSecurityUtil.normalizeContentId(attachment.getId());
            if (StringUtils.isBlank(attachmentId)) {
                LOG.debug("Skipping attachment without Content-ID");
                continue;
            }
            if (!encryptedAttachmentIds.contains(attachmentId)) {
                throw buildEncryptionException("Attachment not encrypted: " + attachmentId, messageId);
            }
        }
    }

    protected boolean hasReferenceToId(Set<String> signatureReferenceUris, String elementId) {
        for (String referenceUri : signatureReferenceUris) {
            if (soapSecurityUtil.compareReferenceIgnoreHashtag(referenceUri, elementId)) {
                return true;
            }
        }
        return false;
    }

    protected boolean hasReferenceToContentId(Set<String> signatureReferenceUris, String contentId) {
        String normalizedContentId = soapSecurityUtil.normalizeContentId(contentId);
        for (String referenceUri : signatureReferenceUris) {
            if (StringUtils.isBlank(referenceUri)) {
                LOG.debug("Skipping empty Reference URI while checking attachments");
                continue;
            }
            String normalizedReference = soapSecurityUtil.normalizeContentId(referenceUri);
            if (normalizedContentId.equals(normalizedReference)) {
                return true;
            }
        }
        return false;
    }

    protected EbMS3Exception buildEncryptionException(String message, String messageId) {
        return EbMS3ExceptionBuilder.getInstance()
                .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0103)
                .message(message)
                .refToMessageId(StringUtils.defaultIfBlank(messageId, "unknown"))
                .mshRole(MSHRole.RECEIVING)
                .build();
    }
}
