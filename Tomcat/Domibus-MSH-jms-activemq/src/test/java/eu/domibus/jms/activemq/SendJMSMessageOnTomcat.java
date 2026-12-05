package eu.domibus.jms.activemq;

import org.apache.activemq.ActiveMQConnectionFactory;

import jakarta.jms.*;
import java.util.UUID;

public class SendJMSMessageOnTomcat {

    /**
     *
     * @param args first argument is the port number
     */
    public static void main(String[] args) {
        long port = 61616L;
        if (args != null && args.length > 0) {
            try {
                port = Long.parseLong(args[0]);
            } catch (NumberFormatException nfe) {
                //do nothing
            }
        } else {
            System.out.print("No Arguments passed");
        }

        ActiveMQConnectionFactory connectionFactory = new ActiveMQConnectionFactory("tcp://localhost:" + port);
        Connection connection;
        MessageProducer producer;
        try {
            connection = connectionFactory.createConnection("domibus", "changeit"); //username and password of the default JMS broker

            Session session = connection.createSession(false, Session.AUTO_ACKNOWLEDGE);
            Destination destination = session.createQueue("domibus.backend.jms.inQueue");
            producer = session.createProducer(destination);
            producer.setDeliveryMode(DeliveryMode.PERSISTENT);

            MapMessage messageMap = session.createMapMessage();

            messageMap.setStringProperty("username", "plugin_admin");
            messageMap.setStringProperty("password", "123456");

            // Declare message as submit
            messageMap.setStringProperty("messageType", "submitMessage");
            messageMap.setStringProperty("messageId", UUID.randomUUID().toString());
            // Uncomment to test refToMessageId that is too long, i.e. > 255
            // messageMap.setStringProperty("refToMessageId", "0079a47e-ae1a-4c1b-ad62-2b18ee57e39e@domibus.eu0079a47e-ae1a-4c1b-ad62-2b18ee57e39e@domibus.eu0079a47e-ae1a-4c1b-ad62-2b18ee57e39e@domibus.eu0079a47e-ae1a-4c1b-ad62-2b18ee57e39e@domibus.eu0079a47e-ae1a-4c1b-ad62-2b18ee57e39e@domibus.eu0079a47e-0079a47e-aesasa");

            // Set up the Communication properties for the message
            messageMap.setStringProperty("service", "bdx:noprocess");
            //messageMap.setStringProperty("serviceType", "noSecurity");
            //messageMap.setStringProperty("serviceType", "signOnly");
            messageMap.setStringProperty("serviceType", "tc1");
            messageMap.setStringProperty("agreementRef", "A1");
            messageMap.setStringProperty("agreementRefType", "T1");

            messageMap.setStringProperty("action", "TC1Leg1");
            messageMap.setStringProperty("conversationId", "123");
            //messageMap.setStringProperty("fromPartyId", "urn:oasis:names:tc:ebcore:partyid-type:unregistered:domibus-blue");
            //messageMap.setStringProperty("fromPartyType", ""); // Mandatory but empty here because it is in the value of the party ID
            messageMap.setStringProperty("fromPartyId", "domibus-blue");
            messageMap.setStringProperty("fromPartyType", "urn:oasis:names:tc:ebcore:partyid-type:unregistered"); // Mandatory

            messageMap.setStringProperty("fromRole", "http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/sender");

            //messageMap.setStringProperty("toPartyId", "urn:oasis:names:tc:ebcore:partyid-type:unregistered:domibus-red");
            //messageMap.setStringProperty("toPartyType", ""); // Mandatory but empty here because it is in the value of the party ID
            messageMap.setStringProperty("toPartyId", "domibus-red");
            messageMap.setStringProperty("toPartyType", "urn:oasis:names:tc:ebcore:partyid-type:unregistered"); // Mandatory

            messageMap.setStringProperty("toRole", "http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/receiver");

            messageMap.setStringProperty("originalSender", "urn:oasis:names:tc:ebcore:partyid-type:unregistered:C1");
            messageMap.setStringProperty("finalRecipient", "urn:oasis:names:tc:ebcore:partyid-type:unregistered:C4");
            messageMap.setStringProperty("protocol", "AS4");

//            messageMap.setStringProperty("mpc", "http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/defaultMPC");
            messageMap.setStringProperty("mpc", "urn:fdc:ec.europa.eu:2019:eu_ics2_c2t/EORI/BE1234567890");

            messageMap.setJMSCorrelationID("12345");
            //Set up the payload properties
            messageMap.setStringProperty("totalNumberOfPayloads", "1");
            messageMap.setStringProperty("payload_1_description", "message");
            messageMap.setStringProperty("payload_1_mimeContentId", "cid:message");
            messageMap.setStringProperty("payload_1_mimeType", "text/xml");
//            messageMap.setStringProperty("processingType", "PUSH");

            //messageMap.setStringProperty("p1InBody", "true"); // If true payload_1 will be sent in the body of the AS4 message. Only XML payloads may be sent in the AS4 message body. Optional

            //send the payload in the JMS message as byte array
            String pay1 = "<test>test</test>";
            byte[] payload = pay1.getBytes();
            messageMap.setBytes("payload_1", payload);


            //send the payload as a file system reference
            //messageMap.setStringProperty("payload_1_fileName", "testJMS.txt");
            //messageMap.setString("payload_1", "file:////C:/DEV/testJMS.txt");

            producer.send(messageMap);

            MessageConsumer consumer = session.createConsumer(destination);
            Message message = consumer.receive(6000);

            connection.close();
        } catch (JMSException e) {
            e.printStackTrace();
        }
    }
}
