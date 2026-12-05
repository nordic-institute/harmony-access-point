package eu.domibus.core.email;

import eu.domibus.api.mail.EmailAttachment;
import eu.domibus.api.mail.EmailService;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.property.DomibusPropertyException;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.core.alerts.model.service.MailModel;
import eu.domibus.logging.DomibusLoggerFactory;
import freemarker.template.Configuration;
import freemarker.template.Template;
import freemarker.template.TemplateException;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.ui.freemarker.FreeMarkerTemplateUtils;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;

/**
 * @author Thomas Dussart
 * @since 4.0
 */
@Service
public class EmailDefaultService implements EmailService {

    private static final Logger LOG = DomibusLoggerFactory.getLogger(EmailDefaultService.class);

    private static final String MAIL = ".mail";

    private final Configuration freemarkerConfig;

    private final JavaMailSenderImpl javaMailSender;

    private final DomibusPropertyProvider domibusPropertyProvider;

    protected final DomainContextProvider domainProvider;

    private final Object configurationLock = new Object();

    private volatile boolean mailSenderInitiated;

    public EmailDefaultService(Configuration freemarkerConfig,
                               JavaMailSenderImpl javaMailSender,
                               DomibusPropertyProvider domibusPropertyProvider,
                               DomainContextProvider domainProvider) {
        this.freemarkerConfig = freemarkerConfig;
        this.javaMailSender = javaMailSender;
        this.domibusPropertyProvider = domibusPropertyProvider;
        this.domainProvider = domainProvider;
    }

    protected void initMailSender() {
        //static properties.
        final Integer timeout = domibusPropertyProvider.getIntegerProperty(DOMIBUS_MAIL_SMTP_TIMEOUT);
        final String url = getMandatoryUrl();
        final Integer port = domibusPropertyProvider.getIntegerProperty(DOMIBUS_MAIL_SMTP_PORT);
        final String user = domibusPropertyProvider.getProperty(DOMIBUS_MAIL_SMTP_USER);
        final String password = domibusPropertyProvider.getProperty(DOMIBUS_MAIL_SMTP_PASSWORD);

        LOG.info("Configuring mail server: url [{}], port [{}], timeout [{}], user [{}]", url, port, timeout, user);

        javaMailSender.setHost(url);
        javaMailSender.setPort(port);
        javaMailSender.setUsername(user);
        javaMailSender.setPassword(password);

        //Non static properties.
        final Properties javaMailProperties = getJavaMailProperties();
        final Set<String> mailPropertyNames = domibusPropertyProvider.filterPropertyNames(s -> s.startsWith(DOMIBUS_ALERT_MAIL));
        mailPropertyNames.
                forEach(domibusPropertyName -> {
                    final String mailPropertyName = domibusPropertyName.substring(domibusPropertyName.indexOf(MAIL) + 1);
                    final String propertyValue = domibusPropertyProvider.getProperty(domibusPropertyName);
                    LOG.info("Mail property:[{}]", mailPropertyName);
                    javaMailProperties.put(mailPropertyName, propertyValue);
                });
        javaMailProperties.putIfAbsent("mail.smtp.ssl.checkserveridentity", "true");
        javaMailProperties.putIfAbsent("mail.smtps.ssl.checkserveridentity", "true");
    }

    private Properties getJavaMailProperties() {
        return javaMailSender.getJavaMailProperties();
    }

    protected boolean isAlertModuleEnabled() {
        return BooleanUtils.isTrue(domibusPropertyProvider.getBooleanProperty(DOMIBUS_ALERT_ACTIVE));
    }

    private boolean isSendEmailActive() {
        return BooleanUtils.isTrue(domibusPropertyProvider.getBooleanProperty(DOMIBUS_ALERT_MAIL_SENDING_ACTIVE));
    }

    public boolean isMailSenderInitiated() {
        return mailSenderInitiated;
    }

    /**
     * @return domibus.mail.smtp.url value
     * @throws IllegalStateException if url is blank
     */
    protected String getMandatoryUrl() {
        String url = domibusPropertyProvider.getProperty(DOMIBUS_MAIL_SMTP_URL);
        if (StringUtils.isBlank(url)) {
            throw new IllegalStateException("Could not initialize mail sender because the property " +
                    DOMIBUS_MAIL_SMTP_URL + " is empty: [" + url + "]");
        }
        return url;
    }

    public void reset() {
        synchronized (this.configurationLock) {
            mailSenderInitiated = false;
        }
    }

    public <T extends MailModel<Map<String, String>>> void sendMail(final T model, final String from, final String to) {
        if (StringUtils.isBlank(to)) {
            throw new DomibusPropertyException("The 'to' property cannot be null");
        }
        if (StringUtils.isBlank(from)) {
            throw new DomibusPropertyException("The 'from' property cannot be null");
        }
        try {
            final String html = getEmailBody(model);
            String subject = model.getSubject();

            send(subject, from, to, html, null);
        } catch (IOException | TemplateException | MailException e) {
            LOG.error("Exception while sending mail from[{}] to[{}]", from, to, e);
            throw new EmailException(e);
        }
    }

    protected <T extends MailModel<Map<String, String>>> String getEmailBody(T model) throws IOException, TemplateException {
        Template template = freemarkerConfig.getTemplate(model.getTemplatePath());
        final Object model1 = model.getModel();
        String html = FreeMarkerTemplateUtils.processTemplateIntoString(template, model1);
        return html;
    }

    private void init() {
        if (!this.mailSenderInitiated) {
            synchronized (this.configurationLock) {
                if (!this.mailSenderInitiated) {
                    try {
                        initMailSender();
                        this.mailSenderInitiated = true;
                    } catch (Exception ex) {
                        this.mailSenderInitiated = false;
                        throw new DomibusPropertyException("Could not initiate mail sender", ex);
                    }
                }
            }
        }
    }

    public void send(String subject, String from, String to, String html, List<EmailAttachment> attachments) {
        LOG.info("Sending mail from [{}] to [{}]", from, to);
        init();
        try {
            MimeMessage message = javaMailSender.createMimeMessage();

            MimeMessageHelper helper = getMimeMessageHelper(message);
            if (to.contains(";")) {
                helper.setBcc(to.split(";"));
            } else {
                helper.setTo(to);
            }
            helper.setText(html, true);
            helper.setSubject(subject);
            helper.setFrom(from);

            if (attachments != null) {
                for (EmailAttachment file : attachments) {
                    helper.addAttachment(file.getFileName(), new ByteArrayResource(IOUtils.toByteArray(file.getInputStream())), file.getContentType());
                }
            }

            javaMailSender.send(message);
        } catch (MessagingException | MailException | IOException e) {
            LOG.error("Exception while sending mail from[{}] to[{}]", from, to, e);
            throw new EmailException(e);
        }
    }

    MimeMessageHelper getMimeMessageHelper(MimeMessage message) throws MessagingException {
        return new MimeMessageHelper(message,
                MimeMessageHelper.MULTIPART_MODE_MIXED_RELATED,
                StandardCharsets.UTF_8.name());
    }


    @Override
    public void sendEmail(String subject, String from, List<String> to, String html, List<EmailAttachment> attachments) {
        send(subject, from, String.join(";", to), html, attachments);
    }
}
