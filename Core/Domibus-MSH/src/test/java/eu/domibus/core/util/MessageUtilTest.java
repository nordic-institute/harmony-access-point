package eu.domibus.core.util;

import eu.domibus.api.ebms3.model.*;
import eu.domibus.api.ebms3.model.mf.Ebms3MessageFragmentType;
import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.messaging.MessagingException;
import eu.domibus.api.model.*;
import eu.domibus.api.pki.SecurityProfileService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.util.xml.XMLUtil;
import eu.domibus.core.ebms3.EbMS3Exception;
import mockit.*;
import mockit.integration.junit5.JMockitExtension;
import org.hamcrest.CoreMatchers;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.bind.JAXBContext;
import javax.xml.bind.JAXBElement;
import javax.xml.bind.JAXBException;
import javax.xml.bind.Unmarshaller;
import javax.xml.namespace.QName;
import javax.xml.soap.SOAPException;
import javax.xml.soap.SOAPMessage;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import javax.xml.transform.TransformerException;
import java.util.*;

import static eu.domibus.core.util.MessageUtil.*;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.core.Is.is;
import static org.junit.jupiter.api.Assertions.*;

/**
 * @author Soumya Chandran
 * @since 4.2
 */
@SuppressWarnings({"ResultOfMethodCallIgnored", "UnusedAssignment"})
@ExtendWith(JMockitExtension.class)
public class MessageUtilTest {

    public static final String RESULT = "RESULT";
    @Tested
    MessageUtil messageUtil;

    @Injectable
    XMLUtil xmlUtil;

    @Injectable
    JAXBContext jaxbContextEBMS;

    @Injectable
    JAXBContext jaxbContextMessageFragment;

    @Injectable
    DomibusDateFormatter domibusDateFormatter;

    @Injectable
    SoapUtil soapUtil;

    @Injectable
    DomibusPropertyProvider domibusPropertyProvider;

    @Injectable
    DomibusDomUtil domibusDomUtil;

    @Injectable
    SecurityProfileService securityProfileService;


    @Test
    public void getMessaging(@Injectable SOAPMessage soapMessage,
                             @Injectable XMLStreamReader reader,
                             @Injectable Node node,
                             @Injectable Unmarshaller unmarshaller,
                             @Injectable JAXBElement<Messaging> root
    ) throws SOAPException, JAXBException, XMLStreamException, TransformerException {
        Ebms3Messaging expectedMessaging = new Ebms3Messaging();
        new Expectations() {{
            soapMessage.getSOAPHeader().getChildElements(ObjectFactory._Messaging_QNAME);
            result = node;
            xmlUtil.getXmlStreamReaderFromNode(node);
            result = reader;
            jaxbContextEBMS.createUnmarshaller();
            result = unmarshaller;
            unmarshaller.unmarshal(reader);
            result = root;
            root.getValue();
            result = expectedMessaging;
        }};

        Assertions.assertEquals(expectedMessaging, messageUtil.getMessaging(soapMessage));

        new FullVerifications() {{
            reader.close();
        }};
    }

    @Test
    public void getMessagingWithDom(@Injectable SOAPMessage soapMessage,
                                    @Injectable Node messagingNode,
                                    @Injectable Ebms3Messaging messaging) throws SOAPException, EbMS3Exception {
        new Expectations(messageUtil) {{
            soapMessage.getSOAPHeader().getChildElements(ObjectFactory._Messaging_QNAME);
            result = messagingNode;
            messageUtil.getMessagingWithDom(messagingNode);
            result = messaging;
        }};

        messageUtil.getMessagingWithDom(soapMessage);

        new FullVerifications() {{
            messageUtil.getMessagingWithDom(messagingNode);
            times = 1;
        }};
    }

    @Test
    public void getMessagingWithDom_soapException() throws EbMS3Exception {

        try {
            messageUtil.getMessagingWithDom((Node) null);
            fail();
        } catch (SOAPException e) {
            // nothing to check
        }
    }

    @Test
    public void getNodeMessagingWithDom(@Injectable Node messagingNode,
                                        @Injectable Ebms3Messaging messaging,
                                        @Injectable Ebms3SignalMessage signalMessage,
                                        @Injectable Ebms3UserMessage userMessage,
                                        @Injectable QName qName) throws SOAPException, EbMS3Exception {
        final Map<QName, String> otherAttributes = new HashMap<>();

        new Expectations(messageUtil) {{
            messageUtil.createSignalMessage(messagingNode);
            result = signalMessage;
            messageUtil.createUserMessage(messagingNode);
            result = userMessage;
            messageUtil.getOtherAttributes(messagingNode);
            result = otherAttributes;
        }};

        assertNotNull(messageUtil.getMessagingWithDom(messagingNode));
    }

