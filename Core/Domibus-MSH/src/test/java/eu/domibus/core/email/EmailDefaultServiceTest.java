package eu.domibus.core.email;

import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.property.DomibusPropertyException;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.core.alerts.model.service.MailModel;
import freemarker.template.Configuration;
import freemarker.template.Template;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.ui.freemarker.FreeMarkerTemplateUtils;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.io.IOException;
import java.util.*;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * @author Thomas Dussart
 * @since 4.0
 */
@ExtendWith(MockitoExtension.class)
public class EmailDefaultServiceTest {

    @Spy
    @InjectMocks
    private EmailDefaultService emailService;

    @Mock
    private Configuration freemarkerConfig;

    @Mock
    private JavaMailSenderImpl javaMailSender;

    @Mock
    private DomibusPropertyProvider domibusPropertyProvider;

    @Mock
    protected DomainContextProvider domainProvider;

    final String smtpUrl = "smtpUrl";
    final Integer port = 25;
    final String user = "user";
    final String password = "password";
    final String dynamicPropertyName = "domibus.mail.smtp.port";
    final String dynamicSmtpPort = "450";
    final String timeoutPropertyName = DOMIBUS_MAIL_SMTP_TIMEOUT;
    final int timeout = 5000;
    Set<String> dynamicPropertySet = new HashSet<>();

    @Test
    public void initMailSender_enabled() {
        Properties javaMailProperties = new Properties();

        dynamicPropertySet.add(dynamicPropertyName);
        dynamicPropertySet.add(timeoutPropertyName);

        when(domibusPropertyProvider.getIntegerProperty(DOMIBUS_MAIL_SMTP_TIMEOUT))
                .thenReturn(timeout);

        when(domibusPropertyProvider.getProperty(DOMIBUS_MAIL_SMTP_URL))
                .thenReturn(smtpUrl);

        when(domibusPropertyProvider.getIntegerProperty(DOMIBUS_MAIL_SMTP_PORT))
                .thenReturn(port);

        when(domibusPropertyProvider.getProperty(DOMIBUS_MAIL_SMTP_USER))
                .thenReturn(user);

        when(domibusPropertyProvider.getProperty(DOMIBUS_MAIL_SMTP_PASSWORD))
                .thenReturn(password);

        when(javaMailSender.getJavaMailProperties())
                .thenReturn(javaMailProperties);

        when(domibusPropertyProvider.filterPropertyNames(any()))
                .thenReturn(dynamicPropertySet);

        when(domibusPropertyProvider.getProperty("domibus.mail.smtp.timeout"))
                .thenReturn("" + timeout);

        when(domibusPropertyProvider.getProperty("domibus.mail.smtp.port"))
                .thenReturn(dynamicSmtpPort);

        emailService.initMailSender();

        Mockito.verify(javaMailSender, Mockito.times(1))
                .setHost(smtpUrl);
        Mockito.verify(javaMailSender, Mockito.times(1))
                .setPort(port);
        Mockito.verify(javaMailSender, Mockito.times(1))
                .setUsername(user);
        Mockito.verify(javaMailSender, Mockito.times(1))
                .setPassword(password);


        Assertions.assertEquals(Integer.toString(timeout), javaMailProperties.getProperty("mail.smtp.timeout"));
        Assertions.assertEquals(dynamicSmtpPort, javaMailProperties.getProperty("mail.smtp.port"));
        Assertions.assertEquals("true", javaMailProperties.getProperty("mail.smtp.ssl.checkserveridentity"));
        Assertions.assertEquals("true", javaMailProperties.getProperty("mail.smtps.ssl.checkserveridentity"));
    }

    @Test
    void rawIdentityOptionsPrevailOverTheDefaultPins() {
        Properties properties = new Properties();
        when(javaMailSender.getJavaMailProperties()).thenReturn(properties);
        when(domibusPropertyProvider.getProperty(DOMIBUS_MAIL_SMTP_URL)).thenReturn(smtpUrl);
        when(domibusPropertyProvider.getProperty(DOMIBUS_MAIL_SMTP_USER)).thenReturn(user);
        when(domibusPropertyProvider.getProperty(DOMIBUS_MAIL_SMTP_PASSWORD)).thenReturn(password);
        when(domibusPropertyProvider.getIntegerProperty(DOMIBUS_MAIL_SMTP_TIMEOUT)).thenReturn(timeout);
        when(domibusPropertyProvider.getIntegerProperty(DOMIBUS_MAIL_SMTP_PORT)).thenReturn(port);
        when(domibusPropertyProvider.filterPropertyNames(any())).thenReturn(Set.of(
                "domibus.alert.mail.smtp.ssl.checkserveridentity", "domibus.alert.mail.smtps.ssl.checkserveridentity"));
        when(domibusPropertyProvider.getProperty("domibus.alert.mail.smtp.ssl.checkserveridentity")).thenReturn("false");
        when(domibusPropertyProvider.getProperty("domibus.alert.mail.smtps.ssl.checkserveridentity")).thenReturn("false");
        emailService.initMailSender();
        Assertions.assertEquals("false", properties.getProperty("mail.smtp.ssl.checkserveridentity"));
        Assertions.assertEquals("false", properties.getProperty("mail.smtps.ssl.checkserveridentity"));
    }

    @Test
    public void sendMailIllegalAddresses_to(@Mock MailModel<Map<String, String>> model) {

        Assertions.assertThrows(DomibusPropertyException.class,
                () -> emailService.sendMail(model, "", "   "));

    }

    @Test
    public void sendMailIllegalAddresses_from(@Mock MailModel<Map<String, String>> model) {

        Assertions.assertThrows(DomibusPropertyException.class,
                () -> emailService.sendMail(model, "", "test"));

    }

