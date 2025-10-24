package eu.domibus.plugin.ws.client;

import com.sun.xml.messaging.saaj.soap.XmlDataContentHandler;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.plugin.ws.generated.RetrieveMessageFault;
import eu.domibus.plugin.ws.generated.StatusFault;
import eu.domibus.plugin.ws.generated.WebServicePluginInterface;
import eu.domibus.plugin.ws.generated.body.*;
import eu.domibus.plugin.ws.generated.header.common.model.org.oasis_open.docs.ebxml_msg.ebms.v3_0.ns.core._200704.Messaging;
import jakarta.activation.DataHandler;
import jakarta.activation.FileDataSource;
import jakarta.xml.bind.JAXBElement;
import jakarta.xml.ws.Holder;
import jakarta.xml.ws.soap.SOAPFaultException;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.xml.namespace.QName;
import java.io.FileNotFoundException;
import java.io.InputStream;
import java.util.Properties;

import static eu.domibus.plugin.ws.client.WebserviceClient.DEFAULT_WEBSERVICE_LOCATION;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Created by muellers on 7/1/16.
 */
public class WebserviceClientTest {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(WebserviceClientTest.class);

    private static final String TEST_SUBMIT_MESSAGE_SUBMITREQUEST = "submitMessage_submitRequest.xml";

    private static final String TEST_SUBMIT_MESSAGE_MESSAGING = "submitMessage_messaging.xml";
    private static final String TEST_SUBMIT_MESSAGE_MESSAGING_SELFSEND = "submitMessage_messaging_selfsend.xml";

    private static final String CONFIG_PROPERTIES = "config.properties";

    private final WebserviceClient webserviceExample;

    private WebServicePluginInterface webServicePluginInterface;

    static String mshWSLoc;

    public WebserviceClientTest() {
        Properties properties = new Properties();

        try (InputStream inputStream = getClass().getClassLoader().getResourceAsStream(CONFIG_PROPERTIES)) {
            if (inputStream != null) {
                properties.load(inputStream);
            } else {
                throw new FileNotFoundException("Property file '" + CONFIG_PROPERTIES + "' not found in the classpath");
            }
        } catch (Exception e) {
            System.out.println("NO PROPERTIES configured due to exception: " + e);
        }

        String backendWSLoc = properties.getProperty("backend.webservice.location", DEFAULT_WEBSERVICE_LOCATION);
        boolean logMessages = Boolean.parseBoolean(properties.getProperty("message.logging.enabled", "false"));
        webserviceExample = new WebserviceClient(backendWSLoc, logMessages);

        mshWSLoc = properties.getProperty("msh.webservice.location", "http://localhost:9080/domibus/services/msh");

        if (backendWSLoc.toLowerCase().startsWith("https") || mshWSLoc.toLowerCase().startsWith("https")) {
            System.setProperty("javax.net.ssl.trustStore", properties.getProperty("webservice.location.truststore.location"));
            System.setProperty("javax.net.ssl.trustStorePassword", properties.getProperty("webservice.location.truststore.password"));
        }
    }

    @BeforeAll
    public static void initialize() {
        DataHandler.setDataContentHandlerFactory(stream -> new XmlDataContentHandler());
    }

    @BeforeEach
    public void prepare() throws Exception {
        sleep(5000);
        LOG.info("Prepare BackendInterface");
        webServicePluginInterface = webserviceExample.getPort();
    }

    @Test
    public void testSubmitMessage_CorrectRequest_NoErrorsExpected() throws Exception {
        SubmitRequest submitRequest = WebserviceHelper.parseSendRequestXML(getClass().getClassLoader().getResourceAsStream(TEST_SUBMIT_MESSAGE_SUBMITREQUEST));

        Messaging messaging = WebserviceHelper.parseMessagingXML(getClass().getClassLoader().getResourceAsStream(TEST_SUBMIT_MESSAGE_MESSAGING));

        SubmitResponse result = webServicePluginInterface.submitMessage(submitRequest, messaging);
        assertNotNull(result);
        assertNotNull(result.getMessageID());
        assertNotEquals(0, result.getMessageID().size());
    }