    @Test
    public void getNodeMessagingWithDom_domibusCoreException(@Injectable Node messagingNode) throws SOAPException, EbMS3Exception {

        new Expectations(messageUtil) {{
            messageUtil.createSignalMessage(messagingNode);
            result = new DomibusCoreException(DomibusCoreErrorCode.DOM_003, "Error");
        }};


        try {
            messageUtil.getMessagingWithDom(messagingNode);
            fail();
        } catch (DomibusCoreException e) {
            assertThat(e.getError(), is(DomibusCoreErrorCode.DOM_003));
        }
    }

    @Test
    public void createUserMessage(@Injectable Node messagingNode,
                                  @Injectable Ebms3Messaging messaging,
                                  @Injectable Node userMessageNode,
                                  @Injectable Ebms3UserMessage userMessage,
                                  @Injectable Ebms3MessageInfo messageInfo,
                                  @Injectable Ebms3PartyInfo partyInfo,
                                  @Injectable Ebms3CollaborationInfo collaborationInfo,
                                  @Injectable Ebms3MessageProperties messageProperties,
                                  @Injectable Ebms3PayloadInfo payloadInfo) {
        final String USER_MESSAGE = "UserMessage";

        new Expectations(messageUtil) {{
            domibusDomUtil.getFirstChild(messagingNode, USER_MESSAGE);
            result = userMessageNode;
            messageUtil.getAttribute(userMessageNode, "mpc");
            result = "mpc";
            messageUtil.createMessageInfo(userMessageNode);
            result = messageInfo;
            messageUtil.createPartyInfo(userMessageNode);
            result = partyInfo;
            messageUtil.createCollaborationInfo(userMessageNode);
            result = collaborationInfo;
            messageUtil.createMessageProperties(userMessageNode);
            result = messageProperties;
            messageUtil.createPayloadInfo(userMessageNode);
            result = payloadInfo;
        }};

        assertNotNull(messageUtil.createUserMessage(messagingNode));
    }

    @Test
    public void createUserMessage_null(@Injectable Node messagingNode) {
        final String USER_MESSAGE = "UserMessage";

        new Expectations(messageUtil) {{
            domibusDomUtil.getFirstChild(messagingNode, USER_MESSAGE);
            result = null;
        }};

        assertNull(messageUtil.createUserMessage(messagingNode));
    }

    @Test
    public void createPayloadInfo(@Injectable Node payloadInfoNode,
                                  @Injectable Node userMessageNode
    ) {
        final String PART_INFO = "PartInfo";
        final List<Node> partInfoNodes = new ArrayList<>();
        partInfoNodes.add(userMessageNode);

        new Expectations(messageUtil) {{
            domibusDomUtil.getFirstChild(userMessageNode, PAYLOAD_INFO);
            result = payloadInfoNode;
            domibusDomUtil.getChildren(payloadInfoNode, PART_INFO);
            result = partInfoNodes;
        }};

        assertNotNull(messageUtil.createPayloadInfo(userMessageNode));
    }

    @Test
    public void createPayloadInfo_null(@Injectable Node userMessageNode) {

        new Expectations(messageUtil) {{
            domibusDomUtil.getFirstChild(userMessageNode, PAYLOAD_INFO);
            result = null;
        }};

        assertNull(messageUtil.createPayloadInfo(userMessageNode));
    }

    @Test
    public void createPartProperties(@Injectable Node partInfoNode,
                                     @Injectable Node partPropertiesNode,
                                     @Injectable Ebms3Property property) {
        final String PART_PROPERTIES = "PartProperties";
        final String PROPERTY = "Property";
        final List<Node> propertyNodes = new ArrayList<>();
        propertyNodes.add(partInfoNode);

        new Expectations(messageUtil) {{
            domibusDomUtil.getFirstChild(partInfoNode, PART_PROPERTIES);
            result = partPropertiesNode;
            domibusDomUtil.getChildren(partPropertiesNode, PROPERTY);
            result = propertyNodes;
            messageUtil.createProperty(propertyNodes.get(0));
            result = property;
        }};

        assertNotNull(messageUtil.createPartProperties(partInfoNode));
    }

    @Test
    public void createProperty(@Injectable Node propertyNode,
                               @Injectable Property result) {
        final String NAME = "name";
        final String TYPE = "type";

        new Expectations(messageUtil) {{
            messageUtil.getAttribute(propertyNode, NAME);
            result = "name1";
            messageUtil.getAttribute(propertyNode, TYPE);
            result = "type1";
            domibusDomUtil.getTextContent(propertyNode);
            result = "value1";
        }};

        assertNotNull(messageUtil.createProperty(propertyNode));
    }

