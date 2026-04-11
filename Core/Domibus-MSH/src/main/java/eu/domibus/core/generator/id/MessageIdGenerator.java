
package eu.domibus.core.generator.id;

import com.fasterxml.uuid.NoArgGenerator;
import eu.domibus.api.property.DomibusPropertyProvider;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;

/**
 * @author Christian Koch, Stefan Mueller
 */
@Service("messageIdGenerator")
public class MessageIdGenerator {

    @Autowired
    protected DomibusPropertyProvider domibusPropertyProvider;

    @Autowired
    protected NoArgGenerator uuidGenerator;

    public String generateMessageId() {
        String messageIdSuffix = domibusPropertyProvider.getProperty(DOMIBUS_MSH_MESSAGEID_SUFFIX);
        return uuidGenerator.generate() + "@" + messageIdSuffix;
    }

    public String generateReceiptMessageId() {
        String messageIdSuffix = domibusPropertyProvider.getProperty(DOMIBUS_MSH_MESSAGEID_RECEIPT_SUFFIX);
        if (StringUtils.isBlank(messageIdSuffix)) {
            messageIdSuffix = domibusPropertyProvider.getProperty(DOMIBUS_MSH_MESSAGEID_SUFFIX);
        }
        return uuidGenerator.generate() + "@" + messageIdSuffix;
    }

    public String generatePullRequestMessageId() {
        String messageIdSuffix = domibusPropertyProvider.getProperty(DOMIBUS_MSH_MESSAGEID_PULLREQUEST_SUFFIX);
        if (StringUtils.isBlank(messageIdSuffix)) {
            messageIdSuffix = domibusPropertyProvider.getProperty(DOMIBUS_MSH_MESSAGEID_SUFFIX);
        }
        return uuidGenerator.generate() + "@" + messageIdSuffix;
    }

    public String generatePullRequestId() {
        return uuidGenerator.generate().toString();
    }
}