    @Test
    public void testSubmitMessage_CorrectRequest_NoErrorsExpected_selfSend() throws Exception {
        SubmitResponse result = sendSelfSendMessage();
        assertNotNull(result);
        assertNotNull(result.getMessageID());
        assertNotEquals(0, result.getMessageID().size());
    }

    private SubmitResponse sendSelfSendMessage() throws Exception {
        SubmitRequest submitRequest = WebserviceHelper.parseSendRequestXML(getClass().getClassLoader().getResourceAsStream(TEST_SUBMIT_MESSAGE_SUBMITREQUEST));

        Messaging messaging = WebserviceHelper.parseMessagingXML(getClass().getClassLoader().getResourceAsStream(TEST_SUBMIT_MESSAGE_MESSAGING_SELFSEND));

        return webServicePluginInterface.submitMessage(submitRequest, messaging);
    }


    //@Test
    public void testSubmitMessageWithLargeFiles() throws Exception {
        SubmitRequest submitRequest = new SubmitRequest();
        LargePayloadType largepayload = new LargePayloadType();
        largepayload.setPayloadId("cid:payload");
        largepayload.setContentType("application/octet-stream");
        final DataHandler dataHandler = new DataHandler(new FileDataSource("C:/DEV/1_2GB.zip"));
        largepayload.setValue(dataHandler);
        submitRequest.getPayload().add(largepayload);

        Messaging messaging = WebserviceHelper.parseMessagingXML(getClass().getClassLoader().getResourceAsStream(TEST_SUBMIT_MESSAGE_MESSAGING));

        SubmitResponse result = webServicePluginInterface.submitMessage(submitRequest, messaging);
        assertNotNull(result);
        assertNotNull(result.getMessageID());
        assertNotEquals(0, result.getMessageID().size());
    }

    @Test
    public void testRetrieveMessage_MessageIdProvided_MessageWithMessageIDExpected() throws Exception {
        //create new unique messageId

        //send message to domibus instance, but on the MSH side, in order to have a message that is available for download
        SubmitResponse result = sendSelfSendMessage();

        String messageId = result.getMessageID().getFirst();

        //wait until the message should be received
        sleep(2000);

        //send an additional message that would be the next message instead of the first one
        sendSelfSendMessage();

        //wait until the message should be received
        sleep(2000);

        RetrieveMessageRequest retrieveMessageRequest = new RetrieveMessageRequest();
        //the messageId has been set. In this case, only the messageID corresponding to this messageID must be downloaded
//        retrieveMessageRequest.setMessageID(
//                new JAXBElement<>(new QName("http://www.w3.org/2003/05/soap-envelope", "Body"),
//
//                        String.class, messageId));
        retrieveMessageRequest.setMessageID(new ObjectFactory().createRetrieveMessageRequestMessageID(messageId));
        //Since this method has two return values the response objects are passed over as method parameters.
        Holder<RetrieveMessageResponse> responseHolder = new Holder<>();
        Holder<Messaging> messagingHolder = new Holder<>();


        webServicePluginInterface.retrieveMessage(retrieveMessageRequest, responseHolder, messagingHolder);

        assertNotNull(responseHolder);
        assertNotNull(messagingHolder);

        Messaging ebMSHeaderResponse = messagingHolder.value;

        //Since the only message that should be available for download is the message we have sent at the beginning
        //of this test, the messageId of the downloaded message must be the same as the messageId of the message initially
        //sent to the MSH
        assertEquals(messageId, ebMSHeaderResponse.getUserMessage().getMessageInfo().getMessageId());

        //test DOWNLOADED status
        StatusRequestWithAccessPointRole statusRequest = new StatusRequestWithAccessPointRole();
        //The messageId determines the message for which the status is requested
        statusRequest.setMessageID(messageId);
        statusRequest.setAccessPointRole(MshRole.RECEIVING);

        MessageStatus response = webServicePluginInterface.getStatusWithAccessPointRole(statusRequest);
        assertEquals(MessageStatus.DOWNLOADED, response);

    }

    private void sleep(int i) {
        try {
            Thread.sleep(i);
        } catch (InterruptedException e) {
            LOG.error("Thread.sleep in error", e);
        }
    }