    @Test
    public void createMessageProperties(@Injectable Node messagePropertiesNode,
                                        @Injectable Node userMessageNode,
                                        @Injectable Ebms3MessageProperties messageProperties,
                                        @Injectable Ebms3Property property) {
        final String PROPERTY = "Property";
        final List<Node> propertyNodes = new ArrayList<>();
        propertyNodes.add(userMessageNode);

        new Expectations(messageUtil) {{
            domibusDomUtil.getFirstChild(userMessageNode, MESSAGE_PROPERTIES);
            result = messagePropertiesNode;
            domibusDomUtil.getChildren(messagePropertiesNode, PROPERTY);
            result = propertyNodes;
            messageUtil.createProperty(propertyNodes.get(0));
            result = property;
        }};

        assertNotNull(messageUtil.createMessageProperties(userMessageNode));
    }

    @Test
    public void createMessageProperties_null(@Injectable Node userMessageNode) {

        new Expectations(messageUtil) {{
            domibusDomUtil.getFirstChild(userMessageNode, MESSAGE_PROPERTIES);
            result = null;
        }};

        assertNull(messageUtil.createMessageProperties(userMessageNode));
    }

    @Test
    public void createCollaborationInfo(@Injectable Node collaborationInfoNode,
                                        @Injectable Node userMessageNode,
                                        @Injectable Ebms3Service service,
                                        @Injectable Ebms3CollaborationInfo collaborationInfo,
                                        @Injectable Ebms3AgreementRef agreement) {
        final String CONVERSATION_ID = "ConversationId";
        final String ACTION = "Action";

        new Expectations(messageUtil) {{
            domibusDomUtil.getFirstChild(userMessageNode, COLLABORATION_INFO);
            result = collaborationInfoNode;
            messageUtil.createService(collaborationInfoNode);
            result = service;
            domibusDomUtil.getFirstChildValue(collaborationInfoNode, CONVERSATION_ID);
            result = "id";
            domibusDomUtil.getFirstChildValue(collaborationInfoNode, ACTION);
            result = "action1";
            messageUtil.createAgreementRef(collaborationInfoNode);
            result = agreement;
        }};

        assertNotNull(messageUtil.createCollaborationInfo(userMessageNode));
    }

    @Test
    public void createCollaborationInfo_null(@Injectable Node userMessageNode) {

        new Expectations(messageUtil) {{
            domibusDomUtil.getFirstChild(userMessageNode, COLLABORATION_INFO);
            result = null;
        }};

        assertNull(messageUtil.createCollaborationInfo(userMessageNode));
    }

    @Test
    public void createAgreementRef(@Injectable Node collaborationInfoNode,
                                   @Injectable Node agreementRefNode) {
        new Expectations(messageUtil) {{
            domibusDomUtil.getFirstChild(collaborationInfoNode, "AgreementRef");
            result = agreementRefNode;
            messageUtil.getAttribute(agreementRefNode, "type");
            result = "serviceType";
            domibusDomUtil.getTextContent(agreementRefNode);
            result = "serviceValue";
        }};

        assertNotNull(messageUtil.createAgreementRef(collaborationInfoNode));
    }

    @Test
    public void createAgreementRef_null(@Injectable Node collaborationInfoNode) {
        new Expectations(messageUtil) {{
            domibusDomUtil.getFirstChild(collaborationInfoNode, "AgreementRef");
            result = null;
        }};

        assertNull(messageUtil.createAgreementRef(collaborationInfoNode));
    }

    @Test
    public void createService(@Injectable Node collaborationInfoNode,
                              @Injectable Node serviceNode,
                              @Injectable ServiceEntity service) {
        new Expectations(messageUtil) {{
            domibusDomUtil.getFirstChild(collaborationInfoNode, "Service");
            result = serviceNode;
            messageUtil.getAttribute(serviceNode, "type");
            result = "serviceType";
            domibusDomUtil.getTextContent(serviceNode);
            result = "serviceValue";
        }};

        assertNotNull(messageUtil.createService(collaborationInfoNode));
    }

    @Test
    public void createService_null(@Injectable Node collaborationInfoNode) {
        new Expectations(messageUtil) {{
            domibusDomUtil.getFirstChild(collaborationInfoNode, "Service");
            result = null;
        }};

        assertNull(messageUtil.createService(collaborationInfoNode));
    }

    @Test
    public void createPartyInfo(@Injectable Node userMessageNode,
                                @Injectable Node partyInfoNode,
                                @Injectable Ebms3From from,
                                @Injectable Ebms3To to) {
        new Expectations(messageUtil) {{
            domibusDomUtil.getFirstChild(userMessageNode, "PartyInfo");
            result = partyInfoNode;
            messageUtil.createFrom(partyInfoNode);
            result = from;
            messageUtil.createTo(partyInfoNode);
            result = to;
        }};

        assertNotNull(messageUtil.createPartyInfo(userMessageNode));
    }

