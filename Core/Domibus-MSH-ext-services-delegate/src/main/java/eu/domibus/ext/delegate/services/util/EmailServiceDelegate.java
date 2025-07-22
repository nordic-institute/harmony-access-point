package eu.domibus.ext.delegate.services.util;

import eu.domibus.api.mail.EmailAttachment;
import eu.domibus.api.mail.EmailService;
import eu.domibus.ext.domain.EmailAttachmentDTO;
import eu.domibus.ext.services.EmailExtService;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;

/**
 * @author François Gautier
 * @since 5.2
 */
@Service
public class EmailServiceDelegate implements EmailExtService {

    @Autowired
    private EmailService emailService;

    @Override
    public void sendEmail(String subject, String from, List<String> to, String html, List<EmailAttachmentDTO> attachments) {
        emailService.sendEmail(subject, from, to, html, getEmailAttachments(attachments));
    }

    private List<EmailAttachment> getEmailAttachments(List<EmailAttachmentDTO> attachments) {
        if (CollectionUtils.isEmpty(attachments)) {
            return null;
        }
        return attachments.stream()
                .map(emailAttachmentDTO -> new EmailAttachment(
                        emailAttachmentDTO.getFileName(),
                        emailAttachmentDTO.getInputStream(),
                        emailAttachmentDTO.getContentType()))
                .collect(Collectors.toList());
    }
}
