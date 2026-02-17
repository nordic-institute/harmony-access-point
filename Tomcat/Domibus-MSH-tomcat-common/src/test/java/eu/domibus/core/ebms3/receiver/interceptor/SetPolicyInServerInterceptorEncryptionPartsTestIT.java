package eu.domibus.core.ebms3.receiver.interceptor;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.security.SecurityProfileConfiguration;
import eu.domibus.common.ErrorCode;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.ebms3.receiver.policy.EncryptionPartsValidator;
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

public class SetPolicyInServerInterceptorEncryptionPartsTestIT extends AbstractTomcatTestIT {

    private static final String ENCRYPTION_PARTS_ATTACHMENTS_AND_BODY = "{}cid:Attachments;{Element}{http://www.w3.org/2003/05/soap-envelope}Body;";
    private static final String ENCRYPTION_PARTS_ATTACHMENTS_ONLY = "{}cid:Attachments;";

    private static final String SOAP_MESSAGE_ATTACHMENTS_ENCRYPTED_BODY_ENCRYPTED = "dataset/as4/SOAPMessage1-attachments-encrypted-body-encrypted.xml";
    private static final String SOAP_MESSAGE_ATTACHMENTS_ENCRYPTED_BODY_NOT_ENCRYPTED = "dataset/as4/SOAPMessage1-attachments-encrypted-body-not-encrypted.xml";

    @Autowired
    private EncryptionPartsValidator encryptionPartsValidator;

    @Test
    void validateEncryptionParts_attachmentsAndBodyEncrypted_ok() throws Exception {
        encryptionPartsValidator.validateEncryptionParts(
                createSoapMessageWithAttachments("message", "attachment"),
                loadSoapEnvelope(SOAP_MESSAGE_ATTACHMENTS_ENCRYPTED_BODY_ENCRYPTED),
                getEncryptionConfiguration(ENCRYPTION_PARTS_ATTACHMENTS_AND_BODY),
                true,
                "messageId"
        );
    }

    @Test
    void validateEncryptionParts_bodyNotEncrypted_throws() {
        EbMS3Exception exception = Assertions.assertThrows(EbMS3Exception.class, () -> encryptionPartsValidator.validateEncryptionParts(
                createSoapMessageWithAttachments("message", "attachment"),
                loadSoapEnvelope(SOAP_MESSAGE_ATTACHMENTS_ENCRYPTED_BODY_NOT_ENCRYPTED),
                getEncryptionConfiguration(ENCRYPTION_PARTS_ATTACHMENTS_AND_BODY),
                true,
                "messageId"
        ));

        Assertions.assertEquals(ErrorCode.EbMS3ErrorCode.EBMS_0103, exception.getEbMS3ErrorCode());
        Assertions.assertTrue(exception.getMessage().contains("Body"));
    }

    @Test
    void validateEncryptionParts_attachmentsOnly_bodyNotEncrypted_ok() throws Exception {
        encryptionPartsValidator.validateEncryptionParts(
                createSoapMessageWithAttachments("message", "attachment"),
                loadSoapEnvelope(SOAP_MESSAGE_ATTACHMENTS_ENCRYPTED_BODY_NOT_ENCRYPTED),
                getEncryptionConfiguration(ENCRYPTION_PARTS_ATTACHMENTS_ONLY),
                true,
                "messageId"
        );
    }

    @Test
    void validateEncryptionParts_attachmentNotEncrypted_throws() {
        EbMS3Exception exception = Assertions.assertThrows(EbMS3Exception.class, () -> encryptionPartsValidator.validateEncryptionParts(
                createSoapMessageWithAttachments("message", "attachment", "not-encrypted"),
                loadSoapEnvelope(SOAP_MESSAGE_ATTACHMENTS_ENCRYPTED_BODY_ENCRYPTED),
                getEncryptionConfiguration(ENCRYPTION_PARTS_ATTACHMENTS_ONLY),
                true,
                "messageId"
        ));

        Assertions.assertEquals(ErrorCode.EbMS3ErrorCode.EBMS_0103, exception.getEbMS3ErrorCode());
        Assertions.assertTrue(exception.getMessage().contains("Attachment not encrypted"));
    }

    private SecurityProfileConfiguration getEncryptionConfiguration(String encryptionPartsRawValue) {
        return new SecurityProfileConfiguration()
                .encryptionEnabled(true)
                .encryptionInEncryptionParts(encryptionPartsRawValue);
    }

    private SoapMessage createSoapMessageWithAttachments(String ...attachmentIds) {
        SoapMessage soapMessage = new SoapMessage(new MessageImpl());
        List<Attachment> attachments = new ArrayList<>();
        if  (attachmentIds != null) {
            for (String attachmentId : attachmentIds) {
                attachments.add(new AttachmentImpl(attachmentId));
            }
        }
        soapMessage.setAttachments(attachments);
        return soapMessage;
    }

    private Element loadSoapEnvelope(String resource) throws Exception {
        try (InputStream inputStream = getClass().getClassLoader().getResourceAsStream(resource)) {
            Assertions.assertNotNull(inputStream, "Test resource not found: " + resource);
            Document document = StaxUtils.read(inputStream);
            return document.getDocumentElement();
        }
    }
}