    @Test
    public void createPartyInfo_null(@Injectable Node userMessageNode) {
        new Expectations(messageUtil) {{
            domibusDomUtil.getFirstChild(userMessageNode, "PartyInfo");
            result = null;
        }};

        assertNull(messageUtil.createPartyInfo(userMessageNode));
    }

    @Test
    public void createTo(@Injectable Node partyInfoNode,
                         @Injectable Node toNode,
                         @Injectable From from,
                         @Injectable To to,
                         @Injectable PartyId partyId) {
        final Set<PartyId> partyIds = new HashSet<>();
        partyIds.add(partyId);

        new Expectations(messageUtil) {{
            domibusDomUtil.getFirstChild(partyInfoNode, "To");
            result = toNode;
            domibusDomUtil.getFirstChildValue(toNode, "Role");
            result = "UserRole";
            messageUtil.createPartyIds(toNode);
            result = partyIds;
        }};

        assertNotNull(messageUtil.createTo(partyInfoNode));
    }

    @Test
    public void createTo_null(@Injectable Node partyInfoNode) {

        new Expectations(messageUtil) {{
            domibusDomUtil.getFirstChild(partyInfoNode, "To");
            result = null;
        }};

        assertNull(messageUtil.createTo(partyInfoNode));
    }

    @Test
    public void createFrom(@Injectable Node partyInfoNode,
                           @Injectable Node fromNode,
                           @Injectable From from,
                           @Injectable To to,
                           @Injectable PartyId partyId) {
        final Set<PartyId> partyIds = new HashSet<>();
        partyIds.add(partyId);

        new Expectations(messageUtil) {{
            domibusDomUtil.getFirstChild(partyInfoNode, "From");
            result = fromNode;
            domibusDomUtil.getFirstChildValue(fromNode, "Role");
            result = "UserRole";
            messageUtil.createPartyIds(fromNode);
            result = partyIds;
        }};

        assertNotNull(messageUtil.createFrom(partyInfoNode));
    }

    @Test
    public void createFrom_null(@Injectable Node partyInfoNode) {

        new Expectations(messageUtil) {{
            domibusDomUtil.getFirstChild(partyInfoNode, "From");
            result = null;
        }};

        assertNull(messageUtil.createFrom(partyInfoNode));
    }

    @Test
    public void createPartyIds(@Injectable Node parent,
                               @Injectable Node partyIdNode,
                               @Injectable Ebms3PartyId partyId) {
        final List<Node> partyIdNodes = new ArrayList<>();
        partyIdNodes.add(partyIdNode);

        new Expectations(messageUtil) {{
            domibusDomUtil.getChildren(parent, "PartyId");
            result = partyIdNodes;
            messageUtil.createPartyId(partyIdNode);
            result = partyId;
        }};

        assertNotNull(messageUtil.createPartyIds(parent));
    }

    @Test
    public void createPartyId(@Injectable Node partyIdNode,
                              @Injectable Ebms3PartyId partyId) {

        new Expectations(messageUtil) {{
            messageUtil.getAttribute(partyIdNode, "type");
            result = "partyType";
            domibusDomUtil.getTextContent(partyIdNode);
            result = "partyValue";
        }};

        assertNotNull(messageUtil.createPartyId(partyIdNode));
    }

    @Test
    public void createSignalMessage(@Injectable Node messagingNode,
                                    @Injectable Node signalNode,
                                    @Injectable Ebms3MessageInfo messageInfo,
                                    @Injectable Ebms3SignalMessage signalMessage,
                                    @Injectable Ebms3Receipt receipt,
                                    @Injectable Ebms3PullRequest pullRequest,
                                    @Injectable Ebms3Error error) throws SOAPException {
        Set<Ebms3Error> errors = new HashSet<>();
        errors.add(error);

        new Expectations(messageUtil) {{
            domibusDomUtil.getFirstChild(messagingNode, "SignalMessage");
            result = signalNode;
            messageUtil.createMessageInfo(signalNode);
            result = messageInfo;
            messageUtil.createReceipt(signalNode);
            result = receipt;
            messageUtil.createPullRequest(signalNode);
            result = pullRequest;
            messageUtil.createErrors(signalNode);
            result = errors;
        }};

        assertNotNull(messageUtil.createSignalMessage(messagingNode));
    }

    @Test
    public void createSignalMessage_null(@Injectable Node messagingNode) throws SOAPException {

        new Expectations(messageUtil) {{
            domibusDomUtil.getFirstChild(messagingNode, "SignalMessage");
            result = null;
        }};

        assertNull(messageUtil.createSignalMessage(messagingNode));
    }

    @Test
    public void getOtherAttributes(@Injectable Node messagingNode,
                                   @Injectable NamedNodeMap attributes,
                                   @Injectable Node namedItemNS,
                                   @Injectable QName name) {
        final String WSU_NS = "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd";

        new Expectations(messageUtil) {{
            messagingNode.getAttributes();
            result = attributes;
            attributes.getNamedItemNS(WSU_NS, "Id");
            result = namedItemNS;
        }};

        assertNotNull(messageUtil.getOtherAttributes(messagingNode));
    }

