package eu.domibus.core.email;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.alerts.AlertLevel;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.core.alerts.dao.AlertDao;
import eu.domibus.core.alerts.model.common.AlertStatus;
import eu.domibus.core.alerts.model.common.AlertType;
import eu.domibus.core.alerts.model.common.EventType;
import eu.domibus.core.alerts.model.persist.Alert;
import eu.domibus.core.alerts.model.persist.Event;
import eu.domibus.core.alerts.model.persist.StringEventProperty;
import eu.domibus.core.alerts.model.service.MailModel;
import eu.domibus.core.alerts.service.AlertServiceImpl;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import freemarker.template.TemplateException;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.io.IOException;
import java.util.Date;
import java.util.Map;

public class EmailDefaultServiceTestIT extends AbstractTomcatTestIT {

    private final static DomibusLogger LOG = DomibusLoggerFactory.getLogger(EmailDefaultServiceTestIT.class);

    @Autowired
    EmailDefaultService emailDefaultService;

    @Autowired
    AlertServiceImpl alertService;

    @Autowired
    private AlertDao alertDao;

    @Test
    public void getEmailBodyForMessageStatusChangeAlertWithMultitenancy() throws TemplateException, IOException {
        final String emailBody = getEmailBodyForAlert(AlertType.MSG_STATUS_CHANGED);
        LOG.debug("Email body: [{}]", emailBody);
        Assertions.assertTrue(emailBody.contains("<p><strong>Domain:</strong> default</p>"));
    }

    @Test
    public void getEmailBodyForLoginFailureAlertWithMultitenancy() throws TemplateException, IOException {
        final String emailBody = getEmailBodyForAlert(AlertType.USER_LOGIN_FAILURE);
        LOG.debug("Email body: [{}]", emailBody);
        Assertions.assertTrue(emailBody.contains("<p><strong>Domain:</strong> default</p>"));
    }


    private String getEmailBodyForAlert(AlertType alertType) throws IOException, TemplateException {
        Event event = new Event();
        final StringEventProperty messageId = new StringEventProperty();
        messageId.setStringValue("111");

        final StringEventProperty blue_gw = new StringEventProperty();
        blue_gw.setStringValue("domibus-blue");

        final StringEventProperty red_gw = new StringEventProperty();
        red_gw.setStringValue("domibus-red");

        final StringEventProperty role = new StringEventProperty();
        role.setStringValue("SENDER");

        final StringEventProperty oldStatus = new StringEventProperty();
        oldStatus.setStringValue("SEND_ENQUED");

        final StringEventProperty newStatus = new StringEventProperty();
        newStatus.setStringValue("ACKNOWLEDGED");

        final StringEventProperty alertLevel = new StringEventProperty();
        alertLevel.setStringValue("MEDIUM");

        final StringEventProperty description = new StringEventProperty();
        description.setStringValue("my description");

        final StringEventProperty serverName = new StringEventProperty();
        serverName.setStringValue("server1");

        final StringEventProperty userType = new StringEventProperty();
        userType.setStringValue("plugin");

        final StringEventProperty user = new StringEventProperty();
        user.setStringValue("myUser");

        final StringEventProperty accountDisabled = new StringEventProperty();
        accountDisabled.setStringValue("false");

        final StringEventProperty loginTime = new StringEventProperty();
        loginTime.setStringValue("Tuesday, 01 January 2024 12:00:00");

        final StringEventProperty reportingTime = new StringEventProperty();
        reportingTime.setStringValue("Tuesday, 01 January 2024 12:00:00");

        event.addProperty("MESSAGE_ID", messageId);
        event.addProperty("FROM_PARTY", blue_gw);
        event.addProperty("TO_PARTY", red_gw);
        event.addProperty("OLD_STATUS", oldStatus);
        event.addProperty("NEW_STATUS", newStatus);
        event.addProperty("ALERT_LEVEL", alertLevel);
        event.addProperty("REPORTING_TIME", reportingTime);
        event.addProperty("ROLE", role);
        event.addProperty("DESCRIPTION", description);
        event.addProperty("SERVER_NAME", serverName);
        event.addProperty("USER_TYPE", userType);
        event.addProperty("USER", user);
        event.addProperty("LOGIN_TIME", loginTime);
        event.addProperty("ACCOUNT_DISABLED", accountDisabled);
        event.setType(EventType.MSG_STATUS_CHANGED);
        event.setReportingTime(new Date());

        Alert alertEntity = new Alert();
        alertEntity.setAlertStatus(AlertStatus.FAILED);
        alertEntity.setAlertType(alertType);
        alertEntity.addEvent(event);
        alertEntity.setAlertLevel(AlertLevel.MEDIUM);
        alertEntity.setMaxAttempts(1);
        alertEntity.setCreationTime(new Date());
        alertEntity.setProcessed(false);
        alertEntity.setReportingTime(new Date());

        alertDao.create(alertEntity);

        eu.domibus.core.alerts.model.service.Alert alert = new eu.domibus.core.alerts.model.service.Alert();
        alert.setEntityId(alertEntity.getEntityId());
        final MailModel<Map<String, String>> mailModelForAlert = alertService.getMailModelForAlert(alert);

        final String emailBody = emailDefaultService.getEmailBody(mailModelForAlert);
        return emailBody;
    }
}