    @Test
    void sendMail_DomibusPropertyException(
            @Mock Template template,
            @Mock MailModel<Map<String, String>> mailModel) throws IOException {
        try (MockedStatic<FreeMarkerTemplateUtils> mocked = Mockito.mockStatic(FreeMarkerTemplateUtils.class)) {
            when(freemarkerConfig.getTemplate(mailModel.getTemplatePath()))
                    .thenReturn(template);
            mocked.when(() -> FreeMarkerTemplateUtils.processTemplateIntoString(template, mailModel)).thenReturn("Mocked Name");

            doThrow(new DomibusPropertyException("TEST"))
                    .when(emailService)
                    .initMailSender();
        }
        Assertions.assertThrows(DomibusPropertyException.class,
                () -> emailService.sendMail(mailModel, "from", "to"));
    }

    @Test
    void sendMail_EmailException(
            @Mock Template template,
            @Mock MailModel<Map<String, String>> model,
            @Mock MimeMessage mimeMessage) throws MessagingException, IOException {

        try (MockedStatic<FreeMarkerTemplateUtils> mocked = Mockito.mockStatic(FreeMarkerTemplateUtils.class)) {
            when(freemarkerConfig.getTemplate(model.getTemplatePath()))
                    .thenReturn(template);
            mocked.when(() -> FreeMarkerTemplateUtils.processTemplateIntoString(template, model)).thenReturn("Mocked Name");
            when(javaMailSender.createMimeMessage()).thenReturn(mimeMessage);
            doNothing().when(emailService).initMailSender();
            when(emailService.getMimeMessageHelper(mimeMessage)).thenThrow(new MessagingException("TEST"));

            Assertions.assertThrows(EmailException.class,
                    () -> emailService.sendMail(model, "from", "to"));

        }
        verify(emailService, times(1)).initMailSender();

    }

    @Test
    public void sendMail_oneRecipient(@Mock MailModel<Map<String, String>> model,
                                      @Mock MimeMessage mimeMessage,
                                      @Mock MimeMessageHelper mimeMessageHelper,
                                      @Mock Template template) throws IOException, MessagingException {
        String to = "to";
        String from = "from";

        Map<String, String> model1 = new HashMap<>();


        try (MockedStatic<FreeMarkerTemplateUtils> mocked = Mockito.mockStatic(FreeMarkerTemplateUtils.class)) {
            when(freemarkerConfig.getTemplate(model.getTemplatePath()))
                    .thenReturn(template);
            mocked.when(() -> FreeMarkerTemplateUtils.processTemplateIntoString(template, model)).thenReturn("Mocked Name");

            doNothing().when(emailService).initMailSender();

            when(javaMailSender.createMimeMessage()).thenReturn(mimeMessage);
            when(emailService.getMimeMessageHelper(mimeMessage)).thenReturn(mimeMessageHelper);
            when(model.getModel()).thenReturn(model1);
            when(model.getSubject()).thenReturn("Your Subject"); // Replace with actual subject if needed
        }
        // Execute the method under test
        emailService.sendMail(model, from, to); // or whatever method triggers the above calls

        verify(javaMailSender, times(1)).send(mimeMessage);
    }

    @Test
    public void sendMail_multipleRecipients(@Mock MailModel<Map<String, String>> model,
                                            @Mock MimeMessage mimeMessage,
                                            @Mock MimeMessageHelper mimeMessageHelper,
                                            @Mock Template template) throws MessagingException, IOException {
        String to = "to;to";
        String from = "from";

        Map<String, String> model1 = new HashMap<>();


        try (MockedStatic<FreeMarkerTemplateUtils> mocked = Mockito.mockStatic(FreeMarkerTemplateUtils.class)) {
            when(freemarkerConfig.getTemplate(model.getTemplatePath()))
                    .thenReturn(template);
            mocked.when(() -> FreeMarkerTemplateUtils.processTemplateIntoString(template, model)).thenReturn("Mocked Name");
            doNothing().when(emailService).initMailSender();

            when(javaMailSender.createMimeMessage()).thenReturn(mimeMessage);
            when(emailService.getMimeMessageHelper(mimeMessage)).thenReturn(mimeMessageHelper);
            when(model.getModel()).thenReturn(model1);
            when(model.getSubject()).thenReturn("Your Subject"); // Replace with actual subject if needed
        }
// Execute the method under test
        emailService.sendMail(model, from, to); // or whatever method triggers the above calls

        verify(javaMailSender, times(1)).send(mimeMessage);
    }

    @Test
    public void validateMandatoryProperties_ok() {
        when(domibusPropertyProvider.getProperty(DOMIBUS_MAIL_SMTP_URL))
                .thenReturn("url");

        emailService.getMandatoryUrl();
    }

    @Test
    void validateMandatoryProperties_nok_url() {

        when(domibusPropertyProvider.getProperty(DOMIBUS_MAIL_SMTP_URL))
                .thenReturn("");

        Assertions.assertThrows(IllegalStateException.class,
                () -> emailService.getMandatoryUrl());

    }

    @Test
    void validateMandatoryProperties_nok_url2() {
        when(domibusPropertyProvider.getProperty(DOMIBUS_MAIL_SMTP_URL))
                .thenReturn(null);
        Assertions.assertThrows(IllegalStateException.class,
                () -> emailService.getMandatoryUrl());
    }

    @Test
    public void reset() {

        ReflectionTestUtils.setField(emailService, "mailSenderInitiated", true);
        Assertions.assertTrue((Boolean) ReflectionTestUtils.getField(emailService, "mailSenderInitiated"));

        emailService.reset();

        Assertions.assertFalse((Boolean) ReflectionTestUtils.getField(emailService, "mailSenderInitiated"));
    }
}