    @Test
    public void getOtherAttributes_noAttribute(@Injectable Node messagingNode) {
        new Expectations(messageUtil) {{
            messagingNode.getAttributes();
            result = null;
        }};

        assertNull(messageUtil.getOtherAttributes(messagingNode));
    }

    @Test
    public void getOtherAttributes_noItem(@Injectable Node messagingNode,
                                          @Injectable NamedNodeMap attributes) {
        final String WSU_NS = "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd";

        new Expectations(messageUtil) {{
            messagingNode.getAttributes();
            result = attributes;
            attributes.getNamedItemNS(WSU_NS, "Id");
            result = null;
        }};

        assertNull(messageUtil.getOtherAttributes(messagingNode));
    }

    @Test
    public void createErrors(@Injectable Node signalNode,
                             @Injectable Node errorNode,
                             @Injectable Ebms3Error error) {
        final List<Node> errorNodeList = new ArrayList<>();
        errorNodeList.add(errorNode);

        new Expectations(messageUtil) {{
            domibusDomUtil.getChildren(signalNode, "Error");
            result = errorNodeList;
            messageUtil.createError(errorNode);
            result = error;
        }};

        assertNotNull(messageUtil.createErrors(signalNode));
    }

    @Test
    public void createErrors_null(@Injectable Node signalNode,
                                  @Injectable Node errorNode) {
        final List<Node> errorNodeList = new ArrayList<>();

        new Expectations(messageUtil) {{
            domibusDomUtil.getChildren(signalNode, "Error");
            result = errorNodeList;
        }};

        assertTrue(messageUtil.createErrors(signalNode).isEmpty());
    }

    @Test
    public void createError(@Injectable Node signalNode,
                            @Injectable Node errorNode,
                            @Injectable Ebms3Error error,
                            @Injectable Ebms3Description description) {
        final String CATEGORY = "category";
        final String ERROR_CODE = "errorCode";
        final String ORIGIN = "origin";
        final String REF_TO_MESSAGE_IN_ERROR = "refToMessageInError";
        final String SEVERITY = "severity";
        final String SHORT_DESCRIPTION = "shortDescription";

        new Expectations(messageUtil) {{
            messageUtil.getAttribute(errorNode, CATEGORY);
            result = "category1";
            messageUtil.getAttribute(errorNode, ERROR_CODE);
            result = "Error_001";
            messageUtil.getAttribute(errorNode, ORIGIN);
            result = "origin1";
            messageUtil.getAttribute(errorNode, REF_TO_MESSAGE_IN_ERROR);
            times = 1;
            messageUtil.getAttribute(errorNode, SEVERITY);
            times = 1;
            messageUtil.getAttribute(errorNode, SHORT_DESCRIPTION);
            times = 1;
            messageUtil.createDescription(errorNode);
            result = description;
            messageUtil.getErrorDetail(errorNode);
            result = "error1";
        }};

        assertNotNull(messageUtil.createError(errorNode));
    }

    @Test
    public void getErrorDetail(@Injectable Node errorNode,
                               @Injectable Node errorDetailNode) {
        final String ERROR_DETAIL = "ErrorDetail";
        final String textContent = "Error1";

        new Expectations(messageUtil) {{
            domibusDomUtil.getFirstChild(errorNode, ERROR_DETAIL);
            result = errorDetailNode;
            domibusDomUtil.getTextContent(errorDetailNode);
            result = textContent;
        }};

        Assertions.assertEquals(textContent, messageUtil.getErrorDetail(errorNode));
    }

    @Test
    public void createDescription(@Injectable Node errorNode,
                                  @Injectable Node description) {
        final String LANG = "lang";
        final String textContent = "Error1";

        new Expectations(messageUtil) {{
            domibusDomUtil.getFirstChild(errorNode, DESCRIPTION);
            result = description;
            messageUtil.getAttribute(errorNode, LANG);
            result = "English";
            domibusDomUtil.getTextContent(description);
            result = textContent;
        }};

        assertNotNull(messageUtil.createDescription(errorNode));
    }

    @Test
    public void createDescription_null(@Injectable Node errorNode) {

        new Expectations(messageUtil) {{
            domibusDomUtil.getFirstChild(errorNode, DESCRIPTION);
            result = null;
        }};

        assertNull(messageUtil.createDescription(errorNode));
    }

    @Test
    public void getAttribute(@Injectable Node referenceNode,
                             @Injectable NamedNodeMap attributes,
                             @Injectable Node uri) {
        String attributeName = "attribute1";

        new Expectations(messageUtil) {{
            referenceNode.getAttributes();
            result = attributes;
            attributes.getNamedItem(attributeName);
            result = uri;
            domibusDomUtil.getTextContent(uri);
            result = RESULT;
        }};

        assertThat(messageUtil.getAttribute(referenceNode, attributeName), is(RESULT));

        new FullVerifications() {
        };
    }

