package eu.domibus.core.message;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.model.*;
import eu.domibus.common.MessageDaoTestUtil;
import eu.domibus.core.message.dictionary.*;
import eu.domibus.core.message.signal.SignalMessageDao;
import eu.domibus.test.common.MessageTestUtility;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertNotNull;

public class UserMessageDaoTestIT extends AbstractTomcatTestIT {

    private static final String STRING_TYPE = "string";

    @Autowired
    UserMessageDao userMessageDao;

    @Autowired
    SignalMessageDao signalMessageDao;

    @Autowired
    protected MpcDao mpcDao;

    @Autowired
    protected MshRoleDao mshRoleDao;

    @Autowired
    protected PartyIdDao partyIdDao;

    @Autowired
    protected PartyRoleDao partyRoleDao;

    @Autowired
    protected ActionDao actionDao;

    @Autowired
    protected ServiceDao serviceDao;

    @Autowired
    protected AgreementDao agreementDao;

    @Autowired
    MessagePropertyDao propertyDao;

    @Autowired
    MessageDaoTestUtil messageDaoTestUtil;

    @Test
    public void testSaveUserMessage() {
        final MessageTestUtility messageTestUtility = new MessageTestUtility();
        final UserMessage userMessage = messageTestUtility.createSampleUserMessage();

        MessageProperty messageProperty1 = propertyDao.findOrCreateProperty("originalSender", "urn:oasis:names:tc:ebcore:partyid-type:unregistered:C1", STRING_TYPE);
        MessageProperty messageProperty2 = propertyDao.findOrCreateProperty("finalRecipient", "urn:oasis:names:tc:ebcore:partyid-type:unregistered:C4", STRING_TYPE);
        userMessage.setMessageProperties(new HashSet<>(Arrays.asList(messageProperty1, messageProperty2)));

        PartyId senderPartyId = messageTestUtility.createSenderPartyId();
        userMessage.getPartyInfo().getFrom().setFromPartyId(partyIdDao.findOrCreateParty(senderPartyId.getValue(), senderPartyId.getType()));

        final PartyRole senderPartyRole = partyRoleDao.findOrCreateRole(messageTestUtility.createSenderPartyRole().getValue());
        userMessage.getPartyInfo().getFrom().setFromRole(senderPartyRole);

        final PartyId receiverPartyId = messageTestUtility.createReceiverPartyId();
        userMessage.getPartyInfo().getTo().setToPartyId(partyIdDao.findOrCreateParty(receiverPartyId.getValue(), receiverPartyId.getType()));

        final PartyRole receiverPartyRole = messageTestUtility.createReceiverPartyRole();
        userMessage.getPartyInfo().getTo().setToRole(partyRoleDao.findOrCreateRole(receiverPartyRole.getValue()));

        final ActionEntity actionEntity = messageTestUtility.createActionEntity();
        userMessage.setAction(actionDao.findOrCreateAction(actionEntity.getValue()));

        final ServiceEntity serviceEntity = messageTestUtility.createServiceEntity();
        userMessage.setService(serviceDao.findOrCreateService(serviceEntity.getValue(), serviceEntity.getType()));

        final AgreementRefEntity agreementRefEntity = messageTestUtility.createAgreementRefEntity();
        userMessage.setAgreementRef(agreementDao.findOrCreateAgreement(agreementRefEntity.getValue(), agreementRefEntity.getType()));

        final MpcEntity mpcEntity = messageTestUtility.createMpcEntity();
        userMessage.setMpc(mpcDao.findOrCreateMpc(mpcEntity.getValue()));

        userMessage.setMshRole(mshRoleDao.findOrCreate(MSHRole.SENDING));

        userMessageDao.create(userMessage);

        final UserMessage dbUserMessage = userMessageDao.findByEntityId(userMessage.getEntityId());
        assertNotNull(dbUserMessage);
        final Set<MessageProperty> msgProperties = dbUserMessage.getMessageProperties();
        msgProperties.forEach(messageProperty -> assertNotNull(messageProperty.getValue()));

        assertNotNull(userMessage.getPartyInfo().getFrom().getFromRole().getValue());

        messageDaoTestUtil.deleteMessages(Arrays.asList(userMessage.getEntityId()));
    }

    @Test
    public void testFindLastTestMessageId() {
        UserMessageLog testMessageOlder = messageDaoTestUtil.createTestMessage(this.getClass().getName() + "msg-test-0");
        String msgId = this.getClass().getName() + "msg-test-1";
        UserMessageLog testMessage = messageDaoTestUtil.createTestMessage(msgId);

        String testParty = testMessage.getUserMessage().getPartyInfo().getToParty(); // "domibus-red"
        String senderPartyId = "domibus-blue";
        String type = "urn:oasis:names:tc:ebcore:partyid-type:unregistered";
        PartyId fromPartyId = partyIdDao.findExistingPartyId(senderPartyId, type);
        PartyId toPartyId = partyIdDao.findExistingPartyId(testParty, type);
        UserMessage userMessage = userMessageDao.findLastTestMessageFromPartyToParty(fromPartyId, toPartyId);
        assertNotNull(userMessage);
        Assertions.assertEquals(msgId, userMessage.getMessageId());

        SignalMessage signalMessage = signalMessageDao.findLastTestMessage(fromPartyId, toPartyId);
        assertNotNull(signalMessage);
        Assertions.assertEquals(msgId, signalMessage.getRefToMessageId());
        Assertions.assertEquals(msgId, signalMessage.getUserMessage().getMessageId());

        messageDaoTestUtil.deleteMessages(Arrays.asList(testMessageOlder.getEntityId(), testMessage.getEntityId()));
    }

}