    @Test
    public void testRetrieveMessage_MessageIdEmpty_SOAPFaultExpected() {
        RetrieveMessageRequest retrieveMessageRequest = new RetrieveMessageRequest();
        //the messageId has been set. In this case, only the messageID corresponding to this messageID must be downloaded
        retrieveMessageRequest.setMessageID(
                new JAXBElement<>(new QName("http://www.w3.org/2003/05/soap-envelope", "Body"),

                        String.class, ""));

        //Since this method has two return values the response objects are passed over as method parameters.
        Holder<RetrieveMessageResponse> responseHolder = new Holder<>();
        Holder<Messaging> messagingHolder = new Holder<>();
        try {
            webServicePluginInterface.retrieveMessage(retrieveMessageRequest, responseHolder, messagingHolder);
            fail("One of the following exceptions was expected: SOAPFaultException for XSD validation enabled or RetrieveMessageFault when the XSD validation is disabled");
        } catch (RetrieveMessageFault retrieveMessageFault) {
            assertEquals("Please provide message id or message entity id", retrieveMessageFault.getMessage());
        } catch (SOAPFaultException ssfe) {
            assertTrue(ssfe.getMessage().contains("Unmarshalling Error: cvc-minLength-valid:"));
        }

    }

    @Test
    public void testListPendingMessages_CorrectRequest_NoErrorsExpected() throws Exception {
        //create new unique messageId
        SubmitResponse submitResponse = sendSelfSendMessage();

        String messageId = submitResponse.getMessageID().getFirst();

        //wait until the message should be received
        sleep(2000);

        ListPendingMessagesResponse listPendingMessagesResponse = webServicePluginInterface.listPendingMessages(new ListPendingMessagesRequest());
        assertTrue(listPendingMessagesResponse.getMessageID().size() > 1);
        assertEquals(messageId, listPendingMessagesResponse.getMessageID().getLast());
    }

    @Test
    public void testGetStatus_MessageIdProvided_NoErrorsExpected() throws Exception {
        SubmitResponse submitResponse = sendSelfSendMessage();

        String messageId = submitResponse.getMessageID().getFirst();

        //wait until the message should be received
        sleep(2000);

        StatusRequestWithAccessPointRole messageStatusRequest = new StatusRequestWithAccessPointRole();
        //The messageId determines the message for which the status is requested
        messageStatusRequest.setMessageID(messageId);
        messageStatusRequest.setAccessPointRole(MshRole.RECEIVING);

        MessageStatus response = webServicePluginInterface.getStatusWithAccessPointRole(messageStatusRequest);

        assertEquals(MessageStatus.RECEIVED, response);
    }

    @Test
    public void testGetStatus_MessageIdEmpty_SOAPFaultExpected() {

        StatusRequestWithAccessPointRole messageStatusRequest = new StatusRequestWithAccessPointRole();
        //The messageId determines the message for which the status is requested
        messageStatusRequest.setMessageID("");
        messageStatusRequest.setAccessPointRole(MshRole.RECEIVING);
        try {
            webServicePluginInterface.getStatusWithAccessPointRole(messageStatusRequest);
            fail("One of the following exceptions was expected: SOAPFaultException for XSD validation enabled or StatusFault when the XSD validation is disabled");
        } catch (StatusFault statusFault) {
            assertEquals("Message ID is empty", statusFault.getMessage());
        } catch (SOAPFaultException ssfe) {
            assertTrue(ssfe.getMessage().contains("Unmarshalling Error: cvc-minLength-valid:"));
        }

    }

    @Test
    public void testGetMessageErrors_MessageIdProvided_ErrorForMessageExpected() throws Exception {
        SubmitResponse submitResponse = sendSelfSendMessage();

        //Cannot use a messageId because the message is self-sent and thus two messages are created with the same messageId
//        String messageId = submitResponse.getMessageID().get(0);
        Long entityId = submitResponse.getMessageEntityID().getFirst();
        //wait until the message should be received
        sleep(2000);

        GetErrorsRequest messageErrorsRequest = new GetErrorsRequest();
        //The messageId determines the message for which the list of errors is requested
//        messageErrorsRequest.setMessageID(messageId);
        messageErrorsRequest.setMessageEntityID(entityId);

        ErrorResultImplArray response = webServicePluginInterface.getMessageErrors(messageErrorsRequest);

        String errorString = WebserviceHelper.errorResultAsFormattedString(response);

        assertNotNull(errorString);
    }


}