    @Test
    public void getAttribute_noAttribute(@Injectable Node referenceNode) {
        String attributeName = "attribute1";

        new Expectations(messageUtil) {{
            referenceNode.getAttributes();
            result = null;
        }};

        assertNull(messageUtil.getAttribute(referenceNode, attributeName));

        new FullVerifications() {
        };
    }

    @Test
    public void getAttribute_noUri(@Injectable Node referenceNode,
                                   @Injectable NamedNodeMap attributes) {
        String attributeName = "attribute1";

        new Expectations(messageUtil) {{
            referenceNode.getAttributes();
            result = attributes;
            attributes.getNamedItem(attributeName);
            result = null;
        }};

        messageUtil.getAttribute(referenceNode, attributeName);

        new FullVerifications() {
        };
    }

    @Test
    public void createReceipt(@Injectable Node signalNode,
                              @Injectable Node receiptNode) throws SOAPException {
        String nonRepudiationInformation = "nonRepudiationInfo";
        String userMessageFromReceipt = "userMessageFromReceipt";

        new Expectations(messageUtil) {{
            domibusDomUtil.getFirstChild(signalNode, RECEIPT);
            result = receiptNode;
            messageUtil.getNonRepudiationInformationFromReceipt(receiptNode);
            result = nonRepudiationInformation;
            messageUtil.getUserMessageFromReceipt(receiptNode);
            result = userMessageFromReceipt;
        }};

        assertNotNull(messageUtil.createReceipt(signalNode));
    }

    @Test
    public void createReceipt_null(@Injectable Node signalNode) throws SOAPException {

        new Expectations(messageUtil) {{
            domibusDomUtil.getFirstChild(signalNode, RECEIPT);
            result = null;
        }};

        assertNull(messageUtil.createReceipt(signalNode));
    }

    @Test
    public void getNonRepudiationInformationFromReceipt_ok(@Injectable Node nonRepudiationInformationNode,
                                                           @Injectable Node receiptNode) throws TransformerException, SOAPException {

        new Expectations(messageUtil) {{
            domibusDomUtil.getFirstChild(receiptNode, NON_REPUDIATION_INFORMATION);
            result = nonRepudiationInformationNode;
            messageUtil.nodeToString(nonRepudiationInformationNode);
            result = NON_REPUDIATION_INFORMATION;
            times = 1;
        }};

        assertThat(messageUtil.getNonRepudiationInformationFromReceipt(receiptNode), is(NON_REPUDIATION_INFORMATION));

        new FullVerifications() {
        };
    }

    @Test
    public void getNonRepudiationInformationFromReceipt_null(@Injectable Node nonRepudiationInformationNode,
                                                             @Injectable Node receiptNode) throws SOAPException {

        new Expectations(messageUtil) {{
            domibusDomUtil.getFirstChild(receiptNode, NON_REPUDIATION_INFORMATION);
            result = null;
        }};

        assertNull(messageUtil.getNonRepudiationInformationFromReceipt(receiptNode));

        new FullVerifications() {
        };
    }

    @Test
    void getNonRepudiationInformationFromReceipt_exception(@Injectable Node nonRepudiationInformationNode,
                                                           @Injectable Node receiptNode) throws TransformerException {

        new Expectations(messageUtil) {{
            domibusDomUtil.getFirstChild(receiptNode, NON_REPUDIATION_INFORMATION);
            result = nonRepudiationInformationNode;
            messageUtil.nodeToString(nonRepudiationInformationNode);
            result = new TransformerException("Error when transform Node to String");
        }};

        Assertions.assertThrows(SOAPException.class, () -> messageUtil.getNonRepudiationInformationFromReceipt(receiptNode));

        new FullVerifications() {
        };
    }

    @Test
    public void getUserMessageFromReceipt_ok(@Injectable Node userMessageNode,
                                             @Injectable Node receiptNode) throws TransformerException, SOAPException {

        new Expectations(messageUtil) {{
            domibusDomUtil.getFirstChild(receiptNode, USER_MESSAGE);
            result = userMessageNode;
            messageUtil.nodeToString(userMessageNode);
            result = USER_MESSAGE;
        }};

        assertThat(messageUtil.getUserMessageFromReceipt(receiptNode), is(USER_MESSAGE));

        new FullVerifications() {
        };
    }

    @Test
    public void getUserMessageFromReceipt_null(@Injectable Node receiptNode) throws SOAPException {

        new Expectations(messageUtil) {{
            domibusDomUtil.getFirstChild(receiptNode, USER_MESSAGE);
            result = null;
        }};

        assertNull(messageUtil.getUserMessageFromReceipt(receiptNode));

        new FullVerifications() {
        };
    }

