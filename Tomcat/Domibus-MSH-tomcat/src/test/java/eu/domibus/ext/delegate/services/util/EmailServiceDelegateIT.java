package eu.domibus.ext.delegate.services.util;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.core.email.EmailDefaultService;
import eu.domibus.core.email.EmailDefaultServiceTestIT;
import eu.domibus.ext.domain.EmailAttachmentDTO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mockito;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.test.util.ReflectionTestUtils;

import javax.mail.internet.MimeMessage;
import java.io.ByteArrayInputStream;
import java.util.Arrays;
import java.util.List;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_ALERT_MAIL_SENDING_ACTIVE;
import static org.mockito.Mockito.doNothing;

/**
 * @author François GAUTIER
 * @since 5.2
 */
@ExtendWith(MockitoExtension.class)
public class EmailServiceDelegateIT extends AbstractTomcatTestIT {

    @Autowired
    private EmailServiceDelegate emailServiceDelegateIT;

    @Autowired
    private EmailDefaultService emailDefaultService;

    @Spy
    private JavaMailSenderImpl javaMailSender;

    @Test
    public void sendEmail() {
        ReflectionTestUtils.setField(emailDefaultService, "javaMailSender", javaMailSender);
        domibusPropertyProvider.setProperty(DOMIBUS_ALERT_MAIL_SENDING_ACTIVE, "true");

        doNothing().when(javaMailSender).send(Mockito.any(MimeMessage.class));

        emailServiceDelegateIT.sendEmail(
                "MESSAGE_ID",
                "SUBJECT",
                Arrays.asList("TO_ADDRESS1", "TO_ADDRESS2"),
                "<html><body></body></html>",
                List.of(getEmailAttachmentDTO()));

        Mockito.verify(javaMailSender,  Mockito.times(1)).send(Mockito.any(MimeMessage.class));
        domibusPropertyProvider.setProperty(DOMIBUS_ALERT_MAIL_SENDING_ACTIVE, "false");
    }

    private EmailAttachmentDTO getEmailAttachmentDTO() {
        return new EmailAttachmentDTO("test.txt", new ByteArrayInputStream("test".getBytes()), "text/plain");
    }
}
