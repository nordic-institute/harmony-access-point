package eu.domibus.ext.services;

import eu.domibus.ext.domain.EmailAttachmentDTO;

import java.util.List;

/**
 * External service for Email
 *
 * @author François Gautier
 * @since 5.2
 */
public interface EmailExtService {

    void sendEmail(String subject, String from, List<String> to, String body, List<EmailAttachmentDTO> attachments);

}