    @Test
    void getUserMessageFromReceipt(@Injectable Node userMessageNode,
                                   @Injectable Node receiptNode) throws TransformerException {

        new Expectations(messageUtil) {{
            domibusDomUtil.getFirstChild(receiptNode, USER_MESSAGE);
            result = userMessageNode;
            messageUtil.nodeToString(userMessageNode);
            result = new TransformerException("Error when transform Node to String");
        }};

        Assertions.assertThrows(SOAPException.class, () -> messageUtil.getUserMessageFromReceipt(receiptNode));

        new FullVerifications() {
        };
    }

    @Test
    public void createPullRequest(@Injectable Node signalNode,
                                  @Injectable Node pullRequestNode) {
        final String PULL_REQUEST = "PullRequest";

        new Expectations(messageUtil) {{
            domibusDomUtil.getFirstChild(signalNode, PULL_REQUEST);
            result = pullRequestNode;
            messageUtil.getAttribute(pullRequestNode, "mpc");
            result = "mpc";
        }};

        assertNotNull(messageUtil.createPullRequest(signalNode));
        new FullVerifications() {
        };
    }

    @Test
    public void createPullRequest_null(@Injectable Node signalNode) {
        final String PULL_REQUEST = "PullRequest";

        new Expectations(messageUtil) {{
            domibusDomUtil.getFirstChild(signalNode, PULL_REQUEST);
            result = null;
        }};

        assertNull(messageUtil.createPullRequest(signalNode));
        new FullVerifications() {
        };
    }

    @Test
    public void createMessageInfo(@Injectable Node signalNode,
                                  @Injectable Node messageInfoNode) {
        final String TIMESTAMP = "Timestamp";
        String timestampString = "1573735205377";
        final String MESSAGE_ID = "MessageId";
        String messageId = "502572a9-0eb5-490e-bc3f-412a1bf41914";
        String refToMessageId = "refMessageId";
        final String REF_TO_MESSAGE_ID = "RefToMessageId";

        new Expectations(messageUtil) {{
            domibusDomUtil.getFirstChild(signalNode, MESSAGE_INFO);
            result = messageInfoNode;
            domibusDateFormatter.fromString(anyString);
            result = new Date();
            domibusDomUtil.getFirstChildValue(messageInfoNode, TIMESTAMP);
            result = timestampString;
            domibusDomUtil.getFirstChildValue(messageInfoNode, MESSAGE_ID);
            result = messageId;
            domibusDomUtil.getFirstChildValue(messageInfoNode, REF_TO_MESSAGE_ID);
            result = refToMessageId;
        }};

        assertNotNull(messageUtil.createMessageInfo(signalNode));

        new FullVerifications() {
        };
    }

    @Test
    public void createMessageInfo_null(@Injectable Node signalNode) {

        new Expectations(messageUtil) {{
            domibusDomUtil.getFirstChild(signalNode, MESSAGE_INFO);
            result = null;
        }};

        assertNull(messageUtil.createMessageInfo(signalNode));
        new FullVerifications() {
        };
    }

    @Test
    public void getMessageFragment(@Injectable SOAPMessage soapMessage,
                                   @Injectable XMLStreamReader reader,
                                   @Injectable Node messagingXml,
                                   @Injectable Unmarshaller unmarshaller,
                                   @Injectable JAXBElement<Ebms3MessageFragmentType> root) throws SOAPException, JAXBException, XMLStreamException, TransformerException {
        final QName _MessageFragment_QNAME = new QName("http://docs.oasis-open.org/ebxml-msg/ns/v3.0/mf/2010/04/", "MessageFragment");
        Iterator<Node> iterator = Collections.singletonList(messagingXml).iterator();
        new Expectations(messageUtil) {{
            xmlUtil.getXmlStreamReaderFromNode(messagingXml);
            result = reader;
            soapMessage.getSOAPHeader().getChildElements(_MessageFragment_QNAME);
            result = iterator;
            jaxbContextMessageFragment.createUnmarshaller();
            result = unmarshaller;
            unmarshaller.unmarshal(reader);
            result = root;
            root.getValue();
            result = new Ebms3MessageFragmentType();
        }};

        assertNotNull(messageUtil.getMessageFragment(soapMessage));

        new FullVerifications() {{
            reader.close();
        }};
    }

    @Test
    public void getMessageFragment_null(@Injectable SOAPMessage soapMessage,
                                        @Injectable QName qName) throws SOAPException {
        final QName _MessageFragment_QNAME = new QName("http://docs.oasis-open.org/ebxml-msg/ns/v3.0/mf/2010/04/", "MessageFragment");
        Iterator<Node> iterator = Collections.emptyIterator();
        new Expectations(messageUtil) {{
            soapMessage.getSOAPHeader().getChildElements(_MessageFragment_QNAME);
            result = iterator;
        }};

        assertNull(messageUtil.getMessageFragment(soapMessage));

        new FullVerifications() {
        };
    }

