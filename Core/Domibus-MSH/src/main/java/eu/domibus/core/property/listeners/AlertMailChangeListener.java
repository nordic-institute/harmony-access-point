package eu.domibus.core.property.listeners;

import eu.domibus.api.property.DomibusPropertyChangeListener;
import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;
import eu.domibus.core.email.EmailDefaultService;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_ALERT_MAIL_SENDING_ACTIVE;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_MAIL_SMTP_TIMEOUT;

/**
 * @author Ion Perpegel
 * @since 4.1.1
 * <p>
 * Handles the change of alert email properties
 */
@Service
public class AlertMailChangeListener implements DomibusPropertyChangeListener {

    @Autowired
    private EmailDefaultService emailService;

    @Override
    public boolean handlesProperty(String propertyName) {
        return StringUtils.startsWithIgnoreCase(propertyName, DomibusPropertyMetadataManagerSPI.DOMIBUS_MAIL_SMTP_PREFIX)
                || StringUtils.equalsAnyIgnoreCase(propertyName, DOMIBUS_ALERT_MAIL_SENDING_ACTIVE, DOMIBUS_MAIL_SMTP_TIMEOUT);
    }

    @Override
    public void propertyValueChanged(String domainCode, String propertyName, String propertyValue) {
        emailService.reset();
    }

}
