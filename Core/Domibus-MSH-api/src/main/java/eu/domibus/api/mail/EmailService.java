package eu.domibus.api.mail;

import java.util.List;

/**
 * Email service
 *
 * @author François Gautier
 * @since 5.2
 */
public interface EmailService {

    void sendEmail(String subject, String from, List<String> to, String body, List<EmailAttachment> attachments);

}