    @Test
    public void getMessageFragment_exception(@Injectable SOAPMessage soapMessage,
                                             @Injectable QName qName) throws SOAPException {
        final QName _MessageFragment_QNAME = new QName("http://docs.oasis-open.org/ebxml-msg/ns/v3.0/mf/2010/04/", "MessageFragment");

        new Expectations(messageUtil) {{
            soapMessage.getSOAPHeader().getChildElements(_MessageFragment_QNAME);
            result = new SOAPException("ERROR");
        }};

        try {
            messageUtil.getMessageFragment(soapMessage);
            fail();
        } catch (MessagingException e) {
            // Nothing to check
        }

        new FullVerifications() {
        };
    }

    @Test
    public void getMessage_exception(@Injectable SOAPMessage request,
                                     @Injectable Messaging messaging) throws SOAPException, JAXBException, XMLStreamException, TransformerException {

        new Expectations(messageUtil) {{
            messageUtil.getMessaging(request);
            result = new JAXBException("Error marshalling the message", "DOM_001");
        }};

        assertThrows(MessagingException.class, () -> messageUtil.getMessage(request));

        new FullVerifications() {
        };

    }

    @Test
    public void getMessage_ok(@Injectable SOAPMessage request,
                              @Injectable Ebms3Messaging messaging) throws SOAPException, JAXBException, XMLStreamException, TransformerException {

        new Expectations(messageUtil) {{
            messageUtil.getMessaging(request);
            result = messaging;
        }};

        assertNotNull(messageUtil.getMessage(request));

        new FullVerifications() {
        };
    }

    @Test
    public void getFirstChildValue(@Injectable Node parent,
                                   @Injectable Node firstChild) {
        String childName = "child1";

        new Expectations(messageUtil) {{
            domibusDomUtil.getFirstChild(parent, childName);
            result = firstChild;
            domibusDomUtil.getTextContent(firstChild);
            result = RESULT;
        }};

        assertThat(domibusDomUtil.getFirstChildValue(parent, childName), is(RESULT));

        new FullVerifications() {
        };
    }

    @Test
    public void getFirstChildValue_null(@Injectable Node parent) {
        String childName = "child1";

        new Expectations(messageUtil) {{
            domibusDomUtil.getFirstChild(parent, childName);
            result = null;
            parent.getNodeName();
            result = "nodeName";
        }};

        assertNull(domibusDomUtil.getFirstChildValue(parent, childName));

        new FullVerifications() {
        };
    }

    @Test
    public void getFirstChild_ok(@Injectable Node parent,
                                 @Injectable Node firstChild) {
        String childName = "child1";

        ArrayList<Node> nodes = new ArrayList<>();
        nodes.add(firstChild);

        new Expectations(messageUtil) {{
            domibusDomUtil.getChildren(parent, childName);
            result = nodes;
        }};

        assertThat(domibusDomUtil.getFirstChild(parent, childName), is(firstChild));

        new FullVerifications() {
        };
    }

    @Test
    public void getFirstChild_null(@Injectable Node parent) {
        String childName = "child1";

        ArrayList<Node> nodes = new ArrayList<>();

        new Expectations(messageUtil) {{
            domibusDomUtil.getChildren(parent, childName);
            result = nodes;
        }};

        assertNull(domibusDomUtil.getFirstChild(parent, childName));

        new FullVerifications() {
        };
    }

    @Test
    public void getChildren_ok(@Injectable Node parent,
                               @Injectable Node child,
                               @Injectable NodeList nodeList) {
        String childName = "child1";

        new Expectations(messageUtil) {{
            parent.getChildNodes();
            result = nodeList;
            nodeList.getLength();
            result = 1;
            nodeList.item(0);
            result = child;
            child.getLocalName();
            result = childName;
        }};

        assertThat(domibusDomUtil.getChildren(parent, childName), CoreMatchers.hasItem(child));

        new FullVerifications() {
        };
    }

    @Test
    public void getChildren_empty(@Injectable Node parent,
                                  @Injectable Node child,
                                  @Injectable NodeList nodeList) {
        String childName = "child1";

        new Expectations(messageUtil) {{
            parent.getChildNodes();
            result = nodeList;
            nodeList.getLength();
            result = 0;
        }};

        assertTrue(domibusDomUtil.getChildren(parent, childName).isEmpty());

        new FullVerifications() {
        };
    }

    @Test
    public void nodeToString() throws TransformerException {

        assertThat(messageUtil.nodeToString(null), is(""));

        new Verifications() {{
            xmlUtil.getTransformerFactory().newTransformer();
        }};
    }
}
