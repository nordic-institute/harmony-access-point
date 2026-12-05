package eu.domibus.core.message;


import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.model.UserMessage;
import eu.domibus.common.MessageDaoTestUtil;
import eu.domibus.test.common.SoapSampleUtil;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.xml.sax.SAXException;

import javax.xml.parsers.ParserConfigurationException;
import jakarta.xml.soap.SOAPException;
import jakarta.xml.soap.SOAPMessage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * @author idragusa
 * @since 5.0
 */
public abstract class DeleteMessageAbstractIT extends AbstractTomcatTestIT {

    @Autowired
    protected SoapSampleUtil soapSampleUtil;

    @Autowired
    protected MessageDaoTestUtil messageDaoTestUtil;

    /**
     * The message ids this fixture is responsible for, recorded when the id is minted and never
     * once the operation has returned. A reception that fails half way still leaves rows behind,
     * so a capture that waited for a successful return would miss exactly the cases that most need
     * cleaning up.
     */
    private final List<String> ownMessageIds = new ArrayList<>();

    @BeforeEach
    public void forgetMessagesOfEarlierCases() {
        ownMessageIds.clear();
    }

    /**
     * A message id this fixture owns, recorded as it is handed out. Every case takes its ids from
     * here, including one that mints a second id mid case: the field it overwrites is not the
     * record, so both survive to be cleaned up.
     */
    protected String newOwnMessageId() {
        String messageId = UUID.randomUUID() + "@domibus.eu";
        ownMessageIds.add(messageId);
        return messageId;
    }

    /**
     * Removes what this fixture created and nothing else, resolving each message by its own id
     * through {@code UserMessageDao} rather than through its log. Cleanup can still reach a
     * message whose log has already been deleted.
     *
     * <p>Failures are not swallowed. A cleanup that quietly failed would put the next module's
     * unrelated red exactly where this one's rows are.
     */
    protected void deleteOwnMessages() {
        List<Long> entityIds = new ArrayList<>();
        for (String messageId : ownMessageIds) {
            UserMessage persisted = userMessageDao.findByMessageId(messageId);
            if (persisted != null) {
                entityIds.add(persisted.getEntityId());
            }
        }
        if (entityIds.isEmpty()) {
            return;
        }
        executeInTransaction(() -> messageDaoTestUtil.deleteMessages(entityIds));
    }

    protected String receiveMessageToDelete(String messageId) throws Exception {
        String filename = "SOAPMessage4.xml";

        itTestsService.receiveMessage(filename, messageId);
        return messageId;
    }

}
