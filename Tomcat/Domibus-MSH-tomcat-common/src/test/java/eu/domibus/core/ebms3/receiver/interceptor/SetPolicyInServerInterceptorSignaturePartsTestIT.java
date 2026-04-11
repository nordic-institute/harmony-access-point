package eu.domibus.core.ebms3.receiver.interceptor;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.security.ElementPart;
import eu.domibus.api.security.SecurityProfileConfiguration;
import eu.domibus.api.security.MessageSecurityParts;
import eu.domibus.common.ErrorCode;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.ebms3.receiver.policy.SignaturePartsValidator;
import org.apache.cxf.attachment.AttachmentImpl;
import org.apache.cxf.binding.soap.SoapMessage;
import org.apache.cxf.message.Attachment;
import org.apache.cxf.message.MessageImpl;
import org.apache.cxf.staxutils.StaxUtils;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

public class SetPolicyInServerInterceptorSignaturePartsTestIT extends AbstractTomcatTestIT {

    private static final String SIGNATURE_PARTS = "{}cid:Attachments;{Element}{http://www.w3.org/2003/05/soap-envelope}Body;{Element}{http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/}Messaging;";
    private static final String SOAP_MESSAGE = "dataset/as4/SOAPMessage1.xml";
    private static final String SOAP_MESSAGE_NO_SIGNATURE = "dataset/as4/SOAPMessage1-no-signature.xml";
    private static final String SOAP_MESSAGE_NO_MESSAGING_REFERENCE = "dataset/as4/SOAPMessage1-no-messaging-reference.xml";
    private static final String SOAP_MESSAGE_NO_ATTACHMENT_REFERENCE = "dataset/as4/SOAPMessage1-no-attachment-reference.xml";
    private static final String SOAP_MESSAGE_NO_SIGNATURE_FOR_BODY = "dataset/as4/SOAPMessage1-no-signature-for-body.xml";

    @Autowired
    private SignaturePartsValidator signaturePartsValidator;

    @Test
    void validateSignatureParts_ok() throws Exception {
        signaturePartsValidator.validateSignatureParts(
                createSoapMessage(true),
                loadEnvelope(SOAP_MESSAGE),
                getSignatureConfiguration(),
                true,
                "messageId"
        );
    }

    @Test
    void validateSignatureParts_missingSignature_throws() {
        EbMS3Exception exception = Assertions.assertThrows(EbMS3Exception.class, () -> signaturePartsValidator.validateSignatureParts(
                createSoapMessage(true),
                loadEnvelope(SOAP_MESSAGE_NO_SIGNATURE),
                getSignatureConfiguration(),
                true,
                "messageId"
        ));

        Assertions.assertEquals(ErrorCode.EbMS3ErrorCode.EBMS_0103, exception.getEbMS3ErrorCode());
        Assertions.assertTrue(exception.getMessage().contains("No ds:Signature element"));
    }

    @Test
    void validateSignatureParts_missingMessagingReference_throws() {
        EbMS3Exception exception = Assertions.assertThrows(EbMS3Exception.class, () -> signaturePartsValidator.validateSignatureParts(
                createSoapMessage(true),
                loadEnvelope(SOAP_MESSAGE_NO_MESSAGING_REFERENCE),
                getSignatureConfiguration(),
                true,
                "messageId"
        ));

        Assertions.assertEquals(ErrorCode.EbMS3ErrorCode.EBMS_0103, exception.getEbMS3ErrorCode());
        Assertions.assertTrue(exception.getMessage().contains("Messaging"));
    }

    @Test
    void validateSignatureParts_missingAttachmentReference_throwsWhenAttachmentsPresent() {
        EbMS3Exception exception = Assertions.assertThrows(EbMS3Exception.class, () -> signaturePartsValidator.validateSignatureParts(
                createSoapMessage(true),
                loadEnvelope(SOAP_MESSAGE_NO_ATTACHMENT_REFERENCE),
                getSignatureConfiguration(),
                true,
                "messageId"
        ));

        Assertions.assertEquals(ErrorCode.EbMS3ErrorCode.EBMS_0103, exception.getEbMS3ErrorCode());
        Assertions.assertTrue(exception.getMessage().contains("Attachment not signed"));
    }

    @Test
    void validateSignatureParts_missingAttachmentReference_skippedWhenNoAttachments() throws Exception {
        signaturePartsValidator.validateSignatureParts(
                createSoapMessage(false),
                loadEnvelope(SOAP_MESSAGE_NO_ATTACHMENT_REFERENCE),
                getSignatureConfiguration(),
                false,
                "messageId"
        );
    }

    @Test
    void validateSignatureParts_bodyNotSigned_throws() {
        EbMS3Exception exception = Assertions.assertThrows(EbMS3Exception.class, () -> signaturePartsValidator.validateSignatureParts(
                createSoapMessage(true),
                loadEnvelope(SOAP_MESSAGE_NO_SIGNATURE_FOR_BODY),
                getSignatureConfiguration(),
                true,
                "messageId"
        ));

        Assertions.assertEquals(ErrorCode.EbMS3ErrorCode.EBMS_0103, exception.getEbMS3ErrorCode());
        Assertions.assertTrue(exception.getMessage().contains("Body"));
    }

    private SecurityProfileConfiguration getSignatureConfiguration() {
        MessageSecurityParts signatureParts = new MessageSecurityParts();
        signatureParts.setAttachmentsRequired(true);
        signatureParts.addElementPart(new ElementPart("http://www.w3.org/2003/05/soap-envelope", "Body", "Element"));
        signatureParts.addElementPart(new ElementPart("http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/", "Messaging", "Element"));
        return new SecurityProfileConfiguration()
                .signatureEnabled(true)
                .signatureInSignedPartsRawValue(SIGNATURE_PARTS)
                .signatureInSignedParts(signatureParts);
    }

    private SoapMessage createSoapMessage(boolean withAttachment) {
        SoapMessage soapMessage = new SoapMessage(new MessageImpl());
        List<Attachment> attachments = new ArrayList<>();
        if (withAttachment) {
            attachments.add(new AttachmentImpl("sbdh-order"));
        }
        soapMessage.setAttachments(attachments);
        return soapMessage;
    }

    private Element loadEnvelope(String resource) throws Exception {
        try (InputStream inputStream = getClass().getClassLoader().getResourceAsStream(resource)) {
            Assertions.assertNotNull(inputStream, "Test resource not found: " + resource);
            Document document = StaxUtils.read(inputStream);
            return document.getDocumentElement();
        }
    }
}
